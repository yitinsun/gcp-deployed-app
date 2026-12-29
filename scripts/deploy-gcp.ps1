# Builds and deploys the API and React client to Cloud Run.
# Requires gcloud auth login, a billing-enabled project, and the data-plane
# resources from setup-gcp.ps1. Does not write credentials into the repository.

param(
    [Parameter(Mandatory = $true)]
    [string]$ProjectId,

    [string]$Region = "us-central1",

    [string]$Repository = "orders",

    [string]$ApiService = "orders-api",

    [string]$WebService = "orders-web",

    [string]$RuntimeServiceAccount = "orders-run",

    [string]$Collection = "orders",

    [string]$Topic = "orders",

    [string]$Subscription = "orders-sub",

    [string]$StatusTopic = "order-status",

    [string]$SecretName = "payment-api-key"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

function Invoke-Gcloud {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Args)
    & gcloud @Args
    if ($LASTEXITCODE -ne 0) {
        throw "gcloud $($Args -join ' ') failed with exit $LASTEXITCODE"
    }
}

function Test-Gcloud {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Args)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    & gcloud @Args 1>$null 2>$null
    $ok = $LASTEXITCODE -eq 0
    $ErrorActionPreference = $previous
    return $ok
}

Write-Output "Using project $ProjectId in $Region"
Invoke-Gcloud config set project $ProjectId | Out-Null

Invoke-Gcloud services enable `
    run.googleapis.com `
    artifactregistry.googleapis.com `
    cloudbuild.googleapis.com `
    iam.googleapis.com `
    firestore.googleapis.com `
    pubsub.googleapis.com `
    secretmanager.googleapis.com `
    --project $ProjectId

& "$PSScriptRoot\setup-gcp.ps1" -ProjectId $ProjectId -Region $Region `
    -Collection $Collection -Topic $Topic -Subscription $Subscription `
    -StatusTopic $StatusTopic -SecretName $SecretName
if ($LASTEXITCODE -ne 0) {
    throw "setup-gcp.ps1 failed with exit $LASTEXITCODE"
}

$saEmail = "$RuntimeServiceAccount@$ProjectId.iam.gserviceaccount.com"
if (-not (Test-Gcloud iam service-accounts describe $saEmail --project $ProjectId)) {
    Invoke-Gcloud iam service-accounts create $RuntimeServiceAccount `
        --display-name "Orders Cloud Run runtime" `
        --project $ProjectId
}

Invoke-Gcloud projects add-iam-policy-binding $ProjectId `
    --member "serviceAccount:$saEmail" `
    --role "roles/datastore.user" `
    --condition=None | Out-Null

Invoke-Gcloud pubsub topics add-iam-policy-binding $Topic `
    --member "serviceAccount:$saEmail" `
    --role "roles/pubsub.publisher" `
    --project $ProjectId | Out-Null

Invoke-Gcloud pubsub topics add-iam-policy-binding $StatusTopic `
    --member "serviceAccount:$saEmail" `
    --role "roles/pubsub.publisher" `
    --project $ProjectId | Out-Null

Invoke-Gcloud pubsub subscriptions add-iam-policy-binding $Subscription `
    --member "serviceAccount:$saEmail" `
    --role "roles/pubsub.subscriber" `
    --project $ProjectId | Out-Null

# subscriber can pull, but readiness calls subscriptions.get.
Invoke-Gcloud pubsub subscriptions add-iam-policy-binding $Subscription `
    --member "serviceAccount:$saEmail" `
    --role "roles/pubsub.viewer" `
    --project $ProjectId | Out-Null

Invoke-Gcloud secrets add-iam-policy-binding $SecretName `
    --member "serviceAccount:$saEmail" `
    --role "roles/secretmanager.secretAccessor" `
    --project $ProjectId | Out-Null

if (-not (Test-Gcloud artifacts repositories describe $Repository --location $Region --project $ProjectId)) {
    Invoke-Gcloud artifacts repositories create $Repository `
        --repository-format=docker `
        --location $Region `
        --description "Order fulfillment images" `
        --project $ProjectId
}

$projectNumber = (& gcloud projects describe $ProjectId --format="value(projectNumber)").Trim()
$cloudBuildSa = "$projectNumber@cloudbuild.gserviceaccount.com"
$computeSa = "$projectNumber-compute@developer.gserviceaccount.com"

foreach ($builder in @($cloudBuildSa, $computeSa)) {
    Invoke-Gcloud artifacts repositories add-iam-policy-binding $Repository `
        --location $Region `
        --member "serviceAccount:$builder" `
        --role "roles/artifactregistry.writer" `
        --project $ProjectId | Out-Null
    Invoke-Gcloud projects add-iam-policy-binding $ProjectId `
        --member "serviceAccount:$builder" `
        --role "roles/cloudbuild.builds.builder" `
        --condition=None | Out-Null
}

# IAM changes can take a short time to reach Cloud Build.
Start-Sleep -Seconds 20

$imageRoot = "$Region-docker.pkg.dev/$ProjectId/$Repository"
$apiImage = "$imageRoot/${ApiService}:latest"
$webImage = "$imageRoot/${WebService}:latest"

Write-Output "Building $apiImage"
Invoke-Gcloud builds submit "$root\backend" --tag $apiImage --project $ProjectId

Write-Output "Building $webImage"
Invoke-Gcloud builds submit "$root\frontend" --tag $webImage --project $ProjectId

# The API polls Pub/Sub on a timer, so the process must stay running with CPU allocated.
Invoke-Gcloud run deploy $ApiService `
    --image $apiImage `
    --region $Region `
    --project $ProjectId `
    --service-account $saEmail `
    --allow-unauthenticated `
    --port 8080 `
    --memory 1Gi `
    --cpu 1 `
    --min-instances 1 `
    --max-instances 1 `
    --no-cpu-throttling `
    --cpu-boost `
    --timeout 300 `
    --set-env-vars "GOOGLE_CLOUD_PROJECT=$ProjectId,ORDER_COLLECTION=$Collection,ORDER_TOPIC=$Topic,ORDER_SUBSCRIPTION=$Subscription,ORDER_STATUS_TOPIC=$StatusTopic,PAYMENT_API_KEY_SECRET=$SecretName"

$apiUrl = (& gcloud run services describe $ApiService --region $Region --project $ProjectId --format="value(status.url)").Trim()
if (-not $apiUrl) {
    throw "Cloud Run did not return a URL for $ApiService"
}

Invoke-Gcloud run deploy $WebService `
    --image $webImage `
    --region $Region `
    --project $ProjectId `
    --allow-unauthenticated `
    --port 8080 `
    --memory 256Mi `
    --cpu 1 `
    --min-instances 0 `
    --max-instances 2 `
    --set-env-vars "BACKEND_URL=$apiUrl"

$webUrl = (& gcloud run services describe $WebService --region $Region --project $ProjectId --format="value(status.url)").Trim()
if (-not $webUrl) {
    throw "Cloud Run did not return a URL for $WebService"
}

Write-Output ""
Write-Output "API:  $apiUrl"
Write-Output "Web:  $webUrl"
Write-Output "Health: $apiUrl/actuator/health/readiness"

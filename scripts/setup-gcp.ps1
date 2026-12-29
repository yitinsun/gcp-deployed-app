# Creates the Firestore, Pub/Sub, and Secret Manager resources this app reads.
# The Spring Boot process does not create them.
# Requires: gcloud auth login, gcloud auth application-default login, and a project id.

param(
    [Parameter(Mandatory = $true)]
    [string]$ProjectId,

    [string]$Region = "us-central1",

    [string]$Collection = "orders",

    [string]$Topic = "orders",

    [string]$Subscription = "orders-sub",

    [string]$DeadLetterTopic = "orders-dlq",

    [string]$StatusTopic = "order-status",

    [string]$SecretName = "payment-api-key",

    [int]$MaxDeliveryAttempts = 5
)

$ErrorActionPreference = "Stop"

function Invoke-Gcloud {
    param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Args)
    & gcloud @Args
    if ($LASTEXITCODE -ne 0) {
        throw "gcloud $($Args -join ' ') failed with exit $LASTEXITCODE"
    }
}

Write-Output "Using project $ProjectId"

Invoke-Gcloud config set project $ProjectId | Out-Null

Invoke-Gcloud services enable `
    firestore.googleapis.com `
    pubsub.googleapis.com `
    secretmanager.googleapis.com `
    --project $ProjectId

$databases = & gcloud firestore databases list --project $ProjectId --format="value(name)"
if (-not $databases) {
    Invoke-Gcloud firestore databases create `
        --database="(default)" `
        --location=$Region `
        --type=firestore-native `
        --project $ProjectId
} else {
    Write-Output "Firestore database already exists"
}

function Ensure-Topic([string]$Name) {
    $existing = & gcloud pubsub topics list --project $ProjectId --filter="name:$Name" --format="value(name)"
    if ($existing -match "/topics/$Name$") {
        Write-Output "Topic $Name already exists"
        return
    }
    Invoke-Gcloud pubsub topics create $Name --project $ProjectId
}

Ensure-Topic $Topic
Ensure-Topic $DeadLetterTopic
Ensure-Topic $StatusTopic

$existingSub = & gcloud pubsub subscriptions list --project $ProjectId --filter="name:$Subscription" --format="value(name)"
if ($existingSub -match "/subscriptions/$Subscription$") {
    Write-Output "Subscription $Subscription already exists"
} else {
    Invoke-Gcloud pubsub subscriptions create $Subscription `
        --topic $Topic `
        --enable-message-ordering `
        --dead-letter-topic $DeadLetterTopic `
        --max-delivery-attempts $MaxDeliveryAttempts `
        --ack-deadline 30 `
        --project $ProjectId
}

$projectNumber = (& gcloud projects describe $ProjectId --format="value(projectNumber)").Trim()
$pubsubSa = "service-$projectNumber@gcp-sa-pubsub.iam.gserviceaccount.com"

Invoke-Gcloud pubsub topics add-iam-policy-binding $DeadLetterTopic `
    --member "serviceAccount:$pubsubSa" `
    --role "roles/pubsub.publisher" `
    --project $ProjectId | Out-Null

Invoke-Gcloud pubsub subscriptions add-iam-policy-binding $Subscription `
    --member "serviceAccount:$pubsubSa" `
    --role "roles/pubsub.subscriber" `
    --project $ProjectId | Out-Null

$existingSecret = & gcloud secrets list --project $ProjectId --filter="name:$SecretName" --format="value(name)"
if ($existingSecret -match "(^|/)$([regex]::Escape($SecretName))$") {
    Write-Output "Secret $SecretName already exists"
} else {
    # The payment simulator loads this value and does not send it. Replace it later if a real key is required.
    "unused-simulator" | & gcloud secrets create $SecretName `
        --data-file=- `
        --replication-policy=automatic `
        --project $ProjectId
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to create secret $SecretName"
    }
}

# Firestore creates a collection when the first document is written.
# Seed STOCK#SKU-1 so the default profile can fulfill that sku. The app itself does not seed stock.
$stockDoc = "STOCK#SKU-1|STOCK"
$firestoreUrl = "https://firestore.googleapis.com/v1/projects/$ProjectId/databases/(default)/documents/$Collection/$([uri]::EscapeDataString($stockDoc))"
$token = (& gcloud auth print-access-token).Trim()
$stockBody = @{
    fields = @{
        pk = @{ stringValue = "STOCK#SKU-1" }
        sk = @{ stringValue = "STOCK" }
        quantity = @{ integerValue = "10" }
    }
} | ConvertTo-Json -Depth 5

try {
    Invoke-RestMethod -Method Patch -Uri $firestoreUrl -Headers @{ Authorization = "Bearer $token" } -ContentType "application/json" -Body $stockBody | Out-Null
    Write-Output "Seeded $Collection/$stockDoc with quantity 10"
} catch {
    throw "Failed to seed Firestore stock document: $($_.Exception.Message)"
}

Write-Output ""
Write-Output "Set these environment variables before starting the default profile:"
Write-Output "  GOOGLE_CLOUD_PROJECT=$ProjectId"
Write-Output "  ORDER_COLLECTION=$Collection"
Write-Output "  ORDER_TOPIC=$Topic"
Write-Output "  ORDER_SUBSCRIPTION=$Subscription"
Write-Output "  ORDER_STATUS_TOPIC=$StatusTopic"
Write-Output "  PAYMENT_API_KEY_SECRET=$SecretName"

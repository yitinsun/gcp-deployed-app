# gcp-deployed-app

Order and fulfillment service on Google Cloud. A Spring Boot process accepts an order over HTTP and finishes the work on Cloud Pub/Sub. Cloud Firestore is the system of record. A second Pub/Sub topic receives a notification when the order reaches a terminal status. A React client places the order and polls its status.

This repository is the GCP migration of the AWS order service. The HTTP contract stays the same. DynamoDB maps to Firestore, SQS FIFO maps to a Pub/Sub topic with ordering keys, SNS maps to a Pub/Sub status topic, and SSM Parameter Store maps to Secret Manager.

The HTTP contract is `specs/contracts/openapi.yaml`. Product rules are in `specs/greenfield/PRD.md`. The React client is specified in `specs/frontend/`.

## Stack

| Part | Choice |
| --- | --- |
| Backend | Java 21, Spring Boot 4.2.0, Maven, package `com.yitinsun.orders` |
| State and messaging | Firestore collection `orders`, Pub/Sub topic `orders` with subscription `orders-sub`, dead-letter topic `orders-dlq`, Pub/Sub topic `order-status` |
| Secret | Secret Manager secret named by `PAYMENT_API_KEY_SECRET` |
| API docs | springdoc OpenAPI UI 3.3.0 |
| Frontend | Node.js 24, React 19, TypeScript 5.9, Vite 6 |

Payment capture and shipment confirmation are in-process simulators. v1 has no cancel route.

## HTTP API

| Method | Path | Result |
| --- | --- | --- |
| `POST` | `/api/v1/orders` | **202** `PENDING`. Requires header `Idempotency-Key`. |
| `GET` | `/api/v1/orders/{orderId}` | **200** with the current status, or **404**. |
| `GET` | `/actuator/health` | Aggregate health. |
| `GET` | `/actuator/health/liveness` | Process only. |
| `GET` | `/actuator/health/readiness` | Process plus Firestore and Pub/Sub. |
| `GET` | `/swagger-ui.html` | Swagger UI. |
| `GET` | `/v3/api-docs` | OpenAPI document. |

Any other path returns **404**. Client errors use `application/problem+json`. A reused `Idempotency-Key` with a different body, or an expired key, returns **409**.

Create body:

```json
{
  "customerId": "cust-100",
  "currency": "USD",
  "items": [
    { "sku": "SKU-1", "quantity": 2, "unitPrice": "10.50" }
  ]
}
```

Statuses: `PENDING`, `RESERVED`, `PAID`, `FULFILLING`, `COMPLETED`, `REFUNDING`, `REFUNDED`, `FAILED`, `CANCELLED`.

## AWS to GCP mapping

| AWS | GCP |
| --- | --- |
| DynamoDB table `orders` | Firestore collection named by `ORDER_COLLECTION` |
| SQS FIFO `orders.fifo` | Pub/Sub topic `ORDER_TOPIC` and pull subscription `ORDER_SUBSCRIPTION`. Ordering key is `orderId`. |
| SQS DLQ `orders-dlq.fifo` | Pub/Sub dead-letter topic on that subscription |
| SNS topic `order-status` | Pub/Sub topic `ORDER_STATUS_TOPIC` |
| SSM SecureString `PAYMENT_API_KEY_PARAMETER` | Secret Manager secret `PAYMENT_API_KEY_SECRET` |
| `AWS_REGION` and the default credential chain | `GOOGLE_CLOUD_PROJECT` and Application Default Credentials |

Document ids keep the same key contract: `pk|sk`, with prefixes `ORDER#`, `IDEM#`, `OUTBOX`, `EVENT#`, and `STOCK#`. Create is one Firestore transaction. The consumer writes the inbox item, the next status, and the next outbox row in one transaction.

## Run locally

Profile `local` uses in-memory Firestore, Pub/Sub, and Secret Manager stand-ins. It seeds `STOCK#SKU-1` with quantity 10. Nothing in this loop calls Google Cloud.

From `backend/`:

```
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

From `frontend/`:

```
npm install
npm run dev
```

Open the Vite URL. The dev server proxies `/api` and `/actuator` to `http://localhost:8080`. Submit sku `SKU-1` to reach `COMPLETED`. Submit sku `SKU-MISSING` to reach `FAILED`.

Local Swagger UI: `http://localhost:8080/swagger-ui.html`.

## Run against Google Cloud

Create the cloud resources once, from the repository root, after `gcloud auth login` and `gcloud auth application-default login`:

```
.\scripts\setup-gcp.ps1 -ProjectId project-180c3712-9a1a-405d-b11
```

The current project already has Firestore collection `orders`, Pub/Sub topics `orders`, `orders-dlq`, and `order-status`, subscription `orders-sub`, and Secret Manager secret `payment-api-key`.

That script enables Firestore, Pub/Sub, and Secret Manager. It creates:

* Firestore Native database `(default)` and collection `orders`, with seed document `STOCK#SKU-1|STOCK` quantity 10
* Pub/Sub topic `orders`, ordered pull subscription `orders-sub`, dead-letter topic `orders-dlq`
* Pub/Sub topic `order-status`
* Secret Manager secret `payment-api-key` with the placeholder value used by the payment simulator

The default profile reads these environment variables:

* `ORDER_COLLECTION=orders`
* `ORDER_TOPIC=orders`
* `ORDER_SUBSCRIPTION=orders-sub`
* `ORDER_STATUS_TOPIC=order-status`
* `PAYMENT_API_KEY_SECRET=payment-api-key`
* `GOOGLE_CLOUD_PROJECT=project-180c3712-9a1a-405d-b11`

Credentials come from Application Default Credentials, such as a Compute Engine or Cloud Run service account. Do not put a service-account key file in the repository. The application process does not create the collection, topics, subscription, or secret, and the default profile does not seed stock.

## Deploy to Cloud Run

Cloud Run is the runtime for this repository. The API container keeps one instance with CPU always allocated so the Pub/Sub poller can finish orders after the HTTP response. That instance uses Free Trial credit. The React container can scale to zero and proxies `/api`, `/actuator`, Swagger, and OpenAPI to the API.

From the repository root, after `gcloud auth login`:

```
.\scripts\deploy-gcp.ps1 -ProjectId project-180c3712-9a1a-405d-b11
```

That script enables Cloud Run, Artifact Registry, and Cloud Build, runs `setup-gcp.ps1`, creates runtime service account `orders-run`, builds both images, and deploys `orders-api` and `orders-web` in `us-central1`. Open the printed `orders-web` URL. Submit sku `SKU-1` to reach `COMPLETED`.

The API listens on Cloud Run `PORT`. Do not put a service-account key file in the repository.

## Tests

From `backend/`:

```
mvn clean test
```

JaCoCo line coverage must be at least 80%. Tests must not call a live Google Cloud project.

From `frontend/`:

```
npm test
```

`npm test` uses a fake `fetch` and does not need the backend. The opt-in integration file runs only when `ORDER_API_BASE` is set. Point that variable at the local backend, not at a GCP host:

```
ORDER_API_BASE=http://localhost:8080 npm test
```

## Repository map

| Path | Role |
| --- | --- |
| `backend/` | Spring Boot module |
| `frontend/` | React client |
| `scripts/setup-gcp.ps1` | Creates the Firestore, Pub/Sub, and Secret Manager resources |
| `scripts/deploy-gcp.ps1` | Builds the images and deploys Cloud Run services `orders-api` and `orders-web` |
| `backend/Dockerfile` | API image |
| `frontend/Dockerfile` | React image with nginx reverse proxy |
| `specs/greenfield/` | Backend product, design, stack, and tests |
| `specs/frontend/` | React product, design, stack, and tests |
| `specs/contracts/openapi.yaml` | HTTP contract |
| `specs/domain/glossary.md` | Shared status and event language |

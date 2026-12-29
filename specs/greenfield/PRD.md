# Product Requirement Document (PRD): Order & Fulfillment

## 1. Executive Summary & Objective

Build a stateless **Order & Fulfillment** service. `POST /api/v1/orders` accepts an order and returns **202 Accepted** with status `PENDING`. Later work (inventory, payment, fulfillment, notification) happens on Cloud Pub/Sub. Cloud Firestore is the system of record. A Pub/Sub topic receives a notification when the order reaches a terminal status.

v1 is one Spring Boot process. It keeps no HTTP session and no in-memory order map. The React client is specified under `specs/frontend/`.

**Out of v1:** a public cancel route, Cloud SQL, Memorystore, Kafka, and a checked-in service-account key.

## 2. Functional Requirements

### 2.1 Create order

* **Endpoint:** `POST /api/v1/orders`
* **Header:** `Idempotency-Key` (required, 1..128 characters, alphanumeric plus `+ = , . @ - _`).
* **Body:**

```json
{
  "customerId": "cust-100",
  "currency": "USD",
  "items": [
    { "sku": "SKU-1", "quantity": 2, "unitPrice": "10.50" }
  ]
}
```

* `currency` is three uppercase letters.
* `items` has at least one element. `quantity` is an integer ≥ 1. `unitPrice` is a decimal string with up to four fraction digits.
* `totalAmount` is the sum of `quantity * unitPrice`, as a decimal string. The API does not accept a client-supplied total.

* **Idempotency:** the key, the request hash, the order, and the `OrderCreated` outbox row commit in one Firestore transaction. The key row is inserted first in that transaction, with `expires_at` 24 hours ahead (epoch seconds).
  * Same key, same hash, unexpired, response stored: return the stored body with **202**.
  * Same key, different hash: **409**.
  * Expired key: **409**. Do not create a second order for that key.
  * Key not visible yet (concurrent insert, winner not committed): **409**.
* **Success (`202 Accepted`):**

```json
{
  "orderId": "6f1c0b3e-1d2a-4c55-9a10-0e5b2a7c4d11",
  "status": "PENDING",
  "customerId": "cust-100",
  "currency": "USD",
  "totalAmount": "21.00",
  "items": [
    { "sku": "SKU-1", "quantity": 2, "unitPrice": "10.50" }
  ]
}
```

### 2.2 Read order

* **Endpoint:** `GET /api/v1/orders/{orderId}`
* **200** with the same body shape as create, and the current `status`.
* **404** when no `ORDER#<orderId>` item exists.

### 2.3 Asynchronous fulfillment

After the create transaction commits, a relay publishes `OrderCreated` to the Pub/Sub topic. The consumer applies events in order for one `orderId` and is safe under duplicate delivery. Status meanings and the legal transitions are in `SYSTEM_DESIGN.md`. Terminal statuses are also published to the status topic.

Payment capture and shipment confirmation are in-process simulators. v1 does not call a payment provider or a carrier. The default profile does not create stock rows. Tests, and Spring profile `local`, insert `STOCK#SKU-1` with quantity 10.

v1 does not expose cancel, refund, or payment endpoints. Those transitions are internal to the consumer.

### 2.4 Errors

Client errors use `application/problem+json` (RFC 9457) with `type`, `title`, `status`, and `detail`. Validation failures are **400**. Idempotency conflicts are **409**. A missing order is **404**.

### 2.5 Health

* `GET /actuator/health`
* `GET /actuator/health/liveness` reports the process only.
* `GET /actuator/health/readiness` also checks Firestore and Pub/Sub.

## 3. Non-Functional Requirements

* Any replica can serve `POST` and `GET` and can poll the subscription.
* Configuration and the payment secret come from the environment and Secret Manager, as in `SYSTEM_DESIGN.md`.
* Structured JSON logs may include `orderId` and `eventId`. Custom metrics are only `orders.accepted`, `messages.duplicate`, and `handler.failures`, with no per-order dimension.
* Graceful shutdown waits up to 30 seconds and leaves unacknowledged Pub/Sub messages for redelivery.

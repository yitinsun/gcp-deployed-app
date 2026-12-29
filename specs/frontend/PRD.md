# Frontend PRD: Order client

The client places an order and shows its status. It does not own order state. The contract is `specs/contracts/openapi.yaml`.

Build this pass only after the backend Gate 4 is green. Do not change the OpenAPI file from the client.

## 1. Place an order

* Form fields: `customerId`, `currency` (three letters), one or more lines of `sku`, `quantity`, `unitPrice`.
* On submit, generate one `Idempotency-Key` and keep it in `sessionStorage` until the **202** returns. A second click while the request is in flight reuses that key.
* `POST /api/v1/orders` with that header.
* **202:** show “Order accepted” and the `orderId`, including when the **202** is a replay.
* **400** or **409:** show `detail` from the problem body. A **409** does not start polling.

## 2. Status

* After **202**, `GET /api/v1/orders/{orderId}` about every 2 seconds until `status` is `COMPLETED`, `REFUNDED`, `FAILED`, or `CANCELLED`.
* Render the status word from `specs/domain/glossary.md`.
* **404** shows `detail` and stops polling.

## 3. Out of this client

No cancel button, no payment form, no admin metrics, no authentication header.

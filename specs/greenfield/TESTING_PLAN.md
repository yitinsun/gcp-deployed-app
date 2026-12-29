# Testing plan: backend v1

Gate command, from `backend/`:

```
mvn clean test
```

JaCoCo line coverage must be ≥ 0.80. No `@Disabled` and no `@Ignore`. Tests must not call Google Cloud.

## Mandatory classes

### `OrderStateMachineTest`

One assertion per row of the transition table in `SYSTEM_DESIGN.md`, including every terminal status rejecting a next status.

### `OrderCreationTxTest`

Uses the in-memory store.

| Case | Expected |
| --- | --- |
| New key | One transaction with `IDEM#`, `ORDER#` (`PENDING`), and `OUTBOX` `OrderCreated`. Returns **202**. `totalAmount` is computed. `expires_at` is about 24 hours ahead. |
| Same key, same hash, unexpired, body stored | **202** with the stored body. No second order item. |
| Same key, different hash | **409** |
| Expired key | **409** |
| Condition failure then missing item | **409** |
| Cancellation for a reason other than a condition failure | Propagates. Not replayed as **202**. |

### `OrderEventConsumerTest`

Seed stock in the in-memory store. Do not read a live collection.

| Fixture | Item |
| --- | --- |
| Enough stock | `STOCK#SKU-1`, `quantity` 10 |
| Short stock | `STOCK#SKU-1`, `quantity` 0 |
| Absent stock | no `STOCK#` item for the sku |

| Case | Expected |
| --- | --- |
| `OrderCreated` with enough stock | `RESERVED`, `InventoryReserved` outbox row, stock decremented, Pub/Sub message acknowledged |
| `OrderCreated` with short stock | `FAILED`, stock unchanged, message acknowledged |
| `OrderCreated` with no stock item | `FAILED`, message acknowledged |
| `InventoryReserved` capture succeeds | `PAID`, `PaymentCaptured` |
| `InventoryReserved` decline | `FAILED`, stock restored, `InventoryReleaseRequested` |
| `InventoryReleaseRequested` | Stock unchanged, message acknowledged |
| `PaymentCaptured` | `FULFILLING`, `ShipmentConfirmed` outbox row, message acknowledged |
| `ShipmentConfirmed` | `COMPLETED`, message acknowledged |
| Second delivery of the same `eventId` | Order unchanged, `messages.duplicate` incremented, message acknowledged |
| Transport failure from `PaymentClient` | Message not acknowledged |

`PaymentClient` is the in-process simulator. A unit test on that class shows three results: the default bean returns captured, a decline fake is not a transport failure, and a thrown transport failure is what opens the circuit. No test opens a socket.

### `OrderLocalFlowTest`

Backend integration test. It is part of `mvn clean test`. `@SpringBootTest` with a random port and profile `local`. `order.workers.auto-start=false` so the test calls `OutboxRelay.pollOnce()` and `OrderEventConsumer.pollOnce()` itself.

| Case | Expected |
| --- | --- |
| `POST /api/v1/orders` for `SKU-1`, then drain the relay and consumer | **202** `PENDING`, then `GET` returns `COMPLETED`. Stock for `SKU-1` is less than 10. |
| Same `Idempotency-Key` and same body | **202** with the same `orderId`. |
| Same key, different body | **409** |
| `POST` for `SKU-MISSING`, then drain | `GET` returns `FAILED` |
| `GET /actuator/health/liveness` | **200**, and the body does not depend on a Firestore or Pub/Sub call |
| `GET /actuator/health/readiness` | **200** while the in-memory clients are up |

No test in this class calls Google Cloud.

## Local UI against that profile

1. From `backend/`: `mvn spring-boot:run -Dspring-boot.run.profiles=local`
2. From `frontend/`: `npm run dev`
3. Submit sku `SKU-1`, quantity 1, unit price `10.50`. The page shows “Order accepted”, then the status reaches `COMPLETED`.
4. Submit sku `SKU-MISSING`. The status reaches `FAILED`.

The browser talks to `http://localhost:8080` through the Vite proxy. Nothing in this loop uses a Google Cloud project.

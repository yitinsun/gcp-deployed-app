# Glossary

Words below are the ones the API, the state machine, and the React client share.

| Term | Meaning |
| --- | --- |
| Order | One `ORDER#<orderId>` item. Created as `PENDING`. |
| Idempotency key | Client header `Idempotency-Key`. Stored as `IDEM#<key>`. Lifetime 24 hours. |
| Request hash | Fingerprint of the create body. A reused key with a different hash is a conflict. |
| Outbox | `OUTBOX` items written in the same transaction as the state change. The relay publishes them after commit. |
| Inbox | `EVENT#<eventId>` written by the consumer. A second create of the same id is a duplicate delivery. |
| Relay | Poller that claims an outbox row, sends it to Pub/Sub, then deletes the row. |
| Stock | `STOCK#<sku>` quantity. Reservation requires `quantity >= requested`. |
| Capture | Payment call that uses `orderId` as the provider idempotency key. |
| Terminal status | `COMPLETED`, `REFUNDED`, `FAILED`, or `CANCELLED`. Also sent to the status topic. |

## Statuses

| Status | Meaning |
| --- | --- |
| `PENDING` | Accepted. Inventory is not reserved. |
| `RESERVED` | Stock is held. Payment is not captured. |
| `PAID` | Payment is captured. |
| `FULFILLING` | Shipment is in progress. |
| `COMPLETED` | Shipment is confirmed. |
| `REFUNDING` | Captured money is being returned. |
| `REFUNDED` | Captured money was returned. |
| `FAILED` | Stopped before capture (short stock or declined payment). |
| `CANCELLED` | Stopped before capture at the customer's request. No HTTP route in v1. |

`FAILED` and `CANCELLED` are not used after money is captured.

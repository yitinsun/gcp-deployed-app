# Frontend testing plan

Command, from `frontend/`:

```
npm test
```

There is no coverage percentage for the client. Do not invent one.

## `App.test.tsx`

| Case | Expected |
| --- | --- |
| Submit a valid form | One `POST /api/v1/orders` with `Idempotency-Key`. **202** shows “Order accepted” and the `orderId`. |
| Second click before the response | The same `Idempotency-Key` is sent. |
| **409** problem body | `detail` is visible. Polling does not start. |
| **202** then `GET` returns `COMPLETED` | Polling stops. The status word remains. |

Use a fake `fetch`. Do not call the backend or Google Cloud. `npm test` must pass with no server running.

## Opt-in integration with the local backend

`src/App.integration.test.tsx` calls the real API. The whole file is skipped unless `ORDER_API_BASE` is set, so a normal `npm test` does not need Java.

Start the backend first, from `backend/`:

```
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

Then, from `frontend/`:

```
ORDER_API_BASE=http://localhost:8080 npm test
```

| Case | Expected |
| --- | --- |
| Submit sku `SKU-1`, quantity 1, unit price `10.50` | **202**, the page shows “Order accepted”, and polling stops on `COMPLETED` within 10 seconds |
| Submit sku `SKU-MISSING` | Polling stops on `FAILED` |

Use `fetch` against `ORDER_API_BASE`. Do not mock that call. Do not point `ORDER_API_BASE` at a GCP host.

# Tech stack: backend v1

Module root: `backend/`. React is specified only under `specs/frontend/` and is not a backend dependency.

## Language and framework

| Item | Choice |
| --- | --- |
| Java | 21 |
| Spring Boot | 4.2.x parent |
| Maven | 3.9+ |
| JSON | Jackson 3 (`tools.jackson.databind.json.JsonMapper`), customized with `JsonMapperBuilderCustomizer` |
| Packaging | Jar started from `backend/` |

## Dependencies allowed in `backend/pom.xml`

* `spring-boot-starter-web`
* `spring-boot-starter-actuator`
* `spring-boot-starter-validation`
* `spring-boot-starter-test` (test scope)
* `com.google.cloud:google-cloud-firestore`
* `com.google.cloud:google-cloud-pubsub`
* `com.google.cloud:google-cloud-secretmanager`
* JaCoCo Maven plugin, line coverage minimum **0.80**

Google Cloud client versions come from `com.google.cloud:libraries-bom`. Pin one BOM version in `pom.xml` and do not float it later without a signature.

## Explicitly not in v1

Cloud SQL drivers, Memorystore, Kafka clients, Resilience4j, Spring Security, Lombok, a payment HTTP client, and a checked-in service-account key. `PaymentClient` and shipment confirmation are in-process simulators (`SYSTEM_DESIGN.md`). The payment circuit breaker is the small in-process breaker in `PaymentClient`, not a new library.

## Runtime flags

* `spring.threads.virtual.enabled=true`
* `spring.main.keep-alive=true`
* `server.shutdown=graceful`
* `spring.lifecycle.timeout-per-shutdown-phase=30s`
* Structured JSON logs on the console (`logging.structured.format.console=ecs`)

## Tests

JUnit 5 via `spring-boot-starter-test`. Firestore, Pub/Sub, and Secret Manager are in-memory or mocked. The test gate does not require network access to Google Cloud, Docker, or the Firestore emulator.

## Local process

The default profile reads `ORDER_COLLECTION`, `ORDER_TOPIC`, `ORDER_SUBSCRIPTION`, `ORDER_STATUS_TOPIC`, `PAYMENT_API_KEY_SECRET`, and `GOOGLE_CLOUD_PROJECT` from the environment. Credentials come from Application Default Credentials.

Profile `local` does not use that chain. It wires in-memory clients, seeds `STOCK#SKU-1` with quantity 10, and polls the relay and consumer about once a second. Names in `application-local.yml` are fixed local strings. The Secret Manager stand-in returns the non-secret value `local-unused`. The payment simulator does not send it. Do not put a real key in that file.

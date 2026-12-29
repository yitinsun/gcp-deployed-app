package com.yitinsun.orders.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.RestClient;

import com.yitinsun.orders.domain.OrderStatus;
import com.yitinsun.orders.messaging.OrderEventConsumer;
import com.yitinsun.orders.messaging.OutboxRelay;
import com.yitinsun.orders.persistence.InMemoryOrderStore;
import com.yitinsun.orders.persistence.OrderTable;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "order.workers.auto-start=false",
                "management.endpoint.health.show-details=always"
        })
@ActiveProfiles("local")
class OrderLocalFlowTest {

    @LocalServerPort
    private int port;

    private RestClient rest;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private OrderEventConsumer consumer;

    @Autowired
    private InMemoryOrderStore store;

    @BeforeEach
    void client() {
        rest = RestClient.builder().baseUrl("http://127.0.0.1:" + port).build();
    }

    @Test
    void postThenDrainReachesCompleted() {
        ResponseEntity<OrderResponse> created = post("idem-http-1", "SKU-1", 1);
        assertEquals(202, created.getStatusCode().value());
        assertEquals(OrderStatus.PENDING, created.getBody().status());
        drain();
        ResponseEntity<OrderResponse> current = rest.get()
                .uri("/api/v1/orders/{orderId}", created.getBody().orderId())
                .retrieve()
                .toEntity(OrderResponse.class);
        assertEquals(200, current.getStatusCode().value());
        assertEquals(OrderStatus.COMPLETED, current.getBody().status());
        int stock = Integer.parseInt(store.get(OrderTable.stockPk("SKU-1"), OrderTable.SK_STOCK).get("quantity").n());
        assertTrue(stock < 10);

        ResponseEntity<OrderResponse> replay = post("idem-http-1", "SKU-1", 1);
        assertEquals(202, replay.getStatusCode().value());
        assertEquals(created.getBody().orderId(), replay.getBody().orderId());

        ResponseEntity<String> conflict = postRaw("idem-http-1", "SKU-1", 2);
        assertEquals(409, conflict.getStatusCode().value());
    }

    @Test
    void missingSkuFails() {
        ResponseEntity<OrderResponse> created = post("idem-missing", "SKU-MISSING", 1);
        assertEquals(202, created.getStatusCode().value());
        drain();
        ResponseEntity<OrderResponse> current = rest.get()
                .uri("/api/v1/orders/{orderId}", created.getBody().orderId())
                .retrieve()
                .toEntity(OrderResponse.class);
        assertEquals(OrderStatus.FAILED, current.getBody().status());
    }

    @Test
    void swaggerConfigIsReachable() {
        ResponseEntity<String> response = rest.get()
                .uri("/v3/api-docs/swagger-config")
                .retrieve()
                .toEntity(String.class);
        assertEquals(200, response.getStatusCode().value());
        assertTrue(response.getBody().contains("/v3/api-docs"));
    }

    @Test
    void unknownPathIsNotFound() {
        ResponseEntity<String> response = rest.get()
                .uri("/api/v1/unknown")
                .exchange((request, http) -> ResponseEntity.status(http.getStatusCode())
                        .body(new String(http.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(404, response.getStatusCode().value());
    }

    @Test
    void probesStayInsideTheirGroups() {
        ResponseEntity<String> liveness = rest.get()
                .uri("/actuator/health/liveness")
                .retrieve()
                .toEntity(String.class);
        assertEquals(200, liveness.getStatusCode().value());
        assertFalse(liveness.getBody().contains("firestore"));
        assertFalse(liveness.getBody().contains("pubSub"));

        ResponseEntity<String> readiness = rest.get()
                .uri("/actuator/health/readiness")
                .retrieve()
                .toEntity(String.class);
        assertEquals(200, readiness.getStatusCode().value());
        assertTrue(readiness.getBody().contains("firestore"));
        assertTrue(readiness.getBody().contains("pubSub"));
    }

    private void drain() {
        for (int i = 0; i < 8; i++) {
            relay.pollOnce();
            consumer.pollOnce();
        }
    }

    private ResponseEntity<OrderResponse> post(String key, String sku, int quantity) {
        return exchange(key, sku, quantity, OrderResponse.class);
    }

    private ResponseEntity<String> postRaw(String key, String sku, int quantity) {
        return exchange(key, sku, quantity, String.class);
    }

    private <T> ResponseEntity<T> exchange(String key, String sku, int quantity, Class<T> type) {
        Map<String, Object> body = Map.of(
                "customerId", "cust-100",
                "currency", "USD",
                "items", java.util.List.of(Map.of("sku", sku, "quantity", quantity, "unitPrice", "10.50")));
        return rest.post()
                .uri("/api/v1/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", key)
                .body(body)
                .exchange((request, response) -> {
                    T payload = type == String.class
                            ? type.cast(new String(response.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8))
                            : new tools.jackson.databind.json.JsonMapper().readValue(response.getBody().readAllBytes(), type);
                    return ResponseEntity.status(response.getStatusCode()).body(payload);
                });
    }
}

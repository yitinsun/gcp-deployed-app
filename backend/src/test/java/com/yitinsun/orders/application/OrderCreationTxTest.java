package com.yitinsun.orders.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.yitinsun.orders.api.IdempotencyConflictException;
import com.yitinsun.orders.api.OrderNotFoundException;
import com.yitinsun.orders.api.OrderItem;
import com.yitinsun.orders.api.OrderRequest;
import com.yitinsun.orders.api.OrderResponse;
import com.yitinsun.orders.config.OrderMetrics;
import com.yitinsun.orders.domain.OrderStatus;
import com.yitinsun.orders.persistence.InMemoryOrderStore;
import com.yitinsun.orders.persistence.ItemValue;
import com.yitinsun.orders.persistence.OrderTable;
import com.yitinsun.orders.persistence.TransactionCanceledException;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import tools.jackson.databind.json.JsonMapper;

class OrderCreationTxTest {

    private final InMemoryOrderStore store = new InMemoryOrderStore();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private OrderCommandService service;

    @BeforeEach
    void setUp() {
        OrderCreationTx transactions = new OrderCreationTx(store, jsonMapper, Clock.systemUTC());
        service = new OrderCommandService(transactions, store, new OrderMetrics(registry));
    }

    @Test
    void newKeyCommitsPendingOrderAndOutbox() {
        OrderResponse response = service.createOrder("key-1", sample(2));
        assertEquals(OrderStatus.PENDING, response.status());
        assertEquals("21.00", response.totalAmount());
        assertEquals(1, store.countPkPrefix("ORDER#"));
        Map<String, ItemValue> idem = store.get(OrderTable.idemPk("key-1"), OrderTable.SK_IDEM);
        long expiresAt = Long.parseLong(idem.get("expires_at").n());
        long now = Instant.now().getEpochSecond();
        assertTrue(expiresAt >= now + 23 * 3600 && expiresAt <= now + 25 * 3600);
        assertEquals("OrderCreated", store.query(OrderTable.PK_OUTBOX).get(0).get("event_type").s());
        assertEquals(1.0, registry.get("orders.accepted").counter().count());
    }

    @Test
    void sameKeyAndHashReplaysStoredBody() {
        OrderResponse first = service.createOrder("key-1", sample(2));
        OrderResponse second = service.createOrder("key-1", sample(2));
        assertEquals(first.orderId(), second.orderId());
        assertEquals(1, store.countPkPrefix("ORDER#"));
        assertEquals(1.0, registry.get("orders.accepted").counter().count());
    }

    @Test
    void differentHashConflicts() {
        service.createOrder("key-1", sample(2));
        assertThrows(IdempotencyConflictException.class, () -> service.createOrder("key-1", sample(3)));
    }

    @Test
    void expiredKeyConflicts() {
        OrderRequest request = sample(2);
        store.save(OrderTable.idemPk("key-1"), OrderTable.SK_IDEM, OrderTable.idempotencyItem(
                request.fingerprint(), "{}", Instant.now().minusSeconds(60).getEpochSecond()));
        assertThrows(IdempotencyConflictException.class, () -> service.createOrder("key-1", request));
    }

    @Test
    void conditionalFailureWithNoItemConflicts() {
        store.failNextTransaction(List.of("ConditionalCheckFailed"));
        assertThrows(IdempotencyConflictException.class, () -> service.createOrder("key-1", sample(2)));
    }

    @Test
    void missingOrderIsNotFound() {
        assertThrows(OrderNotFoundException.class, () -> service.getOrder(java.util.UUID.randomUUID()));
    }

    @Test
    void otherCancellationPropagates() {
        store.failNextTransaction(List.of("InternalServerError"));
        assertThrows(TransactionCanceledException.class, () -> service.createOrder("key-1", sample(2)));
    }

    private static OrderRequest sample(int quantity) {
        return new OrderRequest("cust-100", "USD", List.of(new OrderItem("SKU-1", quantity, "10.50")));
    }
}

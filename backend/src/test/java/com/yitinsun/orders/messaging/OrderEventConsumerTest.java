package com.yitinsun.orders.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.yitinsun.orders.api.OrderItem;
import com.yitinsun.orders.api.OrderRequest;
import com.yitinsun.orders.config.OrderMetrics;
import com.yitinsun.orders.domain.OrderStateMachine;
import com.yitinsun.orders.domain.OrderStatus;
import com.yitinsun.orders.messaging.PaymentClient.PaymentDecision;
import com.yitinsun.orders.persistence.InMemoryOrderStore;
import com.yitinsun.orders.persistence.ItemValue;
import com.yitinsun.orders.persistence.OrderTable;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import tools.jackson.databind.json.JsonMapper;

class OrderEventConsumerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void orderCreatedReservesStock() {
        Harness harness = harness(id -> PaymentDecision.CAPTURED);
        harness.store.seedStock("SKU-1", 10);
        UUID orderId = harness.save(OrderStatus.PENDING, "SKU-1", 1);
        harness.send(orderId, "evt-1", "OrderCreated");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.RESERVED, harness.status(orderId));
        assertEquals(9, harness.stock("SKU-1"));
        assertTrue(harness.hasEvent("InventoryReserved"));
        assertEquals(0, harness.queue.size());
    }

    @Test
    void shortStockFailsAndLeavesQuantity() {
        Harness harness = harness(id -> PaymentDecision.CAPTURED);
        harness.store.seedStock("SKU-1", 0);
        UUID orderId = harness.save(OrderStatus.PENDING, "SKU-1", 1);
        harness.send(orderId, "evt-1", "OrderCreated");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.FAILED, harness.status(orderId));
        assertEquals(0, harness.stock("SKU-1"));
        assertFalse(harness.hasEvent("InventoryReserved"));
        assertEquals(0, harness.queue.size());
    }

    @Test
    void missingStockFails() {
        Harness harness = harness(id -> PaymentDecision.CAPTURED);
        UUID orderId = harness.save(OrderStatus.PENDING, "SKU-1", 1);
        harness.send(orderId, "evt-1", "OrderCreated");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.FAILED, harness.status(orderId));
        assertEquals(0, harness.queue.size());
    }

    @Test
    void captureWritesPaid() {
        Harness harness = harness(id -> PaymentDecision.CAPTURED);
        UUID orderId = harness.save(OrderStatus.RESERVED, "SKU-1", 1);
        harness.send(orderId, "evt-2", "InventoryReserved");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.PAID, harness.status(orderId));
        assertTrue(harness.hasEvent("PaymentCaptured"));
    }

    @Test
    void declineRestoresStock() {
        Harness harness = harness(id -> PaymentDecision.DECLINED);
        harness.store.seedStock("SKU-1", 8);
        UUID orderId = harness.save(OrderStatus.RESERVED, "SKU-1", 2);
        harness.send(orderId, "evt-2", "InventoryReserved");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.FAILED, harness.status(orderId));
        assertEquals(10, harness.stock("SKU-1"));
        assertTrue(harness.hasEvent("InventoryReleaseRequested"));
        harness.send(orderId, "evt-3", "InventoryReleaseRequested");
        harness.consumer.pollOnce();
        assertEquals(10, harness.stock("SKU-1"));
        assertEquals(0, harness.queue.size());
    }

    @Test
    void paymentCapturedSchedulesShipment() {
        Harness harness = harness(id -> PaymentDecision.CAPTURED);
        UUID orderId = harness.save(OrderStatus.PAID, "SKU-1", 1);
        harness.send(orderId, "evt-4", "PaymentCaptured");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.FULFILLING, harness.status(orderId));
        assertTrue(harness.hasEvent("ShipmentConfirmed"));
        assertEquals(0, harness.queue.size());
    }

    @Test
    void shipmentConfirmedCompletes() {
        Harness harness = harness(id -> PaymentDecision.CAPTURED);
        UUID orderId = harness.save(OrderStatus.FULFILLING, "SKU-1", 1);
        harness.send(orderId, "evt-5", "ShipmentConfirmed");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.COMPLETED, harness.status(orderId));
        assertTrue(harness.hasEvent(OrderTable.EVENT_TERMINAL));
        assertEquals(0, harness.queue.size());
    }

    @Test
    void duplicateDeliveryIsANoOp() {
        Harness harness = harness(id -> PaymentDecision.CAPTURED);
        harness.store.seedStock("SKU-1", 10);
        UUID orderId = harness.save(OrderStatus.PENDING, "SKU-1", 1);
        harness.send(orderId, "evt-1", "OrderCreated");
        harness.consumer.pollOnce();
        harness.send(orderId, "evt-1", "OrderCreated");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.RESERVED, harness.status(orderId));
        assertEquals(1.0, harness.registry.get("messages.duplicate").counter().count());
        assertEquals(0, harness.queue.size());
    }

    @Test
    void transportFailureLeavesTheMessage() {
        Harness harness = harness(id -> {
            throw new PaymentTransportException("down");
        });
        UUID orderId = harness.save(OrderStatus.RESERVED, "SKU-1", 1);
        harness.send(orderId, "evt-2", "InventoryReserved");
        harness.consumer.pollOnce();
        assertEquals(OrderStatus.RESERVED, harness.status(orderId));
        assertEquals(1, harness.queue.size());
        assertEquals(1.0, harness.registry.get("handler.failures").counter().count());
    }

    private Harness harness(PaymentClient payments) {
        InMemoryOrderStore store = new InMemoryOrderStore();
        InMemoryOrderQueue queue = new InMemoryOrderQueue();
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        OrderEventConsumer consumer = new OrderEventConsumer(
                store, queue, payments, new OrderStateMachine(), new OrderMetrics(registry), jsonMapper);
        return new Harness(store, queue, registry, consumer, jsonMapper);
    }

    private record Harness(
            InMemoryOrderStore store,
            InMemoryOrderQueue queue,
            SimpleMeterRegistry registry,
            OrderEventConsumer consumer,
            JsonMapper json) {

        UUID save(OrderStatus status, String sku, int quantity) {
            UUID orderId = UUID.randomUUID();
            OrderRequest request = new OrderRequest("cust-100", "USD", List.of(new OrderItem(sku, quantity, "10.50")));
            Map<String, ItemValue> item = new HashMap<>(OrderTable.orderItem(orderId, request, Instant.now()));
            item.put("status", ItemValue.fromS(status.name()));
            store.save(OrderTable.orderPk(orderId), OrderTable.SK_ORDER, item);
            return orderId;
        }

        void send(UUID orderId, String eventId, String eventType) {
            String body = json.writeValueAsString(Map.of(
                    "eventId", eventId,
                    "eventType", eventType,
                    "orderId", orderId.toString()));
            queue.send(orderId.toString(), eventId, body);
        }

        OrderStatus status(UUID orderId) {
            return OrderStatus.valueOf(store.get(OrderTable.orderPk(orderId), OrderTable.SK_ORDER).get("status").s());
        }

        int stock(String sku) {
            Map<String, ItemValue> item = store.get(OrderTable.stockPk(sku), OrderTable.SK_STOCK);
            return Integer.parseInt(item.get("quantity").n());
        }

        boolean hasEvent(String eventType) {
            return store.query(OrderTable.PK_OUTBOX).stream()
                    .anyMatch(item -> eventType.equals(item.get("event_type").s()));
        }
    }
}

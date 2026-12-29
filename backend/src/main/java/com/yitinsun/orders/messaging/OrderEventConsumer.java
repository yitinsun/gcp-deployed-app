package com.yitinsun.orders.messaging;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import com.yitinsun.orders.config.OrderMetrics;
import com.yitinsun.orders.domain.Order;
import com.yitinsun.orders.domain.OrderStateMachine;
import com.yitinsun.orders.domain.OrderStatus;
import com.yitinsun.orders.messaging.OrderQueue.QueueMessage;
import com.yitinsun.orders.messaging.PaymentClient.PaymentDecision;
import com.yitinsun.orders.persistence.ItemValue;
import com.yitinsun.orders.persistence.OrderStore;
import com.yitinsun.orders.persistence.OrderStore.PutWrite;
import com.yitinsun.orders.persistence.OrderStore.StatusWrite;
import com.yitinsun.orders.persistence.OrderStore.StockWrite;
import com.yitinsun.orders.persistence.OrderStore.Write;
import com.yitinsun.orders.persistence.OrderTable;
import com.yitinsun.orders.persistence.TransactionCanceledException;
import com.yitinsun.orders.persistence.TransactionCanceledException.CancellationReason;

import tools.jackson.databind.json.JsonMapper;

@Service
public class OrderEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderEventConsumer.class);

    private final OrderStore store;
    private final OrderQueue queue;
    private final PaymentClient payments;
    private final OrderStateMachine machine;
    private final OrderMetrics metrics;
    private final JsonMapper jsonMapper;

    public OrderEventConsumer(
            OrderStore store,
            OrderQueue queue,
            PaymentClient payments,
            OrderStateMachine machine,
            OrderMetrics metrics,
            JsonMapper jsonMapper) {
        this.store = store;
        this.queue = queue;
        this.payments = payments;
        this.machine = machine;
        this.metrics = metrics;
        this.jsonMapper = jsonMapper;
    }

    public void pollOnce() {
        for (QueueMessage message : queue.receive(10)) {
            try {
                dispatch(message);
                queue.delete(message.receiptHandle());
            } catch (DuplicateDelivery ex) {
                metrics.duplicate();
                queue.delete(message.receiptHandle());
            } catch (RuntimeException ex) {
                metrics.failure();
                int delay = Math.min(30, 1 << Math.min(message.receiveCount(), 5));
                int jitter = ThreadLocalRandom.current().nextInt(0, 2);
                queue.changeVisibility(message.receiptHandle(), delay + jitter);
                log.warn("Handler failed for receipt {}", message.receiptHandle(), ex);
            }
        }
    }

    private void dispatch(QueueMessage message) {
        Incoming incoming = jsonMapper.readValue(message.body(), Incoming.class);
        MDC.put("orderId", incoming.orderId());
        MDC.put("eventId", incoming.eventId());
        try {
            switch (incoming.eventType()) {
                case "OrderCreated" -> onOrderCreated(incoming);
                case "InventoryReserved" -> onInventoryReserved(incoming);
                case "PaymentCaptured" -> transition(incoming, OrderStatus.PAID, OrderStatus.FULFILLING, "ShipmentConfirmed");
                case "ShipmentConfirmed" -> transition(incoming, OrderStatus.FULFILLING, OrderStatus.COMPLETED, null);
                case "InventoryReleaseRequested" -> inboxOnly(incoming);
                default -> throw new IllegalStateException("Unknown event " + incoming.eventType());
            }
        } finally {
            MDC.remove("orderId");
            MDC.remove("eventId");
        }
    }

    private void onOrderCreated(Incoming incoming) {
        Order order = load(incoming.orderId());
        if (order.status() != OrderStatus.PENDING) {
            inboxOnly(incoming);
            return;
        }
        machine.require(order.status(), OrderStatus.RESERVED);
        List<Write> writes = new ArrayList<>();
        writes.add(inbox(incoming));
        writes.add(status(order, OrderStatus.RESERVED));
        for (Order.OrderLine line : order.items()) {
            writes.add(new StockWrite(OrderTable.stockPk(line.sku()), OrderTable.SK_STOCK, -line.quantity(), line.quantity()));
        }
        writes.add(progress(incoming.orderId(), "InventoryReserved"));
        try {
            store.transact(writes);
        } catch (TransactionCanceledException ex) {
            if (inboxFailed(ex)) {
                throw new DuplicateDelivery();
            }
            if (stockFailed(ex, writes)) {
                failClosed(order, incoming);
                return;
            }
            throw ex;
        }
    }

    private void onInventoryReserved(Incoming incoming) {
        Order order = load(incoming.orderId());
        PaymentDecision decision;
        try {
            decision = payments.capture(incoming.orderId());
        } catch (PaymentTransportException ex) {
            throw ex;
        }
        if (decision == PaymentDecision.DECLINED) {
            if (order.status() != OrderStatus.RESERVED) {
                inboxOnly(incoming);
                return;
            }
            machine.require(order.status(), OrderStatus.FAILED);
            List<Write> writes = new ArrayList<>();
            writes.add(inbox(incoming));
            writes.add(status(order, OrderStatus.FAILED));
            for (Order.OrderLine line : order.items()) {
                writes.add(new StockWrite(OrderTable.stockPk(line.sku()), OrderTable.SK_STOCK, line.quantity(), null));
            }
            writes.add(progress(incoming.orderId(), "InventoryReleaseRequested"));
            writes.add(terminal(incoming.orderId(), OrderStatus.FAILED));
            try {
                store.transact(writes);
            } catch (TransactionCanceledException ex) {
                if (inboxFailed(ex)) {
                    throw new DuplicateDelivery();
                }
                throw ex;
            }
            return;
        }
        transition(incoming, OrderStatus.RESERVED, OrderStatus.PAID, "PaymentCaptured");
    }

    private void transition(Incoming incoming, OrderStatus expected, OrderStatus next, String followUp) {
        Order order = load(incoming.orderId());
        if (order.status() != expected) {
            inboxOnly(incoming);
            return;
        }
        machine.require(order.status(), next);
        List<Write> writes = new ArrayList<>();
        writes.add(inbox(incoming));
        writes.add(status(order, next));
        if (followUp != null) {
            writes.add(progress(incoming.orderId(), followUp));
        }
        if (next.terminal()) {
            writes.add(terminal(incoming.orderId(), next));
        }
        try {
            store.transact(writes);
        } catch (TransactionCanceledException ex) {
            if (inboxFailed(ex)) {
                throw new DuplicateDelivery();
            }
            throw ex;
        }
    }

    private void failClosed(Order order, Incoming incoming) {
        Order fresh = load(order.orderId().toString());
        machine.require(fresh.status(), OrderStatus.FAILED);
        List<Write> writes = new ArrayList<>();
        writes.add(inbox(incoming));
        writes.add(status(fresh, OrderStatus.FAILED));
        writes.add(terminal(incoming.orderId(), OrderStatus.FAILED));
        store.transact(writes);
    }

    private void inboxOnly(Incoming incoming) {
        try {
            store.transact(List.of(inbox(incoming)));
        } catch (TransactionCanceledException ex) {
            if (inboxFailed(ex)) {
                throw new DuplicateDelivery();
            }
            throw ex;
        }
    }

    private Order load(String orderId) {
        Map<String, ItemValue> item = store.get(OrderTable.orderPk(UUID.fromString(orderId)), OrderTable.SK_ORDER);
        if (item == null || item.isEmpty()) {
            throw new IllegalStateException("Order missing " + orderId);
        }
        return OrderTable.readOrder(item);
    }

    private PutWrite inbox(Incoming incoming) {
        return new PutWrite(
                OrderTable.eventPk(incoming.eventId()),
                OrderTable.SK_EVENT,
                OrderTable.inboxItem(incoming.orderId(), Instant.now().toString()));
    }

    private StatusWrite status(Order order, OrderStatus next) {
        return new StatusWrite(
                OrderTable.orderPk(order.orderId()),
                OrderTable.SK_ORDER,
                order.status().name(),
                order.version(),
                next.name(),
                order.version() + 1,
                Instant.now().toString());
    }

    private PutWrite progress(String orderId, String eventType) {
        String eventId = UUID.randomUUID().toString();
        String payload = jsonMapper.writeValueAsString(Map.of("eventId", eventId, "orderId", orderId));
        return new PutWrite(
                OrderTable.PK_OUTBOX,
                OrderTable.outboxSk(Instant.now(), UUID.fromString(eventId)),
                OrderTable.outboxItem(eventId, eventType, orderId, payload));
    }

    private PutWrite terminal(String orderId, OrderStatus status) {
        String eventId = UUID.randomUUID().toString();
        String payload = jsonMapper.writeValueAsString(Map.of(
                "eventId", eventId,
                "orderId", orderId,
                "status", status.name()));
        return new PutWrite(
                OrderTable.PK_OUTBOX,
                OrderTable.outboxSk(Instant.now(), UUID.fromString(eventId)),
                OrderTable.outboxItem(eventId, OrderTable.EVENT_TERMINAL, orderId, payload));
    }

    private static boolean inboxFailed(TransactionCanceledException ex) {
        List<CancellationReason> reasons = ex.cancellationReasons();
        return !reasons.isEmpty() && "ConditionalCheckFailed".equals(reasons.get(0).code());
    }

    private static boolean stockFailed(TransactionCanceledException ex, List<Write> writes) {
        List<CancellationReason> reasons = ex.cancellationReasons();
        for (int i = 0; i < writes.size() && i < reasons.size(); i++) {
            if (writes.get(i) instanceof StockWrite && "ConditionalCheckFailed".equals(reasons.get(i).code())) {
                return true;
            }
        }
        return false;
    }

    public record Incoming(String eventId, String eventType, String orderId) {
    }

    private static final class DuplicateDelivery extends RuntimeException {
    }
}

package com.yitinsun.orders.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.yitinsun.orders.api.OrderItem;
import com.yitinsun.orders.api.OrderRequest;
import com.yitinsun.orders.api.OrderResponse;
import com.yitinsun.orders.domain.Order;
import com.yitinsun.orders.domain.OrderStatus;

public final class OrderTable {

    public static final String SK_ORDER = "ORDER";
    public static final String SK_IDEM = "IDEM";
    public static final String SK_EVENT = "EVENT";
    public static final String SK_STOCK = "STOCK";
    public static final String PK_OUTBOX = "OUTBOX";
    public static final String EVENT_TERMINAL = "TerminalStatus";

    private static final DateTimeFormatter SORT_TIME = DateTimeFormatter
            .ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSSSSS'Z'")
            .withZone(ZoneOffset.UTC);

    private OrderTable() {
    }

    public static String orderPk(UUID orderId) {
        return "ORDER#" + orderId;
    }

    public static String idemPk(String key) {
        return "IDEM#" + key;
    }

    public static String eventPk(String eventId) {
        return "EVENT#" + eventId;
    }

    public static String stockPk(String sku) {
        return "STOCK#" + sku;
    }

    public static String outboxSk(Instant createdAt, UUID eventId) {
        return SORT_TIME.format(createdAt) + "#" + eventId;
    }

    public static Map<String, ItemValue> orderItem(UUID orderId, OrderRequest request, Instant now) {
        Map<String, ItemValue> item = new HashMap<>();
        item.put("status", ItemValue.fromS(OrderStatus.PENDING.name()));
        item.put("version", ItemValue.fromN("1"));
        item.put("customer_id", ItemValue.fromS(request.customerId()));
        item.put("currency", ItemValue.fromS(request.currency()));
        item.put("total_amount", ItemValue.fromS(request.total().toPlainString()));
        item.put("items", lines(request.items()));
        String stamp = now.toString();
        item.put("created_at", ItemValue.fromS(stamp));
        item.put("updated_at", ItemValue.fromS(stamp));
        return item;
    }

    public static Map<String, ItemValue> idempotencyItem(
            String requestHash, String responseBody, long expiresAtEpochSeconds) {
        Map<String, ItemValue> item = new HashMap<>();
        item.put("request_hash", ItemValue.fromS(requestHash));
        item.put("response_status", ItemValue.fromN("202"));
        item.put("response_body", ItemValue.fromS(responseBody));
        item.put("expires_at", ItemValue.fromN(Long.toString(expiresAtEpochSeconds)));
        return item;
    }

    public static Map<String, ItemValue> outboxItem(
            String eventId, String eventType, String orderId, String payload) {
        Map<String, ItemValue> item = new HashMap<>();
        item.put("event_id", ItemValue.fromS(eventId));
        item.put("event_type", ItemValue.fromS(eventType));
        item.put("order_id", ItemValue.fromS(orderId));
        item.put("payload", ItemValue.fromS(payload));
        return item;
    }

    public static Map<String, ItemValue> inboxItem(String orderId, String appliedAt) {
        Map<String, ItemValue> item = new HashMap<>();
        item.put("order_id", ItemValue.fromS(orderId));
        item.put("applied_at", ItemValue.fromS(appliedAt));
        return item;
    }

    public static Map<String, ItemValue> stockItem(int quantity) {
        return new HashMap<>(Map.of("quantity", ItemValue.fromN(Integer.toString(quantity))));
    }

    public static Order readOrder(Map<String, ItemValue> item) {
        UUID orderId = UUID.fromString(item.get("pk").s().substring("ORDER#".length()));
        List<Order.OrderLine> lines = new ArrayList<>();
        for (ItemValue value : item.get("items").l()) {
            Map<String, ItemValue> line = value.m();
            lines.add(new Order.OrderLine(
                    line.get("sku").s(),
                    Integer.parseInt(line.get("quantity").n()),
                    new BigDecimal(line.get("unitPrice").s())));
        }
        return new Order(
                orderId,
                OrderStatus.valueOf(item.get("status").s()),
                Long.parseLong(item.get("version").n()),
                item.get("customer_id").s(),
                item.get("currency").s(),
                new BigDecimal(item.get("total_amount").s()),
                List.copyOf(lines));
    }

    public static OrderResponse toResponse(Order order) {
        List<OrderItem> items = order.items().stream()
                .map(line -> new OrderItem(line.sku(), line.quantity(), line.unitPrice().toPlainString()))
                .toList();
        return new OrderResponse(
                order.orderId().toString(),
                order.status(),
                order.customerId(),
                order.currency(),
                order.totalAmount().toPlainString(),
                items);
    }

    private static ItemValue lines(List<OrderItem> items) {
        List<ItemValue> values = new ArrayList<>();
        for (OrderItem item : items) {
            values.add(ItemValue.fromM(Map.of(
                    "sku", ItemValue.fromS(item.sku()),
                    "quantity", ItemValue.fromN(Integer.toString(item.quantity())),
                    "unitPrice", ItemValue.fromS(item.unitPrice()))));
        }
        return ItemValue.fromL(values);
    }
}

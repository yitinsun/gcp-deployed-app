package com.yitinsun.orders.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.yitinsun.orders.api.IdempotencyConflictException;
import com.yitinsun.orders.api.OrderRequest;
import com.yitinsun.orders.api.OrderResponse;
import com.yitinsun.orders.persistence.ItemValue;
import com.yitinsun.orders.persistence.OrderStore;
import com.yitinsun.orders.persistence.OrderStore.PutWrite;
import com.yitinsun.orders.persistence.OrderTable;

import tools.jackson.databind.json.JsonMapper;

@Service
public class OrderCreationTx {

    static final Duration IDEMPOTENCY_TTL = Duration.ofHours(24);

    private final OrderStore store;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public OrderCreationTx(OrderStore store, JsonMapper jsonMapper, Clock clock) {
        this.store = store;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    public OrderResponse create(String idempotencyKey, String requestHash, OrderRequest request) {
        Instant now = clock.instant();
        UUID orderId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        OrderResponse response = new OrderResponse(
                orderId.toString(),
                com.yitinsun.orders.domain.OrderStatus.PENDING,
                request.customerId(),
                request.currency(),
                request.total().toPlainString(),
                request.items());
        String payload = jsonMapper.writeValueAsString(Map.of(
                "eventId", eventId.toString(),
                "orderId", orderId.toString()));
        store.transact(java.util.List.of(
                new PutWrite(OrderTable.idemPk(idempotencyKey), OrderTable.SK_IDEM, OrderTable.idempotencyItem(
                        requestHash, jsonMapper.writeValueAsString(response), now.plus(IDEMPOTENCY_TTL).getEpochSecond())),
                new PutWrite(OrderTable.orderPk(orderId), OrderTable.SK_ORDER, OrderTable.orderItem(orderId, request, now)),
                new PutWrite(OrderTable.PK_OUTBOX, OrderTable.outboxSk(now, eventId), OrderTable.outboxItem(
                        eventId.toString(), "OrderCreated", orderId.toString(), payload))));
        return response;
    }

    public OrderResponse replay(String idempotencyKey, String requestHash) {
        Map<String, ItemValue> item = store.get(OrderTable.idemPk(idempotencyKey), OrderTable.SK_IDEM);
        long expiresAt = item == null || item.isEmpty() ? 0 : Long.parseLong(item.get("expires_at").n());
        if (item == null || item.isEmpty()
                || !requestHash.equals(item.get("request_hash").s())
                || expiresAt < clock.instant().getEpochSecond()) {
            throw new IdempotencyConflictException();
        }
        return jsonMapper.readValue(item.get("response_body").s(), OrderResponse.class);
    }
}

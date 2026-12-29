package com.yitinsun.orders.application;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.yitinsun.orders.api.OrderNotFoundException;
import com.yitinsun.orders.api.OrderRequest;
import com.yitinsun.orders.api.OrderResponse;
import com.yitinsun.orders.config.OrderMetrics;
import com.yitinsun.orders.persistence.ItemValue;
import com.yitinsun.orders.persistence.OrderStore;
import com.yitinsun.orders.persistence.OrderTable;
import com.yitinsun.orders.persistence.TransactionCanceledException;

@Service
public class OrderCommandService {

    private final OrderCreationTx transactions;
    private final OrderStore store;
    private final OrderMetrics metrics;

    public OrderCommandService(OrderCreationTx transactions, OrderStore store, OrderMetrics metrics) {
        this.transactions = transactions;
        this.store = store;
        this.metrics = metrics;
    }

    public OrderResponse createOrder(String idempotencyKey, OrderRequest request) {
        String requestHash = request.fingerprint();
        try {
            OrderResponse created = transactions.create(idempotencyKey, requestHash, request);
            metrics.accepted();
            return created;
        } catch (TransactionCanceledException conflict) {
            if (!conditionalFailure(conflict)) {
                throw conflict;
            }
            return transactions.replay(idempotencyKey, requestHash);
        }
    }

    public OrderResponse getOrder(UUID orderId) {
        Map<String, ItemValue> item = store.get(OrderTable.orderPk(orderId), OrderTable.SK_ORDER);
        if (item == null || item.isEmpty()) {
            throw new OrderNotFoundException();
        }
        return OrderTable.toResponse(OrderTable.readOrder(item));
    }

    private boolean conditionalFailure(TransactionCanceledException conflict) {
        return conflict.cancellationReasons().stream()
                .anyMatch(reason -> "ConditionalCheckFailed".equals(reason.code()));
    }
}

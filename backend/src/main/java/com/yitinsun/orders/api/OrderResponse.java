package com.yitinsun.orders.api;

import com.yitinsun.orders.domain.OrderStatus;

import java.util.List;

public record OrderResponse(
        String orderId,
        OrderStatus status,
        String customerId,
        String currency,
        String totalAmount,
        List<OrderItem> items) {
}

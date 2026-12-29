package com.yitinsun.orders.domain;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record Order(
        UUID orderId,
        OrderStatus status,
        long version,
        String customerId,
        String currency,
        BigDecimal totalAmount,
        List<OrderLine> items) {

    public record OrderLine(String sku, int quantity, BigDecimal unitPrice) {
    }
}

package com.yitinsun.orders.messaging;

public interface PaymentClient {

    PaymentDecision capture(String orderId);

    enum PaymentDecision {
        CAPTURED,
        DECLINED
    }
}

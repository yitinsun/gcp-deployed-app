package com.yitinsun.orders.messaging;

public interface OrderNotifier {

    void publish(String orderId, String eventId, String body);
}

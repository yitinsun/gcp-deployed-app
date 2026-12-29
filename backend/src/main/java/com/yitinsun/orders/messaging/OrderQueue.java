package com.yitinsun.orders.messaging;

import java.util.List;

public interface OrderQueue {

    void send(String orderId, String eventId, String body);

    List<QueueMessage> receive(int max);

    void delete(String receiptHandle);

    void changeVisibility(String receiptHandle, int seconds);

    int size();

    void ping();

    record QueueMessage(String receiptHandle, String orderId, String eventId, String body, int receiveCount) {
    }
}

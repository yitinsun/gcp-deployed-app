package com.yitinsun.orders.messaging;

import java.util.concurrent.ExecutionException;

import com.google.cloud.pubsub.v1.Publisher;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.PubsubMessage;

public class PubSubOrderNotifier implements OrderNotifier {

    private final Publisher publisher;

    public PubSubOrderNotifier(Publisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void publish(String orderId, String eventId, String body) {
        PubsubMessage message = PubsubMessage.newBuilder()
                .setData(ByteString.copyFromUtf8(body))
                .putAttributes("eventId", eventId)
                .putAttributes("orderId", orderId)
                .build();
        try {
            publisher.publish(message).get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Pub/Sub notify interrupted", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Pub/Sub notify failed", ex.getCause());
        }
    }
}

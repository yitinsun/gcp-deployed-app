package com.yitinsun.orders.messaging;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

import com.google.cloud.pubsub.v1.Publisher;
import com.google.cloud.pubsub.v1.SubscriptionAdminClient;
import com.google.cloud.pubsub.v1.stub.SubscriberStub;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.AcknowledgeRequest;
import com.google.pubsub.v1.ModifyAckDeadlineRequest;
import com.google.pubsub.v1.ProjectSubscriptionName;
import com.google.pubsub.v1.PubsubMessage;
import com.google.pubsub.v1.PullRequest;
import com.google.pubsub.v1.PullResponse;
import com.google.pubsub.v1.ReceivedMessage;

public class PubSubOrderQueue implements OrderQueue {

    private final Publisher publisher;
    private final SubscriberStub subscriber;
    private final SubscriptionAdminClient subscriptions;
    private final String subscriptionName;

    public PubSubOrderQueue(
            Publisher publisher,
            SubscriberStub subscriber,
            SubscriptionAdminClient subscriptions,
            String projectId,
            String subscriptionId) {
        this.publisher = publisher;
        this.subscriber = subscriber;
        this.subscriptions = subscriptions;
        this.subscriptionName = ProjectSubscriptionName.format(projectId, subscriptionId);
    }

    @Override
    public void send(String orderId, String eventId, String body) {
        PubsubMessage message = PubsubMessage.newBuilder()
                .setData(ByteString.copyFromUtf8(body))
                .setOrderingKey(orderId)
                .putAttributes("eventId", eventId)
                .putAttributes("orderId", orderId)
                .build();
        try {
            publisher.publish(message).get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Pub/Sub publish interrupted", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Pub/Sub publish failed", ex.getCause());
        }
    }

    @Override
    public List<QueueMessage> receive(int max) {
        PullResponse response = subscriber.pullCallable().call(PullRequest.newBuilder()
                .setSubscription(subscriptionName)
                .setMaxMessages(Math.min(max, 10))
                .build());
        List<QueueMessage> out = new ArrayList<>();
        for (ReceivedMessage received : response.getReceivedMessagesList()) {
            PubsubMessage message = received.getMessage();
            int receiveCount = Math.max(1, received.getDeliveryAttempt());
            out.add(new QueueMessage(
                    received.getAckId(),
                    message.getAttributesOrDefault("orderId", null),
                    message.getAttributesOrDefault("eventId", null),
                    message.getData().toStringUtf8(),
                    receiveCount));
        }
        return out;
    }

    @Override
    public void delete(String receiptHandle) {
        subscriber.acknowledgeCallable().call(AcknowledgeRequest.newBuilder()
                .setSubscription(subscriptionName)
                .addAckIds(receiptHandle)
                .build());
    }

    @Override
    public void changeVisibility(String receiptHandle, int seconds) {
        subscriber.modifyAckDeadlineCallable().call(ModifyAckDeadlineRequest.newBuilder()
                .setSubscription(subscriptionName)
                .addAckIds(receiptHandle)
                .setAckDeadlineSeconds(seconds)
                .build());
    }

    @Override
    public int size() {
        return 0;
    }

    @Override
    public void ping() {
        subscriptions.getSubscription(subscriptionName);
    }
}

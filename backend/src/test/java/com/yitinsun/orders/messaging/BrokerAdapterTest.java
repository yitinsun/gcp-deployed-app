package com.yitinsun.orders.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import com.google.api.core.ApiFutures;
import com.google.api.gax.rpc.UnaryCallable;
import com.google.cloud.pubsub.v1.Publisher;
import com.google.cloud.pubsub.v1.SubscriptionAdminClient;
import com.google.cloud.pubsub.v1.stub.SubscriberStub;
import com.google.cloud.secretmanager.v1.AccessSecretVersionResponse;
import com.google.cloud.secretmanager.v1.SecretManagerServiceClient;
import com.google.cloud.secretmanager.v1.SecretPayload;
import com.google.protobuf.ByteString;
import com.google.pubsub.v1.AcknowledgeRequest;
import com.google.pubsub.v1.ModifyAckDeadlineRequest;
import com.google.pubsub.v1.PubsubMessage;
import com.google.pubsub.v1.PullRequest;
import com.google.pubsub.v1.PullResponse;
import com.google.pubsub.v1.ReceivedMessage;
import com.google.pubsub.v1.Subscription;
import com.yitinsun.orders.config.SecretManagerConfig;

class BrokerAdapterTest {

    @Test
    @SuppressWarnings("unchecked")
    void pubSubUsesTheSdkRequestTypes() {
        Publisher publisher = mock(Publisher.class);
        when(publisher.publish(any(PubsubMessage.class))).thenReturn(ApiFutures.immediateFuture("mid"));

        SubscriberStub subscriber = mock(SubscriberStub.class);
        UnaryCallable<PullRequest, PullResponse> pull = mock(UnaryCallable.class);
        UnaryCallable<AcknowledgeRequest, ?> ack = mock(UnaryCallable.class);
        UnaryCallable<ModifyAckDeadlineRequest, ?> modify = mock(UnaryCallable.class);
        when(subscriber.pullCallable()).thenReturn(pull);
        when(subscriber.acknowledgeCallable()).thenReturn((UnaryCallable<AcknowledgeRequest, com.google.protobuf.Empty>) ack);
        when(subscriber.modifyAckDeadlineCallable())
                .thenReturn((UnaryCallable<ModifyAckDeadlineRequest, com.google.protobuf.Empty>) modify);
        when(pull.call(any(PullRequest.class))).thenReturn(PullResponse.newBuilder()
                .addReceivedMessages(ReceivedMessage.newBuilder()
                        .setAckId("r1")
                        .setMessage(PubsubMessage.newBuilder().setData(ByteString.copyFromUtf8("{}")).build())
                        .build())
                .addReceivedMessages(ReceivedMessage.newBuilder()
                        .setAckId("r2")
                        .setDeliveryAttempt(3)
                        .setMessage(PubsubMessage.newBuilder().setData(ByteString.copyFromUtf8("{}")).build())
                        .build())
                .build());

        SubscriptionAdminClient subscriptions = mock(SubscriptionAdminClient.class);
        when(subscriptions.getSubscription(any(String.class))).thenReturn(Subscription.getDefaultInstance());

        PubSubOrderQueue queue = new PubSubOrderQueue(publisher, subscriber, subscriptions, "local", "orders-sub");
        queue.send("order-1", "event-1", "{}");
        assertEquals(2, queue.receive(10).size());
        assertEquals(1, queue.receive(10).get(0).receiveCount());
        queue.delete("r1");
        queue.changeVisibility("r1", 2);
        queue.ping();
        assertEquals(0, queue.size());

        new PubSubOrderNotifier(publisher).publish("order-1", "event-1", "{}");
    }

    @Test
    void secretLoadRejectsABlankValue() {
        SecretManagerServiceClient secrets = mock(SecretManagerServiceClient.class);
        when(secrets.accessSecretVersion(any(com.google.cloud.secretmanager.v1.SecretVersionName.class)))
                .thenReturn(AccessSecretVersionResponse.newBuilder()
                        .setPayload(SecretPayload.newBuilder().setData(ByteString.copyFromUtf8("local-unused")).build())
                        .build());
        assertEquals("local-unused", new SecretManagerConfig().paymentApiKey(secrets, "local", "PAYMENT_API_KEY_SECRET"));

        when(secrets.accessSecretVersion(any(com.google.cloud.secretmanager.v1.SecretVersionName.class)))
                .thenReturn(AccessSecretVersionResponse.newBuilder()
                        .setPayload(SecretPayload.newBuilder().setData(ByteString.copyFromUtf8(" ")).build())
                        .build());
        assertThrows(IllegalStateException.class,
                () -> new SecretManagerConfig().paymentApiKey(secrets, "local", "PAYMENT_API_KEY_SECRET"));
    }
}

package com.yitinsun.orders.config;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.pubsub.v1.Publisher;
import com.google.cloud.pubsub.v1.SubscriptionAdminClient;
import com.google.cloud.pubsub.v1.stub.GrpcSubscriberStub;
import com.google.cloud.pubsub.v1.stub.SubscriberStub;
import com.google.cloud.pubsub.v1.stub.SubscriberStubSettings;
import com.google.cloud.secretmanager.v1.SecretManagerServiceClient;
import com.google.pubsub.v1.TopicName;
import com.yitinsun.orders.messaging.OrderNotifier;
import com.yitinsun.orders.messaging.OrderQueue;
import com.yitinsun.orders.messaging.PubSubOrderNotifier;
import com.yitinsun.orders.messaging.PubSubOrderQueue;
import com.yitinsun.orders.persistence.FirestoreOrderStore;
import com.yitinsun.orders.persistence.LiveFirestoreAccess;
import com.yitinsun.orders.persistence.OrderStore;

@Configuration
@Profile("!local")
public class GcpConfig {

    @Bean(destroyMethod = "close")
    Firestore firestore(@Value("${gcp.project-id}") String projectId) {
        return FirestoreOptions.newBuilder().setProjectId(projectId).build().getService();
    }

    @Bean(destroyMethod = "shutdown")
    Publisher orderPublisher(
            @Value("${gcp.project-id}") String projectId,
            @Value("${order.topic}") String topic) throws IOException {
        return Publisher.newBuilder(TopicName.of(projectId, topic))
                .setEnableMessageOrdering(true)
                .build();
    }

    @Bean(destroyMethod = "shutdown")
    Publisher statusPublisher(
            @Value("${gcp.project-id}") String projectId,
            @Value("${order.status-topic}") String topic) throws IOException {
        return Publisher.newBuilder(TopicName.of(projectId, topic)).build();
    }

    @Bean(destroyMethod = "close")
    SubscriberStub subscriberStub() throws IOException {
        return GrpcSubscriberStub.create(SubscriberStubSettings.newBuilder().build());
    }

    @Bean(destroyMethod = "close")
    SubscriptionAdminClient subscriptionAdminClient() throws IOException {
        return SubscriptionAdminClient.create();
    }

    @Bean(destroyMethod = "close")
    SecretManagerServiceClient secretManagerServiceClient() throws IOException {
        return SecretManagerServiceClient.create();
    }

    @Bean
    OrderStore orderStore(Firestore firestore, @Value("${order.collection}") String collection) {
        return new FirestoreOrderStore(new LiveFirestoreAccess(firestore, collection));
    }

    @Bean
    OrderQueue orderQueue(
            Publisher orderPublisher,
            SubscriberStub subscriberStub,
            SubscriptionAdminClient subscriptionAdminClient,
            @Value("${gcp.project-id}") String projectId,
            @Value("${order.subscription}") String subscription) {
        return new PubSubOrderQueue(
                orderPublisher, subscriberStub, subscriptionAdminClient, projectId, subscription);
    }

    @Bean
    OrderNotifier orderNotifier(Publisher statusPublisher) {
        return new PubSubOrderNotifier(statusPublisher);
    }
}

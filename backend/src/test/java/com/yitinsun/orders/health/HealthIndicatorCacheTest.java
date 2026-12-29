package com.yitinsun.orders.health;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

import com.yitinsun.orders.messaging.InMemoryOrderQueue;
import com.yitinsun.orders.messaging.OrderQueue;
import com.yitinsun.orders.persistence.InMemoryOrderStore;
import com.yitinsun.orders.persistence.OrderStore;

class HealthIndicatorCacheTest {

    @Test
    void downResultIsCached() {
        OrderStore store = new InMemoryOrderStore() {
            @Override
            public void ping() {
                throw new IllegalStateException("down");
            }
        };
        FirestoreHealthIndicator indicator = new FirestoreHealthIndicator(store);
        assertEquals(Status.DOWN, indicator.health().getStatus());
        assertEquals(Status.DOWN, indicator.health().getStatus());

        OrderQueue queue = new InMemoryOrderQueue() {
            @Override
            public void ping() {
                throw new IllegalStateException("down");
            }
        };
        PubSubHealthIndicator pubsub = new PubSubHealthIndicator(queue);
        assertEquals(Status.DOWN, pubsub.health().getStatus());
        assertEquals(Status.DOWN, pubsub.health().getStatus());
    }
}

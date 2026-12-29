package com.yitinsun.orders.config;

import java.time.Clock;

import org.junit.jupiter.api.Test;

import com.yitinsun.orders.domain.OrderStateMachine;
import com.yitinsun.orders.messaging.InMemoryOrderNotifier;
import com.yitinsun.orders.messaging.InMemoryOrderQueue;
import com.yitinsun.orders.messaging.OrderEventConsumer;
import com.yitinsun.orders.messaging.OutboxRelay;
import com.yitinsun.orders.messaging.PaymentClient;
import com.yitinsun.orders.persistence.InMemoryOrderStore;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import tools.jackson.databind.json.JsonMapper;

class OrderWorkersTest {

    @Test
    void tickPollsAnEmptyLocalStandIn() {
        InMemoryOrderStore store = new InMemoryOrderStore();
        InMemoryOrderQueue queue = new InMemoryOrderQueue();
        JsonMapper jsonMapper = JsonMapper.builder().build();
        OutboxRelay relay = new OutboxRelay(store, queue, new InMemoryOrderNotifier(), jsonMapper, Clock.systemUTC(), 30);
        OrderEventConsumer consumer = new OrderEventConsumer(
                store,
                queue,
                id -> PaymentClient.PaymentDecision.CAPTURED,
                new OrderStateMachine(),
                new OrderMetrics(new SimpleMeterRegistry()),
                jsonMapper);
        new OrderWorkers(relay, consumer).tick();
    }
}

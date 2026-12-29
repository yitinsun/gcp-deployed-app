package com.yitinsun.orders.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.yitinsun.orders.messaging.OrderEventConsumer;
import com.yitinsun.orders.messaging.OutboxRelay;

@Component
@ConditionalOnProperty(name = "order.workers.auto-start", havingValue = "true", matchIfMissing = true)
public class OrderWorkers {

    private final OutboxRelay relay;
    private final OrderEventConsumer consumer;

    public OrderWorkers(OutboxRelay relay, OrderEventConsumer consumer) {
        this.relay = relay;
        this.consumer = consumer;
    }

    @Scheduled(fixedDelayString = "${order.workers.delay-ms:1000}")
    public void tick() {
        relay.pollOnce();
        consumer.pollOnce();
    }
}

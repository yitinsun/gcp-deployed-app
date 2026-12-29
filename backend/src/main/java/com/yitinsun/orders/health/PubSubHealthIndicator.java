package com.yitinsun.orders.health;

import java.time.Duration;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

import com.yitinsun.orders.messaging.OrderQueue;

@Component
public class PubSubHealthIndicator implements HealthIndicator {

    private static final long CACHE_NANOS = Duration.ofSeconds(30).toNanos();

    private final OrderQueue queue;
    private volatile Health cached = Health.unknown().build();
    private volatile long cachedAt;

    public PubSubHealthIndicator(OrderQueue queue) {
        this.queue = queue;
    }

    @Override
    public Health health() {
        long now = System.nanoTime();
        Health current = cached;
        if (current.getStatus() != org.springframework.boot.health.contributor.Status.UNKNOWN
                && now - cachedAt < CACHE_NANOS) {
            return current;
        }
        try {
            queue.ping();
            current = Health.up().build();
        } catch (RuntimeException ex) {
            current = Health.down(ex).build();
        }
        cached = current;
        cachedAt = now;
        return current;
    }
}

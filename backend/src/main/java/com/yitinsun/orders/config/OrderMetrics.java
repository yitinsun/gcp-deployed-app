package com.yitinsun.orders.config;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

@Component
public class OrderMetrics {

    private final Counter accepted;
    private final Counter duplicates;
    private final Counter failures;

    public OrderMetrics(MeterRegistry registry) {
        this.accepted = Counter.builder("orders.accepted").register(registry);
        this.duplicates = Counter.builder("messages.duplicate").register(registry);
        this.failures = Counter.builder("handler.failures").register(registry);
    }

    public void accepted() {
        accepted.increment();
    }

    public void duplicate() {
        duplicates.increment();
    }

    public void failure() {
        failures.increment();
    }
}

package com.yitinsun.orders.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.yitinsun.orders.messaging.InMemoryOrderNotifier;
import com.yitinsun.orders.messaging.InMemoryOrderQueue;
import com.yitinsun.orders.messaging.OrderNotifier;
import com.yitinsun.orders.messaging.OrderQueue;
import com.yitinsun.orders.persistence.InMemoryOrderStore;

@Configuration
@Profile("local")
public class LocalInfraConfig {

    @Bean
    InMemoryOrderStore orderStore() {
        InMemoryOrderStore store = new InMemoryOrderStore();
        store.seedStock("SKU-1", 10);
        return store;
    }

    @Bean
    OrderQueue orderQueue() {
        return new InMemoryOrderQueue();
    }

    @Bean
    OrderNotifier orderNotifier() {
        return new InMemoryOrderNotifier();
    }

    @Bean
    String paymentApiKey() {
        return "local-unused";
    }
}

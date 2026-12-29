package com.yitinsun.orders.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.yitinsun.orders.messaging.PaymentClient;
import com.yitinsun.orders.messaging.SimulatedPaymentClient;

@Configuration
public class JacksonConfig {

    @Bean
    org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer orderJson() {
        return builder -> builder.enable(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    PaymentClient paymentClient(String paymentApiKey) {
        return new SimulatedPaymentClient(paymentApiKey, id -> PaymentClient.PaymentDecision.CAPTURED);
    }
}

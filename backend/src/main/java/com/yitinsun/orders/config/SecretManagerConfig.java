package com.yitinsun.orders.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.google.cloud.secretmanager.v1.AccessSecretVersionResponse;
import com.google.cloud.secretmanager.v1.SecretManagerServiceClient;
import com.google.cloud.secretmanager.v1.SecretVersionName;

@Configuration
@Profile("!local")
public class SecretManagerConfig {

    @Bean
    public String paymentApiKey(
            SecretManagerServiceClient secrets,
            @Value("${gcp.project-id}") String projectId,
            @Value("${order.payment-secret-name}") String secretName) {
        SecretVersionName version = SecretVersionName.of(projectId, secretName, "latest");
        AccessSecretVersionResponse response = secrets.accessSecretVersion(version);
        String value = response.getPayload().getData().toStringUtf8();
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("PAYMENT_API_KEY_SECRET is empty");
        }
        return value;
    }
}

package com.yitinsun.orders.messaging;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.yitinsun.orders.messaging.PaymentClient.PaymentDecision;

public class SimulatedPaymentClient implements PaymentClient {

    static final int OPEN_AFTER_FAILURES = 2;

    private final PaymentClient delegate;
    private final Map<String, PaymentDecision> decisions = new ConcurrentHashMap<>();
    private int consecutiveFailures;
    private boolean open;

    public SimulatedPaymentClient(String paymentApiKey, PaymentClient delegate) {
        if (paymentApiKey == null || paymentApiKey.isBlank()) {
            throw new IllegalStateException("PAYMENT_API_KEY_SECRET is empty");
        }
        this.delegate = delegate;
    }

    @Override
    public PaymentDecision capture(String orderId) {
        if (open) {
            throw new PaymentTransportException("circuit open");
        }
        PaymentDecision cached = decisions.get(orderId);
        if (cached != null) {
            return cached;
        }
        try {
            PaymentDecision decision = delegate.capture(orderId);
            if (decision == PaymentDecision.CAPTURED) {
                consecutiveFailures = 0;
            }
            decisions.put(orderId, decision);
            return decision;
        } catch (RuntimeException ex) {
            consecutiveFailures++;
            if (consecutiveFailures >= OPEN_AFTER_FAILURES) {
                open = true;
            }
            if (ex instanceof PaymentTransportException transport) {
                throw transport;
            }
            throw new PaymentTransportException("payment transport failure", ex);
        }
    }

    public boolean circuitOpen() {
        return open;
    }
}

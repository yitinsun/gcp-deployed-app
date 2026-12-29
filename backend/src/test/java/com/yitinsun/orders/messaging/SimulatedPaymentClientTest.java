package com.yitinsun.orders.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.yitinsun.orders.messaging.PaymentClient.PaymentDecision;

class SimulatedPaymentClientTest {

    @Test
    void defaultBeanCapturesTheSameIdTwice() {
        SimulatedPaymentClient client = new SimulatedPaymentClient("local-unused", id -> PaymentDecision.CAPTURED);
        assertEquals(PaymentDecision.CAPTURED, client.capture("order-1"));
        assertEquals(PaymentDecision.CAPTURED, client.capture("order-1"));
        assertFalse(client.circuitOpen());
    }

    @Test
    void declineIsNotATransportFailure() {
        SimulatedPaymentClient client = new SimulatedPaymentClient("local-unused", id -> PaymentDecision.DECLINED);
        assertEquals(PaymentDecision.DECLINED, client.capture("order-1"));
        assertEquals(PaymentDecision.DECLINED, client.capture("order-1"));
        assertFalse(client.circuitOpen());
    }

    @Test
    void transportFailuresOpenTheCircuit() {
        SimulatedPaymentClient client = new SimulatedPaymentClient("local-unused", id -> {
            throw new PaymentTransportException("down");
        });
        assertThrows(PaymentTransportException.class, () -> client.capture("order-1"));
        assertFalse(client.circuitOpen());
        assertThrows(PaymentTransportException.class, () -> client.capture("order-2"));
        assertTrue(client.circuitOpen());
        assertThrows(PaymentTransportException.class, () -> client.capture("order-3"));
    }
}

package com.yitinsun.orders.messaging;

public class PaymentTransportException extends RuntimeException {

    public PaymentTransportException(String message) {
        super(message);
    }

    public PaymentTransportException(String message, Throwable cause) {
        super(message, cause);
    }
}

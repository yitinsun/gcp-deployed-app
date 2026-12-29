package com.yitinsun.orders.api;

public class InvalidIdempotencyKeyException extends RuntimeException {

    public InvalidIdempotencyKeyException() {
        super("Idempotency-Key is invalid");
    }
}

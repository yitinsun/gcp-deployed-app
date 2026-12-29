package com.yitinsun.orders.api;

public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException() {
        super("Idempotency key cannot be replayed");
    }
}

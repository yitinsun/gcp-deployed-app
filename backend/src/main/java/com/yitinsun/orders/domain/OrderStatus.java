package com.yitinsun.orders.domain;

public enum OrderStatus {
    PENDING,
    RESERVED,
    PAID,
    FULFILLING,
    COMPLETED,
    REFUNDING,
    REFUNDED,
    FAILED,
    CANCELLED;

    public boolean canTransitionTo(OrderStatus next) {
        return switch (this) {
            case PENDING -> next == RESERVED || next == FAILED || next == CANCELLED;
            case RESERVED -> next == PAID || next == FAILED || next == CANCELLED;
            case PAID -> next == FULFILLING || next == REFUNDING;
            case FULFILLING -> next == COMPLETED || next == REFUNDING;
            case REFUNDING -> next == REFUNDED;
            case COMPLETED, REFUNDED, FAILED, CANCELLED -> false;
        };
    }

    public boolean terminal() {
        return this == COMPLETED || this == REFUNDED || this == FAILED || this == CANCELLED;
    }
}

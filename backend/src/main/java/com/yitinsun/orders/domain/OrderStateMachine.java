package com.yitinsun.orders.domain;

import org.springframework.stereotype.Component;

@Component
public class OrderStateMachine {

    public boolean canTransition(OrderStatus from, OrderStatus to) {
        return from.canTransitionTo(to);
    }

    public void require(OrderStatus from, OrderStatus to) {
        if (!canTransition(from, to)) {
            throw new IllegalStateException("Illegal transition " + from + " -> " + to);
        }
    }
}

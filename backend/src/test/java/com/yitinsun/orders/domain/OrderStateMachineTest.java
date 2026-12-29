package com.yitinsun.orders.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class OrderStateMachineTest {

    private final OrderStateMachine machine = new OrderStateMachine();

    private static final Map<OrderStatus, Set<OrderStatus>> LEGAL = Map.of(
            OrderStatus.PENDING, EnumSet.of(OrderStatus.RESERVED, OrderStatus.FAILED, OrderStatus.CANCELLED),
            OrderStatus.RESERVED, EnumSet.of(OrderStatus.PAID, OrderStatus.FAILED, OrderStatus.CANCELLED),
            OrderStatus.PAID, EnumSet.of(OrderStatus.FULFILLING, OrderStatus.REFUNDING),
            OrderStatus.FULFILLING, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.REFUNDING),
            OrderStatus.REFUNDING, EnumSet.of(OrderStatus.REFUNDED));

    @Test
    void allowsOnlyTheTransitionTable() {
        for (OrderStatus from : OrderStatus.values()) {
            for (OrderStatus to : OrderStatus.values()) {
                boolean expected = LEGAL.getOrDefault(from, Set.of()).contains(to);
                assertEquals(expected, machine.canTransition(from, to), from + " -> " + to);
            }
        }
    }

    @Test
    void rejectsATerminalMove() {
        assertThrows(IllegalStateException.class, () -> machine.require(OrderStatus.COMPLETED, OrderStatus.REFUNDING));
    }
}

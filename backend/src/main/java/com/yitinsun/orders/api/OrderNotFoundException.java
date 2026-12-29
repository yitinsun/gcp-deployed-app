package com.yitinsun.orders.api;

public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException() {
        super("No order exists for this id");
    }
}

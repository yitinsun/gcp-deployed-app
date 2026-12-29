package com.yitinsun.orders.messaging;

import java.util.ArrayList;
import java.util.List;

public class InMemoryOrderNotifier implements OrderNotifier {

    private final List<String> published = new ArrayList<>();

    @Override
    public void publish(String orderId, String eventId, String body) {
        published.add(body);
    }

    public List<String> published() {
        return List.copyOf(published);
    }
}

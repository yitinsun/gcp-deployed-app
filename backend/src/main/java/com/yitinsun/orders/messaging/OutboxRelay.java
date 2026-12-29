package com.yitinsun.orders.messaging;

import java.time.Clock;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.yitinsun.orders.persistence.ItemValue;
import com.yitinsun.orders.persistence.OrderStore;
import com.yitinsun.orders.persistence.OrderTable;

import tools.jackson.databind.json.JsonMapper;

@Service
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OrderStore store;
    private final OrderQueue queue;
    private final OrderNotifier notifier;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final long claimTimeoutSeconds;

    public OutboxRelay(
            OrderStore store,
            OrderQueue queue,
            OrderNotifier notifier,
            JsonMapper jsonMapper,
            Clock clock,
            @Value("${order.claim-timeout-seconds:30}") long claimTimeoutSeconds) {
        this.store = store;
        this.queue = queue;
        this.notifier = notifier;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.claimTimeoutSeconds = claimTimeoutSeconds;
    }

    public void pollOnce() {
        long now = clock.instant().getEpochSecond();
        for (Map<String, ItemValue> item : store.query(OrderTable.PK_OUTBOX)) {
            String sk = item.get("sk").s();
            String eventId = item.get("event_id").s();
            String eventType = item.get("event_type").s();
            String orderId = item.get("order_id").s();
            if (!store.claim(OrderTable.PK_OUTBOX, sk, now, claimTimeoutSeconds)) {
                continue;
            }
            String body = jsonMapper.writeValueAsString(Map.of(
                    "eventId", eventId,
                    "eventType", eventType,
                    "orderId", orderId));
            try {
                MDC.put("orderId", orderId);
                MDC.put("eventId", eventId);
                if (OrderTable.EVENT_TERMINAL.equals(eventType)) {
                    notifier.publish(orderId, eventId, body);
                } else {
                    queue.send(orderId, eventId, body);
                }
                store.delete(OrderTable.PK_OUTBOX, sk);
            } catch (RuntimeException ex) {
                log.warn("Outbox relay left event {} claimed for retry", eventId);
            } finally {
                MDC.remove("orderId");
                MDC.remove("eventId");
            }
        }
    }
}

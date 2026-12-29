package com.yitinsun.orders.messaging;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class InMemoryOrderQueue implements OrderQueue {

    private final List<Queued> messages = new ArrayList<>();

    @Override
    public void send(String orderId, String eventId, String body) {
        synchronized (messages) {
            messages.add(new Queued(UUID.randomUUID().toString(), orderId, eventId, body, 0, 0));
        }
    }

    @Override
    public List<QueueMessage> receive(int max) {
        long now = System.currentTimeMillis();
        synchronized (messages) {
            Set<String> blocked = new HashSet<>();
            List<QueueMessage> out = new ArrayList<>();
            for (Queued queued : messages) {
                if (queued.visibleAt > now) {
                    blocked.add(queued.orderId);
                    continue;
                }
                if (blocked.contains(queued.orderId)) {
                    continue;
                }
                queued.receiveCount++;
                queued.visibleAt = now + 30_000;
                out.add(queued.toMessage());
                if (out.size() == max) {
                    break;
                }
            }
            return out;
        }
    }

    @Override
    public void delete(String receiptHandle) {
        synchronized (messages) {
            Iterator<Queued> iterator = messages.iterator();
            while (iterator.hasNext()) {
                if (iterator.next().receipt.equals(receiptHandle)) {
                    iterator.remove();
                    return;
                }
            }
        }
    }

    @Override
    public void changeVisibility(String receiptHandle, int seconds) {
        synchronized (messages) {
            for (Queued queued : messages) {
                if (queued.receipt.equals(receiptHandle)) {
                    queued.visibleAt = System.currentTimeMillis() + seconds * 1000L;
                    return;
                }
            }
        }
    }

    @Override
    public int size() {
        synchronized (messages) {
            return messages.size();
        }
    }

    @Override
    public void ping() {
    }

    private static final class Queued {
        private final String receipt;
        private final String orderId;
        private final String eventId;
        private final String body;
        private int receiveCount;
        private long visibleAt;

        private Queued(String receipt, String orderId, String eventId, String body, int receiveCount, long visibleAt) {
            this.receipt = receipt;
            this.orderId = orderId;
            this.eventId = eventId;
            this.body = body;
            this.receiveCount = receiveCount;
            this.visibleAt = visibleAt;
        }

        private QueueMessage toMessage() {
            return new QueueMessage(receipt, orderId, eventId, body, receiveCount);
        }
    }
}

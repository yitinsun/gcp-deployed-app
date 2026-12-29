package com.yitinsun.orders.persistence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.yitinsun.orders.persistence.OrderStore.PutWrite;
import com.yitinsun.orders.persistence.OrderStore.StatusWrite;
import com.yitinsun.orders.persistence.OrderStore.StockWrite;
import com.yitinsun.orders.persistence.OrderStore.Write;
import com.yitinsun.orders.persistence.TransactionCanceledException.CancellationReason;

public class FirestoreOrderStore implements OrderStore {

    private final FirestoreAccess firestore;

    public FirestoreOrderStore(FirestoreAccess firestore) {
        this.firestore = firestore;
    }

    @Override
    public void transact(List<Write> writes) {
        firestore.runTransaction(tx -> {
            Map<String, Map<String, ItemValue>> current = new HashMap<>();
            for (Write write : writes) {
                String id = ItemCodec.documentId(write.pk(), write.sk());
                current.put(id, ItemCodec.fromFirestore(tx.get(id)));
            }
            List<String> codes = new ArrayList<>();
            boolean failed = false;
            for (Write write : writes) {
                String code = check(write, current.get(ItemCodec.documentId(write.pk(), write.sk())));
                codes.add(code);
                if (!"None".equals(code)) {
                    failed = true;
                }
            }
            if (failed) {
                throw cancelled(codes);
            }
            for (Write write : writes) {
                apply(tx, write, current.get(ItemCodec.documentId(write.pk(), write.sk())));
            }
        });
    }

    @Override
    public Map<String, ItemValue> get(String pk, String sk) {
        return ItemCodec.fromFirestore(firestore.get(ItemCodec.documentId(pk, sk)));
    }

    @Override
    public List<Map<String, ItemValue>> query(String pk) {
        List<Map<String, ItemValue>> found = new ArrayList<>();
        for (Map<String, Object> data : firestore.queryPk(pk)) {
            found.add(ItemCodec.fromFirestore(data));
        }
        found.sort(Comparator.comparing(item -> item.get("sk").s()));
        return found;
    }

    @Override
    public void delete(String pk, String sk) {
        firestore.delete(ItemCodec.documentId(pk, sk));
    }

    @Override
    public boolean claim(String pk, String sk, long nowEpochSeconds, long timeoutSeconds) {
        boolean[] claimed = {false};
        firestore.runTransaction(tx -> {
            String id = ItemCodec.documentId(pk, sk);
            Map<String, ItemValue> item = ItemCodec.fromFirestore(tx.get(id));
            if (item == null) {
                claimed[0] = false;
                return;
            }
            ItemValue claimedAt = item.get("claimed_at");
            if (claimedAt != null && claimedAt.n() != null) {
                long at = Long.parseLong(claimedAt.n());
                if (nowEpochSeconds - at < timeoutSeconds) {
                    claimed[0] = false;
                    return;
                }
            }
            tx.update(id, Map.of("claimed_at", nowEpochSeconds));
            claimed[0] = true;
        });
        return claimed[0];
    }

    @Override
    public void ping() {
        firestore.ping();
    }

    private static String check(Write write, Map<String, ItemValue> current) {
        if (write instanceof PutWrite) {
            return current == null ? "None" : "ConditionalCheckFailed";
        }
        if (write instanceof StatusWrite status) {
            if (current == null
                    || current.get("status") == null
                    || !status.expectedStatus().equals(current.get("status").s())
                    || Long.parseLong(current.get("version").n()) != status.expectedVersion()) {
                return "ConditionalCheckFailed";
            }
            return "None";
        }
        StockWrite stock = (StockWrite) write;
        if (current == null || current.get("quantity") == null) {
            return "ConditionalCheckFailed";
        }
        int quantity = Integer.parseInt(current.get("quantity").n());
        if (stock.minimum() != null && quantity < stock.minimum()) {
            return "ConditionalCheckFailed";
        }
        return "None";
    }

    private static void apply(FirestoreAccess.TransactionScope tx, Write write, Map<String, ItemValue> current) {
        String id = ItemCodec.documentId(write.pk(), write.sk());
        if (write instanceof PutWrite put) {
            tx.create(id, ItemCodec.toFirestore(put.pk(), put.sk(), put.attributes()));
            return;
        }
        if (write instanceof StatusWrite status) {
            tx.update(id, Map.of(
                    "status", status.nextStatus(),
                    "version", status.nextVersion(),
                    "updated_at", status.updatedAt()));
            return;
        }
        StockWrite stock = (StockWrite) write;
        int quantity = Integer.parseInt(current.get("quantity").n());
        tx.update(id, Map.of("quantity", (long) (quantity + stock.delta())));
    }

    private static TransactionCanceledException cancelled(List<String> codes) {
        return new TransactionCanceledException(codes.stream().map(CancellationReason::new).toList());
    }
}

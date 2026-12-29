package com.yitinsun.orders.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.yitinsun.orders.persistence.OrderStore.PutWrite;
import com.yitinsun.orders.persistence.OrderStore.StatusWrite;
import com.yitinsun.orders.persistence.OrderStore.StockWrite;

class FirestoreOrderStoreTest {

    @Test
    void mapsWritesAndReadsWithoutCallingGcp() {
        FakeFirestoreAccess firestore = new FakeFirestoreAccess();
        FirestoreOrderStore store = new FirestoreOrderStore(firestore);

        store.transact(List.of(
                new PutWrite("IDEM#k", "IDEM", Map.of("request_hash", ItemValue.fromS("h"))),
                new PutWrite("ORDER#1", "ORDER", Map.of(
                        "status", ItemValue.fromS("PENDING"),
                        "version", ItemValue.fromN("1"))),
                new PutWrite("STOCK#SKU-1", "STOCK", OrderTable.stockItem(10))));
        store.transact(List.of(
                new StatusWrite("ORDER#1", "ORDER", "PENDING", 1, "RESERVED", 2, "now"),
                new StockWrite("STOCK#SKU-1", "STOCK", -1, 1)));
        store.transact(List.of(new StockWrite("STOCK#SKU-1", "STOCK", 1, null)));

        assertEquals("RESERVED", store.get("ORDER#1", "ORDER").get("status").s());
        assertEquals("10", store.get("STOCK#SKU-1", "STOCK").get("quantity").n());
        assertNull(store.get("ORDER#missing", "ORDER"));
        assertTrue(store.query("OUTBOX").isEmpty());

        firestore.put("OUTBOX|sk", Map.of("pk", "OUTBOX", "sk", "sk", "event_id", "e1"));
        assertEquals(1, store.query("OUTBOX").size());
        store.delete("OUTBOX", "sk");
        assertTrue(store.query("OUTBOX").isEmpty());

        firestore.put("OUTBOX|sk", Map.of("pk", "OUTBOX", "sk", "sk"));
        assertTrue(store.claim("OUTBOX", "sk", 100, 30));
        assertFalse(store.claim("OUTBOX", "sk", 100, 30));
        store.ping();

        assertThrows(TransactionCanceledException.class, () -> store.transact(List.of(
                new PutWrite("IDEM#k", "IDEM", Map.of("request_hash", ItemValue.fromS("h"))))));
        assertThrows(TransactionCanceledException.class, () -> store.transact(List.of(
                new StatusWrite("ORDER#1", "ORDER", "PENDING", 1, "PAID", 3, "later"))));
        assertThrows(TransactionCanceledException.class, () -> store.transact(List.of(
                new StockWrite("STOCK#SKU-1", "STOCK", -20, 20))));
        assertFalse(store.claim("OUTBOX", "missing", 100, 30));
    }

    @Test
    void codecRoundTripsNestedItems() {
        Map<String, ItemValue> attributes = Map.of(
                "items", ItemValue.fromL(List.of(ItemValue.fromM(Map.of(
                        "sku", ItemValue.fromS("SKU-1"),
                        "quantity", ItemValue.fromN("2"),
                        "unitPrice", ItemValue.fromS("10.50"))))));
        Map<String, Object> nativeItem = ItemCodec.toFirestore("ORDER#1", "ORDER", attributes);
        Map<String, ItemValue> restored = ItemCodec.fromFirestore(nativeItem);
        assertEquals("SKU-1", restored.get("items").l().get(0).m().get("sku").s());
        assertEquals("2", restored.get("items").l().get(0).m().get("quantity").n());
        assertNull(ItemCodec.fromFirestore(null));
        assertEquals("ORDER#1|ORDER", ItemCodec.documentId("ORDER#1", "ORDER"));
    }
}

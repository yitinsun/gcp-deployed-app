package com.yitinsun.orders.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import com.google.cloud.firestore.WriteResult;

class LiveFirestoreAccessTest {

    @Test
    @SuppressWarnings("unchecked")
    void readsWritesAndPingsThroughTheClient() throws Exception {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference document = mock(DocumentReference.class);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        Query query = mock(Query.class);
        QuerySnapshot querySnapshot = mock(QuerySnapshot.class);
        QueryDocumentSnapshot queryDocument = mock(QueryDocumentSnapshot.class);
        Transaction transaction = mock(Transaction.class);

        when(firestore.collection("orders")).thenReturn(collection);
        when(collection.document(anyString())).thenReturn(document);
        when(collection.whereEqualTo("pk", "OUTBOX")).thenReturn(query);
        when(collection.limit(1)).thenReturn(query);
        when(document.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getData()).thenReturn(Map.of("status", "PENDING"));
        when(query.get()).thenReturn(ApiFutures.immediateFuture(querySnapshot));
        when(querySnapshot.getDocuments()).thenReturn(List.of(queryDocument));
        when(queryDocument.getData()).thenReturn(Map.of("pk", "OUTBOX", "sk", "1"));
        when(document.delete()).thenReturn(ApiFutures.immediateFuture(mock(WriteResult.class)));
        when(firestore.runTransaction(any(Transaction.Function.class))).thenAnswer(invocation -> {
            Transaction.Function<Object> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        when(transaction.get(document)).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(transaction.create(any(DocumentReference.class), any(Map.class))).thenReturn(transaction);
        when(transaction.update(any(DocumentReference.class), any(Map.class))).thenReturn(transaction);

        LiveFirestoreAccess access = new LiveFirestoreAccess(firestore, "orders");
        assertEquals("PENDING", access.get("ORDER#1|ORDER").get("status"));
        when(snapshot.exists()).thenReturn(false);
        assertNull(access.get("missing"));
        when(snapshot.exists()).thenReturn(true);
        assertEquals(1, access.queryPk("OUTBOX").size());
        access.delete("OUTBOX|1");
        access.ping();
        access.runTransaction(tx -> {
            tx.get("ORDER#1|ORDER");
            tx.create("IDEM#k|IDEM", Map.of("pk", "IDEM#k"));
            tx.update("ORDER#1|ORDER", Map.of("status", "RESERVED"));
        });
    }
}

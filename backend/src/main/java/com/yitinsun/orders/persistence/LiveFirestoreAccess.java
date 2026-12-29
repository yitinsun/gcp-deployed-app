package com.yitinsun.orders.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;

public class LiveFirestoreAccess implements FirestoreAccess {

    private final Firestore firestore;
    private final String collection;

    public LiveFirestoreAccess(Firestore firestore, String collection) {
        this.firestore = firestore;
        this.collection = collection;
    }

    @Override
    public Map<String, Object> get(String documentId) {
        try {
            DocumentSnapshot snapshot = firestore.collection(collection).document(documentId).get().get();
            if (!snapshot.exists()) {
                return null;
            }
            return snapshot.getData();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Firestore get interrupted", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Firestore get failed", ex.getCause());
        }
    }

    @Override
    public List<Map<String, Object>> queryPk(String pk) {
        try {
            QuerySnapshot snapshot = firestore.collection(collection).whereEqualTo("pk", pk).get().get();
            List<Map<String, Object>> items = new ArrayList<>();
            for (QueryDocumentSnapshot document : snapshot.getDocuments()) {
                items.add(document.getData());
            }
            return items;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Firestore query interrupted", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Firestore query failed", ex.getCause());
        }
    }

    @Override
    public void delete(String documentId) {
        try {
            firestore.collection(collection).document(documentId).delete().get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Firestore delete interrupted", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Firestore delete failed", ex.getCause());
        }
    }

    @Override
    public void ping() {
        try {
            firestore.collection(collection).limit(1).get().get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Firestore ping interrupted", ex);
        } catch (ExecutionException ex) {
            throw new IllegalStateException("Firestore ping failed", ex.getCause());
        }
    }

    @Override
    public void runTransaction(TransactionWork work) {
        try {
            firestore.runTransaction(transaction -> {
                work.apply(new LiveScope(transaction));
                return null;
            }).get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Firestore transaction interrupted", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Firestore transaction failed", cause);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Firestore transaction failed", ex);
        }
    }

    private final class LiveScope implements TransactionScope {
        private final com.google.cloud.firestore.Transaction transaction;

        private LiveScope(com.google.cloud.firestore.Transaction transaction) {
            this.transaction = transaction;
        }

        @Override
        public Map<String, Object> get(String documentId) {
            try {
                DocumentSnapshot snapshot = transaction.get(document(documentId)).get();
                if (!snapshot.exists()) {
                    return null;
                }
                return snapshot.getData();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Firestore transaction get interrupted", ex);
            } catch (ExecutionException ex) {
                throw new IllegalStateException("Firestore transaction get failed", ex.getCause());
            }
        }

        @Override
        public void create(String documentId, Map<String, Object> data) {
            transaction.create(document(documentId), data);
        }

        @Override
        public void update(String documentId, Map<String, Object> fields) {
            transaction.update(document(documentId), new HashMap<>(fields));
        }

        private DocumentReference document(String documentId) {
            return firestore.collection(collection).document(documentId);
        }
    }
}

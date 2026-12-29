package com.yitinsun.orders.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class FakeFirestoreAccess implements FirestoreAccess {

    private final Map<String, Map<String, Object>> documents = new ConcurrentHashMap<>();

    void put(String documentId, Map<String, Object> data) {
        documents.put(documentId, new HashMap<>(data));
    }

    @Override
    public Map<String, Object> get(String documentId) {
        Map<String, Object> data = documents.get(documentId);
        return data == null ? null : new HashMap<>(data);
    }

    @Override
    public List<Map<String, Object>> queryPk(String pk) {
        List<Map<String, Object>> found = new ArrayList<>();
        for (Map<String, Object> data : documents.values()) {
            if (pk.equals(data.get("pk"))) {
                found.add(new HashMap<>(data));
            }
        }
        return found;
    }

    @Override
    public void delete(String documentId) {
        documents.remove(documentId);
    }

    @Override
    public void ping() {
    }

    @Override
    public void runTransaction(TransactionWork work) {
        try {
            work.apply(new Scope());
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private final class Scope implements TransactionScope {
        @Override
        public Map<String, Object> get(String documentId) {
            return FakeFirestoreAccess.this.get(documentId);
        }

        @Override
        public void create(String documentId, Map<String, Object> data) {
            if (documents.containsKey(documentId)) {
                throw new IllegalStateException("exists");
            }
            documents.put(documentId, new HashMap<>(data));
        }

        @Override
        public void update(String documentId, Map<String, Object> fields) {
            Map<String, Object> current = documents.get(documentId);
            if (current == null) {
                throw new IllegalStateException("missing");
            }
            current.putAll(fields);
        }
    }
}

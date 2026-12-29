package com.yitinsun.orders.persistence;

import java.util.List;
import java.util.Map;

public interface FirestoreAccess {

    Map<String, Object> get(String documentId);

    List<Map<String, Object>> queryPk(String pk);

    void delete(String documentId);

    void ping();

    void runTransaction(TransactionWork work);

    interface TransactionWork {
        void apply(TransactionScope tx) throws Exception;
    }

    interface TransactionScope {
        Map<String, Object> get(String documentId);

        void create(String documentId, Map<String, Object> data);

        void update(String documentId, Map<String, Object> fields);
    }
}

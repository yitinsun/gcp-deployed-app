package com.yitinsun.orders.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ItemCodec {

    private ItemCodec() {
    }

    static String documentId(String pk, String sk) {
        return pk + "|" + sk;
    }

    static Map<String, Object> toFirestore(String pk, String sk, Map<String, ItemValue> attributes) {
        Map<String, Object> data = new HashMap<>();
        data.put("pk", pk);
        data.put("sk", sk);
        for (Map.Entry<String, ItemValue> entry : attributes.entrySet()) {
            data.put(entry.getKey(), toNative(entry.getValue()));
        }
        return data;
    }

    static Map<String, ItemValue> fromFirestore(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return null;
        }
        Map<String, ItemValue> item = new HashMap<>();
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            item.put(entry.getKey(), fromNative(entry.getValue()));
        }
        return item;
    }

    private static Object toNative(ItemValue value) {
        if (value.s() != null) {
            return value.s();
        }
        if (value.n() != null) {
            return Long.parseLong(value.n());
        }
        if (value.l() != null) {
            List<Object> list = new ArrayList<>();
            for (ItemValue element : value.l()) {
                list.add(toNative(element));
            }
            return list;
        }
        Map<String, Object> map = new HashMap<>();
        for (Map.Entry<String, ItemValue> entry : value.m().entrySet()) {
            map.put(entry.getKey(), toNative(entry.getValue()));
        }
        return map;
    }

    @SuppressWarnings("unchecked")
    private static ItemValue fromNative(Object value) {
        if (value instanceof String text) {
            return ItemValue.fromS(text);
        }
        if (value instanceof Number number) {
            return ItemValue.fromN(Long.toString(number.longValue()));
        }
        if (value instanceof List<?> list) {
            List<ItemValue> values = new ArrayList<>();
            for (Object element : list) {
                values.add(fromNative(element));
            }
            return ItemValue.fromL(values);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, ItemValue> values = new HashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                values.put(String.valueOf(entry.getKey()), fromNative(entry.getValue()));
            }
            return ItemValue.fromM(values);
        }
        throw new IllegalStateException("Unsupported Firestore value " + value);
    }
}

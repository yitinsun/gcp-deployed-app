package com.yitinsun.orders.persistence;

import java.util.List;
import java.util.Map;

public final class ItemValue {

    private final String s;
    private final String n;
    private final List<ItemValue> l;
    private final Map<String, ItemValue> m;

    private ItemValue(String s, String n, List<ItemValue> l, Map<String, ItemValue> m) {
        this.s = s;
        this.n = n;
        this.l = l;
        this.m = m;
    }

    public static ItemValue fromS(String value) {
        return new ItemValue(value, null, null, null);
    }

    public static ItemValue fromN(String value) {
        return new ItemValue(null, value, null, null);
    }

    public static ItemValue fromL(List<ItemValue> value) {
        return new ItemValue(null, null, List.copyOf(value), null);
    }

    public static ItemValue fromM(Map<String, ItemValue> value) {
        return new ItemValue(null, null, null, Map.copyOf(value));
    }

    public String s() {
        return s;
    }

    public String n() {
        return n;
    }

    public List<ItemValue> l() {
        return l;
    }

    public Map<String, ItemValue> m() {
        return m;
    }
}

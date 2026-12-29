package com.yitinsun.orders.persistence;

import java.util.List;

public class TransactionCanceledException extends RuntimeException {

    private final List<CancellationReason> cancellationReasons;

    public TransactionCanceledException(List<CancellationReason> cancellationReasons) {
        super("Transaction cancelled");
        this.cancellationReasons = List.copyOf(cancellationReasons);
    }

    public List<CancellationReason> cancellationReasons() {
        return cancellationReasons;
    }

    public record CancellationReason(String code) {
    }
}

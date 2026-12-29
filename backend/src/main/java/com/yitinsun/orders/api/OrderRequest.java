package com.yitinsun.orders.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

public record OrderRequest(
        @NotBlank @Size(max = 64) String customerId,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotEmpty List<@Valid OrderItem> items) {

    public BigDecimal total() {
        return items.stream()
                .map(item -> item.unitPriceDecimal().multiply(BigDecimal.valueOf(item.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public String fingerprint() {
        String canonical = customerId + "\n" + currency + "\n" + items.stream()
                .sorted(Comparator.comparing(OrderItem::sku)
                        .thenComparing(OrderItem::unitPrice)
                        .thenComparingInt(OrderItem::quantity))
                .map(item -> item.sku() + "|" + item.quantity() + "|" + item.unitPriceDecimal().toPlainString())
                .reduce((left, right) -> left + "\n" + right)
                .orElse("");
        return sha256(canonical);
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}

package com.yitinsun.orders.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record OrderItem(
        @NotBlank @Size(max = 64) String sku,
        @Min(1) int quantity,
        @NotBlank @Pattern(regexp = "^[0-9]+(\\.[0-9]{1,4})?$") String unitPrice) {

    public BigDecimal unitPriceDecimal() {
        return new BigDecimal(unitPrice);
    }
}

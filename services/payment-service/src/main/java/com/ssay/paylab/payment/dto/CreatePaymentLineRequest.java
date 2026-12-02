package com.ssay.paylab.payment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreatePaymentLineRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9._:-]+$") String lineRef,
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9._:-]+$") String sellerId,
        @NotNull @Positive Long amountMinor,
        @NotBlank @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,31}$") String commissionCategory) {
}

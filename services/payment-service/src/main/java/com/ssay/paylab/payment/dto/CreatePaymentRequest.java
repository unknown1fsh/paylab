package com.ssay.paylab.payment.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * {@code POST /api/v1/payments}. Amounts are integers in minor units (kuruş); there are no decimals
 * anywhere in the API.
 */
public record CreatePaymentRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9._:-]+$") String merchantOrderRef,
        @NotBlank @Pattern(regexp = "^TRY$", message = "only TRY is supported") String currency,
        @NotEmpty @Size(max = 100) List<@Valid CreatePaymentLineRequest> lines) {
}

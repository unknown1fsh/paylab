package com.ssay.paylab.payment.dto;

import java.time.Instant;
import java.util.List;

public record PaymentResponse(String id, String merchantOrderRef, String currency, long totalMinor, String status,
                              List<PaymentLineResponse> lines, Instant createdAt, Instant updatedAt) {
}

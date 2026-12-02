package com.ssay.paylab.payment.service.model;

import java.time.Instant;
import java.util.List;

/**
 * Read model of a payment returned by the service layer. It is also what an Idempotency-Key replay
 * returns, serialized exactly as it was when the request first completed.
 */
public record PaymentView(String id, String merchantOrderRef, String currency, long totalMinor, String status,
                          List<Line> lines, Instant createdAt, Instant updatedAt) {

    public PaymentView {
        lines = List.copyOf(lines);
    }

    public record Line(String lineId, String lineRef, String sellerId, long amountMinor, String commissionCategory) {
    }
}

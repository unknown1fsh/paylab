package com.ssay.paylab.payment.service.model;

import java.util.List;

/** Input of {@code PaymentService#createPayment}, already syntactically validated by the API layer. */
public record CreatePaymentCommand(String merchantOrderRef, String currency, List<Line> lines) {

    public CreatePaymentCommand {
        lines = List.copyOf(lines);
    }

    public record Line(String lineRef, String sellerId, long amountMinor, String commissionCategory) {
    }
}

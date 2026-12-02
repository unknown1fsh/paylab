package com.ssay.paylab.payment.dto;

public record PaymentLineResponse(String lineId, String lineRef, String sellerId, long amountMinor,
                                  String commissionCategory) {
}

package com.ssay.paylab.payment.service.model;

/** What an idempotent operation produced, to be stored together with its business write. */
public record IdempotentOutcome<T>(int httpStatus, T body, String resourceId) {
}

package com.ssay.paylab.payment.service.model;

/**
 * Outcome of an idempotent operation.
 *
 * @param httpStatus status of the original execution (a replay returns the same one)
 * @param body       the result as first produced
 * @param replayed   true when this came from storage instead of a new execution
 */
public record IdempotentResult<T>(int httpStatus, T body, boolean replayed) {
}

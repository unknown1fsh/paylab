package com.ssay.paylab.payment.persistence;

import java.time.Instant;

/** A stored Idempotency-Key row. {@code responseBody} is the JSON of the original result. */
public record IdempotencyRecord(String scope, String key, String requestFingerprint, Status status,
                                Integer responseStatus, String responseBody, String resourceId, Instant createdAt) {

    public enum Status { IN_PROGRESS, COMPLETED }
}

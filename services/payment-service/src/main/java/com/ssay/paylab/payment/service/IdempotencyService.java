package com.ssay.paylab.payment.service;

import com.ssay.paylab.payment.service.model.IdempotentOutcome;
import com.ssay.paylab.payment.service.model.IdempotentResult;

import java.util.function.Supplier;

/**
 * Executes an operation at most once per (scope, Idempotency-Key).
 *
 * <ul>
 *   <li>first request: runs {@code operation} in a transaction that also stores its outcome;</li>
 *   <li>same key while running: {@code IdempotencyRequestInProgressException} (409);</li>
 *   <li>same key after completion: the stored outcome, {@code replayed = true};</li>
 *   <li>same key, different request: {@code IdempotencyKeyReusedException} (422);</li>
 *   <li>operation fails: nothing is stored and the key is released, so a retry may succeed.</li>
 * </ul>
 */
public interface IdempotencyService {

    <T> IdempotentResult<T> execute(String scope, String idempotencyKey, Object request, Class<T> resultType,
                                    Supplier<IdempotentOutcome<T>> operation);
}

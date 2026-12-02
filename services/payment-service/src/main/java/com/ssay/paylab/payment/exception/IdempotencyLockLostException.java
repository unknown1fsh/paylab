package com.ssay.paylab.payment.exception;

import com.ssay.paylab.web.problem.PaylabException;
import org.springframework.http.HttpStatus;

/**
 * The idempotency lock expired and was taken over before this execution could complete it.
 * Thrown inside the business transaction, so the business write is rolled back: no double effect.
 */
public class IdempotencyLockLostException extends PaylabException {

    public IdempotencyLockLostException() {
        super("IDEMPOTENCY_LOCK_LOST", HttpStatus.CONFLICT,
                "The request took too long and its Idempotency-Key was taken over; retry to get the stored result");
    }
}

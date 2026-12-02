package com.ssay.paylab.payment.exception;

import com.ssay.paylab.web.problem.PaylabException;
import org.springframework.http.HttpStatus;

/** The key was already used with a different request body. */
public class IdempotencyKeyReusedException extends PaylabException {

    public IdempotencyKeyReusedException() {
        super("IDEMPOTENCY_KEY_REUSED", HttpStatus.UNPROCESSABLE_ENTITY,
                "This Idempotency-Key was already used with a different request");
    }
}

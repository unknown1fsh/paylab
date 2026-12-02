package com.ssay.paylab.payment.exception;

import com.ssay.paylab.web.problem.PaylabException;
import org.springframework.http.HttpStatus;

/** Another request with the same key is executing right now. Retrying later returns its stored response. */
public class IdempotencyRequestInProgressException extends PaylabException {

    public IdempotencyRequestInProgressException() {
        super("IDEMPOTENCY_REQUEST_IN_PROGRESS", HttpStatus.CONFLICT,
                "A request with this Idempotency-Key is still being processed; retry later");
    }
}

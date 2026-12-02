package com.ssay.paylab.payment.exception;

import com.ssay.paylab.web.problem.PaylabException;
import org.springframework.http.HttpStatus;

/** Optimistic locking: the aggregate changed since it was read. The caller should re-read and retry. */
public class ConcurrentModificationException extends PaylabException {

    public ConcurrentModificationException(String paymentId, long expectedVersion) {
        super("CONCURRENT_MODIFICATION", HttpStatus.CONFLICT,
                "Payment " + paymentId + " was modified concurrently (expected version " + expectedVersion + ")");
    }
}

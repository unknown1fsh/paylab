package com.ssay.paylab.payment.exception;

import com.ssay.paylab.payment.domain.IllegalStateTransitionException;
import com.ssay.paylab.payment.domain.InvalidBasketException;
import com.ssay.paylab.web.problem.BaseExceptionHandler;
import com.ssay.paylab.web.problem.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps every error of payment-service, including framework-free domain errors, to RFC 7807. */
@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {

    @ExceptionHandler(IllegalStateTransitionException.class)
    public ResponseEntity<ProblemDetail> illegalTransition(IllegalStateTransitionException ex) {
        ProblemDetail problem = Problems.of(HttpStatus.CONFLICT, "ILLEGAL_STATE_TRANSITION", ex.getMessage());
        problem.setProperty("currentStatus", ex.from().name());
        problem.setProperty("event", ex.event().name());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(InvalidBasketException.class)
    public ResponseEntity<ProblemDetail> invalidBasket(InvalidBasketException ex) {
        ProblemDetail problem = Problems.of(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_BASKET", ex.getMessage());
        return ResponseEntity.unprocessableEntity().body(problem);
    }
}

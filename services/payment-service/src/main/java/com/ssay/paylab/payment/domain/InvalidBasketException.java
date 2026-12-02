package com.ssay.paylab.payment.domain;

/** The basket breaks a business rule (as opposed to a syntactic validation error). */
public class InvalidBasketException extends RuntimeException {

    public InvalidBasketException(String message) {
        super(message);
    }
}

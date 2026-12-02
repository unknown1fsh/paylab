package com.ssay.paylab.money;

import java.util.Currency;

/** Raised when an operation combines amounts in different currencies. */
public class CurrencyMismatchException extends IllegalArgumentException {

    public CurrencyMismatchException(Currency expected, Currency actual) {
        super("Currency mismatch: expected " + expected.getCurrencyCode() + " but was " + actual.getCurrencyCode());
    }
}

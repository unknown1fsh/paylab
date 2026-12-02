package com.ssay.paylab.payment.domain;

/** Lifecycle states of a payment. Allowed moves are defined only in {@link PaymentStateMachine}. */
public enum PaymentStatus {
    CREATED,
    THREEDS_PENDING,
    AUTH_UNKNOWN,
    AUTHORIZED,
    DECLINED,
    VOIDED,
    CAPTURED,
    PARTIALLY_REFUNDED,
    REFUNDED,
    CHARGEBACK_OPEN,
    CHARGEBACK_WON,
    CHARGEBACK_LOST;

    public boolean isTerminal() {
        return PaymentStateMachine.allowedEvents(this).isEmpty();
    }
}

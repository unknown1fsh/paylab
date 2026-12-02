package com.ssay.paylab.payment.domain;

/** Things that happen to a payment. Each (state, event) pair maps to at most one next state. */
public enum PaymentEvent {
    /** The issuer asked for 3-D Secure authentication (frictionless or challenge). */
    THREEDS_STARTED,
    /** The acquirer approved the authorization. */
    AUTH_APPROVED,
    /** The acquirer or 3DS declined, or the status inquiry found no authorization. */
    AUTH_DECLINED,
    /** The authorization call timed out after the request may have reached the acquirer. */
    AUTH_OUTCOME_UNKNOWN,
    VOIDED,
    CAPTURED,
    /** A refund that leaves some captured amount unrefunded. */
    PARTIALLY_REFUNDED,
    /** A refund that brings the refunded total to the captured total. */
    FULLY_REFUNDED,
    CHARGEBACK_OPENED,
    CHARGEBACK_WON,
    CHARGEBACK_LOST
}

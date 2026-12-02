package com.ssay.paylab.payment.domain;

/** A payment was asked to move along an edge that is not in the transition table. */
public class IllegalStateTransitionException extends RuntimeException {

    private final PaymentStatus from;
    private final PaymentEvent event;

    public IllegalStateTransitionException(PaymentStatus from, PaymentEvent event) {
        super("Event " + event + " is not allowed in state " + from);
        this.from = from;
        this.event = event;
    }

    public PaymentStatus from() {
        return from;
    }

    public PaymentEvent event() {
        return event;
    }
}

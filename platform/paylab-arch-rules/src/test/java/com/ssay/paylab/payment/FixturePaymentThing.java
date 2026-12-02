package com.ssay.paylab.payment;

import com.ssay.paylab.ledger.FixtureLedgerThing;

/** Fixture: payment code importing ledger internals (forbidden). */
public class FixturePaymentThing {
    private final FixtureLedgerThing ledger = new FixtureLedgerThing();

    public FixtureLedgerThing ledger() {
        return ledger;
    }
}

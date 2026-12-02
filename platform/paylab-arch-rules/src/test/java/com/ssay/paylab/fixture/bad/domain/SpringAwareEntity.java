package com.ssay.paylab.fixture.bad.domain;

import org.springframework.stereotype.Component;

/** Fixture: a domain class that depends on Spring and stores money as double. */
@Component
public class SpringAwareEntity {
    double amount;
}

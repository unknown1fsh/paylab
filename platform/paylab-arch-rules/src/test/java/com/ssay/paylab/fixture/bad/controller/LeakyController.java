package com.ssay.paylab.fixture.bad.controller;

import com.ssay.paylab.fixture.bad.persistence.SomeRepository;
import org.springframework.web.bind.annotation.RestController;

/** Fixture: a controller that talks to persistence directly. */
@RestController
public class LeakyController {
    private final SomeRepository repository = new SomeRepository();

    public SomeRepository repository() {
        return repository;
    }
}

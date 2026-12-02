package com.ssay.paylab.contracts;

import java.util.List;

/** Raised when a document does not satisfy its declared contract. */
public class ContractViolationException extends RuntimeException {

    private final transient List<String> violations;

    public ContractViolationException(ContractId contract, List<String> violations) {
        super("Document violates " + contract.classpathLocation() + ": " + violations);
        this.violations = List.copyOf(violations);
    }

    public List<String> violations() {
        return violations;
    }
}

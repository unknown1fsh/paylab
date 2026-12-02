package com.ssay.paylab.contracts;

import java.util.Objects;

/**
 * Identifies one versioned contract, e.g. {@code envelope} v1, stored at
 * {@code contracts/<name>/<file>.v<version>.json} on the classpath.
 */
public record ContractId(String name, String file, int version) {

    public ContractId {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(file, "file");
        if (version < 1) {
            throw new IllegalArgumentException("version must be >= 1, was " + version);
        }
    }

    public static final ContractId ENVELOPE_V1 = new ContractId("envelope", "event-envelope", 1);

    public String classpathLocation() {
        return "contracts/" + name + "/" + file + ".v" + version + ".json";
    }
}

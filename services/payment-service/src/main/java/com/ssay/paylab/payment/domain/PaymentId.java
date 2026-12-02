package com.ssay.paylab.payment.domain;

import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/** Opaque payment identifier, e.g. {@code pay_3f2b...}. Never derived from client input. */
public record PaymentId(String value) {

    private static final Pattern FORMAT = Pattern.compile("^pay_[0-9a-f]{32}$");

    public PaymentId {
        Objects.requireNonNull(value, "value");
        if (!FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("Malformed payment id");
        }
    }

    public static PaymentId newId() {
        return new PaymentId("pay_" + UUID.randomUUID().toString().replace("-", ""));
    }

    public static boolean isWellFormed(String candidate) {
        return candidate != null && FORMAT.matcher(candidate).matches();
    }

    @Override
    public String toString() {
        return value;
    }
}

package com.ssay.paylab.web.correlation;

import java.util.UUID;
import java.util.regex.Pattern;

/** Correlation-id conventions shared by HTTP and (later) Kafka headers. */
public final class CorrelationId {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";

    private static final Pattern SAFE = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");

    private CorrelationId() {
    }

    /** Keeps a caller-supplied id only if it is short and log-safe; otherwise generates a new one. */
    public static String sanitizeOrGenerate(String candidate) {
        if (candidate != null && SAFE.matcher(candidate).matches()) {
            return candidate;
        }
        return UUID.randomUUID().toString();
    }
}

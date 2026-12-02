package com.ssay.paylab.web.problem;

import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

import com.ssay.paylab.web.correlation.CorrelationId;

import java.net.URI;
import java.util.Locale;

/** Builds RFC 7807 problem documents with PayLab's stable type URNs. */
public final class Problems {

    public static final String TYPE_PREFIX = "urn:paylab:problem:";

    private Problems() {
    }

    public static ProblemDetail of(HttpStatusCode status, String errorCode, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(TYPE_PREFIX + errorCode.toLowerCase(Locale.ROOT).replace('_', '-')));
        problem.setProperty("errorCode", errorCode);
        String correlationId = MDC.get(CorrelationId.MDC_KEY);
        if (correlationId != null) {
            problem.setProperty("correlationId", correlationId);
        }
        return problem;
    }
}

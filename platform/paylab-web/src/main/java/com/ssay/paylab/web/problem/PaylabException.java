package com.ssay.paylab.web.problem;

import org.springframework.http.HttpStatus;

/**
 * Base for every typed business error. Each service defines its own subclasses in its
 * {@code exception} package; the handler maps them to RFC 7807 responses.
 */
public abstract class PaylabException extends RuntimeException {

    private final String errorCode;
    private final HttpStatus status;

    protected PaylabException(String errorCode, HttpStatus status, String message) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
    }

    /** Stable, machine-readable code, e.g. {@code ILLEGAL_STATE_TRANSITION}. */
    public String errorCode() {
        return errorCode;
    }

    public HttpStatus status() {
        return status;
    }
}

package com.ssay.paylab.web;

import com.ssay.paylab.web.correlation.CorrelationId;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CorrelationIdTest {

    @Test
    void keepsSafeCallerId() {
        assertThat(CorrelationId.sanitizeOrGenerate("abc-123_x.y")).isEqualTo("abc-123_x.y");
    }

    @Test
    void replacesUnsafeOrMissingIds() {
        assertThat(CorrelationId.sanitizeOrGenerate(null)).hasSize(36);
        assertThat(CorrelationId.sanitizeOrGenerate("bad\nlog-injection")).hasSize(36);
        assertThat(CorrelationId.sanitizeOrGenerate("x".repeat(65))).hasSize(36);
    }
}

package com.ssay.paylab.notification;

import com.ssay.paylab.testsupport.PostgresContainerConfig;
import com.ssay.paylab.web.correlation.CorrelationId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

import static org.assertj.core.api.Assertions.assertThat;

/** Boots the whole service against a real PostgreSQL 16 and checks the operational endpoints. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(PostgresContainerConfig.class)
@AutoConfigureMetrics
class NotificationServiceApplicationTests {

    @Autowired
    private RestTestClient http;

    @Test
    void healthIsUp() {
        http.get().uri("/actuator/health").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }

    @Test
    void prometheusMetricsAreExposedWithApplicationTag() {
        String body = http.get().uri("/actuator/prometheus").exchange()
                .expectStatus().isOk()
                .returnResult(String.class).getResponseBody();

        assertThat(body).contains("application=\"notification-service\"");
    }

    @Test
    void correlationIdIsEchoedAndUnknownRoutesAreProblems() {
        http.get().uri("/does-not-exist").header(CorrelationId.HEADER, "phase0-check").exchange()
                .expectStatus().isNotFound()
                .expectHeader().valueEquals(CorrelationId.HEADER, "phase0-check");
    }
}

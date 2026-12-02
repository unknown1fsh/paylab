package com.ssay.paylab.notification;

import com.ssay.paylab.testsupport.PostgresContainerConfig;
import com.ssay.paylab.web.correlation.CorrelationId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/** Boots the whole service against a real PostgreSQL 16 and checks the operational endpoints. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresContainerConfig.class)
@AutoConfigureObservability(tracing = false)
class NotificationServiceApplicationTests {

    @Autowired
    private TestRestTemplate http;

    @Test
    void healthIsUp() {
        ResponseEntity<String> response = http.getForEntity("/actuator/health", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
    }

    @Test
    void prometheusMetricsAreExposedWithApplicationTag() {
        ResponseEntity<String> response = http.getForEntity("/actuator/prometheus", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("application=\"notification-service\"");
    }

    @Test
    void correlationIdIsEchoedAndUnknownRoutesAreProblems() {
        HttpHeaders headers = new HttpHeaders();
        headers.set(CorrelationId.HEADER, "phase0-check");

        ResponseEntity<String> response = http.exchange("/does-not-exist", HttpMethod.GET, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getHeaders().getFirst(CorrelationId.HEADER)).isEqualTo("phase0-check");
    }
}

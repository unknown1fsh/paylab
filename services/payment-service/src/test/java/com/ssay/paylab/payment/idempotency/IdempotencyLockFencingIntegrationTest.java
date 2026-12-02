package com.ssay.paylab.payment.idempotency;

import com.ssay.paylab.payment.controller.PaymentController;
import com.ssay.paylab.payment.persistence.PaymentRepository;
import com.ssay.paylab.testsupport.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

/**
 * A stalled execution whose lock expired must not produce a second payment: the request that takes
 * over wins, and the stalled one is fenced out by the lock token and rolls back its insert.
 */
@AutoConfigureRestTestClient
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "paylab.idempotency.lock-ttl=PT1S")
@Import(PostgresContainerConfig.class)
class IdempotencyLockFencingIntegrationTest {

    @Autowired
    private RestTestClient http;

    @Autowired
    private JdbcClient jdbc;

    @MockitoSpyBean
    private PaymentRepository paymentRepository;

    @Test
    void stalledExecutionIsFencedOutAfterTakeover() throws Exception {
        String key = "fence-" + UUID.randomUUID();
        String orderRef = "order-" + UUID.randomUUID();
        CountDownLatch stalledInside = new CountDownLatch(1);
        CountDownLatch resume = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        doAnswer(inv -> {
            if (calls.getAndIncrement() == 0) {
                stalledInside.countDown();
                assertThat(resume.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return inv.callRealMethod();
        }).when(paymentRepository).insert(any());

        CompletableFuture<ResponseEntity<String>> stalled = CompletableFuture.supplyAsync(() -> post(key, orderRef));
        assertThat(stalledInside.await(30, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(1_500); // let the 1 s lock expire

        ResponseEntity<String> takeover = post(key, orderRef);
        assertThat(takeover.getStatusCode().value()).isEqualTo(201);

        resume.countDown();
        ResponseEntity<String> fenced = stalled.get(30, TimeUnit.SECONDS);
        assertThat(fenced.getStatusCode().value()).isEqualTo(409);
        assertThat(fenced.getBody()).contains("IDEMPOTENCY_LOCK_LOST");

        long payments = jdbc.sql("SELECT count(*) FROM payments WHERE merchant_order_ref = :ref")
                .param("ref", orderRef).query(Long.class).single();
        assertThat(payments).isEqualTo(1);

        ResponseEntity<String> replay = post(key, orderRef);
        assertThat(replay.getHeaders().getFirst(PaymentController.IDEMPOTENT_REPLAYED)).isEqualTo("true");
        assertThat(replay.getBody()).isEqualTo(takeover.getBody());
    }

    private ResponseEntity<String> post(String key, String orderRef) {
        String json = """
                {"merchantOrderRef":"%s","currency":"TRY","lines":[
                  {"lineRef":"L1","sellerId":"S1","amountMinor":1000,"commissionCategory":"BOOKS"}]}
                """.formatted(orderRef);
        EntityExchangeResult<String> result = http.post().uri("/api/v1/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .header(PaymentController.IDEMPOTENCY_KEY, key)
                .body(json)
                .exchange()
                .returnResult(String.class);
        return ResponseEntity.status(result.getStatus()).headers(result.getResponseHeaders()).body(result.getResponseBody());
    }
}

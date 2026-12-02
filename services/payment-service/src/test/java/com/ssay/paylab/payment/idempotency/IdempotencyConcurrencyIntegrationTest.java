package com.ssay.paylab.payment.idempotency;

import com.ssay.paylab.payment.controller.PaymentController;
import com.ssay.paylab.payment.persistence.PaymentRepository;
import com.ssay.paylab.testsupport.PostgresContainerConfig;
import org.junit.jupiter.api.AfterEach;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;

/**
 * F2 — same Idempotency-Key, concurrent requests: one execution, the others get 409,
 * a replay returns the stored response. Real HTTP, real PostgreSQL.
 */
@AutoConfigureRestTestClient
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresContainerConfig.class)
class IdempotencyConcurrencyIntegrationTest {

    @Autowired
    private RestTestClient http;

    @Autowired
    private JdbcClient jdbc;

    @MockitoSpyBean
    private PaymentRepository paymentRepository;

    private final ExecutorService pool = Executors.newFixedThreadPool(24);

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
        reset(paymentRepository);
    }

    @Test
    void f2_duplicatesWhileRunningGet409_andReplayReturnsTheStoredResponse() throws Exception {
        String key = "f2-" + UUID.randomUUID();
        String orderRef = "order-" + UUID.randomUUID();
        CountDownLatch insideInsert = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(inv -> {
            insideInsert.countDown();
            assertThat(release.await(30, TimeUnit.SECONDS)).isTrue();
            return inv.callRealMethod();
        }).when(paymentRepository).insert(any());

        CompletableFuture<ResponseEntity<String>> original = CompletableFuture.supplyAsync(() -> post(key, body(orderRef)), pool);
        assertThat(insideInsert.await(30, TimeUnit.SECONDS)).isTrue();

        List<CompletableFuture<ResponseEntity<String>>> duplicates = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            duplicates.add(CompletableFuture.supplyAsync(() -> post(key, body(orderRef)), pool));
        }
        for (CompletableFuture<ResponseEntity<String>> duplicate : duplicates) {
            ResponseEntity<String> response = duplicate.get(30, TimeUnit.SECONDS);
            assertThat(response.getStatusCode().value()).isEqualTo(409);
            assertThat(response.getBody()).contains("IDEMPOTENCY_REQUEST_IN_PROGRESS");
        }

        release.countDown();
        ResponseEntity<String> first = original.get(30, TimeUnit.SECONDS);
        assertThat(first.getStatusCode().value()).isEqualTo(201);
        assertThat(first.getHeaders().containsHeader(PaymentController.IDEMPOTENT_REPLAYED)).isFalse();

        ResponseEntity<String> replay = post(key, body(orderRef));
        assertThat(replay.getStatusCode().value()).isEqualTo(201);
        assertThat(replay.getHeaders().getFirst(PaymentController.IDEMPOTENT_REPLAYED)).isEqualTo("true");
        assertThat(replay.getHeaders().getLocation()).isEqualTo(first.getHeaders().getLocation());
        assertThat(replay.getBody()).isEqualTo(first.getBody());

        assertThat(paymentsFor(orderRef)).isEqualTo(1);
    }

    @Test
    void f2_trueRaceOfTwentyIdenticalRequestsCreatesExactlyOnePayment() throws Exception {
        String key = "race-" + UUID.randomUUID();
        String orderRef = "order-" + UUID.randomUUID();
        int n = 20;
        CyclicBarrier start = new CyclicBarrier(n);

        List<CompletableFuture<ResponseEntity<String>>> calls = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            calls.add(CompletableFuture.supplyAsync(() -> {
                await(start);
                return post(key, body(orderRef));
            }, pool));
        }

        List<String> createdBodies = new ArrayList<>();
        AtomicInteger conflicts = new AtomicInteger();
        for (CompletableFuture<ResponseEntity<String>> call : calls) {
            ResponseEntity<String> response = call.get(60, TimeUnit.SECONDS);
            int code = response.getStatusCode().value();
            assertThat(code).isIn(201, 409);
            if (code == 201) {
                createdBodies.add(response.getBody());
            } else {
                conflicts.incrementAndGet();
            }
        }

        assertThat(paymentsFor(orderRef)).isEqualTo(1);
        assertThat(createdBodies).isNotEmpty().allSatisfy(b -> assertThat(b).isEqualTo(createdBodies.get(0)));
        assertThat(createdBodies.size() + conflicts.get()).isEqualTo(n);
    }

    @Test
    void sameKeyWithADifferentBodyIs422AndCreatesNothing() {
        String key = "reuse-" + UUID.randomUUID();
        String orderRef = "order-" + UUID.randomUUID();
        assertThat(post(key, body(orderRef)).getStatusCode().value()).isEqualTo(201);

        ResponseEntity<String> reuse = post(key, body(orderRef + "-other"));

        assertThat(reuse.getStatusCode().value()).isEqualTo(422);
        assertThat(reuse.getBody()).contains("IDEMPOTENCY_KEY_REUSED");
        assertThat(paymentsFor(orderRef + "-other")).isZero();
    }

    @Test
    void failedExecutionReleasesTheKeySoARetrySucceeds() {
        String key = "fail-" + UUID.randomUUID();
        String orderRef = "order-" + UUID.randomUUID();
        AtomicInteger calls = new AtomicInteger();
        doAnswer(inv -> {
            if (calls.getAndIncrement() == 0) {
                throw new IllegalStateException("simulated database outage");
            }
            return inv.callRealMethod();
        }).when(paymentRepository).insert(any());

        ResponseEntity<String> failed = post(key, body(orderRef));
        assertThat(failed.getStatusCode().value()).isEqualTo(500);
        assertThat(failed.getBody()).doesNotContain("simulated database outage");
        assertThat(keyRows(key)).isZero();

        ResponseEntity<String> retry = post(key, body(orderRef));
        assertThat(retry.getStatusCode().value()).isEqualTo(201);
        assertThat(retry.getHeaders().containsHeader(PaymentController.IDEMPOTENT_REPLAYED)).isFalse();
        assertThat(paymentsFor(orderRef)).isEqualTo(1);
    }

    @Test
    void rejectedBasketDoesNotConsumeTheKey() {
        String key = "basket-" + UUID.randomUUID();
        String orderRef = "order-" + UUID.randomUUID();
        String duplicateLineRefs = """
                {"merchantOrderRef":"%s","currency":"TRY","lines":[
                  {"lineRef":"L1","sellerId":"S1","amountMinor":100,"commissionCategory":"BOOKS"},
                  {"lineRef":"L1","sellerId":"S2","amountMinor":200,"commissionCategory":"BOOKS"}]}
                """.formatted(orderRef);

        assertThat(post(key, duplicateLineRefs).getStatusCode().value()).isEqualTo(422);
        assertThat(keyRows(key)).isZero();
        assertThat(post(key, body(orderRef)).getStatusCode().value()).isEqualTo(201);
    }

    private ResponseEntity<String> post(String key, String json) {
        EntityExchangeResult<String> result = http.post().uri("/api/v1/payments")
                .contentType(MediaType.APPLICATION_JSON)
                .header(PaymentController.IDEMPOTENCY_KEY, key)
                .body(json)
                .exchange()
                .returnResult(String.class);
        return ResponseEntity.status(result.getStatus()).headers(result.getResponseHeaders()).body(result.getResponseBody());
    }

    private static String body(String orderRef) {
        return """
                {"merchantOrderRef":"%s","currency":"TRY","lines":[
                  {"lineRef":"L1","sellerId":"S1","amountMinor":60000,"commissionCategory":"ELECTRONICS"},
                  {"lineRef":"L2","sellerId":"S2","amountMinor":30000,"commissionCategory":"FASHION"},
                  {"lineRef":"L3","sellerId":"S3","amountMinor":10000,"commissionCategory":"BOOKS"}]}
                """.formatted(orderRef);
    }

    private long paymentsFor(String orderRef) {
        return jdbc.sql("SELECT count(*) FROM payments WHERE merchant_order_ref = :ref")
                .param("ref", orderRef).query(Long.class).single();
    }

    private long keyRows(String key) {
        return jdbc.sql("SELECT count(*) FROM idempotency_keys WHERE idempotency_key = :key")
                .param("key", key).query(Long.class).single();
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

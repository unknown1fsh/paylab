package com.ssay.paylab.payment.persistence;

import com.ssay.paylab.money.Money;
import com.ssay.paylab.payment.domain.OrderLine;
import com.ssay.paylab.payment.domain.Payment;
import com.ssay.paylab.payment.domain.PaymentEvent;
import com.ssay.paylab.payment.domain.PaymentId;
import com.ssay.paylab.payment.domain.PaymentStatus;
import com.ssay.paylab.payment.exception.ConcurrentModificationException;
import com.ssay.paylab.testsupport.PostgresContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PostgresContainerConfig.class, PaymentRepository.class, IdempotencyRepository.class})
class PaymentRepositoryIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-12-02T10:00:00Z");

    @Autowired
    private PaymentRepository payments;

    @Autowired
    private IdempotencyRepository idempotency;

    @Autowired
    private JdbcClient jdbc;

    private static Payment newPayment() {
        return Payment.create("order-1", Currency.getInstance("TRY"), List.of(
                OrderLine.create("L1", "S1", Money.of(60_000, "TRY"), "ELECTRONICS"),
                OrderLine.create("L2", "S2", Money.of(30_000, "TRY"), "FASHION"),
                OrderLine.create("L3", "S3", Money.of(10_000, "TRY"), "BOOKS")), T0);
    }

    @Test
    void roundTripPreservesTheAggregate() {
        Payment payment = newPayment();
        payments.insert(payment);

        Payment loaded = payments.findById(payment.id()).orElseThrow();

        assertThat(loaded.total()).isEqualTo(Money.of(100_000, "TRY"));
        assertThat(loaded.status()).isEqualTo(PaymentStatus.CREATED);
        assertThat(loaded.lines()).containsExactlyElementsOf(payment.lines());
        assertThat(loaded.createdAt()).isEqualTo(T0);
        assertThat(loaded.version()).isZero();
    }

    @Test
    void unknownIdIsEmpty() {
        assertThat(payments.findById(PaymentId.newId())).isEmpty();
    }

    @Test
    void optimisticLockRejectsTheSecondWriterOfTheSameVersion() {
        Payment payment = newPayment();
        payments.insert(payment);
        Payment first = payments.findById(payment.id()).orElseThrow();
        Payment second = payments.findById(payment.id()).orElseThrow();

        first.apply(PaymentEvent.THREEDS_STARTED, T0.plusSeconds(1));
        assertThat(payments.updateState(first)).isEqualTo(1);

        second.apply(PaymentEvent.AUTH_DECLINED, T0.plusSeconds(2));
        assertThatThrownBy(() -> payments.updateState(second))
                .isInstanceOf(ConcurrentModificationException.class)
                .hasMessageContaining("expected version 0");

        Payment stored = payments.findById(payment.id()).orElseThrow();
        assertThat(stored.status()).isEqualTo(PaymentStatus.THREEDS_PENDING);
        assertThat(stored.version()).isEqualTo(1);
    }

    @Test
    void databaseRejectsNonPositiveAmounts() {
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO payments (id, merchant_order_ref, currency, total_minor, status, version, created_at, updated_at)
                VALUES ('pay_x', 'o', 'TRY', 0, 'CREATED', 0, now(), now())""").update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void databaseRejectsUnknownStatuses() {
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO payments (id, merchant_order_ref, currency, total_minor, status, version, created_at, updated_at)
                VALUES ('pay_y', 'o', 'TRY', 1, 'PAID', 0, now(), now())""").update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void idempotencyClaimIsExclusiveUntilTheLockExpires() {
        Duration ttl = Duration.ofSeconds(30);
        Optional<UUID> first = idempotency.tryClaim("s", "k1", "f".repeat(64), T0, ttl);
        Optional<UUID> duplicate = idempotency.tryClaim("s", "k1", "f".repeat(64), T0.plusSeconds(1), ttl);
        Optional<UUID> otherBodyAfterExpiry = idempotency.tryClaim("s", "k1", "e".repeat(64), T0.plusSeconds(60), ttl);
        Optional<UUID> takeover = idempotency.tryClaim("s", "k1", "f".repeat(64), T0.plusSeconds(60), ttl);

        assertThat(first).isPresent();
        assertThat(duplicate).isEmpty();
        assertThat(otherBodyAfterExpiry).as("only the same request may take over").isEmpty();
        assertThat(takeover).isPresent().isNotEqualTo(first);

        assertThat(idempotency.complete("s", "k1", first.get(), 201, "{}", "r", T0)).as("fenced out").isFalse();
        assertThat(idempotency.complete("s", "k1", takeover.get(), 201, "{\"a\":1}", "r", T0)).isTrue();

        IdempotencyRecord record = idempotency.find("s", "k1").orElseThrow();
        assertThat(record.status()).isEqualTo(IdempotencyRecord.Status.COMPLETED);
        assertThat(record.responseStatus()).isEqualTo(201);
        assertThat(record.responseBody()).isEqualTo("{\"a\": 1}");
        assertThat(record.createdAt()).isEqualTo(T0.truncatedTo(ChronoUnit.MICROS));
    }

    @Test
    void releaseFreesOnlyTheHoldersInProgressKey() {
        UUID token = idempotency.tryClaim("s", "k2", "f".repeat(64), T0, Duration.ofSeconds(30)).orElseThrow();

        idempotency.release("s", "k2", UUID.randomUUID());
        assertThat(idempotency.find("s", "k2")).isPresent();

        idempotency.release("s", "k2", token);
        assertThat(idempotency.find("s", "k2")).isEmpty();
    }
}

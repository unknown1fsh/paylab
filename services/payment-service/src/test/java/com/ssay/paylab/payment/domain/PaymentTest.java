package com.ssay.paylab.payment.domain;

import com.ssay.paylab.money.Money;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentTest {

    private static final Currency TRY = Currency.getInstance("TRY");
    private static final Instant T0 = Instant.parse("2026-12-02T10:00:00Z");

    private static OrderLine line(String ref, String seller, long kurus) {
        return OrderLine.create(ref, seller, Money.of(kurus, "TRY"), "ELECTRONICS");
    }

    private static List<OrderLine> workedExampleBasket() {
        return List.of(line("L1", "S1", 60_000), line("L2", "S2", 30_000), line("L3", "S3", 10_000));
    }

    @Test
    void newPaymentStartsCreatedWithTotalOfLines() {
        Payment payment = Payment.create("order-1", TRY, workedExampleBasket(), T0);

        assertThat(payment.status()).isEqualTo(PaymentStatus.CREATED);
        assertThat(payment.total()).isEqualTo(Money.of(100_000, "TRY"));
        assertThat(payment.id().value()).startsWith("pay_");
        assertThat(payment.lines()).allSatisfy(l -> assertThat(l.lineId()).startsWith("ln_"));
        assertThat(payment.version()).isZero();
        assertThat(payment.createdAt()).isEqualTo(T0).isEqualTo(payment.updatedAt());
        assertThat(payment.sellerIds()).containsExactly("S1", "S2", "S3");
    }

    @Test
    void sellerTotalsAggregateTheirLines() {
        Payment payment = Payment.create("order-1", TRY,
                List.of(line("L1", "S1", 10_000), line("L2", "S2", 5_000), line("L3", "S1", 2_550)), T0);

        assertThat(payment.lineTotalForSeller("S1")).isEqualTo(Money.of(12_550, "TRY"));
        assertThat(payment.lineTotalForSeller("S2")).isEqualTo(Money.of(5_000, "TRY"));
        assertThat(payment.lineTotalForSeller("nobody")).isEqualTo(Money.of(0, "TRY"));
    }

    @Test
    void basketRulesAreEnforced() {
        assertThatThrownBy(() -> Payment.create("o", TRY, List.of(), T0))
                .isInstanceOf(InvalidBasketException.class).hasMessageContaining("at least one");
        assertThatThrownBy(() -> Payment.create("o", TRY, List.of(line("A", "S1", 1), line("A", "S2", 1)), T0))
                .isInstanceOf(InvalidBasketException.class).hasMessageContaining("Duplicate");
        assertThatThrownBy(() -> Payment.create("o", TRY,
                List.of(OrderLine.create("A", "S1", Money.of(1, "EUR"), "X")), T0))
                .isInstanceOf(InvalidBasketException.class).hasMessageContaining("TRY");
        assertThatThrownBy(() -> Payment.create(" ", TRY, workedExampleBasket(), T0))
                .isInstanceOf(InvalidBasketException.class).hasMessageContaining("merchantOrderRef");
        assertThatThrownBy(() -> line("A", "S1", 0))
                .isInstanceOf(InvalidBasketException.class).hasMessageContaining("positive");

        List<OrderLine> tooMany = new ArrayList<>();
        for (int i = 0; i <= Payment.MAX_LINES; i++) {
            tooMany.add(line("L" + i, "S1", 1));
        }
        assertThatThrownBy(() -> Payment.create("o", TRY, tooMany, T0))
                .isInstanceOf(InvalidBasketException.class).hasMessageContaining("at most");
    }

    @Test
    void totalOverflowIsRejectedNotWrapped() {
        List<OrderLine> lines = List.of(line("A", "S1", Long.MAX_VALUE), line("B", "S1", 1));
        assertThatThrownBy(() -> Payment.create("o", TRY, lines, T0)).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void applyMovesThroughTheTableAndStampsTime() {
        Payment payment = Payment.create("order-1", TRY, workedExampleBasket(), T0);
        Instant t1 = T0.plusSeconds(5);

        assertThat(payment.apply(PaymentEvent.THREEDS_STARTED, t1)).isEqualTo(PaymentStatus.THREEDS_PENDING);
        assertThat(payment.updatedAt()).isEqualTo(t1);
        assertThat(payment.apply(PaymentEvent.AUTH_APPROVED, t1)).isEqualTo(PaymentStatus.AUTHORIZED);
        assertThat(payment.apply(PaymentEvent.CAPTURED, t1)).isEqualTo(PaymentStatus.CAPTURED);
    }

    @Test
    void illegalEventLeavesStateUntouched() {
        Payment payment = Payment.create("order-1", TRY, workedExampleBasket(), T0);

        assertThatThrownBy(() -> payment.apply(PaymentEvent.CAPTURED, T0.plusSeconds(1)))
                .isInstanceOf(IllegalStateTransitionException.class)
                .hasMessage("Event CAPTURED is not allowed in state CREATED");
        assertThat(payment.status()).isEqualTo(PaymentStatus.CREATED);
        assertThat(payment.updatedAt()).isEqualTo(T0);
    }

    @Test
    void rehydrateKeepsIdentityAndVersion() {
        Payment original = Payment.create("order-1", TRY, workedExampleBasket(), T0);
        Payment loaded = Payment.rehydrate(original.id(), "order-1", TRY, original.lines(),
                PaymentStatus.AUTHORIZED, T0, T0.plusSeconds(9), 3);

        assertThat(loaded.id()).isEqualTo(original.id());
        assertThat(loaded.status()).isEqualTo(PaymentStatus.AUTHORIZED);
        assertThat(loaded.version()).isEqualTo(3);
        assertThat(loaded.total()).isEqualTo(original.total());
        assertThat(loaded.merchantOrderRef()).isEqualTo("order-1");
        assertThat(loaded.currency()).isEqualTo(TRY);
    }

    @Test
    void paymentIdFormatIsStrict() {
        assertThat(PaymentId.isWellFormed(PaymentId.newId().value())).isTrue();
        assertThat(PaymentId.isWellFormed("pay_123")).isFalse();
        assertThat(PaymentId.isWellFormed(null)).isFalse();
        assertThatThrownBy(() -> new PaymentId("pay_../../etc")).isInstanceOf(IllegalArgumentException.class);
        assertThat(PaymentId.newId().toString()).hasSize(36);
    }
}

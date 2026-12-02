package com.ssay.paylab.money;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Property-style tests: many seeded random splits must satisfy the allocation invariants.
 * Seeds are fixed so a failure is reproducible; the failing case is printed in the message.
 */
class AllocationPropertyTest {

    private static final int CASES = 20_000;

    @Test
    void partsAlwaysSumExactlyToTheTotal() {
        Random random = new Random(20261202L);
        for (int c = 0; c < CASES; c++) {
            long total = randomTotal(random);
            long[] weights = randomWeights(random);

            long[] parts = Allocation.allocate(total, weights);

            assertThat(Arrays.stream(parts).sum())
                    .as("total=%d weights=%s parts=%s", total, Arrays.toString(weights), Arrays.toString(parts))
                    .isEqualTo(total);
        }
    }

    @Test
    void everyPartIsWithinOneMinorUnitOfItsExactShare() {
        Random random = new Random(7L);
        for (int c = 0; c < CASES; c++) {
            long total = Math.abs(randomTotal(random));
            long[] weights = randomWeights(random);
            BigInteger weightSum = BigInteger.valueOf(Arrays.stream(weights).sum());

            long[] parts = Allocation.allocate(total, weights);

            for (int i = 0; i < parts.length; i++) {
                long floor = BigInteger.valueOf(total).multiply(BigInteger.valueOf(weights[i])).divide(weightSum).longValueExact();
                assertThat(parts[i])
                        .as("total=%d weights=%s index=%d", total, Arrays.toString(weights), i)
                        .isBetween(floor, floor + 1);
            }
        }
    }

    @Test
    void zeroWeightNeverReceivesAnything() {
        Random random = new Random(99L);
        for (int c = 0; c < CASES; c++) {
            long[] weights = randomWeights(random);
            weights[random.nextInt(weights.length)] = 0;
            if (Arrays.stream(weights).sum() == 0) {
                continue;
            }
            long[] parts = Allocation.allocate(Math.abs(randomTotal(random)), weights);
            for (int i = 0; i < weights.length; i++) {
                if (weights[i] == 0) {
                    assertThat(parts[i]).isZero();
                }
            }
        }
    }

    @Test
    void negativeTotalsMirrorPositiveOnes() {
        Random random = new Random(42L);
        for (int c = 0; c < CASES; c++) {
            long total = Math.abs(randomTotal(random));
            long[] weights = randomWeights(random);

            long[] positive = Allocation.allocate(total, weights);
            long[] negative = Allocation.allocate(-total, weights);

            assertThat(Arrays.stream(negative).map(v -> -v).toArray()).containsExactly(positive);
        }
    }

    @Test
    void scalingWeightsDoesNotChangeTheResult() {
        Random random = new Random(11L);
        for (int c = 0; c < CASES; c++) {
            long total = Math.abs(randomTotal(random));
            long[] weights = randomWeights(random);
            long factor = 1 + random.nextInt(1000);
            long[] scaled = Arrays.stream(weights).map(w -> w * factor).toArray();

            assertThat(Allocation.allocate(total, scaled)).containsExactly(Allocation.allocate(total, weights));
        }
    }

    @Test
    void installmentSplitOfTheWorkedExample() {
        // 1,030.00 TL in 3 installments: 343.34 + 343.33 + 343.33 (first gets the leftover kuruş)
        Money total = Money.of(103_000, "TRY");
        assertThat(Allocation.split(total, 3))
                .containsExactly(Money.of(34_334, "TRY"), Money.of(34_333, "TRY"), Money.of(34_333, "TRY"));
    }

    @Test
    void tiesGoToTheLowerIndexDeterministically() {
        assertThat(Allocation.allocate(2, new long[]{1, 1, 1})).containsExactly(1, 1, 0);
        assertThat(Allocation.allocate(100, new long[]{1, 1, 1})).containsExactly(34, 33, 33);
    }

    @Test
    void basketSplitAcrossSellers() {
        // Refund of 10.00 TL proportional to line amounts 600 / 300 / 100
        List<Money> parts = Allocation.allocate(Money.of(1_000, "TRY"), List.of(60_000L, 30_000L, 10_000L));
        assertThat(parts).containsExactly(Money.of(600, "TRY"), Money.of(300, "TRY"), Money.of(100, "TRY"));
    }

    @Test
    void handlesHugeTotalsWithoutOverflow() {
        long total = Long.MAX_VALUE - 1;
        long[] parts = Allocation.allocate(total, new long[]{Long.MAX_VALUE / 3, Long.MAX_VALUE / 3, 7});
        assertThat(Arrays.stream(parts).reduce(0L, Math::addExact)).isEqualTo(total);
    }

    @Test
    void rejectsInvalidInput() {
        assertThatThrownBy(() -> Allocation.allocate(10, new long[0])).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Allocation.allocate(10, new long[]{0, 0})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Allocation.allocate(10, new long[]{1, -1})).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Allocation.allocate(Long.MIN_VALUE, new long[]{1})).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> Allocation.split(Money.of(1, "TRY"), 0)).isInstanceOf(IllegalArgumentException.class);
    }

    private static long randomTotal(Random random) {
        return switch (random.nextInt(4)) {
            case 0 -> random.nextInt(100) - 50;               // tiny, including negatives and zero
            case 1 -> random.nextInt(10_000_000);              // everyday baskets
            case 2 -> -random.nextInt(10_000_000);             // reversals
            default -> random.nextLong(1_000_000_000_000L);    // very large
        };
    }

    private static long[] randomWeights(Random random) {
        int n = 1 + random.nextInt(12);
        long[] weights = new long[n];
        for (int i = 0; i < n; i++) {
            weights[i] = random.nextInt(5) == 0 ? random.nextInt(3) : 1 + random.nextLong(10_000_000L);
        }
        if (Arrays.stream(weights).sum() == 0) {
            weights[0] = 1;
        }
        return weights;
    }
}

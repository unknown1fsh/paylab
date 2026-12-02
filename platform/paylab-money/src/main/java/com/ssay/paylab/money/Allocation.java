package com.ssay.paylab.money;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Splits an amount into parts proportional to weights using the <b>largest-remainder method</b>:
 * each part gets the floor of its exact share, then the leftover minor units go one by one to the
 * parts with the largest fractional remainders (ties: lower index first).
 *
 * <p>Guarantees, proven by property tests: the parts always sum exactly to the total; every part
 * is within one minor unit of its exact share; the result is deterministic. Negative totals are
 * allocated symmetrically (the negation of allocating the absolute value), so a reversal mirrors
 * its original split.
 */
public final class Allocation {

    private Allocation() {
    }

    public static List<Money> allocate(Money total, List<Long> weights) {
        Objects.requireNonNull(total, "total");
        long[] parts = allocate(total.minorUnits(), toArray(weights));
        List<Money> result = new ArrayList<>(parts.length);
        for (long part : parts) {
            result.add(new Money(part, total.currency()));
        }
        return Collections.unmodifiableList(result);
    }

    /** Splits {@code total} into {@code count} parts as equal as possible (e.g. installments). */
    public static List<Money> split(Money total, int count) {
        if (count < 1) {
            throw new IllegalArgumentException("count must be >= 1, was " + count);
        }
        return allocate(total, Collections.nCopies(count, 1L));
    }

    public static long[] allocate(long total, long[] weights) {
        Objects.requireNonNull(weights, "weights");
        if (weights.length == 0) {
            throw new IllegalArgumentException("at least one weight is required");
        }
        BigInteger weightSum = BigInteger.ZERO;
        for (long w : weights) {
            if (w < 0) {
                throw new IllegalArgumentException("weights must be >= 0, was " + w);
            }
            weightSum = weightSum.add(BigInteger.valueOf(w));
        }
        if (weightSum.signum() == 0) {
            throw new IllegalArgumentException("weights must not all be zero");
        }
        if (total < 0) {
            if (total == Long.MIN_VALUE) {
                throw new ArithmeticException("total out of range");
            }
            long[] positive = allocate(-total, weights);
            for (int i = 0; i < positive.length; i++) {
                positive[i] = -positive[i];
            }
            return positive;
        }

        BigInteger bigTotal = BigInteger.valueOf(total);
        long[] parts = new long[weights.length];
        BigInteger[] remainders = new BigInteger[weights.length];
        long allocated = 0;
        for (int i = 0; i < weights.length; i++) {
            BigInteger[] qr = bigTotal.multiply(BigInteger.valueOf(weights[i])).divideAndRemainder(weightSum);
            parts[i] = qr[0].longValueExact();
            remainders[i] = qr[1];
            allocated += parts[i];
        }

        long leftover = total - allocated;
        List<Integer> order = new ArrayList<>(weights.length);
        for (int i = 0; i < weights.length; i++) {
            order.add(i);
        }
        order.sort(Comparator.<Integer, BigInteger>comparing(i -> remainders[i]).reversed()
                .thenComparing(Comparator.naturalOrder()));
        for (int k = 0; k < leftover; k++) {
            parts[order.get(k)]++;
        }
        return parts;
    }

    private static long[] toArray(List<Long> weights) {
        Objects.requireNonNull(weights, "weights");
        long[] array = new long[weights.size()];
        for (int i = 0; i < array.length; i++) {
            array[i] = Objects.requireNonNull(weights.get(i), "weight");
        }
        return array;
    }
}

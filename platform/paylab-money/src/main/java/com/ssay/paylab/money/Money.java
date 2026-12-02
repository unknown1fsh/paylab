package com.ssay.paylab.money;

import java.math.BigInteger;
import java.util.Currency;
import java.util.Objects;

/**
 * An amount of money: a {@code long} count of minor units (kuruş for TRY) and an ISO-4217 currency.
 *
 * <p>No floating point anywhere. Arithmetic is exact and throws {@link ArithmeticException} on
 * overflow; mixing currencies throws {@link CurrencyMismatchException}. Amounts may be negative
 * (reversals, negative seller balances); callers decide where negatives are legal.
 */
public record Money(long minorUnits, Currency currency) implements Comparable<Money> {

    private static final BigInteger BASIS_POINTS_PER_UNIT = BigInteger.valueOf(10_000);

    public Money {
        Objects.requireNonNull(currency, "currency");
        if (currency.getDefaultFractionDigits() < 0) {
            throw new IllegalArgumentException("Currency has no minor unit definition: " + currency.getCurrencyCode());
        }
    }

    public static Money of(long minorUnits, String currencyCode) {
        return new Money(minorUnits, Currency.getInstance(currencyCode));
    }

    public static Money zero(Currency currency) {
        return new Money(0, currency);
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(Math.addExact(minorUnits, other.minorUnits), currency);
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        return new Money(Math.subtractExact(minorUnits, other.minorUnits), currency);
    }

    public Money times(long factor) {
        return new Money(Math.multiplyExact(minorUnits, factor), currency);
    }

    public Money negate() {
        return new Money(Math.negateExact(minorUnits), currency);
    }

    /**
     * Applies a rate expressed in basis points (1 bp = 0.01 %), e.g. 800 bp = 8 % commission,
     * rounding the result with an explicit policy.
     */
    public Money applyRate(long basisPoints, Rounding rounding) {
        Objects.requireNonNull(rounding, "rounding");
        BigInteger product = BigInteger.valueOf(minorUnits).multiply(BigInteger.valueOf(basisPoints));
        return new Money(divide(product, BASIS_POINTS_PER_UNIT, rounding), currency);
    }

    public boolean isZero() {
        return minorUnits == 0;
    }

    public boolean isPositive() {
        return minorUnits > 0;
    }

    public boolean isNegative() {
        return minorUnits < 0;
    }

    public boolean isGreaterThan(Money other) {
        return compareTo(other) > 0;
    }

    public void requireSameCurrency(Money other) {
        Objects.requireNonNull(other, "other");
        if (!currency.equals(other.currency)) {
            throw new CurrencyMismatchException(currency, other.currency);
        }
    }

    @Override
    public int compareTo(Money other) {
        requireSameCurrency(other);
        return Long.compare(minorUnits, other.minorUnits);
    }

    /** Human-readable form, e.g. {@code 1030.00 TRY} or {@code -0.05 TRY}. Never used for parsing. */
    @Override
    public String toString() {
        int digits = currency.getDefaultFractionDigits();
        if (digits == 0) {
            return minorUnits + " " + currency.getCurrencyCode();
        }
        long unit = 1;
        for (int i = 0; i < digits; i++) {
            unit *= 10;
        }
        String sign = minorUnits < 0 ? "-" : "";
        long abs = Math.abs(minorUnits);
        String fraction = String.format("%0" + digits + "d", abs % unit);
        return sign + (abs / unit) + "." + fraction + " " + currency.getCurrencyCode();
    }

    static long divide(BigInteger dividend, BigInteger divisor, Rounding rounding) {
        BigInteger[] qr = dividend.divideAndRemainder(divisor);
        BigInteger quotient = qr[0];
        BigInteger remainder = qr[1];
        if (remainder.signum() != 0 && rounding != Rounding.DOWN) {
            int cmp = remainder.abs().shiftLeft(1).compareTo(divisor.abs());
            boolean roundAway = cmp > 0
                    || (cmp == 0 && (rounding == Rounding.HALF_UP || quotient.testBit(0)));
            if (roundAway) {
                quotient = quotient.add(BigInteger.valueOf(dividend.signum() * divisor.signum()));
            }
        }
        return quotient.longValueExact();
    }
}

package com.ssay.paylab.money;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MoneyTest {

    private static Money tl(long kurus) {
        return Money.of(kurus, "TRY");
    }

    @Test
    void arithmeticIsExact() {
        assertThat(tl(60_000).plus(tl(30_000)).plus(tl(10_000))).isEqualTo(tl(100_000));
        assertThat(tl(100).minus(tl(150))).isEqualTo(tl(-50));
        assertThat(tl(343_33).times(3)).isEqualTo(tl(1_029_99));
        assertThat(tl(5).negate()).isEqualTo(tl(-5));
    }

    @Test
    void overflowThrowsInsteadOfWrapping() {
        assertThatThrownBy(() -> tl(Long.MAX_VALUE).plus(tl(1))).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> tl(Long.MAX_VALUE).times(2)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> tl(Long.MIN_VALUE).negate()).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void currenciesNeverMix() {
        assertThatThrownBy(() -> tl(1).plus(Money.of(1, "EUR"))).isInstanceOf(CurrencyMismatchException.class)
                .hasMessageContaining("TRY").hasMessageContaining("EUR");
        assertThatThrownBy(() -> tl(1).compareTo(Money.of(1, "USD"))).isInstanceOf(CurrencyMismatchException.class);
    }

    @Test
    void predicatesAndComparison() {
        assertThat(tl(0).isZero()).isTrue();
        assertThat(tl(1).isPositive()).isTrue();
        assertThat(tl(-1).isNegative()).isTrue();
        assertThat(tl(2).isGreaterThan(tl(1))).isTrue();
        assertThat(Money.zero(tl(0).currency())).isEqualTo(tl(0));
    }

    @ParameterizedTest(name = "{0} kuruş × {1} bp {2} = {3}")
    @CsvSource({
            // 8 % of 600.00 TL = 48.00 TL exactly
            "60000, 800, HALF_UP, 4800",
            // 3 % of 1000.01 TL = 30.0003 → 30.00
            "100001, 300, HALF_UP, 3000",
            // exact half kuruş: 50 kuruş × 1 % = 0.5 kuruş
            "50, 100, HALF_UP, 1",
            "50, 100, HALF_EVEN, 0",
            "150, 100, HALF_EVEN, 2",
            "50, 100, DOWN, 0",
            "199, 100, DOWN, 1",
            // negative amounts round symmetrically (reversals mirror originals)
            "-50, 100, HALF_UP, -1",
            "-50, 100, HALF_EVEN, 0",
            "-199, 100, DOWN, -1",
            "-151, 100, HALF_UP, -2"
    })
    void applyRateRoundsExplicitly(long kurus, long basisPoints, Rounding rounding, long expected) {
        assertThat(tl(kurus).applyRate(basisPoints, rounding)).isEqualTo(tl(expected));
    }

    @Test
    void toStringUsesCurrencyFractionDigits() {
        assertThat(tl(103_000)).hasToString("1030.00 TRY");
        assertThat(tl(-5)).hasToString("-0.05 TRY");
        assertThat(Money.of(1500, "JPY")).hasToString("1500 JPY");
        assertThat(Money.of(1234, "KWD")).hasToString("1.234 KWD");
    }

    @Test
    void rejectsCurrenciesWithoutMinorUnits() {
        assertThatThrownBy(() -> Money.of(1, "XAU")).isInstanceOf(IllegalArgumentException.class);
    }
}

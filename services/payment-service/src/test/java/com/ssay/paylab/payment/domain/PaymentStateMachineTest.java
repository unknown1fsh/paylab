package com.ssay.paylab.payment.domain;

import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Exhaustive check of the transition table: every one of the 12 × 11 (state, event) pairs is tested,
 * against an expectation written out independently of the production table.
 */
class PaymentStateMachineTest {

    /** "FROM + EVENT -> TO", one per legal edge. Anything not listed must be rejected. */
    private static final List<String> LEGAL = List.of(
            "CREATED + THREEDS_STARTED -> THREEDS_PENDING",
            "CREATED + AUTH_APPROVED -> AUTHORIZED",
            "CREATED + AUTH_DECLINED -> DECLINED",
            "CREATED + AUTH_OUTCOME_UNKNOWN -> AUTH_UNKNOWN",
            "THREEDS_PENDING + AUTH_APPROVED -> AUTHORIZED",
            "THREEDS_PENDING + AUTH_DECLINED -> DECLINED",
            "THREEDS_PENDING + AUTH_OUTCOME_UNKNOWN -> AUTH_UNKNOWN",
            "AUTH_UNKNOWN + AUTH_APPROVED -> AUTHORIZED",
            "AUTH_UNKNOWN + AUTH_DECLINED -> DECLINED",
            "AUTHORIZED + CAPTURED -> CAPTURED",
            "AUTHORIZED + VOIDED -> VOIDED",
            "CAPTURED + PARTIALLY_REFUNDED -> PARTIALLY_REFUNDED",
            "CAPTURED + FULLY_REFUNDED -> REFUNDED",
            "CAPTURED + CHARGEBACK_OPENED -> CHARGEBACK_OPEN",
            "PARTIALLY_REFUNDED + PARTIALLY_REFUNDED -> PARTIALLY_REFUNDED",
            "PARTIALLY_REFUNDED + FULLY_REFUNDED -> REFUNDED",
            "PARTIALLY_REFUNDED + CHARGEBACK_OPENED -> CHARGEBACK_OPEN",
            "CHARGEBACK_OPEN + CHARGEBACK_WON -> CHARGEBACK_WON",
            "CHARGEBACK_OPEN + CHARGEBACK_LOST -> CHARGEBACK_LOST");

    private static final Map<String, PaymentStatus> EXPECTED = LEGAL.stream()
            .map(line -> line.split(" -> "))
            .collect(Collectors.toMap(parts -> parts[0], parts -> PaymentStatus.valueOf(parts[1])));

    @TestFactory
    Stream<DynamicTest> everyStateEventPair() {
        List<DynamicTest> tests = new ArrayList<>();
        for (PaymentStatus from : PaymentStatus.values()) {
            for (PaymentEvent event : PaymentEvent.values()) {
                String key = from + " + " + event;
                PaymentStatus expected = EXPECTED.get(key);
                if (expected != null) {
                    tests.add(DynamicTest.dynamicTest("legal: " + key + " -> " + expected,
                            () -> assertThat(PaymentStateMachine.transition(from, event)).isEqualTo(expected)));
                } else {
                    tests.add(DynamicTest.dynamicTest("illegal: " + key, () -> assertThatThrownBy(
                            () -> PaymentStateMachine.transition(from, event))
                            .isInstanceOfSatisfying(IllegalStateTransitionException.class, e -> {
                                assertThat(e.from()).isEqualTo(from);
                                assertThat(e.event()).isEqualTo(event);
                            })));
                }
            }
        }
        assertThat(tests).hasSize(PaymentStatus.values().length * PaymentEvent.values().length);
        return tests.stream();
    }

    @Test
    void tableHasExactlyTheExpectedNumberOfEdges() {
        long edges = EnumSet.allOf(PaymentStatus.class).stream()
                .mapToLong(s -> PaymentStateMachine.allowedEvents(s).size())
                .sum();
        assertThat(edges).isEqualTo(LEGAL.size());
    }

    @Test
    void terminalStates() {
        assertThat(EnumSet.allOf(PaymentStatus.class).stream().filter(PaymentStatus::isTerminal))
                .containsExactlyInAnyOrder(PaymentStatus.DECLINED, PaymentStatus.VOIDED, PaymentStatus.REFUNDED,
                        PaymentStatus.CHARGEBACK_WON, PaymentStatus.CHARGEBACK_LOST);
    }

    @Test
    void anUnknownAuthorizationIsNeverRetried() {
        // The only ways out of AUTH_UNKNOWN are the results of a status inquiry.
        assertThat(PaymentStateMachine.allowedEvents(PaymentStatus.AUTH_UNKNOWN))
                .containsExactlyInAnyOrder(PaymentEvent.AUTH_APPROVED, PaymentEvent.AUTH_DECLINED);
        assertThat(PaymentStateMachine.next(PaymentStatus.AUTH_UNKNOWN, PaymentEvent.THREEDS_STARTED)).isEmpty();
    }

    @Test
    void everyStateIsReachableFromCreated() {
        EnumSet<PaymentStatus> reached = EnumSet.of(PaymentStatus.CREATED);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (PaymentStatus s : EnumSet.copyOf(reached)) {
                for (PaymentEvent e : PaymentStateMachine.allowedEvents(s)) {
                    grew |= reached.add(PaymentStateMachine.transition(s, e));
                }
            }
        }
        assertThat(reached).containsExactlyInAnyOrder(PaymentStatus.values());
    }
}

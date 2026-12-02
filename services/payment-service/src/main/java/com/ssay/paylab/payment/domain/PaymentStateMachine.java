package com.ssay.paylab.payment.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static com.ssay.paylab.payment.domain.PaymentEvent.AUTH_APPROVED;
import static com.ssay.paylab.payment.domain.PaymentEvent.AUTH_DECLINED;
import static com.ssay.paylab.payment.domain.PaymentEvent.AUTH_OUTCOME_UNKNOWN;
import static com.ssay.paylab.payment.domain.PaymentEvent.CAPTURED;
import static com.ssay.paylab.payment.domain.PaymentEvent.CHARGEBACK_LOST;
import static com.ssay.paylab.payment.domain.PaymentEvent.CHARGEBACK_OPENED;
import static com.ssay.paylab.payment.domain.PaymentEvent.CHARGEBACK_WON;
import static com.ssay.paylab.payment.domain.PaymentEvent.FULLY_REFUNDED;
import static com.ssay.paylab.payment.domain.PaymentEvent.PARTIALLY_REFUNDED;
import static com.ssay.paylab.payment.domain.PaymentEvent.THREEDS_STARTED;
import static com.ssay.paylab.payment.domain.PaymentEvent.VOIDED;

/**
 * The single, explicit transition table of the payment lifecycle.
 *
 * <pre>
 * CREATED            THREEDS_STARTED      → THREEDS_PENDING
 * CREATED            AUTH_APPROVED        → AUTHORIZED        (3DS exempt / unavailable)
 * CREATED            AUTH_DECLINED        → DECLINED
 * CREATED            AUTH_OUTCOME_UNKNOWN → AUTH_UNKNOWN
 * THREEDS_PENDING    AUTH_APPROVED        → AUTHORIZED
 * THREEDS_PENDING    AUTH_DECLINED        → DECLINED          (3DS failed or auth declined)
 * THREEDS_PENDING    AUTH_OUTCOME_UNKNOWN → AUTH_UNKNOWN      (auth timed out after 3DS)
 * AUTH_UNKNOWN       AUTH_APPROVED        → AUTHORIZED        (status inquiry found the auth)
 * AUTH_UNKNOWN       AUTH_DECLINED        → DECLINED          (status inquiry found none)
 * AUTHORIZED         CAPTURED             → CAPTURED
 * AUTHORIZED         VOIDED               → VOIDED
 * CAPTURED           PARTIALLY_REFUNDED   → PARTIALLY_REFUNDED
 * CAPTURED           FULLY_REFUNDED       → REFUNDED
 * CAPTURED           CHARGEBACK_OPENED    → CHARGEBACK_OPEN
 * PARTIALLY_REFUNDED PARTIALLY_REFUNDED   → PARTIALLY_REFUNDED (another partial refund)
 * PARTIALLY_REFUNDED FULLY_REFUNDED       → REFUNDED
 * PARTIALLY_REFUNDED CHARGEBACK_OPENED    → CHARGEBACK_OPEN
 * CHARGEBACK_OPEN    CHARGEBACK_WON       → CHARGEBACK_WON
 * CHARGEBACK_OPEN    CHARGEBACK_LOST      → CHARGEBACK_LOST
 * </pre>
 * Every other pair is illegal. DECLINED, VOIDED, REFUNDED, CHARGEBACK_WON and CHARGEBACK_LOST are terminal.
 * Note the deliberate absence of any retry edge out of AUTH_UNKNOWN other than the inquiry result:
 * an authorization that may have succeeded is never re-sent.
 */
public final class PaymentStateMachine {

    private static final Map<PaymentStatus, Map<PaymentEvent, PaymentStatus>> TABLE = new EnumMap<>(PaymentStatus.class);

    static {
        on(PaymentStatus.CREATED, THREEDS_STARTED, PaymentStatus.THREEDS_PENDING);
        on(PaymentStatus.CREATED, AUTH_APPROVED, PaymentStatus.AUTHORIZED);
        on(PaymentStatus.CREATED, AUTH_DECLINED, PaymentStatus.DECLINED);
        on(PaymentStatus.CREATED, AUTH_OUTCOME_UNKNOWN, PaymentStatus.AUTH_UNKNOWN);

        on(PaymentStatus.THREEDS_PENDING, AUTH_APPROVED, PaymentStatus.AUTHORIZED);
        on(PaymentStatus.THREEDS_PENDING, AUTH_DECLINED, PaymentStatus.DECLINED);
        on(PaymentStatus.THREEDS_PENDING, AUTH_OUTCOME_UNKNOWN, PaymentStatus.AUTH_UNKNOWN);

        on(PaymentStatus.AUTH_UNKNOWN, AUTH_APPROVED, PaymentStatus.AUTHORIZED);
        on(PaymentStatus.AUTH_UNKNOWN, AUTH_DECLINED, PaymentStatus.DECLINED);

        on(PaymentStatus.AUTHORIZED, CAPTURED, PaymentStatus.CAPTURED);
        on(PaymentStatus.AUTHORIZED, VOIDED, PaymentStatus.VOIDED);

        on(PaymentStatus.CAPTURED, PARTIALLY_REFUNDED, PaymentStatus.PARTIALLY_REFUNDED);
        on(PaymentStatus.CAPTURED, FULLY_REFUNDED, PaymentStatus.REFUNDED);
        on(PaymentStatus.CAPTURED, CHARGEBACK_OPENED, PaymentStatus.CHARGEBACK_OPEN);

        on(PaymentStatus.PARTIALLY_REFUNDED, PARTIALLY_REFUNDED, PaymentStatus.PARTIALLY_REFUNDED);
        on(PaymentStatus.PARTIALLY_REFUNDED, FULLY_REFUNDED, PaymentStatus.REFUNDED);
        on(PaymentStatus.PARTIALLY_REFUNDED, CHARGEBACK_OPENED, PaymentStatus.CHARGEBACK_OPEN);

        on(PaymentStatus.CHARGEBACK_OPEN, CHARGEBACK_WON, PaymentStatus.CHARGEBACK_WON);
        on(PaymentStatus.CHARGEBACK_OPEN, CHARGEBACK_LOST, PaymentStatus.CHARGEBACK_LOST);
    }

    private PaymentStateMachine() {
    }

    public static Optional<PaymentStatus> next(PaymentStatus from, PaymentEvent event) {
        return Optional.ofNullable(TABLE.getOrDefault(from, Map.of()).get(event));
    }

    /** Returns the next state or throws {@link IllegalStateTransitionException}. */
    public static PaymentStatus transition(PaymentStatus from, PaymentEvent event) {
        return next(from, event).orElseThrow(() -> new IllegalStateTransitionException(from, event));
    }

    public static Set<PaymentEvent> allowedEvents(PaymentStatus from) {
        return Collections.unmodifiableSet(TABLE.getOrDefault(from, Map.of()).keySet());
    }

    private static void on(PaymentStatus from, PaymentEvent event, PaymentStatus to) {
        PaymentStatus previous = TABLE.computeIfAbsent(from, k -> new EnumMap<>(PaymentEvent.class)).put(event, to);
        if (previous != null) {
            throw new IllegalStateException("Duplicate transition " + from + " + " + event);
        }
    }
}

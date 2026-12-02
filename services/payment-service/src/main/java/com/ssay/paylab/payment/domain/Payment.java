package com.ssay.paylab.payment.domain;

import com.ssay.paylab.money.Money;

import java.time.Instant;
import java.util.Collections;
import java.util.Currency;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Payment aggregate: one order with N lines from one or more sellers.
 *
 * <p>Invariants: at least one line, at most {@value #MAX_LINES}; every line in the payment currency;
 * line references unique; total = Σ line amounts. State changes only through
 * {@link PaymentStateMachine}. {@code version} backs optimistic locking in the repository.
 */
public final class Payment {

    public static final int MAX_LINES = 100;

    private final PaymentId id;
    private final String merchantOrderRef;
    private final Currency currency;
    private final List<OrderLine> lines;
    private final Money total;
    private final Instant createdAt;
    private PaymentStatus status;
    private Instant updatedAt;
    private final long version;

    private Payment(PaymentId id, String merchantOrderRef, Currency currency, List<OrderLine> lines,
                    PaymentStatus status, Instant createdAt, Instant updatedAt, long version) {
        this.id = Objects.requireNonNull(id, "id");
        this.merchantOrderRef = requireText(merchantOrderRef, "merchantOrderRef");
        this.currency = Objects.requireNonNull(currency, "currency");
        this.lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
        this.status = Objects.requireNonNull(status, "status");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        this.version = version;
        this.total = validateBasket(this.lines, currency);
    }

    /** Creates a new payment in {@link PaymentStatus#CREATED}. */
    public static Payment create(String merchantOrderRef, Currency currency, List<OrderLine> lines, Instant now) {
        return new Payment(PaymentId.newId(), merchantOrderRef, currency, lines, PaymentStatus.CREATED, now, now, 0);
    }

    /** Rebuilds a stored payment; the same invariants apply. */
    public static Payment rehydrate(PaymentId id, String merchantOrderRef, Currency currency, List<OrderLine> lines,
                                    PaymentStatus status, Instant createdAt, Instant updatedAt, long version) {
        return new Payment(id, merchantOrderRef, currency, lines, status, createdAt, updatedAt, version);
    }

    /** Applies an event through the transition table; throws {@link IllegalStateTransitionException} if illegal. */
    public PaymentStatus apply(PaymentEvent event, Instant now) {
        status = PaymentStateMachine.transition(status, event);
        updatedAt = Objects.requireNonNull(now, "now");
        return status;
    }

    public Money lineTotalForSeller(String sellerId) {
        return lines.stream()
                .filter(l -> l.sellerId().equals(sellerId))
                .map(OrderLine::amount)
                .reduce(Money.zero(currency), Money::plus);
    }

    public Set<String> sellerIds() {
        Set<String> sellers = new LinkedHashSet<>();
        lines.forEach(l -> sellers.add(l.sellerId()));
        return Collections.unmodifiableSet(sellers);
    }

    public PaymentId id() {
        return id;
    }

    public String merchantOrderRef() {
        return merchantOrderRef;
    }

    public Currency currency() {
        return currency;
    }

    public List<OrderLine> lines() {
        return lines;
    }

    public Money total() {
        return total;
    }

    public PaymentStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public long version() {
        return version;
    }

    private static Money validateBasket(List<OrderLine> lines, Currency currency) {
        if (lines.isEmpty()) {
            throw new InvalidBasketException("A payment needs at least one order line");
        }
        if (lines.size() > MAX_LINES) {
            throw new InvalidBasketException("A payment can have at most " + MAX_LINES + " order lines");
        }
        Set<String> refs = new HashSet<>();
        Money total = Money.zero(currency);
        for (OrderLine line : lines) {
            if (!line.amount().currency().equals(currency)) {
                throw new InvalidBasketException("Line " + line.lineRef() + " is not in " + currency.getCurrencyCode());
            }
            if (!refs.add(line.lineRef())) {
                throw new InvalidBasketException("Duplicate line reference " + line.lineRef());
            }
            total = total.plus(line.amount());
        }
        return total;
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new InvalidBasketException(name + " must not be blank");
        }
        return value;
    }
}

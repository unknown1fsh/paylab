package com.ssay.paylab.payment.domain;

import com.ssay.paylab.money.Money;

import java.util.Objects;
import java.util.UUID;

/**
 * One line of the basket, owned by exactly one seller.
 *
 * @param lineId             server-generated id, e.g. {@code ln_...}
 * @param lineRef            the merchant's own reference for the line, unique within the order
 * @param sellerId           the seller that is paid for this line
 * @param amount             gross amount the customer pays for this line (positive)
 * @param commissionCategory pricing category used for the platform commission (Phase 6)
 */
public record OrderLine(String lineId, String lineRef, String sellerId, Money amount, String commissionCategory) {

    public OrderLine {
        Objects.requireNonNull(lineId, "lineId");
        Objects.requireNonNull(lineRef, "lineRef");
        Objects.requireNonNull(sellerId, "sellerId");
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(commissionCategory, "commissionCategory");
        if (!amount.isPositive()) {
            throw new InvalidBasketException("Line " + lineRef + " must have a positive amount");
        }
    }

    public static OrderLine create(String lineRef, String sellerId, Money amount, String commissionCategory) {
        return new OrderLine("ln_" + UUID.randomUUID().toString().replace("-", ""), lineRef, sellerId, amount, commissionCategory);
    }
}

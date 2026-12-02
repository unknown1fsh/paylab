package com.ssay.paylab.payment.persistence;

import com.ssay.paylab.money.Money;
import com.ssay.paylab.payment.domain.OrderLine;
import com.ssay.paylab.payment.domain.Payment;
import com.ssay.paylab.payment.domain.PaymentId;
import com.ssay.paylab.payment.domain.PaymentStatus;
import com.ssay.paylab.payment.exception.ConcurrentModificationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Currency;
import java.util.List;
import java.util.Optional;

/**
 * Plain-SQL persistence of the payment aggregate. Optimistic locking is explicit:
 * every update is {@code WHERE version = :expected} and bumps the version.
 */
@Repository
public class PaymentRepository {

    private final JdbcClient jdbc;

    public PaymentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Payment payment) {
        jdbc.sql("""
                INSERT INTO payments (id, merchant_order_ref, currency, total_minor, status, version, created_at, updated_at)
                VALUES (:id, :ref, :currency, :total, :status, :version, :createdAt, :updatedAt)
                """)
                .param("id", payment.id().value())
                .param("ref", payment.merchantOrderRef())
                .param("currency", payment.currency().getCurrencyCode())
                .param("total", payment.total().minorUnits())
                .param("status", payment.status().name())
                .param("version", payment.version())
                .param("createdAt", Timestamp.from(payment.createdAt()))
                .param("updatedAt", Timestamp.from(payment.updatedAt()))
                .update();
        int position = 0;
        for (OrderLine line : payment.lines()) {
            jdbc.sql("""
                    INSERT INTO payment_lines (id, payment_id, position, line_ref, seller_id, amount_minor, commission_category)
                    VALUES (:id, :paymentId, :position, :ref, :seller, :amount, :category)
                    """)
                    .param("id", line.lineId())
                    .param("paymentId", payment.id().value())
                    .param("position", position++)
                    .param("ref", line.lineRef())
                    .param("seller", line.sellerId())
                    .param("amount", line.amount().minorUnits())
                    .param("category", line.commissionCategory())
                    .update();
        }
    }

    /**
     * Persists a state change. Returns the new version.
     *
     * @throws ConcurrentModificationException if another writer changed the payment since it was read
     */
    public long updateState(Payment payment) {
        int rows = jdbc.sql("""
                UPDATE payments SET status = :status, updated_at = :updatedAt, version = version + 1
                WHERE id = :id AND version = :version
                """)
                .param("status", payment.status().name())
                .param("updatedAt", Timestamp.from(payment.updatedAt()))
                .param("id", payment.id().value())
                .param("version", payment.version())
                .update();
        if (rows != 1) {
            throw new ConcurrentModificationException(payment.id().value(), payment.version());
        }
        return payment.version() + 1;
    }

    public Optional<Payment> findById(PaymentId id) {
        List<OrderLine> lines = jdbc.sql("""
                SELECT l.id, l.line_ref, l.seller_id, l.amount_minor, l.commission_category, p.currency
                FROM payment_lines l JOIN payments p ON p.id = l.payment_id
                WHERE l.payment_id = :id ORDER BY l.position
                """)
                .param("id", id.value())
                .query((rs, n) -> new OrderLine(rs.getString("id"), rs.getString("line_ref"), rs.getString("seller_id"),
                        new Money(rs.getLong("amount_minor"), Currency.getInstance(rs.getString("currency"))),
                        rs.getString("commission_category")))
                .list();
        return jdbc.sql("""
                SELECT id, merchant_order_ref, currency, status, version, created_at, updated_at
                FROM payments WHERE id = :id
                """)
                .param("id", id.value())
                .query((rs, n) -> Payment.rehydrate(
                        new PaymentId(rs.getString("id")),
                        rs.getString("merchant_order_ref"),
                        Currency.getInstance(rs.getString("currency")),
                        lines,
                        PaymentStatus.valueOf(rs.getString("status")),
                        toInstant(rs.getTimestamp("created_at")),
                        toInstant(rs.getTimestamp("updated_at")),
                        rs.getLong("version")))
                .optional();
    }

    private static Instant toInstant(Timestamp timestamp) {
        return timestamp.toInstant();
    }
}

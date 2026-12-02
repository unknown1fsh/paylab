package com.ssay.paylab.payment.persistence;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Idempotency-Key storage with an atomic claim ({@code INSERT ... ON CONFLICT DO NOTHING}).
 * Callers decide transaction boundaries; see {@code IdempotencyServiceImpl}.
 */
@Repository
public class IdempotencyRepository {

    private final JdbcClient jdbc;

    public IdempotencyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Claims the key for this execution. Succeeds when the key is new, or when an earlier execution
     * with the same request crashed and its lock expired. Returns the lock token on success.
     */
    public Optional<UUID> tryClaim(String scope, String key, String fingerprint, Instant now, Duration lockTtl) {
        UUID token = UUID.randomUUID();
        Timestamp lockedUntil = Timestamp.from(now.plus(lockTtl));
        int inserted = jdbc.sql("""
                INSERT INTO idempotency_keys (scope, idempotency_key, request_fingerprint, status, lock_token, locked_until, created_at)
                VALUES (:scope, :key, :fp, 'IN_PROGRESS', :token, :lockedUntil, :now)
                ON CONFLICT (scope, idempotency_key) DO NOTHING
                """)
                .param("scope", scope).param("key", key).param("fp", fingerprint)
                .param("token", token).param("lockedUntil", lockedUntil).param("now", Timestamp.from(now))
                .update();
        if (inserted == 1) {
            return Optional.of(token);
        }
        int takenOver = jdbc.sql("""
                UPDATE idempotency_keys SET lock_token = :token, locked_until = :lockedUntil
                WHERE scope = :scope AND idempotency_key = :key AND request_fingerprint = :fp
                  AND status = 'IN_PROGRESS' AND locked_until < :now
                """)
                .param("token", token).param("lockedUntil", lockedUntil)
                .param("scope", scope).param("key", key).param("fp", fingerprint).param("now", Timestamp.from(now))
                .update();
        return takenOver == 1 ? Optional.of(token) : Optional.empty();
    }

    public Optional<IdempotencyRecord> find(String scope, String key) {
        return jdbc.sql("""
                SELECT scope, idempotency_key, request_fingerprint, status, response_status,
                       response_body::text AS response_body, resource_id, created_at
                FROM idempotency_keys WHERE scope = :scope AND idempotency_key = :key
                """)
                .param("scope", scope).param("key", key)
                .query((rs, n) -> new IdempotencyRecord(
                        rs.getString("scope"),
                        rs.getString("idempotency_key"),
                        rs.getString("request_fingerprint"),
                        IdempotencyRecord.Status.valueOf(rs.getString("status")),
                        (Integer) rs.getObject("response_status"),
                        rs.getString("response_body"),
                        rs.getString("resource_id"),
                        rs.getTimestamp("created_at").toInstant()))
                .optional();
    }

    /** Stores the response; returns false if this execution no longer holds the lock. */
    public boolean complete(String scope, String key, UUID token, int responseStatus, String responseJson,
                            String resourceId, Instant now) {
        return jdbc.sql("""
                UPDATE idempotency_keys
                SET status = 'COMPLETED', response_status = :status, response_body = CAST(:body AS jsonb),
                    resource_id = :resourceId, completed_at = :now, lock_token = NULL, locked_until = NULL
                WHERE scope = :scope AND idempotency_key = :key AND status = 'IN_PROGRESS' AND lock_token = :token
                """)
                .param("status", responseStatus).param("body", responseJson).param("resourceId", resourceId)
                .param("now", Timestamp.from(now)).param("scope", scope).param("key", key).param("token", token)
                .update() == 1;
    }

    /** Frees the key after a failed execution so the client can retry with the same key. */
    public void release(String scope, String key, UUID token) {
        jdbc.sql("""
                DELETE FROM idempotency_keys
                WHERE scope = :scope AND idempotency_key = :key AND status = 'IN_PROGRESS' AND lock_token = :token
                """)
                .param("scope", scope).param("key", key).param("token", token)
                .update();
    }
}

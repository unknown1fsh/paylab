package com.ssay.paylab.payment.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.ssay.paylab.payment.exception.IdempotencyKeyReusedException;
import com.ssay.paylab.payment.exception.IdempotencyLockLostException;
import com.ssay.paylab.payment.exception.IdempotencyRequestInProgressException;
import com.ssay.paylab.payment.persistence.IdempotencyRecord;
import com.ssay.paylab.payment.persistence.IdempotencyRepository;
import com.ssay.paylab.payment.service.IdempotencyService;
import com.ssay.paylab.payment.service.model.IdempotentOutcome;
import com.ssay.paylab.payment.service.model.IdempotentResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Two-transaction protocol:
 * <ol>
 *   <li>claim the key in its own committed transaction, so concurrent duplicates see IN_PROGRESS;</li>
 *   <li>run the operation and complete the key in one transaction, so the stored response exists
 *       if and only if the business effect exists. Completing is fenced by the lock token: if the
 *       lock expired and was taken over, completion fails and the business write rolls back.</li>
 * </ol>
 */
@Service
public class IdempotencyServiceImpl implements IdempotencyService {

    private final IdempotencyRepository repository;
    private final TransactionTemplate transaction;
    private final ObjectMapper objectMapper;
    private final ObjectMapper canonicalMapper;
    private final Clock clock;
    private final Duration lockTtl;

    public IdempotencyServiceImpl(IdempotencyRepository repository, PlatformTransactionManager transactionManager,
                                  ObjectMapper objectMapper, Clock clock,
                                  @Value("${paylab.idempotency.lock-ttl:PT30S}") Duration lockTtl) {
        this.repository = repository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.objectMapper = objectMapper;
        this.canonicalMapper = JsonMapper.builder()
                .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .build();
        this.clock = clock;
        this.lockTtl = lockTtl;
    }

    @Override
    public <T> IdempotentResult<T> execute(String scope, String idempotencyKey, Object request, Class<T> resultType,
                                           Supplier<IdempotentOutcome<T>> operation) {
        String fingerprint = fingerprint(request);
        Optional<UUID> token = transaction.execute(
                tx -> repository.tryClaim(scope, idempotencyKey, fingerprint, clock.instant(), lockTtl));

        if (token == null || token.isEmpty()) {
            return existing(scope, idempotencyKey, fingerprint, resultType);
        }

        try {
            IdempotentOutcome<T> outcome = transaction.execute(tx -> {
                IdempotentOutcome<T> result = operation.get();
                boolean stored = repository.complete(scope, idempotencyKey, token.get(), result.httpStatus(),
                        toJson(result.body()), result.resourceId(), clock.instant());
                if (!stored) {
                    throw new IdempotencyLockLostException();
                }
                return result;
            });
            return new IdempotentResult<>(outcome.httpStatus(), outcome.body(), false);
        } catch (RuntimeException e) {
            transaction.executeWithoutResult(tx -> repository.release(scope, idempotencyKey, token.get()));
            throw e;
        }
    }

    private <T> IdempotentResult<T> existing(String scope, String key, String fingerprint, Class<T> resultType) {
        IdempotencyRecord record = repository.find(scope, key)
                // Claimed and released between our INSERT and SELECT: treat as in progress, client retries.
                .orElseThrow(IdempotencyRequestInProgressException::new);
        if (!record.requestFingerprint().equals(fingerprint)) {
            throw new IdempotencyKeyReusedException();
        }
        if (record.status() == IdempotencyRecord.Status.IN_PROGRESS) {
            throw new IdempotencyRequestInProgressException();
        }
        return new IdempotentResult<>(record.responseStatus(), fromJson(record.responseBody(), resultType), true);
    }

    /** SHA-256 of the request's canonical JSON (properties sorted), hex-encoded. */
    String fingerprint(Object request) {
        try {
            byte[] canonical = canonicalMapper.writeValueAsBytes(request);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Cannot fingerprint request", e);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize idempotent response", e);
        }
    }

    private <T> T fromJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json.getBytes(StandardCharsets.UTF_8), type);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot read stored idempotent response", e);
        }
    }
}

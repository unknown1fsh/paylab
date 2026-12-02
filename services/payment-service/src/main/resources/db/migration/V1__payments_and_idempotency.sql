-- Payment aggregate: one row per payment, one row per order line.
CREATE TABLE payments (
    id                 VARCHAR(36)  PRIMARY KEY,
    merchant_order_ref VARCHAR(64)  NOT NULL,
    currency           CHAR(3)      NOT NULL,
    total_minor        BIGINT       NOT NULL CHECK (total_minor > 0),
    status             VARCHAR(32)  NOT NULL CHECK (status IN (
                           'CREATED', 'THREEDS_PENDING', 'AUTH_UNKNOWN', 'AUTHORIZED', 'DECLINED', 'VOIDED',
                           'CAPTURED', 'PARTIALLY_REFUNDED', 'REFUNDED',
                           'CHARGEBACK_OPEN', 'CHARGEBACK_WON', 'CHARGEBACK_LOST')),
    version            BIGINT       NOT NULL CHECK (version >= 0),
    created_at         TIMESTAMPTZ  NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL
);

CREATE INDEX payments_merchant_order_ref_idx ON payments (merchant_order_ref);

CREATE TABLE payment_lines (
    id                  VARCHAR(35) PRIMARY KEY,
    payment_id          VARCHAR(36) NOT NULL REFERENCES payments (id),
    position            INT         NOT NULL CHECK (position >= 0),
    line_ref            VARCHAR(64) NOT NULL,
    seller_id           VARCHAR(64) NOT NULL,
    amount_minor        BIGINT      NOT NULL CHECK (amount_minor > 0),
    commission_category VARCHAR(32) NOT NULL,
    UNIQUE (payment_id, line_ref),
    UNIQUE (payment_id, position)
);

CREATE INDEX payment_lines_seller_idx ON payment_lines (seller_id);

-- Idempotency-Key storage. A row is claimed (IN_PROGRESS) in its own committed transaction so that
-- concurrent duplicates see it; it is completed in the same transaction as the business write, so a
-- stored response exists if and only if the effect exists. lock_token fences a stale-lock takeover.
CREATE TABLE idempotency_keys (
    scope               VARCHAR(64)  NOT NULL,
    idempotency_key     VARCHAR(255) NOT NULL,
    request_fingerprint CHAR(64)     NOT NULL,
    status              VARCHAR(16)  NOT NULL CHECK (status IN ('IN_PROGRESS', 'COMPLETED')),
    lock_token          UUID,
    locked_until        TIMESTAMPTZ,
    response_status     INT,
    response_body       JSONB,
    resource_id         VARCHAR(64),
    created_at          TIMESTAMPTZ  NOT NULL,
    completed_at        TIMESTAMPTZ,
    PRIMARY KEY (scope, idempotency_key),
    CHECK ((status = 'IN_PROGRESS' AND lock_token IS NOT NULL AND locked_until IS NOT NULL)
        OR (status = 'COMPLETED' AND response_status IS NOT NULL AND response_body IS NOT NULL))
);

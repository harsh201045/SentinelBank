-- Core Banking schema.
-- PII columns hold AES-256-GCM ciphertext, never plain values.
-- Even someone with full database access (a DBA, a stolen backup) can't read them without the key.

CREATE TABLE customers (
    id                BIGSERIAL    PRIMARY KEY,
    customer_number   VARCHAR(20)  NOT NULL UNIQUE,
    full_name         VARCHAR(120) NOT NULL,
    email             VARCHAR(160),
    aadhaar_encrypted TEXT         NOT NULL,
    pan_encrypted     TEXT         NOT NULL,
    -- "Blind index": HMAC-SHA256 of the PAN. Lets us look a customer up by PAN
    -- (and enforce uniqueness) without decrypting every row.
    pan_hash          VARCHAR(64)  NOT NULL UNIQUE,
    phone_encrypted   TEXT         NOT NULL,
    branch            VARCHAR(20)  NOT NULL,
    vip               BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_customers_branch ON customers (branch);

CREATE TABLE accounts (
    id             BIGSERIAL     PRIMARY KEY,
    account_number VARCHAR(20)   NOT NULL UNIQUE,
    customer_id    BIGINT        NOT NULL REFERENCES customers (id),
    type           VARCHAR(20)   NOT NULL,
    -- The database itself refuses a negative balance, even if the code has a bug
    balance        NUMERIC(19,2) NOT NULL CHECK (balance >= 0),
    branch         VARCHAR(20)   NOT NULL,
    status         VARCHAR(20)   NOT NULL,
    version        BIGINT        NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE INDEX idx_accounts_customer ON accounts (customer_id);

CREATE TABLE transfers (
    id              BIGSERIAL     PRIMARY KEY,
    reference       VARCHAR(40)   NOT NULL UNIQUE,
    idempotency_key VARCHAR(80)   NOT NULL,
    initiated_by    VARCHAR(80)   NOT NULL,
    from_account_id BIGINT        NOT NULL REFERENCES accounts (id),
    to_account_id   BIGINT        NOT NULL REFERENCES accounts (id),
    amount          NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    note            VARCHAR(140),
    status          VARCHAR(20)   NOT NULL,
    reviewed_by     VARCHAR(80),
    reviewed_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    completed_at    TIMESTAMPTZ,
    -- The same employee can't submit the same transfer twice (idempotency)
    CONSTRAINT uq_transfers_idempotency UNIQUE (initiated_by, idempotency_key),
    CONSTRAINT chk_transfers_different_accounts CHECK (from_account_id <> to_account_id),
    -- Maker-checker enforced by the database too: the reviewer is never the initiator
    CONSTRAINT chk_transfers_four_eyes CHECK (reviewed_by IS NULL OR reviewed_by <> initiated_by)
);

CREATE INDEX idx_transfers_status ON transfers (status);

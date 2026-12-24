-- Hash-chained audit log. Every entry's hash covers its own data AND the previous entry's hash,
-- so changing, removing or inserting an entry breaks the chain from that point on.

CREATE TABLE audit_entries (
    sequence       BIGINT      PRIMARY KEY CHECK (sequence > 0),
    -- Kafka may deliver an event twice. It is stored once.
    event_id       UUID        NOT NULL UNIQUE,
    source         TEXT        NOT NULL,
    occurred_at    TIMESTAMPTZ NOT NULL,
    recorded_at    TIMESTAMPTZ NOT NULL,
    correlation_id TEXT,
    client_ip      TEXT,
    actor          TEXT        NOT NULL,
    action         TEXT        NOT NULL,
    resource_type  TEXT,
    resource_id    TEXT,
    branch         TEXT,
    outcome        TEXT        NOT NULL,
    -- JSON kept as TEXT on purpose: JSONB would reorder it, and the hash needs the exact characters
    details        TEXT        NOT NULL,
    previous_hash  VARCHAR(64) NOT NULL,
    hash           VARCHAR(64) NOT NULL UNIQUE
);

CREATE INDEX idx_audit_actor       ON audit_entries (actor, sequence);
CREATE INDEX idx_audit_action      ON audit_entries (action, sequence);
CREATE INDEX idx_audit_resource    ON audit_entries (resource_id, sequence);
CREATE INDEX idx_audit_correlation ON audit_entries (correlation_id);
CREATE INDEX idx_audit_occurred    ON audit_entries (occurred_at);

-- The last entry of the chain. Locking this one row makes appends happen one at a time.
CREATE TABLE audit_chain_head (
    id       SMALLINT    PRIMARY KEY CHECK (id = 1),
    sequence BIGINT      NOT NULL,
    hash     VARCHAR(64) NOT NULL
);

INSERT INTO audit_chain_head (id, sequence, hash) VALUES (1, 0, repeat('0', 64));

-- Append-only: the database refuses to change or delete entries, even if the code has a bug.
-- A database administrator could remove this trigger. The hash chain is what exposes that.
CREATE FUNCTION reject_audit_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_entries is append-only: % is not allowed', TG_OP;
END;
$$;

CREATE TRIGGER audit_entries_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_entries
    FOR EACH STATEMENT EXECUTE FUNCTION reject_audit_change();

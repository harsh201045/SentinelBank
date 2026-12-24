-- What employees did recently: the raw material for the rules and the behavior baselines. Kept for 31 days.
-- The permanent record is in the audit service, not here.
CREATE TABLE activity_observations (
    event_id      UUID        PRIMARY KEY,   -- Kafka may deliver an event twice. It counts once.
    actor         TEXT        NOT NULL,
    action        TEXT        NOT NULL,
    outcome       TEXT        NOT NULL,
    resource_type TEXT,
    resource_id   TEXT,
    client_ip     TEXT,
    record_count  INTEGER     NOT NULL,      -- how many customer or account records were shown
    vip           BOOLEAN     NOT NULL,
    occurred_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_observations_actor ON activity_observations (actor, occurred_at);
CREATE INDEX idx_observations_age ON activity_observations (occurred_at);

CREATE TABLE incidents (
    id          BIGSERIAL   PRIMARY KEY,
    actor       TEXT        NOT NULL,
    status      VARCHAR(20) NOT NULL,
    severity    VARCHAR(20) NOT NULL,
    peak_score  INTEGER     NOT NULL,
    opened_at   TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    verdict     VARCHAR(20),
    note        TEXT,
    resolved_by TEXT,
    resolved_at TIMESTAMPTZ,
    -- Nobody closes an incident about themselves, even if the code has a bug
    CONSTRAINT chk_incident_not_self CHECK (resolved_by IS NULL OR resolved_by <> actor)
);
-- At most one open incident per employee: new signals are added to it
CREATE UNIQUE INDEX uq_open_incident ON incidents (actor) WHERE status = 'OPEN';

-- Every time a rule fires. The risk score is calculated from these, so it can always be explained.
CREATE TABLE risk_signals (
    id          BIGSERIAL   PRIMARY KEY,
    event_id    UUID        NOT NULL,
    actor       TEXT        NOT NULL,
    rule        VARCHAR(40) NOT NULL,
    points      INTEGER     NOT NULL,
    description TEXT        NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    incident_id BIGINT      REFERENCES incidents (id),
    UNIQUE (event_id, rule)
);
CREATE INDEX idx_signals_actor ON risk_signals (actor, occurred_at);
CREATE INDEX idx_signals_incident ON risk_signals (incident_id);

-- After a human has reviewed an employee, the score starts again from zero at this moment
CREATE TABLE risk_resets (
    actor    TEXT        PRIMARY KEY,
    reset_at TIMESTAMPTZ NOT NULL
);

-- The official blocklist. Redis only holds a copy for the gateway.
CREATE TABLE blocked_users (
    actor      TEXT        PRIMARY KEY,
    blocked_by TEXT        NOT NULL,
    reason     TEXT        NOT NULL,
    blocked_at TIMESTAMPTZ NOT NULL
);

-- Events waiting to be sent to Kafka (see messaging-common)
CREATE TABLE outbox (
    id         BIGSERIAL   PRIMARY KEY,
    topic      TEXT        NOT NULL,
    event_key  TEXT        NOT NULL,
    payload    TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

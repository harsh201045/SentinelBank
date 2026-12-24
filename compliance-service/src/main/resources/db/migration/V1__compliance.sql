-- When each employee was last active, from the activity events
CREATE TABLE employee_activity (
    employee       TEXT        PRIMARY KEY,
    last_active_at TIMESTAMPTZ NOT NULL
);

-- We can't call anyone inactive for 90 days before we have watched for 90 days
CREATE TABLE monitoring (
    id         SMALLINT    PRIMARY KEY CHECK (id = 1),
    started_at TIMESTAMPTZ NOT NULL
);
INSERT INTO monitoring (id, started_at) VALUES (1, now());

-- Every role change made through Access Governance, for the report
CREATE TABLE role_changes (
    event_id    UUID        PRIMARY KEY,   -- Kafka may deliver an event twice. It counts once.
    employee    TEXT        NOT NULL,
    role        VARCHAR(40) NOT NULL,
    type        VARCHAR(10) NOT NULL,      -- GRANTED, REVOKED
    decided_by  TEXT        NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_role_changes_time ON role_changes (occurred_at);

-- Roles we know the origin of: approved, or already there at the first check.
-- A role in Keycloak that isn't in this table was given to someone without an approval.
CREATE TABLE known_roles (
    employee TEXT        NOT NULL,
    role     VARCHAR(40) NOT NULL,
    since    TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (employee, role)
);

CREATE TABLE check_runs (
    id                BIGSERIAL   PRIMARY KEY,
    started_by        TEXT        NOT NULL,
    finished_at       TIMESTAMPTZ NOT NULL,
    employees_checked INTEGER     NOT NULL,
    new_violations    INTEGER     NOT NULL,
    resolved          INTEGER     NOT NULL,
    open_violations   INTEGER     NOT NULL
);

CREATE TABLE violations (
    id          BIGSERIAL   PRIMARY KEY,
    rule        VARCHAR(40) NOT NULL,
    severity    VARCHAR(10) NOT NULL,
    employee    TEXT        NOT NULL,
    subject     TEXT        NOT NULL,      -- tells two violations of the same rule apart, e.g. the role
    description TEXT        NOT NULL,
    found_at    TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ                -- set by the first check that no longer finds it
);
CREATE UNIQUE INDEX uq_open_violation ON violations (rule, employee, subject) WHERE resolved_at IS NULL;
CREATE INDEX idx_violations_found ON violations (found_at);

-- Events waiting to be sent to Kafka (see messaging-common)
CREATE TABLE outbox (
    id         BIGSERIAL   PRIMARY KEY,
    topic      TEXT        NOT NULL,
    event_key  TEXT        NOT NULL,
    payload    TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

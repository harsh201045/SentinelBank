-- Who asked for which role, and who decided. Keycloak holds the roles themselves.
CREATE TABLE access_requests (
    id            BIGSERIAL   PRIMARY KEY,
    employee      TEXT        NOT NULL,
    role          VARCHAR(40) NOT NULL,
    reason        TEXT        NOT NULL,
    branches      TEXT        NOT NULL,      -- comma-separated, from the employee's token at the time
    status        VARCHAR(20) NOT NULL,
    requested_at  TIMESTAMPTZ NOT NULL,
    decided_by    TEXT,
    decision_note TEXT,
    decided_at    TIMESTAMPTZ,
    -- Four eyes, enforced by the database too: nobody decides about their own request
    CONSTRAINT chk_request_four_eyes CHECK (decided_by IS NULL OR decided_by <> employee)
);
CREATE UNIQUE INDEX uq_pending_request ON access_requests (employee, role) WHERE status = 'PENDING';
CREATE INDEX idx_requests_employee ON access_requests (employee, id);

-- Quarterly access reviews: every role of every employee must be confirmed or removed
CREATE TABLE access_reviews (
    id         BIGSERIAL   PRIMARY KEY,
    name       VARCHAR(20) NOT NULL UNIQUE,  -- e.g. 2027-Q1: a quarter is reviewed once
    started_by TEXT        NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    due_at     TIMESTAMPTZ NOT NULL
);

CREATE TABLE review_items (
    id             BIGSERIAL   PRIMARY KEY,
    review_id      BIGINT      NOT NULL REFERENCES access_reviews (id),
    employee       TEXT        NOT NULL,
    role           VARCHAR(40) NOT NULL,
    branches       TEXT        NOT NULL,
    conflicts_with TEXT        NOT NULL,     -- other roles of this employee that break separation of duties
    decision       VARCHAR(20),
    note           TEXT,
    decided_by     TEXT,
    decided_at     TIMESTAMPTZ,
    UNIQUE (review_id, employee, role),
    CONSTRAINT chk_review_four_eyes CHECK (decided_by IS NULL OR decided_by <> employee)
);

-- Decided role changes on their way to Keycloak. Saved together with the decision, so a role
-- is never given without a record, and a decision is never forgotten because Keycloak was down.
CREATE TABLE role_changes (
    id         BIGSERIAL   PRIMARY KEY,
    employee   TEXT        NOT NULL,
    role       VARCHAR(40) NOT NULL,
    type       VARCHAR(10) NOT NULL,         -- GRANT, REVOKE
    status     VARCHAR(10) NOT NULL,         -- PENDING, DONE, FAILED
    request_id BIGINT      REFERENCES access_requests (id),
    item_id    BIGINT      REFERENCES review_items (id),
    decided_by TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    applied_at TIMESTAMPTZ
);
CREATE INDEX idx_role_changes_pending ON role_changes (id) WHERE status = 'PENDING';

-- Events waiting to be sent to Kafka (see messaging-common)
CREATE TABLE outbox (
    id         BIGSERIAL   PRIMARY KEY,
    topic      TEXT        NOT NULL,
    event_key  TEXT        NOT NULL,
    payload    TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

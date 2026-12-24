-- Activity events waiting to be sent to Kafka ("transactional outbox" pattern).
-- An event is saved in the same transaction as the banking change it describes, so
-- either both happen or neither does. Rows are deleted once Kafka has confirmed them.

CREATE TABLE activity_outbox (
    id         BIGSERIAL   PRIMARY KEY,
    event_key  TEXT        NOT NULL,
    payload    TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

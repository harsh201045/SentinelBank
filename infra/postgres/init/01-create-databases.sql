-- Runs once, the first time the Postgres container starts with an empty volume.
-- Each microservice owns its own database ("database per service" pattern):
-- no service can read another service's tables directly.

CREATE DATABASE access_db;      -- Access Governance Service: roles, access requests, reviews
CREATE DATABASE banking_db;     -- Core Banking (mock): customers, accounts, transfers
CREATE DATABASE audit_db;       -- Audit Service: hash-chained audit log
CREATE DATABASE threat_db;      -- Threat Detection Service: incidents, baselines
CREATE DATABASE compliance_db;  -- Compliance Service: rule results, reports
CREATE DATABASE keycloak_db;    -- Keycloak identity server

# 🛡️ SentinelBank

**Security governance and insider threat detection platform for banks.**

SentinelBank watches everything employees do inside a bank's systems. It controls who can access what,
keeps tamper-proof audit logs, detects suspicious behavior in real time with rules and AI, and generates
compliance reports for auditors.

## Architecture

```
Web Portal ──► API Gateway ──► Microservices ──► Kafka ──► Audit / Threat Detection / Alerts
              │                 │
           Eureka       PostgreSQL · Redis · Elasticsearch
```

| Component | Port | Status |
|---|---|---|
| Web Portal (React) | 3000 | ✅ One portal for tellers, managers, analysts, auditors and admins |
| API Gateway | 8080 | ✅ JWT validation, role-based routes, Redis rate limiting, correlation IDs |
| Discovery Server (Eureka) | 8761 | ✅ |
| Access Governance Service | 8081 | ✅ Role requests, approvals, separation of duties, quarterly access reviews |
| Core Banking Service (mock) | 8082 | ✅ Customers, accounts, transfers. Encrypted PII, branch-based access, maker-checker |
| Audit Service | 8083 | ✅ Tamper-evident hash-chained log, search, chain verification |
| Threat Detection Service | 8084 | ✅ Rules, behavior baselines, risk scores, incidents, automatic blocking |
| Compliance Service | 8085 | ✅ Daily checks against Keycloak, violations, PDF reports |
| Alert Service | 8086 | ✅ Email, Slack and live alerts over WebSocket |
| AI Service | 8087 | ✅ Incident summaries, plain-English log search, risk explanations (Groq, free) |
| Keycloak | 8180 | ✅ `sentinelbank` realm, roles, branches, brute-force protection |
| PostgreSQL | 5433 | ✅ One database per service (5433 on the host, so it doesn't clash with a local PostgreSQL) |
| Redis | 6379 | ✅ Password protected |
| Kafka (KRaft) | 9092 | ✅ |
| Elasticsearch | 9200 | ✅ Searchable copy of the activity events. Password protected |
| Kafka UI | 8090 | ✅ |
| Prometheus | 9090 | ✅ Metrics and warnings about the platform itself |
| Grafana | 3001 | ✅ Dashboard "SentinelBank" |
| Zipkin | 9411 | ✅ Request traces |
| Mailpit | 8025 | ✅ Catches all emails locally |

## Tech Stack

React 19 · TypeScript · Vite · Java 21 · Spring Boot 4.2 · Spring Cloud 2026.0 (Gateway, Eureka) · Spring Data JPA · Flyway · Kafka · PostgreSQL · Redis · Elasticsearch · Keycloak · Groq API · OpenPDF · WebSocket · Prometheus · Grafana · Zipkin · Docker · Testcontainers

## Modules

| Module | What it is |
|---|---|
| `security-common` | Shared library: bank roles and Keycloak token parsing, used by the gateway and every service |
| `event-common` | Shared library: the Kafka event format and topic names |
| `web-common` | Shared library for servlet services: correlation IDs in logs, JSON errors |
| `messaging-common` | Shared library: transactional outbox, event parsing, dead letters |
| `keycloak-common` | Shared library: reads employees and changes roles through Keycloak's admin API |
| `observability-common` | Shared library: the same metrics and tracing settings for every service |
| `discovery-server` | Eureka service registry |
| `api-gateway` | Single entry point (reactive) |
| `core-banking-service` | Mock core banking system (servlet + JPA) |
| `audit-service` | Kafka consumer that stores every event in the hash chain (servlet + JDBC) |
| `threat-detection-service` | Kafka consumer that scores behavior and blocks dangerous users (servlet + JDBC + Redis) |
| `access-governance-service` | Decides who gets which role and changes it in Keycloak (servlet + JDBC) |
| `ai-service` | Explains incidents and answers questions about the log (servlet + Elasticsearch, no database) |
| `compliance-service` | Compares the roles in Keycloak with the rules and writes reports (servlet + JDBC) |
| `web-portal` | The frontend (React + TypeScript). Built with npm, not with Maven |
| `alert-service` | Kafka consumer that notifies the security team (servlet + WebSocket, no database) |

## Run Locally

**Requirements:** Java 21, Docker Desktop, Node.js 20.19 or newer

```bash
# 1. Create your local secrets file (git-ignored)
cp .env.example .env        # then change the passwords and generate the keys

# 2. Start the infrastructure
docker compose up -d

# 3. Build everything
./mvnw clean verify         # Windows: mvnw.cmd clean verify

# 4. Start the services (in separate terminals, or run them from IntelliJ)
java -jar discovery-server/target/discovery-server-0.1.0-SNAPSHOT.jar
java -jar api-gateway/target/api-gateway-0.1.0-SNAPSHOT.jar
java -jar core-banking-service/target/core-banking-service-0.1.0-SNAPSHOT.jar
java -jar audit-service/target/audit-service-0.1.0-SNAPSHOT.jar
java -jar threat-detection-service/target/threat-detection-service-0.1.0-SNAPSHOT.jar
java -jar access-governance-service/target/access-governance-service-0.1.0-SNAPSHOT.jar
java -jar ai-service/target/ai-service-0.1.0-SNAPSHOT.jar
java -jar compliance-service/target/compliance-service-0.1.0-SNAPSHOT.jar
java -jar alert-service/target/alert-service-0.1.0-SNAPSHOT.jar

# 5. Start the web portal, then open http://localhost:3000
cd web-portal
npm install                 # only the first time
npm run dev
```

**On Windows, one script does steps 2 to 5** and opens the portal. It also builds what is missing and updates Keycloak if needed:

```powershell
.\start.cmd                     # or double-click it
.\start.cmd -Monitoring         # also Grafana, Prometheus and Zipkin
.\start.cmd -Skip ai-service    # leaves services out, to save memory
.\start.cmd -Build              # after changing Java code (run stop.cmd first)
.\stop.cmd                      # stops everything, keeps all data
```

The services then run in the background. Their output is in the `logs` folder.

**Upgrading from an earlier phase?** Add the new values from `.env.example` to your `.env`, run `docker compose up -d`,
and then once `bash infra/keycloak/upgrade-realm.sh`. It adds the new role and the two service accounts to your existing
Keycloak realm without deleting anything.

**The AI Service needs a free Groq key:** create one at https://console.groq.com/keys (no credit card) and put it into
`.env` as `GROQ_API_KEY`. Without it, everything else works and AI requests return 503. The free plan allows 10 requests
per minute and 100 per day (December 2026). It also allows 8,000 tokens per minute, which is
about three log questions. After that, AI requests return 503 until the minute is over. To try another provider with an OpenAI-style API, set `AI_BASE_URL`,
`AI_MODEL` and `AI_API_KEY`. The model must support strict JSON schemas.

**Not enough memory for everything?** Prometheus, Grafana, Zipkin, Kafka UI and Elasticsearch (only used by the AI
Service) can be left out, e.g. `docker compose stop grafana prometheus zipkin`.

> Tests use **Testcontainers**: Docker must be running for `mvnw verify`.

Then open:
- **Web portal: http://localhost:3000** (users below)
- Eureka dashboard: http://localhost:8761
- Kafka UI: http://localhost:8090
- Keycloak admin console: http://localhost:8180 (credentials in your `.env`)
- Gateway health: http://localhost:8080/actuator/health
- Dashboard: http://localhost:3001 (user `admin`, password in your `.env`)
- Emails: http://localhost:8025
- Request traces: http://localhost:9411
- Metrics and platform warnings: http://localhost:9090

## Try the Security

Test users (all with the **dev-only** password `Sentinel@Dev2026`):

| User | Roles | Branch |
|---|---|---|
| `ravi.teller` | TELLER | MUMBAI |
| `anita.loans` | LOAN_OFFICER | PUNE |
| `priya.manager` | BRANCH_MANAGER | MUMBAI |
| `sam.analyst` | SECURITY_ANALYST | |
| `neha.auditor` | AUDITOR | |
| `arjun.admin` | ADMIN | |

```bash
# 1. Get a token (dev-only client; uses the password grant, never allowed in production)
curl -X POST http://localhost:8180/realms/sentinelbank/protocol/openid-connect/token \
  -d grant_type=password -d client_id=sentinel-dev \
  -d username=ravi.teller -d password=Sentinel@Dev2026

# 2. Call the gateway with it
curl -H "Authorization: Bearer <access_token>" http://localhost:8080/api/banking/accounts
```

Who can reach what at the gateway:

| Route | Allowed roles |
|---|---|
| `/api/banking/**` | TELLER, LOAN_OFFICER, BRANCH_MANAGER |
| `/api/access/**` | EMPLOYEE |
| `/api/audit/**` | AUDITOR, SECURITY_ANALYST, ADMIN |
| `/api/threats/**` | SECURITY_ANALYST, ADMIN |
| `/api/compliance/**` | AUDITOR, ADMIN |
| `/api/alerts/**` | SECURITY_ANALYST, ADMIN |
| `/api/ai/**` | SECURITY_ANALYST, AUDITOR, ADMIN |
| anything else | **nobody** (deny by default) |

### Web Portal

Sign in at http://localhost:3000 with one of the test users. Everyone sees only the pages of their role:

| Page | Who | What |
|---|---|---|
| Home | Everyone | What is waiting for a decision, and what one can do. New employees see their first three steps |
| Security desk, Incidents, Live alerts | Analyst, admin | Risk scores, evidence, blocking, decisions. New alerts pop up on every page |
| Activity log, Ask the log | Auditor, analyst, admin | Search the audit log, or ask the AI. Auditors and admins can check it for tampering |
| Compliance | Auditor, admin | Broken rules, why they matter, how to fix them, and the PDF report |
| Customers, Transfers | Teller, manager (customers: loan officer too) | Masked data, transfers in three steps, approvals, tracking a transfer |
| My access, Role requests, Access reviews | Everyone / manager, admin / plus auditor | Request, approve and review roles |
| Help | Everyone | What the words mean, and what is recorded about me |

It is made for people who don't know the system:
- **Ctrl+K** opens a search for tasks ("send money", "report"). It also opens a customer by number, or an employee's risk by username.
- **"How does this work?"** on every page explains it in three steps.
- **Plain words instead of codes.** All of them are in `web-portal/src/plain.ts`. New actions, rules and roles should be added there.
- **Light and dark.** It follows the computer until somebody chooses. It also works on a phone.

The sign-in pages belong to Keycloak. Their look and texts are in `infra/keycloak-theme`. Changes there show after reloading the page.
If your Keycloak realm is older than this theme, run `bash infra/keycloak/upgrade-realm.sh` once.


`npm test` runs the tests. `npm run build` and `npm run preview` show the finished version with its security headers.
Other addresses: `VITE_KEYCLOAK_URL` and `GATEWAY_URL`. The port must stay 3000, because Keycloak only accepts that address.

### Core Banking API

Demo data: Mumbai customers `C1001`–`C1004` (C1003 is VIP), Pune customers `C2001`–`C2002` (C2002 is VIP).

| Endpoint | Who | What |
|---|---|---|
| `GET /api/banking/customers` | Teller, loan officer, manager | Own-branch customers, masked, max 50 per page |
| `GET /api/banking/customers/{C1001}` | Same | One customer + accounts, masked |
| `GET /api/banking/customers/search?pan=...` | Same | Find by PAN through the blind index |
| `POST /api/banking/customers/{C1001}/pii-access` | Manager | Unmasked PII. Body: `{"reason": "..."}` (10+ characters) |
| `GET /api/banking/accounts/{SB10010001}` | Teller, loan officer, manager | Balance |
| `POST /api/banking/transfers` | Teller, manager | Needs an `Idempotency-Key` header. Above ₹2,00,000 it waits for approval |
| `GET /api/banking/transfers/pending` | Manager | Transfers waiting for approval in my branch |
| `POST /api/banking/transfers/{ref}/approve` | Manager (not the initiator) | Executes the transfer |
| `POST /api/banking/transfers/{ref}/reject` | Manager | Body: `{"reason": "..."}` |

```bash
# A transfer (send the same Idempotency-Key again: no second transfer happens)
curl -X POST http://localhost:8080/api/banking/transfers \
  -H "Authorization: Bearer <token>" -H "Content-Type: application/json" \
  -H "Idempotency-Key: 7f3c2a10-demo-0001" \
  -d '{"fromAccount":"SB10010001","toAccount":"SB20010001","amount":5000}'
```

### Access Governance API

| Endpoint | Who | What |
|---|---|---|
| `GET /api/access/roles` | Every employee | Roles that can be requested (never ADMIN) |
| `POST /api/access/requests` | Every employee | Body: `{"role": "LOAN_APPROVER", "reason": "..."}` |
| `GET /api/access/requests/mine` | Every employee | My requests |
| `GET /api/access/requests/pending` | Manager, admin | Requests waiting for **my** decision |
| `POST /api/access/requests/{id}/approve` | Manager, admin | Adds the role in Keycloak. The employee has it with their next token |
| `POST /api/access/requests/{id}/reject` | Manager, admin | Body: `{"reason": "..."}` |
| `GET /api/access/reviews` | Manager, admin, auditor | Quarterly reviews with their progress |
| `POST /api/access/reviews` | Admin | Starts this quarter's review now (otherwise it starts by itself at 6:00) |
| `GET /api/access/reviews/{id}/items` | Manager, admin, auditor | Every role of every employee. Managers see only what they decide |
| `POST /api/access/reviews/items/{id}` | Manager, admin | Body: `{"decision": "KEEP" or "REVOKE", "note": "..."}` |

A manager decides about TELLER, LOAN_OFFICER and LOAN_APPROVER in their own branch. All other roles need an admin.

**See separation of duties work:** as `anita.loans` (a LOAN_OFFICER), request `LOAN_APPROVER`. The answer is
`422 separation_of_duties`, because whoever creates loans must not approve them.

### Audit API

| Endpoint | Who | What |
|---|---|---|
| `GET /api/audit/logs` | Auditor, analyst, admin | Newest first. Filters: `actor`, `action`, `outcome`, `resourceId`, `branch`, `correlationId`, `from`, `to`, `page`, `size` (max 100) |
| `GET /api/audit/logs/{sequence}` | Same | One entry |
| `GET /api/audit/verify` | Auditor, admin | Recalculates every hash and reports the first broken entry |

**See tampering get caught** (local only: this breaks your local audit log for good):

```bash
# Play a malicious database admin: switch off the protection and edit entry 1
docker exec -i sb-postgres sh -c 'psql -U $POSTGRES_USER -d audit_db' <<'SQL'
ALTER TABLE audit_entries DISABLE TRIGGER audit_entries_append_only;
UPDATE audit_entries SET actor = 'someone.else' WHERE sequence = 1;
ALTER TABLE audit_entries ENABLE TRIGGER audit_entries_append_only;
SQL

# As neha.auditor: {"valid":false, ... "problem":"ENTRY_MODIFIED","brokenAtSequence":1 ...}
curl -H "Authorization: Bearer <token>" http://localhost:8080/api/audit/verify
```

### Threat Detection API

For security analysts and admins. Nobody can decide about their own case.

| Endpoint | What |
|---|---|
| `GET /api/threats/employees` | Everyone with a current risk score, highest first, with the reasons |
| `GET /api/threats/employees/{username}` | One employee's score and reasons |
| `GET /api/threats/incidents` | Newest first. Filters: `status` (OPEN, RESOLVED), `employee`, `page`, `size` |
| `GET /api/threats/incidents/{id}` | One incident with its evidence |
| `POST /api/threats/incidents/{id}/resolve` | Body: `{"verdict": "FALSE_POSITIVE" or "CONFIRMED_THREAT", "note": "..."}`. A false positive also unblocks |
| `GET /api/threats/blocked` | Who is blocked, since when and why |
| `POST /api/threats/employees/{username}/block` and `/unblock` | Manual decision. Body: `{"reason": "..."}` |

| Rule | Points | Fires when an employee... |
|---|---|---|
| `BULK_ACCESS` / `MASS_DOWNLOAD` | 45 + 45 | views 200 / 1000 customer records within 10 minutes |
| `SEPARATION_OF_DUTIES` | 40 | tries to approve their own transfer |
| `ACCESS_PROBING` | 35 | is refused access 5 times within 10 minutes |
| `PII_REVEAL_SPIKE` | 35 | reveals unmasked personal data 5 times within an hour |
| `VIP_SNOOPING` | 30 | looks at 3 different VIP customers within an hour |
| `UNUSUAL_VOLUME` | 25 | views 3 times more records than on their usual day |
| `ODD_HOURS` | 20 | is active outside 07:00-21:00 Indian time |
| `RATE_LIMITED` | 15 | sends requests faster than a person can |
| `NEW_IP_ADDRESS` | 15 | works from an address never seen for them |

A score of 50 opens an incident. Above 80 the employee is blocked.

**See an insider get blocked** (`$TOKEN` is a token of `ravi.teller`):

```bash
# 1. Scrape the customer list with a script. The gateway slows it down (429), but over 200 records get through
seq 300 | xargs -P 3 -I{} curl -s -o /dev/null -w '%{http_code} ' -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/banking/customers

# 2. Try to look into another branch
for i in $(seq 5); do sleep 0.2; curl -s -o /dev/null -w '%{http_code} ' -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/banking/customers/C2001; done

# 3. A second later, even normal work is refused: "access_suspended"
sleep 1; curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/banking/customers/C1001
```

Then, as `sam.analyst`, read the incident and resolve it.

### AI API

| Endpoint | Who | What |
|---|---|---|
| `POST /api/ai/logs/ask` | Analyst, auditor, admin | Body: `{"question": "Who accessed VIP accounts after 10 PM this week?"}` |
| `GET /api/ai/incidents/{id}/summary` | Analyst, admin | What happened, and what to check next. Written when the incident opens |
| `POST /api/ai/employees/{username}/explain-risk` | Analyst, admin | Why this employee has their current risk score |

An answer to a question contains the text, the filters the AI chose and the matching events, so it can be checked.
Use usernames in questions (`ravi.teller`, not "Ravi").

### Compliance API

| Endpoint | Who | What |
|---|---|---|
| `GET /api/compliance/violations` | Auditor, admin | Newest first. Filters: `status` (OPEN, RESOLVED), `employee`, `page`, `size` |
| `GET /api/compliance/checks` | Auditor, admin | The last 50 checks |
| `POST /api/compliance/checks` | Admin | Checks now (otherwise every day at 7:00) |
| `GET /api/compliance/report?from=2026-12-01&to=2026-12-31` | Auditor, admin | PDF: violations, role changes, and on how many days the check really ran |

| Rule | Severity | Finds |
|---|---|---|
| `SEPARATION_OF_DUTIES` | HIGH | two roles one person must not have together |
| `ROLE_WITHOUT_APPROVAL` | HIGH | a role given directly in Keycloak instead of through an approved request |
| `EXCESS_ACCESS` | MEDIUM | more than 2 roles |
| `INACTIVE_USER` | MEDIUM | an account with access that nobody used for 90 days |

**See a bypass get caught:** start a check as `arjun.admin`. Then open the Keycloak admin console and give `anita.loans`
the role LOAN_APPROVER. The next check finds two violations, and two emails arrive in Mailpit.

### Live alerts

`ws://localhost:8080/api/alerts/live`, for analysts and admins. A new viewer first gets the latest 50 alerts. In a browser:

```js
const socket = new WebSocket("ws://localhost:8080/api/alerts/live", ["sentinelbank.alerts.v1", "bearer." + accessToken]);
socket.onmessage = message => console.log(JSON.parse(message.data));
// Closed with code 4401 when the token expires: connect again with a new one
```

Only pages from `http://localhost:3000` may connect (`LIVE_ALERT_ORIGINS`). For Slack messages, set `SLACK_WEBHOOK_URL`.

> The realm is imported from `infra/keycloak/sentinelbank-realm.json` only on Keycloak's **first** start.
> After changing that file, change the running realm in the admin console too, or start over with
> `docker compose down -v` (this deletes all local data).

## Security Decisions So Far

**Identity (Keycloak)**
- **The sign-in page doesn't say who exists.** A wrong name, a wrong password and a locked account get the same answer.
- **Only the look is ours.** The theme replaces the frame and the texts. The forms come from Keycloak, so its security updates keep working.
- **Short-lived tokens.** Access tokens expire after 5 minutes, which limits the damage if one leaks.
- **Brute-force protection.** Accounts lock temporarily after 5 failed logins, and the error message stays the same, so attackers can't tell.
- **Strong password policy.** 12+ characters, mixed case, digit, symbol, not the username, and the last 5 can't be reused.
- **Refresh token rotation.** Each refresh token works once.
- **PKCE for the browser app.** The password grant exists only on a dev-only client.
- **Login and admin events recorded.** These will feed the audit trail.

**Gateway**
- **Full JWT validation.** Signature, issuer, expiry and **audience** (`sentinelbank-api`). A valid token issued for some other app is still rejected.
- **Deny by default.** A route not listed in the security rules is closed, even to admins.
- **Defense in depth.** The gateway does coarse role checks, and every service will check again.
- **Stateless.** No server sessions and no cookies, so CSRF doesn't apply.
- **Per-user rate limiting in Redis.** Token bucket with 10 req/s and bursts of 20. It works across many gateway instances.
- **Generic error bodies.** 401/403 responses never reveal *why* a token failed.
- **Every request is logged with its user and correlation ID**, including rejected ones. 401/403/429 are logged at WARN.
- **Log injection protection.** Client-supplied correlation IDs are validated and replaced if unsafe.
- **Gateway management endpoint hidden.** Routes can't be changed at runtime from outside.

**Web Portal**
- **Tokens stay in memory**, never in `localStorage`, where injected code could read them.
- **The roles only decide what is shown.** The gateway and the services enforce them.
- **One address for everything.** The portal passes `/api` on to the gateway, so the gateway needs no CORS exceptions.
- **Nothing reloads by itself.** Every look at a customer is recorded and counts for the risk score, so background requests would make honest employees look suspicious.
- **The start page is never recorded.** It doesn't ask for customers or the audit log, so nobody gets a risk score for looking at it.
- **Nothing moves by accident.** Transfers and approvals show the accounts and the amount in words before the last click.
- **A double click moves money once.** After a lost connection, a transfer is sent again with the same idempotency key.
- **Unmasked data hides itself** after one minute.
- **AI answers are shown as plain text** and are marked as written by AI.
- **Strict Content Security Policy.** No scripts, fonts or styles from other websites.

**Core Banking (data protection)**
- **PII encrypted at rest with AES-256-GCM.** Aadhaar, PAN and phone are unreadable in the database, in backups and to DBAs. GCM also detects tampering.
- **A random IV for every value.** The same Aadhaar encrypts differently each time, so rows can't be compared.
- **Versioned ciphertext (`v1:`).** Ready for key rotation.
- **Blind index for search.** `HMAC-SHA256(secret, PAN)` allows lookup and uniqueness without decrypting. It uses its own key, separate from the encryption key.
- **Masking by default.** APIs return `XXXX-XXXX-5634`. Entities are never serialized directly, and `toString()` never prints PII.
- **Break-glass PII access.** Managers only, own branch only, a written reason is required, and every reveal is logged at WARN.
- **Keys fail fast.** The service refuses to start if a key is missing, malformed or not 256 bits.

**Core Banking (access control)**
- **Zero trust.** The service validates the JWT again and doesn't rely on the gateway.
- **Three layers of authorization.** URL rules, `@PreAuthorize` per action, and **ABAC** per record (only your own branch's customers and accounts).
- **Bulk-scraping limit.** At most 50 records per page, and every list call records how many records were viewed.
- **Every access denial is recorded**, because probing other branches is a threat signal.

**Core Banking (money movement)**
- **Idempotency keys.** A retried request never moves money twice, even if two copies arrive at the same instant (enforced by a DB unique constraint).
- **Maker-checker (four-eyes).** Transfers above ₹2,00,000 need a *different* manager to approve. This is enforced in code **and** by a DB `CHECK` constraint.
- **Row locking in a fixed order.** `SELECT ... FOR UPDATE` on both accounts, always in ID order, so there are no lost updates and no deadlocks.
- **Transfer row lock on approval.** Two managers clicking "approve" at the same time can't execute it twice.
- **The database enforces the invariants too.** Balance can't go negative and amount must be positive, even if the code has a bug.
- **Public references (`TRF-<uuid>`).** Internal IDs are never exposed, so they can't be guessed.

**Activity events (Kafka)**
- **Transactional outbox.** An event is saved in the same database transaction as the banking change, then sent to Kafka. A Kafka outage or a crash can't lose it.
- **Fail closed.** If the event can't be saved, the employee doesn't get the data.
- **Denied actions keep their evidence.** Their event has its own transaction, so it survives the rollback.
- **At-least-once delivery, stored once.** The audit service recognizes repeated events by `eventId`.
- **The gateway reports what it blocks.** 403 and 429 (once per employee per minute) never reach a service, so the gateway publishes them itself. It has no outbox, so this part is best effort: if Kafka is down, they are only in its log. 401s are only logged, because anonymous callers could flood the audit log.
- **Real client IP.** The gateway overwrites `X-Client-Ip`, so employees can't fake it.

**Audit log**
- **Hash chain.** Each entry's hash covers its data and the previous entry's hash. An edit, a deletion or an insertion breaks the chain.
- **HMAC-SHA256 with a secret key, not plain SHA-256.** Otherwise someone with database access could edit an entry and recalculate every hash after it.
- **Append-only table.** A database trigger rejects `UPDATE`, `DELETE` and `TRUNCATE`.
- **Checkpoints.** A chain alone can't show that its *newest* entries were cut off. Auditors keep `headSequence` and `headHash` from a verification and pass them to the next one as `checkpointSequence` and `checkpointHash`.
- **Nothing is skipped silently.** Database down: retry until it works. Unreadable message: moved to `user-activity-dlt` and logged as an error.
- **The watchers are watched.** Every search, view and verification is itself an audit entry.

**Threat detection**
- **No single rule blocks anyone.** It takes several signs, or one that keeps repeating. That keeps false alarms from stopping honest work.
- **Every score can be explained.** It is calculated from the signals that fired, each with a plain-English reason, and is never stored as a bare number.
- **Scores fade.** A signal counts half after 4 hours and is gone after 24.
- **Baselines need history.** "Unusual" is only judged after 5 active days, so new employees aren't flagged for being new.
- **A block works on the next request**, even though the token stays valid for up to 5 minutes: the gateway checks the blocklist every time.
- **PostgreSQL holds the blocklist, Redis a copy.** If Redis loses its data, the copy is repaired within 30 seconds.
- **If Redis is down**, the gateway keeps blocking the employees it last saw blocked and lets the others work. Stopping the whole bank would be worse.
- **Four eyes.** Analysts can't clear themselves (enforced in code **and** by a DB `CHECK` constraint). Every decision needs a written note and is in the audit log.
- **Known limit:** the block is at the gateway. In production, services must not be reachable except through it.

**Access governance**
- **Separation of duties is checked twice**, when the role is requested and when it is approved, against the roles in Keycloak at that moment and not those in the token.
- **Four eyes.** Nobody decides about their own role, not even an admin (enforced in code **and** by a DB `CHECK` constraint). An attempt counts as a threat signal.
- **Record first, then change.** The decision and the role change are saved in one transaction, then Keycloak is called. No role is given without a record, and if Keycloak is down, the change is retried until it works.
- **Own service account.** It can read users and change their roles, and has no access to clients or realm settings. Keycloak has no smaller permission for this, so its secret must be protected like an admin password.
- **Reviews catch what bypassed us.** They list the real roles in Keycloak, and mark combinations that break separation of duties.
- **Known limit:** a removed role stays in the employee's current token for up to 5 minutes. To stop someone at once, block them in threat detection.

**AI**
- **The AI only advises.** It blocks nobody and changes nothing. Scores and blocks come from the rules.
- **Identifiers don't leave the bank.** Usernames, customer and account numbers, IP addresses, PAN, Aadhaar and phone numbers are replaced by placeholders (`EMPLOYEE_1`) before a request and put back into the answer. They are recognized by their shape, so a plain name typed into a question is still sent. Free-text reasons are never sent for a log question.
- **The AI never writes a database query.** It fills in a fixed set of filters, and our code builds the Elasticsearch query. A manipulated question can only filter differently.
- **Numbers come from Elasticsearch**, not from the AI.
- **Log text can't give orders.** The AI has no tools, so an instruction hidden in a log entry can at worst cause a wrong text.
- **Every question is audited** before the answer is shown. If it can't be recorded, it isn't answered.
- **Elasticsearch is only a copy.** The evidence is still the hash chain in the audit service. The copy starts with what Kafka still has (7 days by default).
- **Usage limit.** At most 4 AI requests per person and minute, so one person can't use up the free limit.

**Compliance**
- **It checks what is really in Keycloak**, not what our own database says should be there.
- **Read-only.** Its service account can't change roles. A person fixes a violation, and the next check notices.
- **All or nothing.** If Keycloak fails halfway, nothing is marked as resolved.
- **Gaps are visible.** The report says on how many days the check ran, and since when activity is monitored. A check that stops running triggers a warning.
- **A report can be proven unchanged.** Its SHA-256 hash is in the audit log.
- **Known limit:** roles that existed at the first check are treated as approved, because nobody can know how they were given.

**Alerts**
- **Every channel is independent.** Each reads Kafka at its own pace. If the mail server is down, emails wait and are sent later, while the others go on.
- **Slack learns no names.** It is outside the bank, so a message only contains the severity and the incident number.
- **No token in the URL.** Browsers can't send an Authorization header with a WebSocket, so the token travels as a sub-protocol, and the gateway turns it into a normal header.
- **A live connection ends with its token** (5 minutes), so a blocked analyst can't keep watching.
- **Nobody is warned about themselves.** The live view hides alerts about the viewer.
- **Known limit:** after a crash, a message may be sent twice. That is better than never.

**Monitoring**
- **Metrics need a token of their own.** They show how many incidents there are and which rules fire.
- **Monitoring tools only listen on your laptop**, because Prometheus, Zipkin and Mailpit have no login.
- **Known limit:** a trace ends where an event waits in the outbox, and a new one starts when it goes to Kafka. The correlation ID in the logs and the audit log connects both.

**Platform**
- **No secrets in code.** Passwords live in a git-ignored `.env` file. Redis requires a password.
- **Database per service.** No service can read another service's tables directly.
- **Kafka topic auto-creation disabled.** Topics are created on purpose, not by typos.

## Roadmap

- [x] Phase 1: Project foundation, infrastructure, Eureka, API Gateway
- [x] Phase 2: Keycloak, JWT validation, role-based routes, rate limiting at the gateway
- [x] Phase 3: Core Banking mock service with PII encryption, masking, ABAC and maker-checker
- [x] Phase 4: Kafka events and tamper-proof hash-chained Audit Service
- [x] Phase 5: Access Governance (requests, approvals, separation of duties)
- [x] Phase 6: Threat Detection (rules, risk scores, auto-blocking)
- [x] Phase 7: AI Service (incident summaries, natural-language log search)
- [x] Phase 8: Compliance reports, alerts, observability (Prometheus, Grafana, Zipkin)

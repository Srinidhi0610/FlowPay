# FlowPay — Digital Banking & Transaction Management Platform

FlowPay is a full-stack digital banking and peer-to-peer payment platform built with **Java 21, Spring Boot 3.3.4, PostgreSQL, Flyway, Spring Security (JWT + RBAC), and React 19 + Vite**. It models production fintech engineering practices: an immutable double-entry ledger, idempotent atomic transfers with deterministic pessimistic locking, transaction lifecycle state machines, rule-based fraud detection and compliance review, automated reconciliation, and append-only audit logging.

---

## Architecture

```mermaid
flowchart LR
  UI["React 19 + Vite Web App"] -->|JWT Bearer + X-Correlation-ID| API["Spring Boot 3.3 REST API"]
  FX["JavaFX 21 Desktop Client"] -->|JWT Bearer| API
  API --> SEC["Spring Security + RBAC"]
  SEC --> SVC["Services (Auth, Wallet, Transfer, Ledger, Fraud, Reconciliation, Audit)"]
  SVC --> DB[("PostgreSQL 14+ (Flyway V1–V6)")]
  API --> DOC["OpenAPI / Swagger UI & Actuator"]
```

---

## Key Features

- **Double-Entry Immutable Ledger**: Every balance mutation posts paired `DEBIT` and `CREDIT` rows with `balance_after` snapshots and conservation verification (`SUM(DEBIT) == SUM(CREDIT)`). JPA `@Immutable`/`@PreUpdate`/`@PreRemove` guards and PostgreSQL triggers (`V5`) prevent tampering.
- **Reversals & Controlled Adjustments**: Completed transfers are reversed via compensating `REVERSAL` transfers (original entries are never edited/deleted; duplicate reversals blocked by a `UNIQUE` constraint). Admin adjustments also execute via double-entry postings.
- **Atomic, Idempotent Transfers**: Deterministic ascending wallet-ID `PESSIMISTIC_WRITE` locking prevents deadlocks and overdrafts. Scoped `(sender_wallet_id, idempotency_key)` uniqueness plus pre-/post-lock checks and `DataIntegrityViolationException` fallback guarantee safe retries.
- **Transaction Lifecycle State Machine**: Supports `PENDING`, `COMPLETED`, `FAILED`, `CANCELLED`, `FLAGGED`, and `REVERSED` with validated transitions, optimistic locking (`@Version`), and immutable `transfer_status_history`.
- **Rule-Based Fraud Detection**: Evaluates 6 configurable rules (`LARGE_AMOUNT`, `HIGH_VELOCITY`, `RAPID_SUCCESSION`, `REPEATED_RECIPIENT`, `DAILY_LIMIT_EXCEEDED`, `REPEATED_FAILED_ATTEMPTS`) **before** any ledger postings. `MEDIUM`/`HIGH` risk transfers enter `FLAGGED` status with zero funds moved until approved by a `COMPLIANCE_ANALYST` or `ADMIN`.
- **Automated Financial Reconciliation**: Compares stored wallet balances vs. ledger-derived balances, checks per-transfer balance conservation, reversal completeness, non-posting of flagged/failed transfers, and global debit-credit equality. Supports manual runs and optional scheduled runs with overlap protection.
- **RBAC & Immutable Audit Logging**: `CUSTOMER`, `ADMIN`, `COMPLIANCE_ANALYST`, and `AUDITOR` roles embedded in JWT claims with method-level security. `audit_logs` records actor, action, resource, correlation ID, outcome, and before/after state (DB immutability trigger in `V3`).
- **Observability & API Docs**: `RequestCorrelationFilter` (`X-Correlation-ID` + MDC), Spring Boot Actuator (`/actuator/health`), and Springdoc OpenAPI (`/swagger-ui.html`).

---

## RBAC Permission Matrix

| Capability | `CUSTOMER` | `COMPLIANCE_ANALYST` | `AUDITOR` | `ADMIN` |
|---|:---:|:---:|:---:|:---:|
| Own wallets, transfers, ledger | Yes | Yes | Yes | Yes |
| Read fraud cases | — | Yes | Read-only | Yes |
| Approve / reject fraud cases | — | Yes | — | Yes |
| Reverse completed transfers | — | Yes | — | Yes |
| Read reconciliation reports | — | Yes | Read-only | Yes |
| Run reconciliation / resolve discrepancies | — | — | — | Yes |
| Read audit logs & all transfers | — | Read-only | Read-only | Read-only |
| Read all wallets | — | — | Read-only | Read-only |
| Manage users, roles & adjustments | — | — | — | Yes |

---

## Database Migrations (Flyway)

| Version | Location | Summary |
|---|---|---|
| `V1` | `db/migration` | Baseline `users`, `wallets`, `transfers`, `ledger_entries` |
| `V2` | `db/migration` | Adds `users.role` (`DEFAULT 'CUSTOMER'`) and `audit_logs` |
| `V3` | `db/vendor/postgresql` | PostgreSQL role `CHECK` constraint + `audit_logs` immutability triggers |
| `V4` | `db/migration` | Transfer lifecycle/reversal/version columns, `ledger_entries.balance_after`, `transfer_status_history` |
| `V5` | `db/vendor/postgresql` | PostgreSQL lifecycle `CHECK` constraints + ledger/history immutability triggers |
| `V6` | `db/migration` | `fraud_cases`, `reconciliation_runs`, `reconciliation_discrepancies` |

---

## API Documentation

When the backend is running:
- **Swagger UI**: `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON**: `http://localhost:8080/v3/api-docs`
- **Actuator Health**: `http://localhost:8080/actuator/health`

---

## Running Locally

### Environment Variables
| Variable | Purpose | Default |
|---|---|---|
| `DB_URL` | PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/p2p_wallet` |
| `DB_USERNAME` | PostgreSQL username | `srinidhi` |
| `DB_PASSWORD` | PostgreSQL password | *(required)* |
| `JWT_SECRET` | HMAC-SHA256 secret (≥ 32 chars) | *(required)* |
| `CORS_ALLOWED_ORIGINS` | Comma-separated allowed origins | `http://localhost:5173,http://localhost:3000` |
| `DEMO_DEPOSIT_ENABLED` | Enables demo deposit outside `prod` | `true` |
| `FRAUD_ENABLED` | Enables rule-based fraud checks | `true` |
| `RECON_SCHEDULING_ENABLED` | Enables cron reconciliation job | `false` |

### Backend
```bash
./mvnw spring-boot:run
```

### Frontend
```bash
cd frontend
npm install
npm run dev
```

### Docker Compose
Create a `.env` file with `DB_PASSWORD` and `JWT_SECRET` (≥ 32 characters), then run:
```bash
docker compose up --build
```
- Frontend: `http://localhost:3000`
- Backend API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui.html`

---

## Testing

```bash
# Backend unit & integration tests (H2 PostgreSQL compatibility mode)
./mvnw test

# Frontend lint & production build
cd frontend
npm run lint
npm run build
```

> **Note**: Automated backend tests run against H2 in PostgreSQL compatibility mode. PostgreSQL-specific PL/pgSQL triggers and `CHECK` constraints (`V3`, `V5`) should be verified against a live PostgreSQL instance (Docker/Testcontainers is not bundled in the default test run).

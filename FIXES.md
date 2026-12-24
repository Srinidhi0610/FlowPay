# Fixes from the code analysis report

IDs match the report. Tests: 115 original tests and 8 new PostgreSQL tests pass.

## Fixed
- **S1** Treasury address is reserved; the treasury is a system account that cannot log in or be given a role.
- **M1** Every wallet lock reloads the balance from the locked row; wallets also have a version column.
- **M2** Ledger search works on PostgreSQL without dates.
- **S2** Staff cannot approve, reject, reverse or adjust their own money.
- **S3** Login holds one connection at a time and limits failed attempts (per account and address, in memory).
- **S4** Role changes and logout take effect at once (`POST /api/auth/logout`).
- **S5** Audit addresses come only from a trusted proxy.
- **S7** Docker Compose defaults: demo deposits off, `prod` profile, API docs off, database port local only.
- **M3** New tests run all migrations on real PostgreSQL. **M7** TRUNCATE is blocked on immutable tables.
- **M5** Reconciliation checks the treasury and rates unledgered balances CRITICAL.
- **F1** Refused transfers now count towards the repeated-failures rule.
- **E1** The desktop receipt shows "Transfer Under Review" for flagged transfers.
- **E2** First admin comes from `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD`.
- **E4** Bad requests return 400, 404 or 415 instead of 500.

## Partly fixed
- **S8** Spring Boot is 3.3.13, the last free 3.3 release. That line is still out of support.
- **M4** Reconciliation reads one consistent snapshot, but still loads all records and mixes currencies in totals.
- **F2** Only real currency codes are accepted; fraud limits are still the same number in every currency.
- **E3** `.env.example` is correct; the old `schema.sql` and `migration_phase1.sql` are still present.
- **E5** CI builds the desktop client and tests PostgreSQL; no Docker build, dependency scan or client tests.

## Not fixed
- **S6** Token storage in the browser and desktop client.
- **M6** Unused duplicate-key fallback in transfers.
- **F3** Flagged transfers do not reserve the amount.
- **E6** Optional service dependencies in TransferService.
- **E7** Amounts as numbers in the web app, shared demo deposit keys, no LICENSE file.

## When upgrading an existing deployment
- Migrations V7 and V8 run at startup. Back up the database first.
- If someone registered `demo.faucet@system.local` themselves, adjustments and demo deposits stop with an error.
  Investigate that account.
- To use demo deposits locally, set `DEMO_DEPOSIT_ENABLED=true` and `SPRING_PROFILES_ACTIVE=dev`.

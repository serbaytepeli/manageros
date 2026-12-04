# Implementation progress

This file is updated after every milestone. Results below are from real runs in the development container;
nothing is marked as passing unless it was executed.

## Milestone 1 — Backend services (core + AI)

| Area | Status | Evidence |
|---|---|---|
| Core service (Spring Boot 3.5, Java 21) — all modules, Flyway schema, security | Implemented | Compiles; boots against PostgreSQL 16 with `ddl-auto: validate` |
| Demo data (16 synthetic Turkish team members) | Implemented | Seeder ran with `dev,demo` profiles |
| AI service — deterministic provider (TR/EN rules) | Implemented | Unit + API tests |
| AI service — Anthropic (Claude, official Java SDK) and OpenAI providers | Implemented, opt-in | Tested against a local mock server only; not called against the real APIs (no keys configured) |
| Speech-to-text | `none` (default), `simulated` (dev only), `openai` | Simulated refused in `prod` unless explicitly allowed |
| HMAC-signed core → AI calls | Implemented | Filter tests (unsigned, wrong secret, stale, tampered → 401) |
| AI service tests | **120 passed, 0 failed** | `./gradlew :manager-ai-service:test` |
| End-to-end API smoke test | **15/15 passed** | `scripts/smoke-test.sh` against locally running services |

### Bugs found by the bootstrap / smoke run and fixed
- `CHAR(64)` hash columns failed Hibernate schema validation → changed to `VARCHAR(64)` (V1 not yet released).
- Dashboard/report list returned 500 because `TeamService.byIds` returned an immutable empty map and callers
  looked up `null` member ids → returns a mutable map.
- AI report writer expected `coverage.monthlyDistribution` as an object; the core sends an array → fixed and
  covered by the fixture.

## Milestone 2 — Core service tests

| Suite | Result | Command |
|---|---|---|
| Core unit tests (pseudonymizer, AES-GCM field encryption incl. tamper/rotation, request signing, name redaction) | **15 passed, 0 failed** | `./gradlew :manager-core-service:test` |
| Core integration tests (Testcontainers PostgreSQL 16 + mock AI service) | **13 passed, 0 failed** | `./gradlew :manager-core-service:integrationTest` |

Integration coverage: Flyway applied, generic login errors, refresh rotation + reuse detection revokes the session,
logout invalidates access tokens, cross-user isolation, encryption at rest, idempotency replay/conflict,
follow-up lifecycle with optimistic locking, agenda carry-forward, report pseudonymisation (no real names sent
to the AI service) and rejection of invalid AI references, permanent member deletion, account deletion, export
isolation.

## Next
- Mobile app (Expo SDK 58)
- Docker, CI, documentation

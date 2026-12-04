# Implementation progress

This file is updated after every milestone. Results below are from real runs in the development container;
nothing is marked as passing unless it was executed.

## Milestone 1 — Backend services (core + AI)

| Area | Status | Evidence |
|---|---|---|
| Core service (Spring Boot 3.5 at the time; now 4.1, Java 21) — all modules, Flyway schema, security | Implemented | Compiles; boots against PostgreSQL 16 with `ddl-auto: validate` |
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

## Milestone 3 — Mobile app (Expo SDK 58)

| Area | Status | Evidence |
|---|---|---|
| Auth (login, register, refresh rotation, session expiry), biometric app lock | Implemented | Jest: http, tokenStorage, LoginScreen, LockScreen |
| Dashboard and daily briefing, Team, Observations, Follow-ups, Agenda, Achievements, Strategy, Reports, Coach, Settings, Privacy | Implemented | Typecheck + lint clean; `expo export --platform ios` bundled 1528 modules |
| Smart Capture (text and voice) with review before saving; encrypted on-device drafts | Implemented | Jest: CaptureScreen, buildRecords, cipher |
| Local reminders with generic lock-screen text | Implemented | Jest: notificationPlan, i18n (generic notification copy) |
| Turkish (default) and English | Implemented | Jest: i18n (identical key sets, no empty strings) |
| Mobile tests | **11 suites, 65 tests passed** | `npm test` |
| On a physical iPhone | **Not verified here.** No device is available in the build container. | Follow [mobile-setup.md](mobile-setup.md) |

## Milestone 4 — Infrastructure, CI, Spring Boot 4 upgrade, documentation

| Area | Status | Evidence |
|---|---|---|
| Docker Compose stack (Postgres 16, internal AI service, core API) | Implemented | Stack started with the `demo` profile; all three services healthy |
| End-to-end smoke test against the Compose stack | **15/15 passed** | `scripts/smoke-test.sh`, re-run after the Spring Boot 4 upgrade |
| Secrets in logs | None found | Searched the Compose logs for the demo password, JWT secret and bearer tokens: 0 matches |
| `prod` guard against simulated AI | Verified | AI service refuses to start without `MANAGEROS_AI_ALLOW_SIMULATED=true` |
| Gitleaks (history + staged changes) | **No leaks** | gitleaks v8.18.4 with `.gitleaks.toml` |
| Trivy filesystem scan | **No HIGH/CRITICAL findings** | trivy fs (vuln, secret, misconfig) |
| OpenAPI | Served by springdoc 3 when enabled | `/v3/api-docs`: OpenAPI 3.1.0, 74 paths; snapshot in `docs/openapi.json` |
| CI workflow, CodeQL, Dependabot | Written | **Not executed on GitHub:** the branch could not be pushed (see below) |

### Spring Boot 4.1 upgrade (security remediation)

The first Trivy image scan reported CRITICAL/HIGH CVEs in the Java dependencies:
- Spring MVC 6.2.19 (the fix exists only on Spring Framework 7.0);
- Tomcat 10.1;
- Jackson 2.21;
- pgjdbc 42.7.11.

Spring Boot 3.5.16 is the last 3.5 release, so the backend was upgraded to **Spring Boot 4.1.3**:

| Component | Version |
|---|---|
| Spring Framework | 7.0.11 |
| Tomcat | 11.0.27 |
| Jackson | 3.1.8 |
| Hibernate | 7.4.15 |
| Flyway | 12.4.0 |
| pgjdbc | 42.7.14 |
| Testcontainers | 2.0.5 |
| springdoc | 3.2.0 |

Two Jackson 3 behaviour changes were found by the tests and handled in configuration:
- `write-dates-as-timestamps` was removed (ISO dates are now the default);
- `FAIL_ON_NULL_FOR_PRIMITIVES` now defaults to `true`, so it is set back to `false` because request DTOs
  use primitive booleans that may be omitted.

| Check after the upgrade | Result |
|---|---|
| AI service tests | **120 passed, 0 failed** |
| Core unit tests | **15 passed, 0 failed** |
| Core integration tests (Testcontainers) | **13 passed, 0 failed** |
| `scripts/test-all.sh` (backend unit + integration, mobile typecheck, lint, Jest) | **All checks passed, exit 0** |
| Trivy image scan, Java dependencies in both images | **0 HIGH/CRITICAL** |
| Trivy image scan, Alpine OS packages | 9 HIGH (busybox, openssl). All have fixed versions, and the Dockerfiles run `apk upgrade` to install them. See the limitation below. |

### Fixes found while testing this milestone
- TypeScript 6 no longer includes `@types/*` packages automatically. `tsconfig.json` now lists `jest` and
  `node`, and two test casts were tightened. This only surfaced after a clean `npm ci`.
- Compose did not pass `MANAGEROS_API_DOCS_PUBLIC` to core, so the documented way to enable Swagger UI did not
  work. It is now passed through.

### Environment limitations (honest notes)
- **Push to GitHub failed (HTTP 403):** the Claude GitHub App has no access to `serbaytepeli/manageros`. All
  commits are local on `feature/initial-implementation`, so no pull request and no CI run exist yet.
- **Docker image builds in this sandbox** cannot download Gradle dependencies or Alpine packages: the network
  policy blocks `dl-cdn.alpinelinux.org`. The images were verified by building the same runtime stage from
  locally built jars, without the `apk upgrade` step. The OS-package result above is therefore *before*
  `apk upgrade`. CI builds the full Dockerfiles and scans them again.
- No physical iPhone or iOS Simulator is available here. Use the manual checklist in [testing.md](testing.md).

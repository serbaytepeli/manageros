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

## Milestone 5 — Voice-first capture and dashboard improvements

Results from runs in the development container on 16 December 2026. See [voice-capture.md](voice-capture.md)
for the feature guide.

| Area | Status | Evidence |
|---|---|---|
| DASH-01: dashboard cards open the matching filtered follow-up list; count equals list; one-tap filter removal | Implemented | Jest: DashboardScreen, FollowUpsScreen; IT: `SmartCaptureIT` (dashboard count = list size) |
| DASH-02: pull-to-refresh refetches dashboard and briefing; last update time; inline error with data kept | Implemented | Jest: DashboardScreen (refresh success and failure) |
| DASH-03: briefing order (critical, then most overdue); "3 gündür gecikmiş" / "Bugün tamamlanmalı" / "Yarın tamamlanmalı" | Implemented | Jest: briefing, DashboardScreen |
| Voice-first Yakala: large mic, header mic on every tab, stop and cancel, editable transcript, keyboard-dictation fallback, compact preview, one confirmation, manual form | Implemented | Jest: CaptureScreen (14 tests) |
| Turkish NLU: task titles, suffix-aware names, relative dates, explicit reminders only, completion, reschedule, achievements, observations, "bu konuyu", several records | Implemented (local rule engine and LLM prompt v2) | JUnit: VoiceCaptureScenariosTest, RelativeDateParserTest, OutputValidatorTest |
| Core: open follow-up keys, ownership checks, reminder instants in the user's zone, complete and reschedule, duplicate protection | Implemented | IT: SmartCaptureIT (10 tests) |
| Real AI and speech configuration | Documented; keys only in backend `.env` | Provider clients tested against mock servers only. **No real API was called (no keys here).** |
| On a physical iPhone | **Not verified here.** No device is available in the container. | Manual steps in [voice-capture.md](voice-capture.md#5-check-reminders-on-an-iphone) |

| Check | Result |
|---|---|
| AI service unit tests | **153 passed, 0 failed** (`./gradlew cleanTest test`) |
| Core unit tests | **16 passed, 0 failed** |
| Core integration tests (Testcontainers PostgreSQL 16) | **23 passed, 0 failed** (`./gradlew integrationTest`) |
| Mobile `tsc --noEmit` | Clean |
| Mobile ESLint | 0 errors. One warning in `jest.setup.js` predates this change. |
| Mobile Jest | **14 suites, 102 tests passed** |
| `docker compose config` | Valid |
| End-to-end smoke test | **15/15 passed** (`scripts/smoke-test.sh`). Services ran as jars against Compose Postgres, because image builds cannot reach the Alpine mirror here. |
| Live API scenarios (local rule engine, demo data, clock 16 Dec 2026) | See the list below the table. |
| Logs | Core and AI logs contained no note text or names from these scenarios. |
| gitleaks (staged changes) | **No leaks.** A `--no-git` scan flags only the local, gitignored `.env`. |
| `npm audit --omit=dev` | 20 moderate, 0 high or critical. The lockfile is unchanged by this milestone. |
| Trivy | **Not run here:** the vulnerability database download is blocked in this sandbox. No dependencies changed. CI runs Trivy. |

Live API scenario results:
- "Ahmet'e ithalat … cumaya kadar …" produced a FOLLOW_UP "İthalat işlemlerini tamamla" for Ahmet Yılmaz,
  due 2026-12-18, with no reminder.
- A Mehmet task "… pazartesiye kadar …, perşembe sabahı saat dokuzda bana hatırlat" produced a follow-up due
  2026-12-21 with a reminder at 2026-12-17T06:00Z, which is 09:00 in Istanbul.
- A retried confirm with the same key returned the identical response. A new key returned
  `409 draft-not-pending`.
- "Mehmet'in test senaryoları tamamlandı." resolved to the existing follow-up.

### Fixes found while testing this milestone
- Pressing **Onayla ve kaydet** twice quickly could send two confirm requests before the button disabled. A
  synchronous guard now prevents this. The server already rejected the duplicate.
- The filtered list header briefly showed "0 kayıt" while a new filter loaded. The count is now shown only
  once the filtered list itself has loaded.
- Compose did not pass `MANAGEROS_OPENAI_BASE_URL`, `MANAGEROS_OPENAI_MODEL`,
  `MANAGEROS_OPENAI_TRANSCRIPTION_MODEL` or `MANAGEROS_ANTHROPIC_EFFORT` to the AI service. They are now passed.
- "haftaya" now means in one week (it was treated as vague). "Gelecek hafta" is still asked about.

## Milestone 6 — Dashboard UI fixes and Smart Capture classification

Results from runs in the development container on 20 December 2026.

| Area | Status | Evidence |
|---|---|---|
| Dashboard numbers clipped on iPhone (5, 2) | Fixed: the value has its own style, 26 pt with a 32 pt line height (it used to be 24 pt in a 21 pt line box) | Jest: `StatGrid.test.tsx` (0–9, 10, 25, 99, 100) |
| "Yanıt / bekleniyo / r" | Fixed: 4 columns when the longest word fits, otherwise 2 × 2, or 1 column at very large text sizes; equal-width cards | Jest: `StatGrid.test.tsx` (TR/EN, widths 320–1024, font scale 1–3) |
| Task vs observation (Ahmet task saved as an observation) | Fixed: `IntentClassifier` combines signals; the name has no influence; unclear notes become `INTENT_UNCLEAR` | JUnit: `IntentClassificationTest` (35 tests, each run with four aliases) |
| Review: type, member, title, priority, date, reminder; type correction | Implemented | Jest: CaptureScreen, buildRecords |
| Reminder without a time | Asks for a time on the requested day, or an explicit "Hatırlatmasız devam et". Saving is blocked until answered. | JUnit: VoiceCaptureScenariosTest, OutputValidatorTest; IT: SmartCaptureIT; Jest |
| Microphone message when in-app speech is off | New TR/EN text, shown once; status text no longer says "Konuşmak için dokunun" | Jest: CaptureScreen |
| External AI and speech integration | **Unchanged.** Still off by default; no keys were used. | — |
| On a physical iPhone or Android device | **Not verified.** No device or simulator is available in the container. | Checklist in the pull request |

| Check | Result |
|---|---|
| AI service unit tests | **189 passed, 0 failed** (`./gradlew cleanTest test`) |
| Core unit tests | **16 passed, 0 failed** |
| Core integration tests (Testcontainers PostgreSQL 16) | **25 passed, 0 failed** (`./gradlew integrationTest`) |
| Mobile `tsc --noEmit` | Clean |
| Mobile ESLint / `expo lint` | 0 errors. The one warning in `jest.setup.js` predates this change. |
| Mobile Jest | **15 suites, 144 tests passed** |
| `docker compose config` | Valid |
| gitleaks (staged changes) | **No leaks** |
| `npm audit --omit=dev --audit-level=high` (the CI gate) | Passes. 20 moderate transitive findings predate this change; no dependency was changed. |
| Trivy | **Not run here:** the database download is blocked in this sandbox. CI runs it. |
| End-to-end smoke test | **Not run for this milestone.** The API contract change is additive (`Proposal.reminderDate`). |

API and data notes:
- `Proposal.reminderDate` is a new nullable field. No schema migration was needed: drafts store proposals as
  JSON and the new field is optional.
- The capture prompt moved to `capture-extract@v3` (task vs observation rules, `INTENT_UNCLEAR`).

Remaining work:
- Check the dashboard and the review screen on a physical iPhone and an Android phone with Larger Text, and
  in dark mode.
- The local rule engine covers the documented phrasings. Unusual wording can still produce `INTENT_UNCLEAR`;
  in that case the manager chooses, and nothing is saved silently.

## Milestone 7 — Voice-first manager assistant

Results from runs in the development container on 26 December 2026.

| Area | Status | Evidence |
|---|---|---|
| Multi-sentence command ("… görev verdim. Son gün olarak cumayı verdim. Perşembe günü bana hatırlat. Konu çok kritik.") | Fixed: one critical task, due Friday, reminder Thursday. Follow-on sentences that only add a deadline, reminder or priority are merged into the previous task (`CaptureContext`); prompt `capture-extract@v4` has the same rule. | JUnit: `NaturalCaptureTest` (today = Saturday 26 December 2026: due 2027-01-01, reminder 2026-12-31) |
| Due date vs reminder date in unpunctuated dictation | Fixed: the reminder clause stops at the second day word | JUnit: `NaturalCaptureTest` |
| Natural date phrases, suffixes, year/month rollover, same-day deadlines | Covered (13 phrases in the same sentence, 6 as follow-on sentences) | JUnit: `NaturalCaptureTest` |
| Several people in one sentence | One task per person; "A ve B" with one task is not split | JUnit: `NaturalCaptureTest` |
| Task titles | Normalised to a short imperative ("İthalat işlemlerini tamamla", "İthalat raporunu tamamla") | JUnit: `NaturalCaptureTest`, `IntentClassificationTest` |
| Reminder day without a time | Uses the manager's default reminder time (09:00, changeable in Settings) and the card says "varsayılan saat"; asks only when that time has passed | IT: `SmartCaptureIT` (3 tests); Jest: `CaptureScreen` |
| Confirmation card | Simplified: no type buttons, empty fields or normal priority by default; type, fields and reminder time are in Düzenle; questions only for real ambiguity; heading "Yeni görev" | Jest: `CaptureScreen` (one-confirmation card) |
| Competency UUIDs in the observation form | Fixed: built-in entries (code, no name) show TR/EN names; agenda categories too; no screen falls back to an id | Jest: `labels.test.ts`, `ObservationEditScreen.test.tsx` |
| "Görev ata" on the member page | Implemented: Smart Capture with the member preselected (`AnalyzeRequest.teamMemberId`, applied in core); the form stays available | IT: `SmartCaptureIT` (assignment, foreign member 404); Jest: `CaptureScreen`, `MemberTasks` |
| Member tasks section | Open / overdue / completed counts, open list with due dates and critical marks, completed folded; uses the existing follow-up search | Jest: `MemberTasks.test.tsx` |
| Dashboard cards (PR #32) | Unchanged; tests still pass | Jest: `StatGrid.test.tsx`, `DashboardScreen.test.tsx` |
| External AI and speech providers | **Unchanged.** Off by default; no keys were used. | — |
| On a physical iPhone or Android device | **Not verified.** No device or simulator is available in the container. | Checklist in the pull request |

| Check | Result |
|---|---|
| AI service unit tests | **236 passed, 0 failed** (`./gradlew cleanTest test`) |
| Core unit tests | **16 passed, 0 failed** |
| Core integration tests (Testcontainers PostgreSQL 16) | **29 passed, 0 failed** (`./gradlew integrationTest`) |
| Mobile `tsc --noEmit` | Clean |
| Mobile `expo lint` | No errors |
| Mobile Jest | **18 suites, 165 tests passed** |
| `docker compose config` | Valid |
| gitleaks (staged changes) | **No leaks** |
| `npm audit --omit=dev --audit-level=high` (the CI gate) | Passes; no dependency was changed |
| Trivy | **Not run here:** the database download is blocked in this sandbox. CI runs it. |
| End-to-end smoke test | **Not run for this milestone.** The API change is additive (`AnalyzeRequest.teamMemberId`). |

API and data notes:
- `AnalyzeRequest.teamMemberId` is a new optional field. `REMINDER_DEFAULT_TIME` is a new informational
  clarification code that does not block saving.
- No schema migration: `user_preferences.default_reminder_time` already existed; the app now lets the manager
  change it.
- The server label for OWNERSHIP is now "Sorumluluk Alma", matching the app.
- Spring Boot 4.2.0 → 4.2.1 (patch release). The CI image scan reported CVE-2026-118028 (CRITICAL) in
  `tomcat-embed-core` 11.0.27; Boot 4.2.1 ships Tomcat 11.0.30, which fixes it. The local results in the table
  above were run on Boot 4.2.0. After the bump, Maven Central rate-limited this container (HTTP 429), so the
  backend suites on 4.2.1 ran **only in CI** (GitHub Actions: `test` and `integrationTest` passed, Trivy image
  scans passed).

Remaining work:
- Check the card, the member page and Settings on a physical iPhone with keyboard dictation, Larger Text and
  dark mode.
- The local rule engine covers the documented phrasings; other wording may still need Düzenle or a question.

## Milestone 8 — Takip filter layout

Results from runs in the development container on 26 December 2026.

| Area | Status | Evidence |
|---|---|---|
| Horizontal scrolling filter row | Removed: the filters wrap onto new rows; labels have no line limit | Jest: `FollowUpsScreen.test.tsx` |
| Filter order | Tümü, Açık, Bugün, Gecikmiş, Yaklaşan, Kritik, Bekleyen, Tamamlanan | Jest: `FollowUpsScreen.test.tsx` |
| Default when opened from the tab bar | Tümü (ALL), also when the tab is tapped again | Jest: `TabsLayout.test.tsx`, `FollowUpsScreen.test.tsx` |
| Dashboard cards (Kritik, Bugün, Gecikmiş, Bekleyen) | Still select their filter; a repeated tap on the same card re-applies it | Jest: `DashboardScreen.test.tsx`, `FollowUpsScreen.test.tsx` |
| Back from a task detail | The chosen filter is kept | Jest: `FollowUpsScreen.test.tsx` |
| "Filtreyi kaldır" button | Removed; Tümü clears the filter. The unused TR/EN string was removed from both languages. | Jest: `FollowUpsScreen.test.tsx`, `i18n.test.ts` |
| Backend and API | Unchanged | — |
| On a physical iPhone or Android device | **Not verified.** No device or simulator is available in the container. | Checklist in the pull request |

| Check | Result |
|---|---|
| Mobile `tsc --noEmit` | Clean |
| Mobile `expo lint` | No errors |
| Mobile Jest | **19 suites, 177 tests passed** |

## Milestone 9 — ChatGPT plan provider (Sign in with ChatGPT)

Results from runs in the development container on 26 December 2026. OpenAI was a local mock in every
automated test; no real ChatGPT account or token was used here.

| Area | Status | Evidence |
|---|---|---|
| `chatgpt_subscription` provider (AI service) | Streaming Responses API with `store:false` and `stream:true`, using the manager's own token and model. Success only after `response.completed`. Output goes through the same JSON validation as other providers. No API key, no paid fallback. | `ChatGptSubscriptionModelClientTest` (15), `ChatGptSubscriptionApiTest` (4) |
| Error mapping | Usage limit, not eligible, re-auth, unavailable, policy, unsupported model, interrupted stream, incomplete response, refusal. Each keeps a stable `chatgpt-*` code and the OpenAI request id; never a 401 to the app. | Same tests plus `ChatGptSubscriptionIT` |
| Sign in with ChatGPT (core) | Dynamic registration and an opaque host id; PKCE S256, `state` and `nonce`; 127.0.0.1 loopback `/auth/callback`; ID token verified against the JWKS (signature, issuer, audience, expiry, nonce); plan-scope check; serialized refresh with rotation; revocation; model discovery (`visibility == "list"`, server order) | `ChatGptConnectionServiceTest` (23) |
| Account isolation | The connection is bound to one ManagerOS account. Another account gets `chatgpt-not-connected` and nothing is sent to the AI service. The token and model are covered by the internal HMAC signature. | `ChatGptConnectionServiceTest`, `ChatGptSubscriptionApiTest`, `ChatGptSubscriptionIT` |
| Storage | New migration `V2__chatgpt_connections.sql`. Tokens and email are AES-GCM encrypted; the IT checks the raw columns. Existing data untouched. | `ChatGptSubscriptionIT`; Flyway applied V1+V2 on a fresh Postgres 16 in the boot smoke test |
| All AI features on the plan | Smart Capture, weekly executive report, performance reports, 1:1 prep, Communication Coach, strategy analysis, achievement narrative and self performance all go through `AiGateway.execute`, which attaches the credential | Code path covered by `ChatGptSubscriptionIT` (refine); the report and capture paths use the same gateway call |
| Mobile Settings | ChatGPT plan card: Continue with ChatGPT, a link for the Mac, account, model picker, Manage usage, disconnect, use another account, a one-time "You're using your ChatGPT plan" notice and error explanations (TR/EN). "Using ChatGPT plan" label in Smart Capture and Coach; Manage usage shown with any usage-limit error. | `ChatGptCard.test.tsx` (9), `i18n.test.ts` |
| Compose | Callback port published on the Mac's `127.0.0.1` only (`docker compose config` checked) | — |
| Speech recognition | Unchanged (out of scope); typing and keyboard dictation keep working | Existing tests |

| Check | Result |
|---|---|
| Backend `test` | **AI service 255, core 39 tests passed** (core re-run after the last change) |
| Backend `integrationTest` (Testcontainers, Postgres 16) | **32 tests passed** |
| Boot smoke test (both jars, `prod` profile, `chatgpt_subscription`, fresh Postgres 16) | Health UP. Consent is required first, then `chatgpt-not-connected`. `connect` returns a 127.0.0.1 link that redirects to `auth.openai.com/api/accounts/authorize` with the documented parameters. Disconnect works. No tokens, state or nonce in either log. |
| OpenAPI snapshot | Regenerated from the running service: 79 paths (+5 ChatGPT plan endpoints) |
| Mobile `tsc --noEmit` / `expo lint` | Clean / no errors |
| Mobile Jest | **20 suites, 186 tests passed** |
| `docker compose config` | Valid |
| gitleaks (staged) | See the pull request |
| Real ChatGPT Plus sign-in and inference | **Not run here.** It needs the owner's account and a browser on the Mac. Steps are in `docs/chatgpt-subscription.md`. Eligibility is decided by OpenAI (preview). |
| On a physical iPhone | **Not verified.** No device in the container. |

Notes:
- Maven Central rate-limited this container again (HTTP 429). The local backend runs used a Google-hosted
  Maven Central mirror through a local-only Gradle init script (not committed); CI resolves dependencies
  normally.
- CI fix: on the first CI run the first `FollowUpsScreen` test exceeded Jest's default 5 s per-test limit.
  That test absorbs the cold Babel transform of the screen on an uncached runner; the same suite already took
  ~7.8 s on PR #40's CI, and it passes in 0.3 s locally. Jest's `testTimeout` is now 20 s; no test was skipped
  or weakened.

### Milestone 9.1: review fixes for PR #41 (26 December 2026)

Results from runs in the development container. OpenAI was a local mock in every test; no real account or token
was used.

| Finding | Change | Regression tests |
|---|---|---|
| Races between callback, refresh, disconnect and account switch | Every change to one account's connection runs under a per-account lock, which also serializes refresh. Each sign-in attempt carries an epoch that start and disconnect move on. A callback for a cancelled or superseded attempt is refused; if its code was already being exchanged, nothing is stored and the new session is revoked. Each `state` is single-use even under concurrent callbacks. | `ChatGptConnectionServiceTest`: `callbackArrivingAfterDisconnectDoesNotReconnect`, `disconnectDuringTokenExchangeWinsAndTheNewSessionIsRevoked`, `aNewerAttemptMakesTheOlderCallbackInvalid`, `duplicateConcurrentCallbacksExchangeTheCodeOnce`, `lateErrorFromAnOlderTokenDoesNotTouchTheCurrentConnection` |
| Disconnect must revoke the latest refresh token; no blind delete when switching account | Disconnect takes the token under the lock after any refresh in progress, erases the tokens, then revokes. "Use another account" keeps the current connection until the new account is fully validated, then replaces it and revokes the old session. A cancelled or failed switch changes nothing. | `disconnectWaitsForARefreshInProgressAndRevokesTheRotatedToken`, `switchingAccountKeepsTheCurrentConnectionUntilTheNewOneIsValidated`, `failedAccountSwitchLeavesTheCurrentConnectionIntact` |
| Plan permission from the token response only | The callback's `scope` is ignored; a token response without `scope` grants nothing | `planUsageIsTakenFromTheTokenResponseNotTheCallback`, `tokenResponseWithoutScopeDoesNotAuthorizePlanUsage` |
| Mobile keeps waiting until OAuth completes | The server reports `inProgress` (waiting for the browser, then `COMPLETING` while tokens are validated). The app polls every 2 s until it ends, refetches on return to the foreground, and shows the result by itself. | `ChatGptCard.test.tsx`: polling through waiting → verifying → result and stop, failed and not-eligible results, polling right after Continue, foreground refetch |
| Models unavailable or account not eligible | New statuses `NOT_ELIGIBLE` and `UNVERIFIED` (migration `V3`; V2 untouched). Only a successful model-list read makes a connection `CONNECTED`; a refresh never does. "Try again" uses `POST /api/v1/ai/chatgpt/recheck`. The composer label appears only for a usable connection. | `notEligibleAccountIsNeverShownAsUsable`, `unavailableModelListLeavesTheConnectionUnverifiedUntilItLoads`, `emptyModelListIsNotUsable`, `refreshNeverPromotesAnUnverifiedConnection`, `ChatGptSubscriptionIT`, mobile unverified, recheck and badge tests |
| SSE stalls and timeouts | The JDK client's request timeout only covered waiting for headers. The stream is now read on a virtual thread under an idle timeout (30 s) and a total deadline (80 s, below core's 90 s read timeout), ending with `chatgpt-timeout` (504). | `ChatGptSubscriptionModelClientTest`: silent stream (ended in 0.44 s with a 400 ms idle limit), keep-alive trickle past the deadline (0.94 s with a 900 ms deadline), no headers (0.61 s), dropped connection, slow but steady stream completes |
| Local HTTP vs production HTTPS | `docs/chatgpt-subscription.md` → "Transport security" lists each plain-HTTP hop, why it is allowed and its limits, and states that shared or production deployments must serve core over HTTPS only | — |

| Check | Result |
|---|---|
| Backend `test` | **AI service 261, core 53 passed** |
| Backend `integrationTest` (Testcontainers, Postgres 16) | **32 passed** |
| Race and timeout suites repeated 5× (`--rerun-tasks`) | 5/5 green |
| Boot smoke test (`prod` profile, both jars, fresh Postgres 16) | Health UP; Flyway applied V1, V2, V3. Status shows `inProgress` while pending and clears it after disconnect; `recheck` without a connection gives `chatgpt-not-connected`. No tokens, state or nonce in either log. |
| OpenAPI snapshot | Regenerated: 80 paths (+ `recheck`) |
| Mobile `tsc` / `expo lint` / Jest | Clean / no problems / **20 suites, 194 tests passed** |
| `docker compose config` | Valid |
| Real ChatGPT Plus sign-in and inference | **Not run here** (needs the owner's account and a browser on the Mac) |
| On a physical iPhone | **Not verified** |

Note: the mobile card suite now clears the React Query cache after each test. Otherwise a cached query's
5-minute garbage-collection timer held Jest open after the last test.

### Milestone 9.2: account switch requires a usable new account (26 December 2026)

Before this fix, an account switch replaced the current connection, and revoked its token, even when the new
account was not `CONNECTED`. Now the current connection is replaced only when the new account is fully usable.
If the new account ends `PLAN_USAGE_DISABLED`, `NOT_ELIGIBLE` or `UNVERIFIED` (models unavailable or none
listed), the current connection stays unchanged and only the new, unused session is revoked. The browser page
and Settings show "account not switched" with the reason (`SWITCH_FAILED` plus the code). If there was no
working connection to keep, the new account is stored with its real status, as before.

| Check | Result |
|---|---|
| New regression tests | `switchToAnAccountThatIsNotUsableKeepsTheCurrentConnection`: one case each for plan usage disabled, not eligible, models unavailable and no model. `switchWithNothingUsableToKeepStoresTheNewAccountAsItIs`. Mobile: rejected-switch notice for each reason. |
| Backend `test` | **AI service 261, core 58 passed** |
| Backend `integrationTest` | **32 passed** |
| Mobile `tsc` / `expo lint` / Jest | Clean / no problems / **20 suites, 198 tests passed** |
| Real ChatGPT Plus account, physical iPhone | Not run here |

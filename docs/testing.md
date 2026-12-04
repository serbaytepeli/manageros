# Testing

## Run everything

```bash
scripts/test-all.sh
```

The script runs:
- backend unit tests;
- backend integration tests (needs Docker);
- the mobile typecheck, lint and Jest suite.

It exits with code 2 if the integration tests were skipped because Docker was not running. A skipped suite is
never reported as passed.

## Backend

```bash
cd backend
./gradlew test               # unit and slice tests, both services (no Docker needed)
./gradlew integrationTest    # @Tag("integration"), Testcontainers PostgreSQL 16 (Docker needed)
```

Reports are written to `backend/*/build/reports/tests/`.

| Suite | What it covers |
|---|---|
| AI service: `InternalApiTest` | HMAC signature filter (unsigned, wrong secret, stale timestamp and tampered body are all rejected), public health check, capture/report/refine/transcribe end to end with the deterministic provider, validation errors that do not echo content |
| AI service: `Deterministic*Test`, `RelativeDateParserTest` | Turkish and English extraction rules, relative dates ("yarın", "gelecek cuma", "next Monday"), report blueprints with citations, rewriting |
| AI service: `AnthropicModelClientTest`, `OpenAiModelClientTest` | Provider clients against a local mock HTTP server: request shape, structured output, refusals, truncation, rate limits, errors. No real API is called. |
| AI service: `OutputValidatorTest`, `ProviderConfigurationTest` | Schema validation of model output; `prod` refuses simulated providers unless explicitly allowed |
| Core: `PseudonymizerTest`, `NameRedactorTest` | Aliasing names, including Turkish suffixes and casing; redaction after permanent deletion |
| Core: `FieldEncryptionServiceTest` | AES-GCM round trip, tamper detection, key rotation |
| Core: `InternalRequestSignerTest` | Signatures are compatible with the AI service verifier |
| Core: `AuthAndIsolationIT` | Generic login errors, refresh rotation and reuse detection, logout, cross-user isolation, encryption at rest, export, member and account deletion |
| Core: `WorkflowIT` | Idempotency replay and conflict, follow-up lifecycle with optimistic locking, agenda carry-forward, report pseudonymisation and rejection of invalid AI references |

## Mobile

```bash
cd mobile
npm run typecheck   # tsc --noEmit (strict)
npm run lint        # expo lint
npm test            # Jest + React Native Testing Library
npm run test:ci     # with coverage
```

| Test | What it covers |
|---|---|
| `http.test.ts` | Bearer, language and idempotency headers; a single shared refresh on 401; session expiry; problem-detail and network error mapping |
| `tokenStorage.test.ts` | The refresh token is stored only in SecureStore with `WHEN_UNLOCKED_THIS_DEVICE_ONLY` |
| `cipher.test.ts` | Draft encryption round trip, tamper and wrong-id (AAD) rejection |
| `notificationPlan.test.ts` | Reminder planning, weekday mapping, limits and de-duplication |
| `buildRecords.test.ts`, `reportForm.test.ts` | Smart Capture review rules and report form validation |
| `i18n.test.ts` | Turkish and English have the same keys and no empty strings; notification text stays generic |
| `LoginScreen`, `CaptureScreen`, `LockScreen` | Component behaviour with mocked API |

## End-to-end smoke test

With the stack running (`scripts/load-demo.sh`):

```bash
scripts/smoke-test.sh
```

The script signs in as the demo user and calls the main endpoints: team, dashboard, briefing, follow-ups,
observations, agenda, achievements, ideas, reports, AI status, Smart Capture (including member resolution) and
1:1 report generation. It also checks that no pseudonym alias leaks into a generated report. Pass a base URL
to test another host, for example `scripts/smoke-test.sh http://192.168.1.20:8080`.

## Testing on the iPhone

See [mobile-setup.md](mobile-setup.md). Suggested manual checks:

- sign in, and sign in again after killing the app;
- turn on the app lock, put the app in the background for over a minute, then return;
- Smart Capture: type a note with a team member's name and "yarın" (tomorrow), review the proposals and confirm;
- generate a 1:1 preparation for a member and check the cited observations;
- check that reminders show generic text on the lock screen;
- run an export from Settings → Privacy.

## Continuous integration

`.github/workflows/ci.yml` runs these jobs on every push and pull request:

1. backend unit and integration tests;
2. mobile typecheck, lint, Jest and `npm audit`;
3. gitleaks on the full history;
4. a Trivy filesystem scan;
5. Docker image builds with Trivy image scans;
6. `docker compose config` validation.

A final **CI gate** job succeeds only if every job succeeded. Make it a required check in branch protection.
CodeQL runs in `.github/workflows/codeql.yml`.

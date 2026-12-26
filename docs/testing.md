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
| AI service: `Deterministic*Test`, `RelativeDateParserTest` | Turkish and English extraction rules, relative dates ("yarın", "gelecek cuma", "haftaya", "20 Aralık", "next Monday"), weekday suffixes that must not match other words, report blueprints with citations, rewriting |
| AI service: `IntentClassificationTest` | Task vs observation: every follow-up, observation and ambiguous example run with four different team-member aliases (the name never changes the result), contrast pairs, praise is not an achievement, titles and priority, bare assignment asks for a title, reminder without a time keeps its day |
| AI service: `VoiceCaptureScenariosTest` | Every voice-first scenario with a fixed clock (Wednesday 16 December 2026): Ahmet/Friday task title and date, Monday deadline, Thursday 09:00 reminder, reminder without a time (question, never invented), critical item, positive and development observations, completion and reschedule against open follow-ups (including ambiguous matches), achievement, "bu konuyu" with and without context, several records in one note, unknown names |
| AI service: `NaturalCaptureTest` | Whole-note reading with a fixed clock (Saturday 26 December 2026): the four-sentence Ahmet command gives one critical task due 1 January 2027 with a reminder on 31 December (also as unpunctuated dictation); the seven required scenarios; two people in one sentence give two tasks, "A ve B" does not; all date phrases (cumaya kadar, son gün cuma, yarına kadar, üç gün içerisinde, iki hafta sonra, ay sonuna kadar, önümüzdeki çarşamba, 15 Ocak'a kadar, ...) in the same and in a follow-on sentence; year and month rollover, same-day deadlines, suffix and case variants |
| Core: `SmartCaptureIT` (voice-first) | Reminder without a time gets the manager's default time (09:00, or a changed setting), or a question when that time has passed; `teamMemberId` assigns unnamed proposals and keeps named ones; another manager's member gives `404 team-member-not-found` |
| AI service: `AnthropicModelClientTest`, `OpenAiModelClientTest` | Provider clients against a local mock HTTP server: request shape, structured output, refusals, truncation, rate limits, errors. No real API is called. |
| AI service: `OutputValidatorTest`, `ProviderConfigurationTest` | Schema validation of model output; the date engine overrides model dates; model reminder times are never used without the user's words; unknown follow-up keys are rejected; `prod` refuses simulated providers unless explicitly allowed |
| Core: `PseudonymizerTest`, `NameRedactorTest` | Aliasing names, including Turkish suffixes and casing; redaction after permanent deletion |
| Core: `FieldEncryptionServiceTest` | AES-GCM round trip, tamper detection, key rotation |
| Core: `InternalRequestSignerTest` | Signatures are compatible with the AI service verifier |
| Core: `AuthAndIsolationIT` | Generic login errors, refresh rotation and reuse detection, logout, cross-user isolation, encryption at rest, export, member and account deletion |
| Core: `CaptureServiceTest` | Detection of completion and reschedule words (Turkish folding) that decides whether open follow-ups are sent |
| Core: `SmartCaptureIT` | Ahmet/Friday end to end against PostgreSQL (names pseudonymised, one confirmation, retry with the same key, `409` on a second confirm, dashboard count equals list count), reminder instant in Europe/Istanbul, reminders in the past, ambiguous and unknown employees, complete and reschedule (existing reminder kept), unknown follow-up key, tenant isolation for follow-ups and drafts, several records, discarded drafts |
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
| `buildRecords.test.ts`, `reportForm.test.ts` | Smart Capture review rules (open questions block saving, no invented details, explicit reminders, complete and reschedule actions, type correction keeps extracted fields, a reminder without a time blocks saving until a time or an explicit skip) and report form validation |
| `briefing.test.ts` | Briefing order (critical first, then most overdue), "3 gündür gecikmiş" / today / tomorrow labels, long dates with weekday, reminder signature |
| `i18n.test.ts` | Turkish and English have the same keys and no empty strings; notification text stays generic |
| `LoginScreen`, `CaptureScreen`, `LockScreen` | Component behaviour with mocked API |
| `StatGrid.test.tsx` | Dashboard counters: digits 0–9, 10, 25, 99, 100 render on one line with a line height ≥ 1.2 × font size; 2 × 2 on phone widths 320–430 pt and 4 columns on tablets in TR and EN; fewer columns at larger text sizes; equal card widths |
| `CaptureScreen.test.tsx` | Type correction (unclear note blocks saving until Takip/Gözlem is chosen; follow-up corrected to observation), review shows type, member, title, priority and date, reminder-time question (preset, typed, invalid, explicit skip), in-app voice-not-enabled message shown once. Also: typed Ahmet/Friday scenario with one-tap confirmation, reminder line, unknown and ambiguous names, several records, completion, cancel, double-tap sends one request, transcript to analysis, recording stop and cancel, keyboard dictation fallback, header microphone, manual entry, translated errors |
| `CaptureScreen.test.tsx` (one-confirmation card) | The full Ahmet command card (task, assignee, due 1 January 2027, reminder 31 December 09:00 "varsayılan saat", Kritik) saves with one tap and no manual fields; normal priority, empty due date and type buttons are hidden; Düzenle shows type, fields and reminder time; no unrequested reminder; member preselected from a member page |
| `MemberTasks.test.tsx` | Member page: open / overdue / completed counts for that member only (cancelled not counted), open list with due dates and critical mark, completed tasks folded, rows open the task, "Görev ata" opens capture with the member |
| `labels.test.ts`, `ObservationEditScreen.test.tsx` | Built-in competencies and agenda categories show TR/EN names, never ids; custom names kept; competencies filtered by role |
| `TabsLayout.test.tsx` | Tapping Takip in the tab bar opens it on Tümü |
| `DashboardScreen.test.tsx`, `FollowUpsScreen.test.tsx` | Cards open the matching filtered list (a repeated tap re-applies it), counts equal the list, filters in order Tümü → Tamamlanan wrapping without horizontal scroll, Tümü as default and as reset, filter kept after returning from a task, refresh success and failure (data kept, message shown), briefing order and detail navigation |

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

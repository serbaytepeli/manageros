# Architecture

## Overview

```
 iPhone / Android (Expo app)
   │  HTTPS/HTTP + JWT bearer            (LAN IP of the Mac during development)
   ▼
 manager-core-service  :8080  ──────────►  PostgreSQL 16 (Flyway, encrypted text columns)
   │  HMAC-signed JSON, pseudonymised
   ▼
 manager-ai-service    :8081 (internal only, no published port)
   │  only when explicitly enabled AND the user consented
   ▼
 Anthropic Claude / OpenAI   (optional)
```

- **One manager per account.** Every row is owned by a user (`owner_id`), and every query filters on the
  authenticated user. Integration tests check cross-user isolation.
- **Core owns all data.** The AI service is stateless. It receives a minimal, pseudonymised context and returns
  structured JSON, which core validates before storing.
- **Deterministic first.** The default AI provider is a local rule engine (`deterministic`), so the product
  works fully offline and without API keys. Its output is clearly labelled as simulated.

## Core service (`backend/manager-core-service`)

Spring Boot 4.1 (Spring Framework 7, Hibernate 7, Jackson 3), Java 21 with virtual threads.

| Package | Responsibility |
|---|---|
| `auth` | Registration, login, JWT access tokens (HS256, 15 min), refresh-token rotation with reuse detection, sessions, login rate limiting |
| `user` | Profile, preferences (language, time zone, AI settings, notification settings) |
| `team`, `competency` | Team members, role history, competency frameworks per role |
| `observation` | Observations with impact, competencies, tags, evidence coverage |
| `followup` | Follow-ups, reminders, recurrence, history, overdue view |
| `agenda` | Weekly executive agenda, categories, carry-forward |
| `achievement`, `strategy` | Achievements; strategic ideas and their conversion into achievements |
| `meeting` | Meeting notes |
| `report` | AI reports (1:1 prep, reviews, feedback, strategy analysis) with versions, citations and review state |
| `capture` | Smart Capture: text or audio → proposed records → confirmed records |
| `ai` | `AiGateway` (preferences, consent, daily limits), `AiServiceClient` (HMAC), `Pseudonymizer` |
| `dashboard` | Counts and the deterministic daily briefing |
| `privacy` | Export, content erasure, account deletion; retention job |
| `notification` | Device registration for reminders |
| `demo` | Synthetic demo seeder (only with the `demo` or `dev` profile) |
| `common` | Errors (RFC 9457), idempotency, field encryption, request size limits |

Persistence: PostgreSQL 16. The schema is created by Flyway (`V1__initial_schema.sql`), and Hibernate runs with
`ddl-auto: validate`. Free-text fields that may contain sensitive content are encrypted with AES-256-GCM, using
key-id prefixes so keys can be rotated. Examples are observation text, follow-up descriptions, report
content and drafts.

## AI service (`backend/manager-ai-service`)

A stateless Spring Boot service with three operations: capture extraction, report generation and text
refinement, plus speech transcription. Providers:

- `deterministic`: a local Turkish/English rule engine (default).
- `anthropic`: Claude via the official Java SDK (`claude-opus-5-5` by default).
- `openai`: OpenAI chat completions; optional speech-to-text.

Every request must carry a valid HMAC-SHA256 signature over the timestamp, method, path and body. Unsigned,
stale (more than 5 minutes) or tampered requests get a 401. See [ai.md](ai.md).

## Mobile app (`mobile/`)

- Expo Router with an `(auth)` group and an `(app)` group gated by `Stack.Protected`, plus tabs for Dashboard,
  Team, Capture, Follow-ups and More.
- TanStack Query holds server state in memory only. Nothing from the API is persisted to disk.
- The access token is kept in memory (Zustand). The refresh token is in SecureStore
  (`WHEN_UNLOCKED_THIS_DEVICE_ONLY`).
- Drafts (Smart Capture text) are AES-GCM encrypted in SQLite, with the key in SecureStore, and expire after 7 days.
- An optional biometric lock re-locks after 60 s in the background.
- Local reminders through `expo-notifications` use generic lock-screen text.
- i18n: Turkish by default; English when the device language is English or the user chooses it.

## Key flows

**Smart Capture**: text or audio is sent to core. `AiGateway` checks preferences, consent and limits. Core
pseudonymises names, calls the AI service and maps aliases back to member ids. The proposals are stored as an
encrypted draft and shown for review. Only confirmed records are created, idempotently.

**Report generation**: core assembles the evidence (observations, achievements, follow-ups) for the
period and computes coverage warnings, pseudonymises it and calls the AI service. It then checks that every
citation refers to a record it sent and stores a new report version. Reports start as drafts that the
manager reviews.

**Daily briefing**: computed deterministically in core, without AI. It lists:
- follow-ups that are due today, overdue or critical;
- follow-ups waiting on someone else's response;
- upcoming deadlines;
- the weekly-report reminder;
- team members with no observation in the last 45 days.

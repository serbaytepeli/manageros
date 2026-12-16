# ManagerOS

ManagerOS is a personal management assistant for technology managers. It keeps one manager's team notes,
observations, follow-ups, weekly executive agenda, achievements and strategic ideas in one place, and helps
turn them into 1:1 preparation, performance-review drafts and communication. The app works in Turkish by
default and also in English.

> **AI is an assistant, not a judge.** ManagerOS never ranks, scores or compares people and never recommends
> employment decisions. All AI output is a draft for the manager to review.

## What is in this repository

| Path | Contents |
|---|---|
| `mobile/` | iOS/Android app — React Native, Expo SDK 58, TypeScript (strict), Expo Router |
| `backend/manager-core-service` | Core REST API — Spring Boot 4.1, Java 21, PostgreSQL 16, Flyway |
| `backend/manager-ai-service` | Internal AI service — local rule engine by default; Anthropic Claude or OpenAI when enabled |
| `infrastructure/` | How the Docker Compose stack and CI pipeline fit together |
| `scripts/` | Setup, start/stop, demo data, migrations, tests, smoke test, mobile start |
| `docs/` | Architecture, security and privacy, AI, API, mobile setup, testing, operations |
| `.github/` | CI (tests, secret scanning, Trivy, CodeQL), Dependabot |

## Features

- **Team**: members, roles, seniority, role history, competencies per role.
- **Observations**: positive or developmental notes tied to competencies and impact, with evidence coverage
  warnings when an annual review would be based on thin or one-sided evidence.
- **AI performance and 1:1 coach**: 1:1 preparation, annual and mid-year review drafts, development and feedback conversations. Every
  draft cites the records it used and keeps version history.
- **Follow-ups**: due dates, reminders, recurrence, snooze, overdue view, optimistic locking.
- **Weekly executive agenda**: categories, project status, business impact, carry-forward to next week.
- **Achievements and strategy**: record outcomes, develop ideas with
  five strategy modes (for example roadmap builder), and turn a delivered idea into an achievement.
- **Voice-first Smart Capture**: speak or type a free-form note, for example *"Ahmet'e ithalat işlemleriyle
  ilgili cumaya kadar bitirmesi gereken bir görev verdim."* ManagerOS proposes the records: follow-ups with
  person, due date and explicit reminders, observations, agenda items, achievements, ideas, and completing
  or rescheduling an existing follow-up. They are shown in a compact preview and saved with one
  confirmation. A microphone button is on every main tab. See [docs/voice-capture.md](docs/voice-capture.md).
- **AI Communication Coach**: rewrite a message to be clearer, more concise, more professional or warmer.
- **Daily briefing and dashboard**: deterministic summary with critical and most-overdue items first. The
  dashboard cards open the matching filtered list. Pull-to-refresh shows the last update time.
- **Privacy**: biometric app lock, encrypted on-device drafts, generic lock-screen notifications, full data
  export, per-member permanent deletion, account deletion.

## Quick start: Mac + iPhone

Prerequisites: Docker Desktop, Node.js 22 LTS, and Expo Go (SDK 58) on the iPhone. The Mac and the iPhone must
be on the same Wi-Fi network.

1. Create `.env` with random secrets. It is never committed.

   ```bash
   scripts/setup-env.sh
   ```

2. Start the backend with the synthetic demo account (16 fictional Turkish team members). The script prints
   the demo password.

   ```bash
   scripts/load-demo.sh
   ```

3. Start the mobile dev server. It detects the Mac's LAN IP and points the app at it.

   ```bash
   scripts/mobile-start.sh
   ```

4. Scan the QR code with the iPhone camera, then sign in as `demo@manageros.local` with the printed password.

> On the iPhone, `localhost` is the phone itself, not your Mac. The app must use the Mac's LAN IP, for example
> `http://192.168.1.20:8080`. `scripts/mobile-start.sh` sets this for you. See
> [docs/mobile-setup.md](docs/mobile-setup.md) for details and troubleshooting.

Without demo data, use `scripts/start.sh` and register a new account in the app.

## Tests

```bash
scripts/test-all.sh
```

This runs backend unit tests, backend integration tests (Testcontainers; needs Docker), and the mobile
typecheck, lint and Jest suite. With the stack running, `scripts/smoke-test.sh` exercises the API end to end.
See [docs/testing.md](docs/testing.md).

## Documentation

- [Architecture](docs/architecture.md)
- [Security and privacy](docs/security-and-privacy.md)
- [AI design and configuration](docs/ai.md)
- [Voice-first capture and dashboard](docs/voice-capture.md)
- [API](docs/api.md)
- [Mobile setup (iPhone)](docs/mobile-setup.md)
- [Demo data](docs/demo-data.md)
- [Testing](docs/testing.md)
- [Operations](docs/operations.md)
- [Implementation progress](docs/implementation-progress.md)

## Status

This is the initial implementation for local use and evaluation. It is not deployed anywhere and is not
published to any app store. Known limitations are listed in [docs/operations.md](docs/operations.md#known-limitations).

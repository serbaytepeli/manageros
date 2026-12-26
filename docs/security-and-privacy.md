# Security and privacy

ManagerOS stores a manager's personal notes about people. The design assumes this content is sensitive and
keeps it under the manager's control.

## Data protection

| Area | Measure |
|---|---|
| Transport | Use HTTPS in any shared deployment. The local Compose stack uses HTTP on the LAN for development only. The ChatGPT sign-in callback is plain HTTP on `127.0.0.1` because OpenAI requires a loopback redirect; every call to OpenAI is HTTPS. See [chatgpt-subscription.md → Transport security](chatgpt-subscription.md#transport-security-local-http-and-production-https). |
| Passwords | Spring Security delegating encoder (bcrypt). Login errors are generic. Failed attempts are limited per account and per client address (5 per 15 minutes). |
| Tokens | HS256 JWT access tokens (15 minutes). Opaque refresh tokens (30 days, stored hashed) are rotated on every use. Reuse of a rotated token revokes the whole session. Logout and "log out everywhere" revoke sessions server-side. |
| Data at rest | Sensitive free text is encrypted with AES-256-GCM per column (`EncryptedStringConverter`). This covers observations, follow-ups, agenda items, achievements, strategic ideas, meeting notes, reports and versions, capture drafts, profile notes, idempotency responses and ChatGPT plan tokens. Ciphertexts carry a key id so keys can be rotated (`MANAGEROS_ENCRYPTION_ACTIVE_KEY_ID`). |
| Isolation | Every record is owned by one user and every query filters by owner. Integration tests cover this. |
| Errors | RFC 9457 problem details with stable codes. No stack traces or messages leak. Validation errors do not echo submitted content. |
| Request limits | JSON bodies are limited to 256 KB and audio uploads to 10 MB. |
| Idempotency | `Idempotency-Key` on creates prevents duplicates. Stored responses are encrypted and expire. |
| Audit | Security-relevant events are stored as type + resource id only, never content. References are detached when personal data is permanently deleted. |
| Logging | No request bodies, prompts, AI responses, note contents, passwords or tokens are logged. Provider HTTP clients log at WARN. |
| API docs | OpenAPI/Swagger UI is disabled in `prod` unless `MANAGEROS_API_DOCS_ENABLED=true`. |

## Mobile app

- The refresh token lives in the iOS Keychain or Android Keystore through SecureStore with
  `WHEN_UNLOCKED_THIS_DEVICE_ONLY`. There is no fallback to weaker storage. If SecureStore is unavailable, the
  user is not kept signed in.
- The access token and all API data stay in memory only (TanStack Query without persistence).
- Smart Capture drafts are encrypted with AES-GCM (`@noble/ciphers`). The key is in SecureStore. Drafts are
  bound to their id (AAD) and expire after 7 days.
- An optional Face ID / Touch ID / passcode app lock re-locks after 60 seconds in the background.
- Notifications on the lock screen show generic text (for example "You have reminders waiting for today."), never names or note
  content.
- Voice recordings are deleted from the device right after upload. The server does not store audio.
- Signing out clears tokens, drafts, scheduled notifications and the in-memory cache.

## AI and personal data

- **Off by default.** External AI providers are used only when an operator configures them
  (`MANAGEROS_AI_PROVIDER=anthropic|openai` plus a key) **and** the user grants consent in Settings. Consent
  names the processing destination and can be withdrawn at any time.
- **ChatGPT plan (`chatgpt_subscription`).** Each manager connects their own ChatGPT account through OpenAI's
  official Sign in with ChatGPT flow. The connection is bound to that one ManagerOS account. Its tokens are
  encrypted at rest, never sent to the phone and never logged, and they travel to the AI service only inside
  the HMAC-signed request. The loopback callback is published on the Mac's `127.0.0.1` only. There is no
  fallback to a paid API. Details: [chatgpt-subscription.md](chatgpt-subscription.md).
- **Pseudonymisation.** Before any AI call, core replaces team member names with aliases (`EMPLOYEE_A`, ...),
  and also removes them from free text. Aliases are mapped back only inside core.
- **Minimal context.** Only the records needed for the request are sent: for example the observations of one
  member for one period. Smart Capture sends open follow-up titles, pseudonymised, only when the note contains
  a completion or reschedule word, and the model can refer to them only by temporary keys.
- **No ids or SQL from the model.** AI output never contains database ids or queries. The core resolves
  aliases and keys, checks that every record belongs to the user, and saves through its normal services.
  Employees are never created from AI output.
- **Voice.** Audio is recorded only after the user taps the microphone, and permission is requested at that
  moment. The file is deleted from the phone after upload, or immediately on cancel. The server keeps audio
  in memory only. Server-side transcription with an external provider needs the same consent as text.
- **Validated output.** AI output is parsed against a schema. Citations must refer to records that were
  actually sent, or the result is rejected (`ai-invalid-reference`).
- **No judgements.** Prompts forbid rating, scoring, ranking or comparing people and recommending employment
  decisions (hiring, firing, promotion, pay). Reports are drafts that need the manager's review.
- **Simulated output is always labelled.** The local engine's output is marked as simulated in the API and the
  app. The `prod` profile refuses simulated providers unless `MANAGEROS_AI_ALLOW_SIMULATED=true` is set
  deliberately.
- **Per-user daily limit** on AI requests (default 200).

## User rights

| Right | How |
|---|---|
| Access / portability | Settings → Privacy → Export. Produces a full JSON export of the account (`GET /api/v1/privacy/export`). |
| Erasure of a person | Team member → Delete permanently. Removes the member and their observations, follow-ups, meeting notes and reports, and redacts their name from other free text. Audit references are detached. |
| Erase all content | Settings → Privacy → Erase content (password confirmation). Keeps the account. |
| Account deletion | Settings → Privacy → Delete account (password confirmation). Deletes everything. |
| Retention | Optional per-user retention: archived members and archived reports are purged after N days by a daily job. Expired drafts, idempotency keys and stale sessions are cleaned up automatically. |

## Secrets

- All secrets come from the environment. `scripts/setup-env.sh` generates `.env` with random values
  (permissions 600). `.env` is gitignored, and `.env.example` contains placeholders only.
- The `prod` profile has no default secrets. The service does not start if one is missing.
- CI runs gitleaks on the full history. The allowlist (`.gitleaks.toml`) covers only test placeholders.
- **Recommended GitHub settings**: enable *Secret scanning* and *Push protection* under
  Settings → Code security, and make the `CI gate` check required on the default branch.

## Supply chain

- Dependabot is configured for Gradle, npm, Docker and GitHub Actions.
- CI runs Trivy (filesystem: vulnerabilities, secrets and misconfiguration; container images:
  vulnerabilities) and fails on HIGH/CRITICAL findings. It also runs `npm audit --omit=dev --audit-level=high`
  and CodeQL for Java and TypeScript.
- Runtime images are Alpine JRE 25 (LTS; code is compiled for Java 21), run as a non-root user, upgrade OS packages at build time and include
  healthchecks.

## Reporting a vulnerability

Please do not open a public issue. Contact the repository owner privately.

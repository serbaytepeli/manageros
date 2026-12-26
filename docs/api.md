# API

The core service exposes a JSON REST API under `/api/v1`. The AI service is internal and is not part of the
public API.

## Conventions

| Topic | Convention |
|---|---|
| Base URL | `http://<host>:8080/api/v1`. On a physical phone, use the Mac's LAN IP (see [mobile-setup.md](mobile-setup.md)). |
| Auth | `Authorization: Bearer <access token>`. Get tokens from `POST /auth/login` or `/auth/register`, and renew them with `POST /auth/refresh`. Refresh tokens rotate, so always store the newest one. |
| Language | `Accept-Language: tr` or `en` selects the language of generated text and messages. |
| Dates | ISO-8601. `LocalDate` is `2026-03-11`; instants are UTC (`2026-03-11T08:30:00Z`). "Today" is computed in the user's time zone (preferences). |
| Idempotency | Create endpoints accept `Idempotency-Key: <uuid>`. The same key with the same body replays the first response. The same key with a different body returns `409 idempotency-key-reused`. |
| Concurrency | Updates include the `version` they read. If it is stale, the response is `409 version-conflict`. |
| Errors | [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) `application/problem+json` with a stable `code`, plus `fieldErrors` for validation. Messages never echo submitted content. |
| Limits | 256 KB per JSON body; 10 MB per audio upload; Smart Capture text up to 6,000 characters. |
| Health | `GET /actuator/health` (public). |

## OpenAPI

Interactive docs are served only when both `MANAGEROS_API_DOCS_ENABLED=true` and `MANAGEROS_API_DOCS_PUBLIC=true`
are set. Otherwise the security filter denies them. The `prod` profile always keeps them private, so this works
with the `dev` profile or the Compose `demo` profile only. For local exploration, add both to `.env` and
restart core (`scripts/load-demo.sh`):

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

Do not expose them on a shared network.

A snapshot of the generated specification is kept in [openapi.json](openapi.json). Regenerate it after API
changes with `curl -s localhost:8080/v3/api-docs` while docs are enabled.

## Endpoints

| Area | Method | Path | Handler |
|---|---|---|---|
| Achievement | `GET` | `/api/v1/achievements` | list |
| Achievement | `GET` | `/api/v1/achievements/{id}` | get |
| Achievement | `POST` | `/api/v1/achievements` | create |
| Achievement | `PUT` | `/api/v1/achievements/{id}` | update |
| Achievement | `DELETE` | `/api/v1/achievements/{id}` | delete |
| Agenda | `GET` | `/api/v1/agenda/categories` | categories |
| Agenda | `POST` | `/api/v1/agenda/categories` | createCategory |
| Agenda | `PUT` | `/api/v1/agenda/categories/{id}` | updateCategory |
| Agenda | `POST` | `/api/v1/agenda/categories/reorder` | reorder |
| Agenda | `DELETE` | `/api/v1/agenda/categories/{id}` | deleteCategory |
| Agenda | `GET` | `/api/v1/agenda/items` | items |
| Agenda | `GET` | `/api/v1/agenda/items/{id}` | get |
| Agenda | `POST` | `/api/v1/agenda/items` | create |
| Agenda | `PUT` | `/api/v1/agenda/items/{id}` | update |
| Agenda | `DELETE` | `/api/v1/agenda/items/{id}` | delete |
| Agenda | `GET` | `/api/v1/agenda/carry-forward-candidates` | candidates |
| Agenda | `POST` | `/api/v1/agenda/carry-forward` | carryForward |
| Agenda | `POST` | `/api/v1/agenda/items/import` | importRecords |
| Ai | `GET` | `/api/v1/ai/status` | status |
| Ai | `POST` | `/api/v1/ai/refine` | refine |
| Ai | `GET` | `/api/v1/ai-usage` | usage |
| ChatGPT plan | `GET` | `/api/v1/ai/chatgpt` | status |
| ChatGPT plan | `POST` | `/api/v1/ai/chatgpt/connect` | connect |
| ChatGPT plan | `POST` | `/api/v1/ai/chatgpt/recheck` | check the account again (model list, eligibility); returns the status |
| ChatGPT plan | `GET` | `/api/v1/ai/chatgpt/models` | models |
| ChatGPT plan | `PUT` | `/api/v1/ai/chatgpt/model` | selectModel |
| ChatGPT plan | `DELETE` | `/api/v1/ai/chatgpt/connection` | disconnect |
| Auth | `POST` | `/api/v1/auth/register` | register |
| Auth | `POST` | `/api/v1/auth/login` | login |
| Auth | `POST` | `/api/v1/auth/refresh` | refresh |
| Auth | `POST` | `/api/v1/auth/logout` | logout |
| Auth | `POST` | `/api/v1/auth/logout-all` | logoutAll |
| Auth | `GET` | `/api/v1/auth/sessions` | sessions |
| Auth | `DELETE` | `/api/v1/auth/sessions/{id}` | revokeSession |
| Auth | `POST` | `/api/v1/auth/change-password` | changePassword |
| Capture | `POST` | `/api/v1/smart-capture/analyze` | analyze |
| Capture | `GET` | `/api/v1/smart-capture/drafts/{id}` | get |
| Capture | `POST` | `/api/v1/smart-capture/drafts/{id}/confirm` | confirm |
| Capture | `POST` | `/api/v1/smart-capture/drafts/{id}/discard` | discard |
| Capture | `POST` | `/api/v1/smart-capture/transcriptions` | transcribe |
| Competency | `GET` | `/api/v1/competencies` | list |
| Competency | `POST` | `/api/v1/competencies` | create |
| Competency | `PUT` | `/api/v1/competencies/{id}` | update |
| Competency | `POST` | `/api/v1/competencies/{id}/archive` | archive |
| Competency | `POST` | `/api/v1/competencies/{id}/restore` | restore |
| Dashboard | `GET` | `/api/v1/dashboard` | dashboard |
| Dashboard | `GET` | `/api/v1/dashboard/briefing` | briefing |
| FollowUp | `GET` | `/api/v1/follow-ups` | search |
| FollowUp | `GET` | `/api/v1/follow-ups/counts` | counts |
| FollowUp | `GET` | `/api/v1/follow-ups/open` | open |
| FollowUp | `GET` | `/api/v1/follow-ups/{id}` | get |
| FollowUp | `POST` | `/api/v1/follow-ups` | create |
| FollowUp | `PUT` | `/api/v1/follow-ups/{id}` | update |
| FollowUp | `DELETE` | `/api/v1/follow-ups/{id}` | delete |
| FollowUp | `POST` | `/api/v1/follow-ups/{id}/complete` | complete |
| FollowUp | `POST` | `/api/v1/follow-ups/{id}/reopen` | reopen |
| FollowUp | `POST` | `/api/v1/follow-ups/{id}/reschedule` | reschedule |
| FollowUp | `POST` | `/api/v1/follow-ups/{id}/snooze` | snooze |
| FollowUp | `POST` | `/api/v1/follow-ups/{id}/status` | status |
| FollowUp | `POST` | `/api/v1/follow-ups/{id}/notes` | note |
| MeetingNote | `GET` | `/api/v1/meeting-notes` | list |
| MeetingNote | `GET` | `/api/v1/meeting-notes/{id}` | get |
| MeetingNote | `POST` | `/api/v1/meeting-notes` | create |
| MeetingNote | `PUT` | `/api/v1/meeting-notes/{id}` | update |
| MeetingNote | `DELETE` | `/api/v1/meeting-notes/{id}` | delete |
| Notification | `PUT` | `/api/v1/notifications/devices` | register |
| Notification | `GET` | `/api/v1/notifications/devices` | list |
| Notification | `DELETE` | `/api/v1/notifications/devices/{id}` | delete |
| Observation | `GET` | `/api/v1/observations` | search |
| Observation | `GET` | `/api/v1/observations/{id}` | get |
| Observation | `POST` | `/api/v1/observations` | create |
| Observation | `PUT` | `/api/v1/observations/{id}` | update |
| Observation | `DELETE` | `/api/v1/observations/{id}` | delete |
| Observation | `GET` | `/api/v1/observations/coverage/{teamMemberId}` | coverage |
| Privacy | `GET` | `/api/v1/privacy/export` | export |
| Privacy | `POST` | `/api/v1/privacy/erase-content` | erase |
| Privacy | `POST` | `/api/v1/privacy/delete-account` | deleteAccount |
| Report | `GET` | `/api/v1/reports` | list |
| Report | `GET` | `/api/v1/reports/{id}` | get |
| Report | `GET` | `/api/v1/reports/{id}/versions/{number}` | version |
| Report | `POST` | `/api/v1/reports/generate` | generate |
| Report | `POST` | `/api/v1/reports` | createManual |
| Report | `POST` | `/api/v1/reports/{id}/regenerate` | regenerate |
| Report | `PUT` | `/api/v1/reports/{id}/content` | updateContent |
| Report | `POST` | `/api/v1/reports/{id}/review` | review |
| Report | `POST` | `/api/v1/reports/{id}/archive` | archive |
| Report | `POST` | `/api/v1/reports/{id}/refine` | refine |
| Report | `GET` | `/api/v1/reports/{id}/export` | export |
| Report | `DELETE` | `/api/v1/reports/{id}` | delete |
| StrategicIdea | `GET` | `/api/v1/strategic-ideas` | list |
| StrategicIdea | `GET` | `/api/v1/strategic-ideas/{id}` | get |
| StrategicIdea | `POST` | `/api/v1/strategic-ideas` | create |
| StrategicIdea | `PUT` | `/api/v1/strategic-ideas/{id}` | update |
| StrategicIdea | `POST` | `/api/v1/strategic-ideas/{id}/archive` | archive |
| StrategicIdea | `DELETE` | `/api/v1/strategic-ideas/{id}` | delete |
| StrategicIdea | `POST` | `/api/v1/strategic-ideas/{id}/convert-to-achievement` | convert |
| Team | `GET` | `/api/v1/team-members` | list |
| Team | `GET` | `/api/v1/team-members/{id}` | get |
| Team | `POST` | `/api/v1/team-members` | create |
| Team | `PUT` | `/api/v1/team-members/{id}` | update |
| Team | `POST` | `/api/v1/team-members/{id}/archive` | archive |
| Team | `POST` | `/api/v1/team-members/{id}/restore` | restore |
| Team | `POST` | `/api/v1/team-members/{id}/permanent-delete` | permanentDelete |
| Preferences | `GET` | `/api/v1/preferences` | get |
| Preferences | `PUT` | `/api/v1/preferences` | update |
| Preferences | `POST` | `/api/v1/preferences/external-ai-consent` | consent |
| User | `GET` | `/api/v1/users/me` | me |
| User | `PUT` | `/api/v1/users/me` | updateProfile |

## Error codes

The mobile app translates every code. Translations live in `mobile/src/i18n/tr.ts` and `en.ts` under `errors`.

`achievement-required` `ai-disabled` `ai-invalid-output` `ai-invalid-reference` `ai-misconfigured` `ai-request-in-progress` `ai-timeout` `ai-unavailable` `ai-usage-limit` `already-archived` `already-completed` `audio-required` `audio-too-large` `audio-unreadable` `builtin-category` `capture-too-long` `category-in-use` `category-name-required` `competency-archived` `competency-not-found` `competency-role-mismatch` `confirmation-mismatch` `data-integrity-violation` `draft-expired` `draft-not-pending` `email-unavailable` `external-ai-consent-required` `follow-up-closed` `forbidden` `idea-archived` `idea-not-implemented` `idempotency-in-progress` `idempotency-key-reused` `internal-error` `invalid-credentials` `invalid-current-password` `invalid-date-range` `invalid-idempotency-key` `invalid-joined-date` `invalid-left-date` `invalid-month` `invalid-observation-selection` `invalid-order` `invalid-refresh-token` `invalid-snooze` `invalid-sort` `invalid-time-zone` `invalid-variant` `item-resolved` `malformed-request` `method-not-allowed` `month-requires-year` `no-agenda-category` `not-archived` `not-closed` `not-found` `not-regenerable` `password-unchanged` `payload-too-large` `period-too-long` `record-payload-missing` `refresh-token-reused` `report-archived` `review-required` `strategic-idea-required` `team-member-not-found` `team-member-required` `too-many-attempts` `unauthenticated` `unsupported-audio` `unsupported-report-type` `validation-failed` `version-conflict` 

## Example: register, capture, confirm

```bash
API=http://localhost:8080/api/v1
TOKEN=$(curl -s -X POST $API/auth/register -H 'Content-Type: application/json' \
  -d '{"email":"me@example.com","password":"a-long-password","displayName":"Me","deviceName":"curl"}' \
  | python3 -c 'import json,sys;print(json.load(sys.stdin)["accessToken"])')

curl -s -X POST $API/smart-capture/analyze -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: $(uuidgen)" \
  -d '{"text":"Yarın bütçe onayını takip et."}'
# Optional: "teamMemberId": "<member id>" assigns proposals that name nobody to that member ("Görev ata").
# → { "id": "<draft id>", "status": "PENDING_REVIEW", "proposals": [ { "type": "FOLLOW_UP", ... } ], "simulated": true, ... }

curl -s -X POST $API/smart-capture/drafts/<draft id>/confirm -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: $(uuidgen)" \
  -d '{"records":[ ...the proposals you accept, edited as needed... ]}'
```

Confirm records:
- Each confirm record names its `type` and carries one matching body: `observation`, `followUp`,
  `agendaItem`, `achievement`, `strategicIdea` or `meetingNote`.
- `COMPLETE_FOLLOW_UP` and `RESCHEDULE_FOLLOW_UP` carry
  `followUpAction: { followUpId, dueDate?, reminderAt? }`.
  - The follow-up must belong to the caller.
  - Rescheduling requires `dueDate`. A missing `reminderAt` keeps the existing reminder.
- Proposals can include `reminderAt` (an instant, present only when the note asked for a reminder with a
  time), `targetFollowUp` and `candidateFollowUps`.
- `reminderDate` (additive, nullable): the day of a requested reminder whose time was not given. It is set only
  together with the `REMINDER_TIME_REQUIRED` clarification. The app asks for a time, or the manager explicitly
  continues without a reminder.
- The clarification `INTENT_UNCLEAR` means the note did not clearly say whether it is a follow-up or an
  observation. The app requires the manager to choose before saving.
- A draft can be confirmed once. Retrying with the same `Idempotency-Key` returns the first response.
  Another confirm returns `409 draft-not-pending`.

`scripts/smoke-test.sh` is a complete, runnable walkthrough of the main endpoints.

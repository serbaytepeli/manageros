# AI design and configuration

## Principles

1. **Assist, never decide.** AI drafts text from the manager's own notes. It never rates, scores, ranks or
   compares people, and never recommends hiring, firing, promotion or pay. This rule is written into every
   prompt (`manager-ai-service/src/main/resources/prompts/*.v<n>.md`).
2. **Off by default.** No data leaves the machine unless an operator configures an external provider **and**
   the user gives consent in the app.
3. **Transparent.** Each result records the provider, model, prompt version, token usage and whether it was
   simulated. The app shows which provider produced a result. Simulated output is always labelled.
4. **Grounded.** Reports cite the records they are based on. Citations to records that were not sent are
   rejected. Coverage warnings appear when the evidence is thin (few observations, long gaps, only positive or
   only developmental notes).
5. **Private.** Names are pseudonymised before any AI call, and prompts and responses are not logged.

## Providers

| `MANAGEROS_AI_PROVIDER` | What it does | Data leaves the machine | Simulated |
|---|---|---|---|
| `deterministic` (default) | Local Turkish/English rule engine: capture extraction (record types, relative dates such as "yarın" / "next Friday", member aliases), template-based reports with citations, phrase-level rewriting | No | Yes (labelled) |
| `anthropic` | Claude through the official Anthropic Java SDK. Default model `claude-opus-5-5` with structured JSON output and `effort` (default `medium`). | Yes, to the Anthropic API | No |
| `openai` | OpenAI chat completions with JSON schema output | Yes, to the OpenAI API | No |
| `chatgpt_subscription` | Each manager's **own ChatGPT plan** through OpenAI's official Sign in with ChatGPT flow. No API key; never billed to a paid API. Streaming Responses API, model chosen per manager from their account's list. See [chatgpt-subscription.md](chatgpt-subscription.md). | Yes, to OpenAI under the manager's ChatGPT plan | No |

Speech-to-text (`MANAGEROS_SPEECH_PROVIDER`):

| Value | Behaviour |
|---|---|
| `none` (default) | No server transcription. The app's microphone button points to the phone keyboard's dictation key (real voice input, free, works in Expo Go). Typing always works. |
| `simulated` | Returns a placeholder transcript, labelled as simulated. For development only. |
| `openai` | OpenAI transcription (`whisper-1` by default, `MANAGEROS_OPENAI_TRANSCRIPTION_MODEL`). External processing. `MANAGEROS_OPENAI_BASE_URL` can point to any OpenAI-compatible server, including a self-hosted Whisper. |

### Simulated providers in production

The `prod` profile refuses to start with a simulated text or speech provider unless
`MANAGEROS_AI_ALLOW_SIMULATED=true`. The local Compose setup sets this to `true` on purpose so the app works
without keys. Even then, the API (`simulated: true`) and the app label every simulated result.

## Enabling Claude

1. Get an Anthropic API key from the Claude Console.
2. Add the key to `.env` (never commit it):

   ```
   MANAGEROS_AI_PROVIDER=anthropic
   MANAGEROS_ANTHROPIC_API_KEY=<your key>
   # optional
   MANAGEROS_ANTHROPIC_MODEL=claude-opus-5-5
   MANAGEROS_ANTHROPIC_EFFORT=medium
   ```

3. Restart the AI service:

   ```bash
   docker compose up -d ai
   ```

4. In the app, open **Settings → AI** and grant consent for external processing. Until then, AI features
   return `external-ai-consent-required`.

The Anthropic client:
- uses structured outputs (JSON schema) so every response is validated;
- treats `refusal` and `max_tokens` stop reasons as errors;
- opts into server-side refusal fallbacks when the request is declined (`MANAGEROS_ANTHROPIC_REFUSAL_FALLBACK`,
  default `true`);
- retries transient errors twice with an 80-second timeout.

## Using a ChatGPT plan

Set `MANAGEROS_AI_PROVIDER=chatgpt_subscription` and connect each manager's own ChatGPT account under
**Settings → AI → ChatGPT plan**. Setup on a MacBook, the security model and the error codes are in
[chatgpt-subscription.md](chatgpt-subscription.md).

## Request pipeline (core → AI)

1. **`AiGateway`** checks:
   - that AI is enabled in the user's preferences (otherwise manual-only mode, `ai-disabled`);
   - external-processing consent;
   - the per-user daily limit (`MANAGEROS_AI_DAILY_LIMIT`, default 200);
   - that no identical request is already running.
2. **Context assembly** selects only the records needed, for example one member's observations in the period.
3. **`Pseudonymizer`** replaces names with `EMPLOYEE_A`, `EMPLOYEE_B`, ... in structured fields and in free text.
   It handles Turkish case and suffixes, for example "Ayşe'nin".
4. **Signed call**: HMAC-SHA256 over `timestamp`, method, path and body, with a 5-minute skew window.
5. **AI service**: system prompt (versioned, for example `report-generate@v1`) plus the provider call, then
   schema validation (`OutputValidator`).
6. **Core validation**: the core checks:
   - aliases are mapped back to real member ids;
   - unknown aliases or citations are rejected (`ai-invalid-reference`);
   - the result is stored with its provider, model, prompt version and token usage.
7. **Usage**: token counts and an indicative cost estimate are recorded per user (`GET /api/v1/ai-usage`).

## Features using AI

| Feature | Endpoint | Output |
|---|---|---|
| Smart Capture | `POST /api/v1/smart-capture/analyze` | Proposed records for review: observation, follow-up (with an explicit reminder only when one was asked for), agenda item, achievement, strategic idea, meeting note, and completing or rescheduling an existing follow-up |
| Voice capture | `POST /api/v1/smart-capture/transcriptions` (multipart audio) | Transcript for review, then sent to `analyze` |
| Reports | `POST /api/v1/reports/generate` | 1:1 preparation, annual and mid-year review drafts, development conversation, critical feedback, observation summary, weekly executive report, achievement narrative (11 formats), self-performance, strategy analysis (5 modes) |
| Communication Coach | `POST /api/v1/ai/refine`, `POST /api/v1/reports/{id}/refine` | Rewritten text: more professional, more concise, executive-oriented or more constructive |

The daily briefing and dashboard are **not** AI. They are computed deterministically.

## Smart Capture details

- **Prompt:** `capture-extract@v4`. The model returns typed records and copies date and reminder phrases
  verbatim (`dueDateText`, `reminderText`).
- **Whole-note reading (v4 and the local engine):** a note is read as a whole, not sentence by sentence.
  - Sentences that only add a deadline, a reminder or a priority to the previous task ("Son gün olarak cumayı
    verdim. Perşembe günü bana hatırlat. Konu çok kritik.") are merged into that task. They never create
    records of their own.
  - One sentence that hands work to several people ("Ahmet'e ithalat raporunu, Ayşe'ye SWIFT analizini
    atadım.") gives one record per person. "Ahmet ve Ayşe" with a single task is not split.
  - The due date and the reminder date are kept apart. In unpunctuated dictation ("son gün cuma perşembe
    hatırlat") the reminder clause stops at the second day word, so Friday stays the deadline.
  - Titles are normalised to a short imperative ("İthalat işlemlerini tamamla"). Deadline phrases, handover
    verbs and trailing "cuma günü bitirsin" clauses are removed from the title.
- **Member context:** `AnalyzeRequest.teamMemberId` (the "Görev ata" button on a member's page) is applied
  in the core after the AI answers, so it works the same with any provider. Proposals that name nobody are
  assigned to that member, and an unclear task-or-observation note becomes a task for them. Proposals that
  name another member keep that member. The AI still sees only aliases. A member of another manager gives
  `404 team-member-not-found`.
- **Dates and reminders:** the AI service recomputes them with its deterministic engine
  (`RelativeDateParser`, `ReminderParser`) in the user's time zone. Model arithmetic is never trusted.
  - A reminder without a clock time uses the manager's **default reminder time** (`user_preferences.
    default_reminder_time`, 09:00 unless changed in Settings). The core sets `reminderAt` and replaces
    `REMINDER_TIME_REQUIRED` with the informational `REMINDER_DEFAULT_TIME`, so the card states that the
    default time was used. If that time has already passed on the requested day, the proposal keeps
    `reminderDate` and still asks. A time is never taken from the model, and no reminder is added that the
    note did not ask for.
- **Task or observation:** decided from combined signals, never from one keyword and never from the name
  (`IntentClassifier` in the local engine, rule 14 in the prompt).
  - Task signals: assignment ("görev verdim", "görevlendir"), follow or wait ("takip et", "dönüş bekliyorum"),
    a deadline or reminder, and a directive verb (with more weight when it has a deliverable such as rapor or
    doküman).
  - Observation signals: praise or criticism, a past performance verb ("sundu", "aktifti"), and competency
    words ("iletişim becerileri", "teknik konularda").
  - When neither side clearly wins, the proposal is marked `INTENT_UNCLEAR` with low confidence. The app asks
    the manager to choose and saves nothing until then. Fields the note did not contain are not invented.
  - Vague dates become `AMBIGUOUS_DATE`.
- **People:** referred to only by alias. Unknown or ambiguous aliases become questions. The core never
  creates team members from AI output.
- **Existing follow-ups:** sent only when the note contains a completion or reschedule word (data
  minimisation).
  - At most 60 open titles are sent, pseudonymised, under keys `F1`, `F2`, ...
  - The model may reference a follow-up only by its key. Unknown keys are rejected.
  - The core maps keys back to ids and enforces ownership.
  - When two follow-ups match equally, the answer is a question (`AMBIGUOUS_FOLLOW_UP`), not a guess.
- **Saving:** confirmation requires an `Idempotency-Key`, and a draft can be confirmed once only (a second
  attempt returns `409 draft-not-pending`).

See [voice-capture.md](voice-capture.md) for the user guide, costs and limitations.

## Prompt changes

Prompts are versioned files. To change one, add `<name>.v<N+1>.md`, bump the version in `PromptLibrary`, and keep
the "never rank or judge people" rule. The prompt version is stored with every generated result, so output
can be traced to the prompt that produced it.

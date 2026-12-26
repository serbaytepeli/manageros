# Using your ChatGPT plan (Sign in with ChatGPT)

ManagerOS can run every AI feature on **your own ChatGPT subscription** (for example ChatGPT Plus) instead of a
paid API key. It uses OpenAI's official
[Sign in with ChatGPT token-sharing flow for open-source and local apps](https://developers.openai.com/siwc/token-sharing-open-source)
and nothing else: the documented OAuth endpoints, the public Responses API and the account's model catalog.
It never uses ChatGPT's internal `backend-api` endpoints, and it never switches to paid API billing.

> **Preview.** OpenAI marks this flow as a preview with
> [limitations](https://developers.openai.com/siwc/preview-limitations). Whether an account can use its plan in
> third-party apps is decided by OpenAI. If your account is not eligible, ManagerOS shows
> `chatgpt-not-eligible` ("This ChatGPT account is not eligible…") and does not fall back to anything else.

## What runs where

```
iPhone app ──HTTPS──▶ core :8080 ──HMAC-signed──▶ AI service :8081 ──▶ api.openai.com/v1/responses
                         │                          (your token + model, per request)
                         ├──▶ auth.openai.com (code exchange, refresh, revoke, JWKS)
                         ├──▶ api.openai.com/v1/models (your model list)
                         └── loopback listener 127.0.0.1:1455/auth/callback ◀── browser on the Mac
```

- **Provider.** `MANAGEROS_AI_PROVIDER=chatgpt_subscription` turns the provider on. It is off by default and
  needs no key. The existing providers (`deterministic`, `anthropic`, `openai`) are unchanged.
- **Sign-in on the Mac.** OpenAI requires an HTTP loopback callback on `127.0.0.1`. Core opens a small listener
  on port 1455 only while a sign-in is pending, and Docker publishes it on the Mac's `127.0.0.1` only, never on
  the LAN. The phone shows a link that you open on the Mac; the iOS Simulator can open it directly.
- **Inference.** For each AI request, core fetches the calling manager's own access token (refreshing it when it
  is close to expiry) and selected model. It sends both to the AI service in headers covered by the internal
  HMAC signature, so they cannot be swapped in transit. The AI service calls `POST /v1/responses` with
  `store: false` and `stream: true`. It counts the result only after `response.completed`, then validates the
  JSON exactly like every other provider.
- **Unchanged rules.** Names are still pseudonymised before any AI call. Each manager must still grant external
  processing consent in the app. Speech-to-text does not use the plan (the flow does not support audio): typing
  and the keyboard's dictation key keep working.

## Security and account isolation

| Concern | How it is handled |
|---|---|
| Other users using your subscription | A connection belongs to exactly one ManagerOS account (`chatgpt_connections.owner_id`, unique). Every endpoint and every AI call uses only the caller's own connection. Another account gets `chatgpt-not-connected` and nothing is sent. Covered by `ChatGptSubscriptionIT` and `ChatGptConnectionServiceTest`. |
| Token storage | Access, refresh and ID tokens and the email are stored AES-GCM encrypted in Postgres (`*_enc` columns, `MANAGEROS_ENCRYPTION_KEY`). Postgres is bound to `127.0.0.1` on the Mac. Tokens never reach the phone, are never logged and never appear in API responses. |
| Sign-in integrity | PKCE (S256), a fresh `state` and OIDC `nonce` per attempt, single-use state, a 10-minute expiry, and an exact `http://127.0.0.1:<port>/auth/callback` redirect. |
| Identity | The ID token is verified against OpenAI's JWKS: signature, issuer, audience (the issued client ID), expiry and nonce. The identity is `sub` plus the issued client ID. A re-authorization that returns a different client ID or account is rejected. |
| Registration | The first sign-in uses `client_id=dynamic_agent_client` with `agent_name_hint=ManagerOS` and a persistent, opaque `ext_agent_host_id` (`urn:uuid:…`). The issued `client_id` (`oaiapp_…`) is saved and reused. There is no client secret. |
| Plan permission | Inference runs only if the granted scopes include `chatgpt.tokens.use.direct`. Otherwise the status is `PLAN_USAGE_DISABLED`, and "Allow plan usage" repeats consent with `prompt=consent`. |
| Refresh | Serialized per account. The rotated refresh token replaces the old one in the same update, and `scope` is omitted. Unusable refresh tokens (`invalid_grant`, `refresh_token_reused`, …) clear the tokens and ask you to sign in again. Network or 5xx failures keep the tokens. |
| Disconnect | Revokes the refresh token at the published revocation endpoint (3 attempts on temporary failures), then erases the tokens locally even if revocation could not be confirmed. The app then tells you to remove ManagerOS in ChatGPT settings. The client ID and host ID are kept. "Use another account" forgets the registration. |
| Paid API | Never used. The plan client has no API key; errors are reported, not retried elsewhere. |

The official guide stores credentials in a `0600` file under `~/.config`. ManagerOS keeps them in its own
encrypted, per-user database records instead, because the backend runs in Docker and serves several accounts.
Like that file, they stay on your Mac and are never committed or logged.

## Set it up on your MacBook

1. Start from a working local stack (see `docs/mobile-setup.md`). Then edit `.env` (never commit it):

   ```
   MANAGEROS_AI_PROVIDER=chatgpt_subscription
   # optional, only if port 1455 is taken (for example by another tool's ChatGPT sign-in)
   MANAGEROS_CHATGPT_CALLBACK_PORT=1455
   ```

2. Rebuild and restart the services. The database and its data are kept: do not use `down -v`.

   ```bash
   docker compose up -d --build ai core
   ```

3. Check that the callback port is published on the loopback interface only:

   ```bash
   docker compose port core 1455
   ```

   The expected output is `127.0.0.1:1455`.

4. In the app, open **Settings → AI**:
   1. Grant consent for external AI processing.
   2. Under **ChatGPT plan**, tap **Continue with ChatGPT**.
   3. On a physical iPhone, tap **Share link** and AirDrop it to the Mac (or type it into Safari on the Mac).
      In the iOS Simulator, tap **Open on this device**.
   4. On the Mac, sign in to ChatGPT, name and authorize the app, and wait for the "You're using your ChatGPT
      plan" page. You can close the tab.
   5. The app updates by itself (it checks every 3 seconds). It shows **Using ChatGPT plan**, your account email
      and a model picker filled from your account's model list.

5. Pick a model if you want a different one; the first model in your account's list is selected by default.

## Test it by hand

| # | Step | Expected |
|---|---|---|
| 1 | Smart Capture: dictate or type a note, then Analyze | Proposals; "Using ChatGPT plan · Manage usage" shown above the composer |
| 2 | Weekly executive report, performance (annual/mid-year), 1:1 prep, achievement narrative, self performance, strategy analysis | Each generates a draft with citations |
| 3 | Communication Coach | Rewritten text |
| 4 | Settings → AI → usage | Requests and tokens counted; no cost estimate (plan usage is not billed per token) |
| 5 | Sign in as a second ManagerOS user and try any AI feature | `chatgpt-not-connected`; the first user's plan is not used |
| 6 | Disconnect, then try an AI feature | `chatgpt-not-connected` |
| 7 | Reconnect | Same account, no new consent screen |
| 8 | Cancel the browser sign-in | "You cancelled the ChatGPT connection." |

## Errors you may see

| Code | Meaning | What to do |
|---|---|---|
| `chatgpt-not-connected` | No connection for this ManagerOS account | Settings → AI → Continue with ChatGPT |
| `chatgpt-reauth-required` | The sign-in expired, the refresh token is no longer valid, or the app was disconnected in ChatGPT | Reconnect with ChatGPT |
| `chatgpt-plan-usage-disabled` | Plan usage was not authorized during sign-in | Allow plan usage |
| `chatgpt-not-eligible` | OpenAI does not allow this account to use its plan in third-party apps | Nothing in ManagerOS can change this; use another provider or account |
| `chatgpt-usage-limit` | The plan's usage limit (shared with ChatGPT and other apps), or an app-specific limit, was reached | **Manage usage** opens ChatGPT settings → Usage. ManagerOS does not guess a reset time. |
| `chatgpt-unavailable` | Temporary routing or usage-service outage | Try again later |
| `chatgpt-forbidden` | Policy or region restriction | — |
| `chatgpt-unsupported` | The selected model does not support the request | Pick another model |
| `chatgpt-stream-interrupted` | The response stream ended before it completed | Try again |
| `chatgpt-callback-port-busy` | Port 1455 is in use on the Mac | Close the other sign-in, or set `MANAGEROS_CHATGPT_CALLBACK_PORT` |
| `chatgpt-provider-disabled` | The server is not running `chatgpt_subscription` | Step 1 above |

## Automated tests (no real account, no network)

- `manager-ai-service`:
  - `ChatGptSubscriptionModelClientTest` covers the Responses request shape (`store:false`, `stream:true`,
    no unsupported fields), SSE parsing and `response.completed`.
  - Its error cases: usage limit before and during the stream, not eligible, 401, 503, interrupted streams,
    `response.incomplete`, error events, refusals, and the fallback when structured output is rejected.
  - `ChatGptSubscriptionApiTest` covers the signed per-request credential, a swapped token being rejected and a
    missing credential.
- `manager-core-service`: `ChatGptConnectionServiceTest` runs against a mock OpenAI with a real RSA-signed ID
  token. It covers:
  - the authorize request shape;
  - the code exchange and PKCE;
  - `access_denied`, unknown state, missing issued client ID, nonce, audience and signature checks;
  - missing plan scope, client and account mismatch, and expiry;
  - refresh rotation, concurrency, unusable and temporary refresh errors;
  - models, revocation, and isolation between accounts.
- `ChatGptSubscriptionIT` (Testcontainers Postgres) runs the same flow through the public API. It also checks
  encryption at rest, isolation, and how usage-limit and not-eligible errors are mapped.
- Mobile: `ChatGptCard.test.tsx` (connect link, connected state, model change, one-time notice, disconnect,
  error states, Manage usage).

CI never sees real credentials. Every token in the tests is a fixed placeholder issued by a local mock server.

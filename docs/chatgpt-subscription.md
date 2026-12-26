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
iPhone app ──HTTP (LAN, dev) / HTTPS (shared)──▶ core :8080 ──HMAC-signed──▶ AI service :8081 ──HTTPS──▶ api.openai.com/v1/responses
                         │                          (your token + model, per request)
                         ├──HTTPS──▶ auth.openai.com (code exchange, refresh, revoke, JWKS)
                         ├──HTTPS──▶ api.openai.com/v1/models (your model list)
                         └── loopback listener http://127.0.0.1:1455/auth/callback ◀── browser on the Mac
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
| Plan permission | Read only from the `scope` field of the **token endpoint response**, as the official guide requires. The callback's `scope` parameter is ignored, and a token response without `scope` grants nothing. Inference runs only if `chatgpt.tokens.use.direct` was granted. Otherwise the status is `PLAN_USAGE_DISABLED`, and "Allow plan usage" repeats consent with `prompt=consent`. A refresh response without `scope` keeps the grant stored at sign-in. |
| Usable only after a check | After sign-in, core reads the account's model list with the new token. Only if that succeeds with at least one model is the status `CONNECTED`. `subscription_sharing_user_not_eligible` gives `NOT_ELIGIBLE`; other failures (network, 5xx, 429, an empty list) give `UNVERIFIED` with the reason. Neither is shown or used as a working connection. An `UNVERIFIED` connection is checked again before the next AI request; Settings has "Try again" for both. A refresh never turns them into `CONNECTED`. |
| Races | All changes to one account's connection run under a per-account lock. That lock also serializes refreshes of the rotating refresh token. Each sign-in attempt carries an epoch, and starting a new attempt or disconnecting moves it on. A callback for a cancelled or superseded attempt is refused. If its code was already being exchanged, nothing is stored and the new tokens are revoked. Each `state` is single-use even when the browser sends the callback twice at once. A late AI error is applied only if the connection still holds the token that request used. |
| Refresh | Serialized per account. The rotated refresh token replaces the old one in the same update, and `scope` is omitted. Unusable refresh tokens (`invalid_grant`, `refresh_token_reused`, …) clear the tokens and ask you to sign in again. Network or 5xx failures keep the tokens. |
| Disconnect | Under the account lock it waits for a refresh in progress, takes the **latest** refresh token, erases the tokens and cancels pending sign-ins. Then it revokes that token at the published revocation endpoint (3 attempts on temporary failures). The tokens are erased even if revocation cannot be confirmed; the app then tells you to remove ManagerOS in ChatGPT settings. The client ID and host ID are kept. |
| Another account | "Use another account" starts a new registration but does **not** remove the current connection. That connection stays in use until the new account's sign-in is fully validated: ID token, plan scope, and a model list that loads with at least one model, i.e. the new account would be `CONNECTED`. Only then is it replaced, and the previous session is revoked. If the new account ends up `PLAN_USAGE_DISABLED`, `NOT_ELIGIBLE` or `UNVERIFIED` (models unavailable or none listed), the current connection is kept unchanged, the new unused session is revoked, and the browser and Settings say the switch failed and why (`SWITCH_FAILED` with the reason code). A cancelled switch also changes nothing. |
| Paid API | Never used. The plan client has no API key; errors are reported, not retried elsewhere. |

The official guide stores credentials in a `0600` file under `~/.config`. ManagerOS keeps them in its own
encrypted, per-user database records instead, because the backend runs in Docker and serves several accounts.
Like that file, they stay on your Mac and are never committed or logged.

## Transport security: local HTTP and production HTTPS

The connection carries OAuth tokens, so where traffic is plain HTTP matters.

**Allowed over plain HTTP, and why:**

| Hop | Why HTTP is acceptable here | Limits |
|---|---|---|
| Browser → `http://127.0.0.1:1455/auth/callback` | OpenAI requires an HTTP loopback redirect on `127.0.0.1` for this flow. Loopback traffic never leaves the Mac. The callback carries only a one-time code that is useless without the PKCE verifier held by core. | Any local process on the Mac could reach the port while a sign-in is pending. Mitigations: the listener runs only during a sign-in (at most 10 minutes); the `state` is random and single-use; PKCE and nonce checks; Docker publishes the port on `127.0.0.1` only. Do not publish it on `0.0.0.0` or forward it. |
| Phone → `http://127.0.0.1:1455/connect/<id>` (the pairing link) | Opened on the Mac itself. It only redirects to `auth.openai.com`; it never carries tokens. | Anyone who gets the link within its 10-minute lifetime could start the sign-in in their own browser, but they would complete it with *their* ChatGPT account and only on this Mac. Share it only with yourself (AirDrop to your Mac). |
| Phone → core `:8080` on the LAN | Development convenience in the local Compose stack. The phone sends only its ManagerOS session token and request data. ChatGPT tokens are never sent to the phone. | On an untrusted network, someone could read the ManagerOS session token and the note contents. Use it only on a network you trust, such as your home Wi-Fi. |
| core → AI service `:8081` | Internal Docker network only. Every request is HMAC-signed, and the signature covers the ChatGPT token and model. | The AI service is not published on the host. |

**Always HTTPS:** every call to OpenAI (`auth.openai.com` and `api.openai.com`: code exchange, refresh,
revocation, JWKS, models, Responses). Override URLs exist for tests only.

**Production or any shared deployment:**

- Serve core **only over HTTPS** (TLS terminated by a reverse proxy in front of `:8080`). Point the app at the
  `https://` address, and do not publish `:8080` unencrypted.
- Keep the AI service and Postgres on a private network, never published.
- Plan usage itself is a single-user, local feature in this preview. The callback must reach the computer
  running the browser, so this provider is meant for the owner's own Mac and is not a hosted multi-tenant
  service. On a remote server, the `127.0.0.1` callback would reach the browser's computer, not the server (see
  OpenAI's [self-hosted VMs](https://developers.openai.com/siwc/token-sharing-open-source/self-hosted-vms) note).
- Tokens are encrypted at rest with `MANAGEROS_ENCRYPTION_KEY`. Keep that key out of the repository and back it
  up separately.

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
| 9 | Keep Settings open while signing in on the Mac | The card shows "Waiting…", then "verifying your ChatGPT account…", then the result (connected, not eligible, or an error) without any tap |
| 10 | Start a sign-in, tap Disconnect, then finish the sign-in in the browser | The browser says it was cancelled; the app stays disconnected |
| 11 | Use another account, then cancel it in the browser | The current account keeps working; nothing changes |
| 12 | Use another account and sign in with an account that cannot use its plan (or decline plan usage) | "The account was not switched" with the reason; the current account keeps working |

## Errors you may see

| Code | Meaning | What to do |
|---|---|---|
| `chatgpt-not-connected` | No connection for this ManagerOS account | Settings → AI → Continue with ChatGPT |
| `chatgpt-reauth-required` | The sign-in expired, the refresh token is no longer valid, or the app was disconnected in ChatGPT | Reconnect with ChatGPT |
| `chatgpt-plan-usage-disabled` | Plan usage was not authorized during sign-in | Allow plan usage |
| `chatgpt-not-eligible` | OpenAI does not allow this account to use its plan in third-party apps. The status becomes `NOT_ELIGIBLE` and AI requests stop before reaching OpenAI | ManagerOS cannot change this. **Try again** if OpenAI later allows the account, or use another account or provider |
| `chatgpt-usage-limit` | The plan's usage limit (shared with ChatGPT and other apps), or an app-specific limit, was reached | **Manage usage** opens ChatGPT settings → Usage. ManagerOS does not guess a reset time. |
| `chatgpt-unavailable` | Temporary routing or usage-service outage | Try again later |
| `chatgpt-forbidden` | Policy or region restriction | — |
| `chatgpt-unsupported` | The selected model does not support the request | Pick another model |
| `chatgpt-stream-interrupted` | The connection to ChatGPT dropped before the response completed | Try again |
| `chatgpt-timeout` | ChatGPT sent no response headers in time, the stream went silent for longer than `MANAGEROS_CHATGPT_IDLE_TIMEOUT` (30 s), or the whole request ran past `MANAGEROS_CHATGPT_TIMEOUT` (80 s, below core's 90 s read timeout) | Try again |
| `chatgpt-models-unavailable` | Signed in, but the model list could not be loaded; the connection is `UNVERIFIED` and not used | Settings → **Try again** |
| `chatgpt-no-model` | The account lists no usable model | Try again later, or use another account |
| `chatgpt-callback-port-busy` | Port 1455 is in use on the Mac | Close the other sign-in, or set `MANAGEROS_CHATGPT_CALLBACK_PORT` |
| `chatgpt-provider-disabled` | The server is not running `chatgpt_subscription` | Step 1 above |

## Automated tests (no real account, no network)

- `manager-ai-service`:
  - `ChatGptSubscriptionModelClientTest` covers the Responses request shape (`store:false`, `stream:true`,
    no unsupported fields), SSE parsing and `response.completed`.
  - Its error cases: usage limit before and during the stream, not eligible, 401, 503, interrupted streams,
    `response.incomplete`, error events, refusals, and the fallback when structured output is rejected.
  - Timeouts against a raw socket server: a stream that goes silent after it started (idle timeout), a stream
    that keeps sending keep-alives but never completes (total deadline), and a server that never sends headers.
    Each must end with `chatgpt-timeout` within the limit. A dropped connection must end as interrupted, and a
    slow but steady stream must complete.
  - `ChatGptSubscriptionApiTest` covers the signed per-request credential, a swapped token being rejected and a
    missing credential.
- `manager-core-service`: `ChatGptConnectionServiceTest` runs against a mock OpenAI with a real RSA-signed ID
  token. It covers:
  - the authorize request shape;
  - the code exchange and PKCE;
  - `access_denied`, unknown state, missing issued client ID, nonce, audience and signature checks;
  - missing plan scope, client and account mismatch, and expiry;
  - refresh rotation, concurrency, unusable and temporary refresh errors;
  - models, revocation, and isolation between accounts;
  - races:
    - a callback after a disconnect, and a disconnect during the code exchange (the new session is revoked and
      not stored);
    - a newer attempt invalidating an older callback, and duplicate concurrent callbacks (one exchange);
    - a disconnect waiting for a refresh in progress and revoking the rotated token;
    - account switches that succeed, are cancelled or fail, including a new account that is
      `PLAN_USAGE_DISABLED`, `NOT_ELIGIBLE`, has no readable models or lists none (the current connection is
      kept and only the new session is revoked);
    - late AI errors from an older token;
  - the plan scope taken from the token response only;
  - not-eligible, unavailable and empty model lists never being usable;
  - a refresh not promoting an unverified connection.
- `ChatGptSubscriptionIT` (Testcontainers Postgres) runs the same flow through the public API. It also checks
  encryption at rest, isolation, how usage-limit, not-eligible and timeout errors are mapped, that a not-eligible
  account is blocked before the AI service, and the recheck endpoint.
- Mobile: `ChatGptCard.test.tsx` covers:
  - the connect link, connected state, model change, one-time notice, disconnect, error states and Manage usage;
  - polling through "waiting" and "verifying" until the result appears by itself, then stopping;
  - failed and not-eligible results, the unverified state with Try again, and a refetch on return to the
    foreground;
  - switching account without disconnecting first, and the reason shown when a switch is rejected;
  - the composer label shown only for a usable connection.

CI never sees real credentials. Every token in the tests is a fixed placeholder issued by a local mock server.

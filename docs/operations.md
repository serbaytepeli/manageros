# Operations

ManagerOS is designed for a single manager running it on their own machine, or on a small private server
they control. This project deploys nothing on paid infrastructure.

## Scripts

| Script | Purpose |
|---|---|
| `scripts/setup-env.sh` | Creates `.env` with random secrets (mode 600). Never overwrites an existing file. |
| `scripts/start.sh` | Builds and starts Postgres, AI and core with Docker Compose, then waits for health. Extra arguments go to `docker compose up`. |
| `scripts/load-demo.sh` | Same as `start.sh` with the synthetic demo account (see [demo-data.md](demo-data.md)) |
| `scripts/stop.sh` | Stops the stack and keeps the data. `--purge` also deletes the database volume, after you type `purge` to confirm. |
| `scripts/migrate.sh` | Applies Flyway migrations with the Flyway CLI image without starting the services. Arguments are passed through (`info`, `validate`, ...). Core also migrates on startup. |
| `scripts/mobile-start.sh` | Starts Expo with the API URL set to the Mac's LAN IP |
| `scripts/test-all.sh` | All automated checks ([testing.md](testing.md)) |
| `scripts/smoke-test.sh` | End-to-end API checks against a running stack |

## Configuration

All settings are environment variables, which Compose reads from `.env`. `.env.example` documents them.

| Variable | Default | Notes |
|---|---|---|
| `MANAGEROS_DB_PASSWORD` | required | PostgreSQL password |
| `MANAGEROS_JWT_SECRET` | required | At least 32 characters |
| `MANAGEROS_ENCRYPTION_KEY` | required | Base64 of 32 random bytes. **If you lose it, encrypted data cannot be recovered.** Back it up separately from the database. |
| `MANAGEROS_INTERNAL_SECRET` | required | Core ↔ AI HMAC secret, at least 32 characters |
| `MANAGEROS_CORE_PROFILES` | `prod` | `demo` loads the synthetic account. `prod` and `demo` are never combined. |
| `MANAGEROS_CORE_BIND` / `MANAGEROS_CORE_PORT` | `0.0.0.0` / `8080` | Use `127.0.0.1` to keep the API local to the Mac (the iPhone can then no longer reach it) |
| `MANAGEROS_AI_PROVIDER` | `deterministic` | `anthropic` / `openai` need keys and user consent ([ai.md](ai.md)) |
| `MANAGEROS_AI_ALLOW_SIMULATED` | `true` in `.env.example` | Required for the deterministic provider under `prod` |
| `MANAGEROS_SPEECH_PROVIDER` | `none` | `simulated` (dev) or `openai` |
| `MANAGEROS_AI_DAILY_LIMIT` | `200` | AI requests per user in 24 hours |
| `MANAGEROS_API_DOCS_ENABLED` / `_PUBLIC` | `false` | Swagger UI, never public under `prod` |
| `MANAGEROS_ACCESS_TOKEN_TTL` / `_REFRESH_TOKEN_TTL` / `_SESSION_TTL` | `PT15M` / `P30D` / `P90D` | ISO-8601 durations |

### Rotating the encryption key

1. Generate a new key: `openssl rand -base64 32`.
2. Add it as a second key in the `core` service's `environment` in `docker-compose.yml`:
   - `MANAGEROS_SECURITY_ENCRYPTION_KEYS_K2: ${MANAGEROS_ENCRYPTION_KEY_K2:?missing}`, which Spring binds to
     `manageros.security.encryption.keys.k2`;
   - `MANAGEROS_ENCRYPTION_ACTIVE_KEY_ID: k2`.

   Put the new key in `.env` and keep `MANAGEROS_ENCRYPTION_KEY` (`k1`) configured.
3. New writes use `k2`, and existing values are still read with `k1`. Values are re-encrypted with the
   active key whenever they are updated.

## Health and logs

- Health: `GET /actuator/health` on core (published) and AI (internal only). Docker healthchecks use it.
- Logs: `docker compose logs -f core ai`. In `prod`, core logs structured ECS JSON.
- Logs never contain note contents, prompts, AI responses, passwords or tokens. Only metadata is logged, such
  as provider, model, token counts and durations.

## Backup and restore

```bash
docker compose exec -T postgres pg_dump -U manageros -Fc manageros > manageros-$(date +%F).dump
```

```bash
docker compose exec -T postgres pg_restore -U manageros -d manageros --clean --if-exists < manageros-YYYY-MM-DD.dump
```

The dump contains encrypted columns. A restore only works with the same `MANAGEROS_ENCRYPTION_KEY`. Store
backups and `.env` securely and separately. Users can also export their own data from the app.

## Upgrading

```bash
git pull
```

```bash
scripts/start.sh
```

Images are rebuilt, and Flyway applies new migrations on startup. Back up first.

## Running without Docker for the services

For backend development, run Postgres from Compose and the services with Gradle (Java 21):

```bash
docker compose up -d postgres
```

```bash
cd backend && set -a && . ../.env && set +a && ./gradlew :manager-ai-service:bootRun
```

```bash
cd backend && set -a && . ../.env && set +a && SPRING_PROFILES_ACTIVE=dev,demo ./gradlew :manager-core-service:bootRun
```

Core connects to `localhost:5432` and the AI service at `localhost:8081` by default. Values from `.env`
override the `dev` profile's built-in development defaults.

## Exposing beyond the LAN

Do not publish port 8080 directly to the internet. If you need remote access, put the core API behind a
TLS-terminating reverse proxy or a private VPN (for example Tailscale) and set `MANAGEROS_CORS_ALLOWED_ORIGINS`
only if a browser client is used. The AI service must stay internal.

## Known limitations

These are deliberate trade-offs in this single-instance initial release:

- **Team member names are stored in plaintext** (notes about them are encrypted). Names are needed for
  search, sorting and pseudonymisation. Protect the database with disk encryption and access controls.
- **Login rate limiting and AI request de-duplication are in memory.** This is correct for one core instance,
  but multiple instances would need a shared store (for example Redis).
- **AI calls run inside the request's database transaction** for Smart Capture analysis and report
  generation. With slow providers (up to 90 s), this holds a database connection for that time. This is fine
  for one user; at scale it should be split into a pending record plus an asynchronous call.
- **Reminders are local notifications** scheduled on the device. There is no server push yet, so a reminder
  created on another device appears after the app syncs.
- **HTTP on the LAN** for local development. Use TLS for anything beyond your own network.
- **Docker image builds inside some restricted sandboxes** cannot download Gradle dependencies or Alpine
  packages. CI builds the images normally (see [implementation-progress.md](implementation-progress.md)).

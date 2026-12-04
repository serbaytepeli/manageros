# Infrastructure

ManagerOS runs locally with Docker Compose. Nothing here provisions cloud or paid infrastructure.

## Where things are

| File | Purpose |
|---|---|
| [`../docker-compose.yml`](../docker-compose.yml) | Local stack: `postgres`, `ai`, `core`. It lives in the repository root so `docker compose` works without `-f`. |
| [`../backend/manager-core-service/Dockerfile`](../backend/manager-core-service/Dockerfile) | Multi-stage build (Gradle on JDK 21, matching the toolchain) → Alpine JRE 25 (LTS), non-root user, OS package upgrade, healthcheck |
| [`../backend/manager-ai-service/Dockerfile`](../backend/manager-ai-service/Dockerfile) | Same pattern for the AI service |
| [`../.env.example`](../.env.example) | All configuration variables (placeholders only) |
| [`../.github/workflows/ci.yml`](../.github/workflows/ci.yml) | CI pipeline and the required `CI gate` job |
| [`../.github/workflows/codeql.yml`](../.github/workflows/codeql.yml) | CodeQL for Java and TypeScript |
| [`../.github/dependabot.yml`](../.github/dependabot.yml) | Weekly dependency updates (Gradle, npm, Docker, Actions) |
| [`../.gitleaks.toml`](../.gitleaks.toml) | Secret-scan rules and the test-placeholder allowlist |

## Compose topology

```
            host :8080 (MANAGEROS_CORE_BIND, default 0.0.0.0 so an iPhone on the LAN can connect)
                 │
          ┌──────▼──────┐        ┌──────────────┐
          │    core     │──────► │      ai      │   no published port
          │ Spring Boot │  HMAC  │ Spring Boot  │
          └──────┬──────┘        └──────────────┘
                 │
          ┌──────▼──────┐
          │  postgres   │   127.0.0.1:5432 only, volume "pgdata"
          └─────────────┘
          network: backend
```

- Every secret uses `${VAR:?missing}`, so Compose refuses to start without it.
- `core` waits for a healthy `postgres`. All services restart `unless-stopped`.
- The AI service is reachable only inside the Compose network.

## CI pipeline

| Job | What it does | Fails on |
|---|---|---|
| Backend tests | `./gradlew test integrationTest` (Testcontainers) on JDK 21 | Any failing test |
| Mobile checks | `npm ci`, `tsc --noEmit`, `expo lint`, `jest --ci`, `npm audit --omit=dev --audit-level=high` | Type, lint or test errors; high/critical advisories |
| Secret scan | gitleaks 8.18 over the full git history | Any finding |
| Trivy filesystem | Vulnerabilities, secrets and misconfiguration in the repository | HIGH/CRITICAL with an available fix |
| Images | Builds both Dockerfiles and scans them with Trivy | Build failure; HIGH/CRITICAL with an available fix |
| Compose | `docker compose config` with placeholder values | Invalid compose file |
| CI gate | Depends on all jobs | Any job not successful |

Recommended repository settings:
- protect `main` and require the `CI gate` check;
- enable secret scanning and push protection;
- enable Dependabot alerts.

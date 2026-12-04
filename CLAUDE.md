# CLAUDE.md

Guidance for AI coding agents working in this repository.

## Layout

- `mobile/`: Expo SDK 58 app (React Native 0.88, React 19, TypeScript strict). Routes are in `mobile/src/app`
  (Expo Router). Server state uses TanStack Query. Client state uses Zustand. Forms use React Hook Form and Zod 4.
- `backend/`: Gradle multi-project build with Spring Boot 4.1 on Java 21.
  - `manager-core-service`: public REST API on port 8080, PostgreSQL 16, Flyway migrations in
    `src/main/resources/db/migration`.
  - `manager-ai-service`: internal service on port 8081. It is reachable only from core, which signs every
    request with HMAC.
- `scripts/`: shell helpers. `infrastructure/`: compose and CI notes. `docs/`: product and engineering docs.

## Commands

```bash
cd backend && ./gradlew test                 # unit tests (both services)
cd backend && ./gradlew integrationTest      # Testcontainers; needs Docker
cd mobile && npm run typecheck && npm run lint && npm test
scripts/test-all.sh                          # everything
scripts/start.sh / scripts/load-demo.sh      # run the stack locally
scripts/smoke-test.sh                        # end-to-end API checks against a running stack
```

## Rules that must not be broken

- Never commit secrets, real employee data or confidential organisational data. `.env` is gitignored, and
  demo data is synthetic. `.gitleaks.toml` allowlists only known test placeholders.
- External AI (Anthropic, OpenAI) stays disabled by default. It also requires the user's explicit consent
  in the app (`AiGateway`).
- Never use simulated AI silently. Simulated output is always labelled. The `prod` profile refuses
  simulated providers unless `MANAGEROS_AI_ALLOW_SIMULATED=true`.
- Do not log prompts, AI responses, note contents or tokens.
- Before any AI call, real names are replaced with aliases (`EMPLOYEE_A`, ...) by `Pseudonymizer`. AI
  responses that reference unknown records are rejected.
- AI must never rank, score or compare people or recommend employment decisions. The prompts in
  `manager-ai-service/src/main/resources/prompts` say this explicitly; keep it that way.
- Lock-screen notifications use generic text only (`mobile/src/notifications/reconcile.ts`).
- Sensitive mobile storage uses SecureStore `WHEN_UNLOCKED_THIS_DEVICE_ONLY` with no fallback. Never
  downgrade to AsyncStorage or plain files.
- Do not disable tests or security checks (Trivy, gitleaks, CodeQL, the CI gate) to make a build pass.

## Conventions

- Errors use RFC 9457 `ProblemDetail` with a stable `code`. The mobile app maps `errors.<code>` to i18n
  strings in `mobile/src/i18n/{tr,en}.ts`. Add both languages when you add a code.
- Mutating endpoints accept an `Idempotency-Key` header. Updates carry `version` for optimistic locking.
- Sensitive free-text columns use `@Convert(converter = EncryptedStringConverter.class)` (AES-GCM).
- Schema changes go in a new Flyway migration. Never edit a released migration.
- Jackson 3 (`tools.jackson.*`) is used for data binding. Annotations stay in `com.fasterxml.jackson.annotation`.
- Mobile tests use RNTL 14, where `render` and `fireEvent` are async and must be awaited.
- Update `docs/implementation-progress.md` after each milestone with real, executed results only.

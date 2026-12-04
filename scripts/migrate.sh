#!/usr/bin/env bash
# Applies Flyway migrations to the compose Postgres without starting the services.
# The core service also migrates on startup; this is for inspecting or pre-applying schema changes.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ -f .env ]] || scripts/setup-env.sh
set -a; source .env; set +a
docker compose up -d --wait postgres
docker run --rm --network manageros_backend \
  -v "$PWD/backend/manager-core-service/src/main/resources/db/migration:/flyway/sql:ro" \
  -e FLYWAY_URL=jdbc:postgresql://postgres:5432/manageros \
  -e FLYWAY_USER=manageros \
  -e FLYWAY_PASSWORD="$MANAGEROS_DB_PASSWORD" \
  flyway/flyway:11-alpine "${@:-migrate}"

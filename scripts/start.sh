#!/usr/bin/env bash
# Builds and starts Postgres, the AI service and the core API with Docker Compose.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ -f .env ]] || scripts/setup-env.sh
docker compose up -d --build "$@"
port=$(grep -E '^MANAGEROS_CORE_PORT=' .env | cut -d= -f2); port=${port:-8080}
echo "Waiting for the core API on http://localhost:${port} ..."
for _ in $(seq 1 90); do
  if curl -fsS "http://localhost:${port}/actuator/health" >/dev/null 2>&1; then
    echo "Core API is up: http://localhost:${port}"
    exit 0
  fi
  sleep 2
done
echo "Core API did not become healthy; recent logs:" >&2
docker compose logs --tail 60 core ai >&2
exit 1

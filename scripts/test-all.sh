#!/usr/bin/env bash
# Runs every automated check: backend unit tests, backend integration tests (Docker required for
# Testcontainers), mobile typecheck, lint and Jest tests.
set -euo pipefail
cd "$(dirname "$0")/.."
echo "== Backend unit tests =="
(cd backend && ./gradlew --no-daemon test)
if docker info >/dev/null 2>&1; then
  echo "== Backend integration tests (Testcontainers) =="
  (cd backend && ./gradlew --no-daemon integrationTest)
else
  echo "== Skipping backend integration tests: Docker is not running ==" >&2
  skipped=1
fi
echo "== Mobile =="
(cd mobile && npm ci --no-audit --no-fund && npx tsc --noEmit && npx expo lint && npx jest --ci)
if [[ "${skipped:-0}" == 1 ]]; then
  echo "Completed WITH SKIPPED integration tests." >&2
  exit 2
fi
echo "All checks passed."

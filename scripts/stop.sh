#!/usr/bin/env bash
# Stops the stack. Data in the Postgres volume is kept; pass --purge to delete it as well.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ "${1:-}" == "--purge" ]]; then
  read -r -p "This permanently deletes the local database volume. Type 'purge' to continue: " answer
  [[ "$answer" == "purge" ]] || { echo "Aborted."; exit 1; }
  docker compose down -v
else
  docker compose down
fi

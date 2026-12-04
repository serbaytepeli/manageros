#!/usr/bin/env bash
# Creates .env from .env.example with freshly generated random secrets. Never overwrites an existing .env.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f .env ]]; then
  echo ".env already exists; leaving it untouched."
  exit 0
fi
command -v openssl >/dev/null || { echo "openssl is required" >&2; exit 1; }
rand() { openssl rand -base64 48 | tr -d '\n/+=' | cut -c1-"$1"; }
umask 077
sed \
  -e "s|^MANAGEROS_DB_PASSWORD=.*|MANAGEROS_DB_PASSWORD=$(rand 32)|" \
  -e "s|^MANAGEROS_JWT_SECRET=.*|MANAGEROS_JWT_SECRET=$(rand 64)|" \
  -e "s|^MANAGEROS_ENCRYPTION_KEY=.*|MANAGEROS_ENCRYPTION_KEY=$(openssl rand -base64 32)|" \
  -e "s|^MANAGEROS_INTERNAL_SECRET=.*|MANAGEROS_INTERNAL_SECRET=$(rand 48)|" \
  .env.example > .env
echo "Created .env with random secrets (permissions 600)."
echo "Keep MANAGEROS_ENCRYPTION_KEY safe: data encrypted with it cannot be read without it."

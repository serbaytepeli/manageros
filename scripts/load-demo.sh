#!/usr/bin/env bash
# Restarts the core API with the "demo" profile so the SYNTHETIC Turkish demo account is created
# (16 fictional team members). Login: demo@manageros.local / the password printed below.
set -euo pipefail
cd "$(dirname "$0")/.."
[[ -f .env ]] || scripts/setup-env.sh
password=$(grep -E '^MANAGEROS_DEMO_PASSWORD=' .env | cut -d= -f2- || true)
if [[ -z "$password" ]]; then
  password="Demo-$(openssl rand -hex 6)"
  if grep -qE '^MANAGEROS_DEMO_PASSWORD=' .env; then
    sed -i.bak "s|^MANAGEROS_DEMO_PASSWORD=.*|MANAGEROS_DEMO_PASSWORD=${password}|" .env && rm -f .env.bak
  else
    echo "MANAGEROS_DEMO_PASSWORD=${password}" >> .env
  fi
fi
MANAGEROS_CORE_PROFILES=demo scripts/start.sh
echo "Demo account: demo@manageros.local / ${password}"
echo "All demo people, projects and events are fictional."

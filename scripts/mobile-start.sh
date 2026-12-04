#!/usr/bin/env bash
# Starts the Expo dev server with EXPO_PUBLIC_API_URL pointing at this Mac's LAN address,
# so a physical iPhone on the same Wi-Fi can reach the core API (localhost on the phone is the phone).
# Usage: scripts/mobile-start.sh [api-url]
set -euo pipefail
cd "$(dirname "$0")/../mobile"
port=8080
if [[ -f ../.env ]]; then
  p=$(grep -E '^MANAGEROS_CORE_PORT=' ../.env | cut -d= -f2 || true); port=${p:-8080}
fi
if [[ -n "${1:-}" ]]; then
  url="$1"
else
  ip=""
  if command -v ipconfig >/dev/null 2>&1; then # macOS
    for iface in en0 en1 en2; do ip=$(ipconfig getifaddr "$iface" 2>/dev/null || true); [[ -n "$ip" ]] && break; done
  fi
  if [[ -z "$ip" ]] && command -v hostname >/dev/null 2>&1; then # Linux
    ip=$(hostname -I 2>/dev/null | awk '{print $1}' || true)
  fi
  [[ -n "$ip" ]] || { echo "Could not detect a LAN IP; pass the API URL explicitly." >&2; exit 1; }
  url="http://${ip}:${port}"
fi
echo "EXPO_PUBLIC_API_URL=${url}"
if ! curl -fsS --max-time 3 "${url}/actuator/health" >/dev/null 2>&1; then
  echo "Warning: ${url} is not reachable from this machine yet. Start the backend with scripts/start.sh." >&2
fi
[[ -d node_modules ]] || npm ci --no-audit --no-fund
EXPO_PUBLIC_API_URL="$url" npx expo start --lan

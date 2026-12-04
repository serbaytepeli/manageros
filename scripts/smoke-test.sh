#!/usr/bin/env bash
# End-to-end API smoke test against a running core service with the demo profile.
# Usage: scripts/smoke-test.sh [base-url]   (default http://localhost:8080)
# Requires: curl, python3. Uses only the synthetic demo account.
set -euo pipefail
BASE="${1:-http://localhost:8080}/api/v1"
PASS="${MANAGEROS_DEMO_PASSWORD:-Demo-Password-123}"
fail=0
check() { # name expected actual
  if [[ "$2" == "$3" ]]; then echo "PASS $1"; else echo "FAIL $1 (expected $2, got $3)"; fail=1; fi
}
json() { python3 -c "import sys,json;d=json.load(sys.stdin);print($1)"; }

TOKEN=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
  -d "{\"email\":\"demo@manageros.local\",\"password\":\"$PASS\",\"deviceName\":\"smoke\"}" | json 'd["accessToken"]')
H="Authorization: Bearer $TOKEN"
code() { curl -s -o /dev/null -w '%{http_code}' "$@" -H "$H"; }

check "unauthenticated request rejected" 401 "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/team-members")"
check "team list" 200 "$(code "$BASE/team-members")"
check "dashboard" 200 "$(code "$BASE/dashboard")"
check "briefing" 200 "$(code "$BASE/dashboard/briefing")"
check "follow-ups" 200 "$(code "$BASE/follow-ups?view=OPEN")"
check "observations" 200 "$(code "$BASE/observations")"
check "agenda" 200 "$(code "$BASE/agenda/items?from=$(python3 -c "import datetime as d;print(d.date.today()-d.timedelta(days=7))")&to=$(python3 -c "import datetime as d;print(d.date.today())")")"
check "achievements" 200 "$(code "$BASE/achievements")"
check "strategic ideas" 200 "$(code "$BASE/strategic-ideas")"
check "reports" 200 "$(code "$BASE/reports")"
check "ai status" 200 "$(code "$BASE/ai/status")"

MEMBERS=$(curl -s "$BASE/team-members" -H "$H")
MEMBER=$(echo "$MEMBERS" | json 'd[0]["id"]')
NAME=$(echo "$MEMBERS" | json 'd[0]["fullName"]')

CAP=$(curl -s -X POST "$BASE/smart-capture/analyze" -H "$H" -H 'Content-Type: application/json' -H "Idempotency-Key: smoke-$RANDOM$RANDOM" \
  -d "{\"text\":\"$NAME sunumu çok iyi anlattı. Yarın bütçe onayını takip et.\",\"language\":\"tr\"}")
check "smart capture proposals" 2 "$(echo "$CAP" | json 'len(d["proposals"])')"
check "capture resolves employee" "$MEMBER" "$(echo "$CAP" | json 'd["proposals"][0].get("teamMemberId")')"

REP=$(curl -s -X POST "$BASE/reports/generate" -H "$H" -H 'Content-Type: application/json' -H "Idempotency-Key: smoke-$RANDOM$RANDOM" \
  -d "{\"reportType\":\"ONE_TO_ONE_PREP\",\"teamMemberId\":\"$MEMBER\",\"language\":\"tr\"}")
check "1:1 report generated" "True" "$(echo "$REP" | json 'bool(d["summary"]["id"])')"
check "report has no alias leakage" "False" "$(echo "$REP" | json '"EMPLOYEE_" in json.dumps(d)')"

exit $fail

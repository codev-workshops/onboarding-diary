#!/usr/bin/env bash
# End-to-end curl verification of a running instance (dev profile, fresh demo data).
# Usage: scripts/verify-curl.sh [base-url]   (DEMO_PASSWORD overrides the published dev-only demo password)
set -uo pipefail
BASE="${1:-http://localhost:8080}"
PASSWORD="${DEMO_PASSWORD:-Password123}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
PASS=0
FAIL=0

check() { # check <name> <expected-status> <actual-status> [extra-condition-result]
  local name="$1" want="$2" got="$3" extra="${4:-ok}"
  if [[ "$got" == "$want" && "$extra" == "ok" ]]; then
    PASS=$((PASS + 1)); printf '  PASS  %-58s %s\n' "$name" "$got"
  else
    FAIL=$((FAIL + 1)); printf '  FAIL  %-58s got %s, want %s %s\n' "$name" "$got" "$want" "$([[ $extra != ok ]] && echo "($extra)")"
  fi
}

req() { # req <jar|-> <method> <path> [body] -> prints status; body in $TMP/body, headers in $TMP/headers
  local jar="$1" method="$2" path="$3" body="${4:-}"
  local args=(-s -o "$TMP/body" -D "$TMP/headers" -w '%{http_code}' -X "$method")
  if [[ "$jar" != "-" ]]; then
    args+=(-b "$jar" -c "$jar")
    local token; token="$(awk '$6 == "XSRF-TOKEN" {print $7}' "$jar" 2>/dev/null | tail -1)"
    [[ -n "$token" ]] && args+=(-H "X-XSRF-TOKEN: $token")
  fi
  [[ -n "$body" ]] && args+=(-H 'Content-Type: application/json' -d "$body")
  curl "${args[@]}" "$BASE$path"
}

header() { grep -i "^$1:" "$TMP/headers" | head -1 | cut -d' ' -f2- | tr -d '\r'; }
json() { python3 -c "import json,sys; d=json.load(open('$TMP/body')); print(eval(sys.argv[1]))" "$1" 2>/dev/null; }
has() { grep -q -- "$1" "$TMP/body" && echo ok || echo "body lacks '$1'"; }

login() { # login <user> -> jar path
  local jar="$TMP/$1.jar"
  curl -s -o /dev/null -c "$jar" "$BASE/api/auth/csrf"
  local status; status="$(req "$jar" POST /api/auth/login "{\"username\":\"$1\",\"password\":\"$PASSWORD\"}")"
  check "login as $1" 200 "$status"
  echo "$jar" > "$TMP/$1.path"
}

echo "== Health, info, metrics ($BASE)"
check "GET /actuator/health" 200 "$(req - GET /actuator/health)" "$(has '"UP"')"
check "GET /actuator/health/liveness" 200 "$(req - GET /actuator/health/liveness)"
check "GET /actuator/health/readiness" 200 "$(req - GET /actuator/health/readiness)"
check "GET /actuator/info (app, java, mode)" 200 "$(req - GET /actuator/info)" "$(has '"mode":"development"')"
check "GET /actuator/metrics anonymous -> 401" 401 "$(req - GET /actuator/metrics)"
check "GET /actuator/env anonymous -> 401" 401 "$(req - GET /actuator/env)"

echo "== Request correlation and security headers"
status="$(curl -s -o "$TMP/body" -D "$TMP/headers" -w '%{http_code}' -H 'X-Request-Id: curl-check-1' "$BASE/api/auth/config")"
check "X-Request-Id echoed (200)" 200 "$status" "$([[ $(header X-Request-Id) == curl-check-1 ]] && echo ok || echo "header=$(header X-Request-Id)")"
for h in Content-Security-Policy X-Content-Type-Options X-Frame-Options Referrer-Policy Cache-Control Permissions-Policy; do
  check "header $h present" 200 "$status" "$([[ -n $(header $h) ]] && echo ok || echo missing)"
done
check "Referrer-Policy strict-origin-when-cross-origin" 200 "$status" "$([[ $(header Referrer-Policy) == strict-origin-when-cross-origin ]] && echo ok || echo "$(header Referrer-Policy)")"
status="$(curl -s -o "$TMP/body" -D "$TMP/headers" -w '%{http_code}' -H 'X-Request-Id: curl-401' "$BASE/api/auth/me")"
check "401 carries X-Request-Id and requestId in body" 401 "$status" "$([[ $(header X-Request-Id) == curl-401 && $(json 'd["requestId"]') == curl-401 ]] && echo ok || echo mismatch)"
status="$(curl -s -o "$TMP/body" -D "$TMP/headers" -w '%{http_code}' -H 'X-Request-Id: bad<id>;rm -rf' "$BASE/api/auth/config")"
check "unsafe X-Request-Id sanitised" 200 "$status" "$([[ $(header X-Request-Id) == badidrm-rf ]] && echo ok || echo "$(header X-Request-Id)")"

echo "== Login and throttling"
curl -s -o /dev/null -c "$TMP/anon.jar" "$BASE/api/auth/csrf"
check "wrong password (with CSRF) -> 401" 401 "$(req "$TMP/anon.jar" POST /api/auth/login '{"username":"ananya","password":"definitely-wrong-1"}')"
for i in 1 2 3 4 5; do req "$TMP/anon.jar" POST /api/auth/login '{"username":"throttle-probe","password":"nope-12345"}' > /dev/null; done
check "6th failure for same user+IP -> 429" 429 "$(req "$TMP/anon.jar" POST /api/auth/login '{"username":"throttle-probe","password":"nope-12345"}')"

login ananya; login rahul; login admin
R="$(cat "$TMP/ananya.path")"; M="$(cat "$TMP/rahul.path")"; A="$(cat "$TMP/admin.path")"
req "$R" GET /api/auth/me > /dev/null; ANANYA="$(json 'd["id"]')"
req "$A" GET '/api/admin/users?q=meera' > /dev/null; MEERA="$(json 'd["content"][0]["id"]')"
FROM="$(date -d '-30 days' +%F)"; TO="$(date +%F)"

echo "== Recruit (ananya)"
for p in /api/auth/me /api/profile /api/dashboard /api/tasks /api/issues /api/feedback /api/notes /api/tags \
         "/api/search?q=payments" "/api/search?tags=k8s,access&match=any&types=TASK,ISSUE" \
         "/api/analytics/recruits/$ANANYA" "/api/analytics/recruits/$ANANYA?granularity=day&from=$(date -d '-13 days' +%F)&to=$TO"; do
  check "GET $p" 200 "$(req "$R" GET "$p")"
done
check "POST /api/tasks" 201 "$(req "$R" POST /api/tasks "{\"title\":\"curl verification task\",\"taskDate\":\"$TO\",\"tags\":[\"curl\"]}")"
check "GET report CSV (own)" 200 "$(req "$R" GET "/api/reports/recruits/$ANANYA?from=$FROM&to=$TO&format=csv")" "$(has 'record_type')"
check "GET report PDF (own)" 200 "$(req "$R" GET "/api/reports/recruits/$ANANYA?from=$FROM&to=$TO&format=pdf")" "$(head -c4 "$TMP/body" | grep -q '%PDF' && echo ok || echo 'not a PDF')"
check "recruit -> recruit overview (manager/admin view) is 403" 403 "$(req "$R" GET "/api/recruits/$ANANYA/overview")"
check "recruit -> admin API is 403" 403 "$(req "$R" GET /api/admin/users)"
check "recruit -> team analytics is 403" 403 "$(req "$R" GET /api/analytics/team)"
check "recruit -> other recruit search is 403" 403 "$(req "$R" GET "/api/search?recruitId=$MEERA")"

echo "== Manager (rahul)"
for p in /api/dashboard /api/manager/recruits "/api/manager/recruits/$ANANYA" "/api/recruits/$ANANYA/overview" \
         "/api/tasks?recruitId=$ANANYA" "/api/search?q=access" /api/tags /api/analytics/team "/api/analytics/recruits/$ANANYA"; do
  check "GET $p" 200 "$(req "$M" GET "$p")"
done
check "GET team report CSV" 200 "$(req "$M" GET "/api/reports/team?from=$FROM&to=$TO&format=csv")"
check "GET team report PDF" 200 "$(req "$M" GET "/api/reports/team?from=$FROM&to=$TO&format=pdf")"
check "manager -> unassigned recruit is 403" 403 "$(req "$M" GET "/api/recruits/$MEERA/overview")"

echo "== Admin"
for p in /api/dashboard "/api/admin/users?size=50" /api/admin/managers /api/analytics/team "/api/search?size=100" \
         /actuator/metrics /actuator/metrics/onboarding.auth.logins "/actuator/metrics/onboarding.entries.created?tag=type:task" \
         /actuator/metrics/onboarding.reports.exported /actuator/metrics/onboarding.search.duration; do
  check "GET $p" 200 "$(req "$A" GET "$p")"
done
req "$A" GET /actuator/health > /dev/null
check "admin sees health components" 200 "$(req "$A" GET /actuator/health)" "$(has '"db"')"
check "GET /actuator/env (admin) -> 404 not exposed" 404 "$(req "$A" GET /actuator/env)"
check "GET /actuator/beans (admin) -> 404 not exposed" 404 "$(req "$A" GET /actuator/beans)"

echo "== Error contract"
check "405 DELETE /api/dashboard" 405 "$(req "$A" DELETE /api/dashboard)" "$(has '"requestId"')"
check "400 invalid date" 400 "$(req "$R" GET '/api/tasks?from=2026-13-45')" "$(has '"fieldErrors"')"
check "400 malformed JSON" 400 "$(req "$R" POST /api/tasks '{"title":')"
check "404 unknown entity" 404 "$(req "$R" GET /api/tasks/999999)"
check "409 duplicate username" 409 "$(req "$A" POST /api/admin/users '{"fullName":"Dup","username":"ananya","email":"dup@example.com","role":"NEW_RECRUIT","password":"Welcome123"}')"
check "409 manager with recruits cannot be disabled" 409 "$(req "$A" PUT "/api/admin/users/$(req "$A" GET '/api/admin/users?q=rahul' > /dev/null; json 'd["content"][0]["id"]')/status" '{"enabled":false}')"
check "search size above cap -> 400" 400 "$(req "$A" GET '/api/search?size=101')"

echo
echo "Result: $PASS passed, $FAIL failed"
[[ $FAIL -eq 0 ]]

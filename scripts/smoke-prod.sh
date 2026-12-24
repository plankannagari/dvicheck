#!/usr/bin/env bash
# Production smoke test (Day 40).
#
#   API=https://dvicheck-production.up.railway.app TEST_PHONE=... TEST_CODE=... scripts/smoke-prod.sh
#
# TEST_PHONE must be a Supabase *test* phone number (Auth -> Phone -> test numbers) so no SMS is
# sent; TEST_CODE is its fixed code. Signing in creates/uses the dedicated test user in production;
# remove its data afterwards with the step 11 cleanup.
#
# Prints PASS/FAIL lines only. The token, the OTP code and the phone number are never printed.
# Exit code 1 if any check failed. Needs: bash (3.2 is fine), curl, jq.
set -u

: "${API:?API is not set (e.g. API=https://dvicheck-production.up.railway.app)}"
: "${TEST_PHONE:?TEST_PHONE is not set (a Supabase test number in E.164 form)}"
: "${TEST_CODE:?TEST_CODE is not set (the fixed OTP of that Supabase test number)}"
command -v jq >/dev/null 2>&1 || { echo "jq is required (brew install jq)"; exit 2; }

API="${API%/}"
PASS=0
FAIL=0
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
BODY="$TMP/body"

# check <label> <condition result 0|1> [detail]
check() {
  if [ "$2" -eq 0 ]; then
    PASS=$((PASS + 1)); printf 'PASS  %s\n' "$1"
  else
    FAIL=$((FAIL + 1)); printf 'FAIL  %s%s\n' "$1" "${3:+  ($3)}"
  fi
}

# req <method> <path> [auth header value or ""] [json body or ""] -> sets CODE, body in $BODY
req() {
  local method="$1" path="$2" auth="${3:-}" data="${4:-}"
  local args=(-s -o "$BODY" -w '%{http_code}' -X "$method" --max-time 30)
  [ -n "$auth" ] && args+=(-H "Authorization: $auth")
  [ -n "$data" ] && args+=(-H 'Content-Type: application/json' --data-binary "$data")
  CODE="$(curl "${args[@]}" "$API$path" 2>/dev/null || echo 000)"
}

is_in() { local v="$1"; shift; for x in "$@"; do [ "$v" = "$x" ] && return 0; done; return 1; }
ok() { "$@" >/dev/null 2>&1 && echo 0 || echo 1; }

# Body must not leak internals
clean_body() {
  ! grep -qiE 'org\.springframework|Exception in|\bat [a-z]+\.[a-z]+\..*\(|java\.|SQLState|ERROR: |select .* from |insert into ' "$BODY"
}

echo "== A. No token"
req GET /actuator/health
check "GET /actuator/health = 200 UP" "$(ok test "$CODE" = 200 -a "$(jq -r .status "$BODY" 2>/dev/null)" = UP)" "got $CODE"
req GET /actuator/env
check "GET /actuator/env = 401/403/404" "$(ok is_in "$CODE" 401 403 404)" "got $CODE"
for p in /actuator/beans /actuator/heapdump; do
  req GET "$p"
  check "GET $p != 200" "$(ok test "$CODE" != 200)" "got $CODE"
done
for p in /api/home/summary /api/bills /api/users/me; do
  req GET "$p"
  check "GET $p without token = 401" "$(ok test "$CODE" = 401)" "got $CODE"
done
req GET /api/admin/overview
check "GET /api/admin/overview without token = 401" "$(ok test "$CODE" = 401)" "got $CODE"
for p in /api/dev/coach/run /api/dev/budget-alerts/check /api/dev/referral/qualify; do
  req POST "$p"
  check "POST $p without token = 401/404" "$(ok is_in "$CODE" 401 404)" "got $CODE"
done

echo "== B. Login"
req POST /api/auth/send-otp "" "$(jq -nc --arg p "$TEST_PHONE" '{phone:$p}')"
check "POST /api/auth/send-otp = 200" "$(ok test "$CODE" = 200)" "got $CODE"
req POST /api/auth/verify-otp "" "$(jq -nc --arg p "$TEST_PHONE" --arg o "$TEST_CODE" '{phone:$p, otp:$o}')"
TOKEN="$(jq -r '.data.accessToken // empty' "$BODY" 2>/dev/null)"
REFRESH="$(jq -r '.data.refreshToken // empty' "$BODY" 2>/dev/null)"
if [ "$CODE" != 200 ] || [ -z "$TOKEN" ]; then
  check "POST /api/auth/verify-otp = 200 with a token" 1 "got $CODE: $(jq -r '.message // empty' "$BODY" 2>/dev/null)"
  echo "Login failed - cannot run the signed-in checks. Is TEST_PHONE a Supabase test number with TEST_CODE as its code?"
  echo "SUMMARY: $PASS passed, $FAIL failed"
  exit 1
fi
check "POST /api/auth/verify-otp = 200 with access + refresh token" "$(ok test -n "$REFRESH")"
AUTH="Bearer $TOKEN"

echo "== C. Signed-in screens"
for p in /api/home/summary /api/home/recent-bills "/api/bills?page=0&size=5" /api/shopping/lists \
         /api/pantry /api/insights/weekly /api/reports/monthly /api/reports/trends /api/users/me; do
  req GET "$p" "$AUTH"
  shape="$(jq -r 'if (.success == true and has("data")) then "ok" else "bad" end' "$BODY" 2>/dev/null)"
  check "GET $p = 200 ApiResponse" "$(ok test "$CODE" = 200 -a "$shape" = ok)" "got $CODE"
done
req GET /api/users/me "$AUTH"
# Owner sees their own number (UserProfileDto.phone); compared, never printed
check "GET /api/users/me phone belongs to the test user" "$(ok test "$(jq -r .data.phone "$BODY")" = "$TEST_PHONE")"

echo "== D. Not found and errors"
NOPE="00000000-0000-4000-8000-000000000000"
for p in "/api/bills/$NOPE" "/api/shopping/lists/$NOPE"; do
  req GET "$p" "$AUTH"
  shape="$(jq -r 'if (.success == false and .code == "NOT_FOUND" and (.message|type) == "string") then "ok" else "bad" end' "$BODY" 2>/dev/null)"
  check "GET $p = 404 NOT_FOUND error shape" "$(ok test "$CODE" = 404 -a "$shape" = ok)" "got $CODE"
  check "GET $p body has no internals" "$(ok clean_body)"
done
req POST /api/shopping/lists "$AUTH" '{"name": "smoke", '
check "POST malformed JSON = 400" "$(ok test "$CODE" = 400)" "got $CODE"
check "POST malformed JSON body has no internals" "$(ok clean_body)"

echo "== E. Token handling"
req GET /api/users/me "Bearer garbage.token.value"
check "garbage token = 401" "$(ok test "$CODE" = 401)" "got $CODE"
# Flip one character inside the signature — never printed. Not the last character: in base64url
# its low bits can be padding, so changing it may not change the decoded signature at all.
pos=$(( ${#TOKEN} - 10 ))
ch="${TOKEN:$pos:1}"; if [ "$ch" = "A" ]; then repl="B"; else repl="A"; fi
req GET /api/users/me "Bearer ${TOKEN:0:$pos}$repl${TOKEN:$((pos + 1))}"
check "token with one character changed = 401" "$(ok test "$CODE" = 401)" "got $CODE"
req GET /api/users/me
check "no Authorization header = 401" "$(ok test "$CODE" = 401)" "got $CODE"
req GET /api/users/me "Bearer $REFRESH"
check "refresh token used as access token = 401" "$(ok test "$CODE" = 401)" "got $CODE"
req POST /api/auth/refresh "" "$(jq -nc --arg t "$REFRESH" '{refreshToken:$t}')"
check "POST /api/auth/refresh with refresh token = 200" "$(ok test "$CODE" = 200)" "got $CODE"

echo "== F. Non-admin guard"
req GET /api/admin/overview "$AUTH"
check "GET /api/admin/overview as non-admin = 404 (AdminGuard hides it)" "$(ok test "$CODE" = 404)" "got $CODE"

echo "== G. Timing (GET /api/home/summary x5)"
TIMES=""
for i in 1 2 3 4 5; do
  t="$(curl -s -o /dev/null -w '%{time_total}' --max-time 30 -H "Authorization: $AUTH" "$API/api/home/summary")"
  printf '      call %s: %ss\n' "$i" "$t"
  TIMES="$TIMES $t"
done
MEDIAN="$(printf '%s\n' $TIMES | sort -n | sed -n 3p)"
printf '      median: %ss\n' "$MEDIAN"

echo "SUMMARY: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]

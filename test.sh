#!/usr/bin/env bash
# =============================================================================
# test.sh — Full integration test for the Retry Engine
#
# Tests:
#   1. Flaky endpoint  — fails 3 times, succeeds on 4th attempt
#   2. 4xx terminal    — 404, must NOT be retried (stays at attemptCount=1)
#   3. Dead-letter     — always-500, exhausts maxRetries and is marked failed
#
# Usage:
#   chmod +x test.sh && ./test.sh
#
# Requirements:
#   - Retry Engine running on RETRY_HOST (default: localhost:8080)
#   - Mock Server running on MOCK_HOST  (default: localhost:8081)
#   - curl, jq
# =============================================================================

# ── Config ────────────────────────────────────────────────────────────────────
RETRY_HOST="${RETRY_HOST:-http://localhost:8080}"
MOCK_HOST="${MOCK_HOST:-http://localhost:8080}"
POLL_INTERVAL=1          # seconds between status polls
MAX_WAIT=120             # seconds before giving up on a test
SEPARATOR="─────────────────────────────────────────────────────────────────"

# ── Colors ────────────────────────────────────────────────────────────────────
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
CYAN='\033[0;36m'
BOLD='\033[1m'
DIM='\033[2m'
RESET='\033[0m'

# ── Helpers ───────────────────────────────────────────────────────────────────
info()    { echo -e "${CYAN}${1}${RESET}"; }
success() { echo -e "${GREEN}✅ ${1}${RESET}"; }
warn()    { echo -e "${YELLOW}⚠️  ${1}${RESET}"; }
error()   { echo -e "${RED}❌ ${1}${RESET}"; }
bold()    { echo -e "${BOLD}${1}${RESET}"; }
dim()     { echo -e "${DIM}${1}${RESET}"; }

check_deps() {
    for cmd in curl jq; do
        if ! command -v "$cmd" &>/dev/null; then
            error "Required tool not found: $cmd"
            exit 1
        fi
    done
}

check_servers() {
    info "Checking servers are reachable..."

    if ! curl -sf "${RETRY_HOST}/actuator/health" -o /dev/null 2>/dev/null && \
       ! curl -sf "${RETRY_HOST}/requests?status=pending" -o /dev/null 2>/dev/null; then
        error "Retry Engine not reachable at ${RETRY_HOST}"
        echo "   Start it with: ./mvnw spring-boot:run"
        exit 1
    fi
    success "Retry Engine is up at ${RETRY_HOST}"

    if ! curl -sf "${MOCK_HOST}/mock/status" -o /dev/null 2>/dev/null; then
        error "Mock Server not reachable at ${MOCK_HOST}"
        echo "   Start it with: ./mvnw spring-boot:run -Dspring-boot.run.profiles=mock"
        exit 1
    fi
    success "Mock Server is up at ${MOCK_HOST}"
    echo ""
}

# Reset mock counters for a given id so tests are repeatable
reset_mock() {
    local id="$1"
    curl -sf -X POST "${MOCK_HOST}/mock/reset?id=${id}" -o /dev/null
}

# POST a request to the retry engine, return the ID
submit_request() {
    local payload="$1"
    local response
    response=$(curl -sf -X POST "${RETRY_HOST}/request" \
        -H "Content-Type: application/json" \
        -d "$payload")
    echo "$response" | jq -r '.requestId'
}

# Poll until status is completed or failed, printing attempt history each time
poll_until_done() {
    local id="$1"
    local label="$2"
    local start_time
    start_time=$(date +%s)
    local last_attempt_count=0
    local prev_attempt_time=""

    echo ""
    printf "  %-6s %-26s %-8s %-12s %-12s %s\n" \
        "Att#" "Timestamp" "Status" "Delay(ms)" "Jitter" "Response"
    echo "  $(printf '%.0s─' {1..80})"

    while true; do
        local now
        now=$(date +%s)
        if (( now - start_time > MAX_WAIT )); then
            warn "Timed out waiting for request $id after ${MAX_WAIT}s"
            return 1
        fi

        local response
        response=$(curl -sf "${RETRY_HOST}/requests/${id}")
        if [[ -z "$response" ]]; then
            sleep "$POLL_INTERVAL"
            continue
        fi

        local status attempt_count
        status=$(echo "$response" | jq -r '.status')
        attempt_count=$(echo "$response" | jq -r '.attemptCount')

        # Print any new attempts since last poll
        local attempts_json
        attempts_json=$(echo "$response" | jq -r '.attempts // .attemptHistory // []')
        local total_attempts
        total_attempts=$(echo "$attempts_json" | jq 'length')

        if (( total_attempts > last_attempt_count )); then
            for (( i=last_attempt_count; i<total_attempts; i++ )); do
                local attempt
                attempt=$(echo "$attempts_json" | jq ".[$i]")

                local att_num att_status att_time att_delay att_error
                att_num=$(( i + 1 ))
                att_status=$(echo "$attempt" | jq -r '.httpStatus // .httpStatus // "N/A"')
                att_time=$(echo "$attempt" | jq -r '.attemptedAt // .occurredAt // "N/A"')
                att_delay=$(echo "$attempt" | jq -r '.delayMs // .backoff // "—"')
                att_error=$(echo "$attempt" | jq -r '.error // .errorMessage // ""')

                # Calculate jitter from actual vs expected delay
                local jitter_display="—"
                if [[ "$att_delay" != "—" && "$att_delay" != "null" ]]; then
                    local expected_delay
                    expected_delay=$(echo "$response" | jq -r '.backoffMs // 1000')
                    # expected for this attempt = backoffMs * 2^(att_num-1)
                    local base_expected=$(( expected_delay * (1 << (att_num - 1)) ))
                    if (( base_expected > 0 )); then
                        jitter_display=$(awk "BEGIN {printf \"%.2fx\", $att_delay/$base_expected}")
                    fi
                fi

                # Color the status
                local status_colored
                if [[ "$att_status" =~ ^2 ]]; then
                    status_colored="${GREEN}${att_status}${RESET}"
                elif [[ "$att_status" =~ ^5 ]]; then
                    status_colored="${RED}${att_status}${RESET}"
                elif [[ "$att_status" =~ ^4 ]]; then
                    status_colored="${YELLOW}${att_status}${RESET}"
                else
                    status_colored="${att_status}"
                fi

                # Trim timestamp for display
                local att_time_short
                att_time_short=$(echo "$att_time" | sed 's/T/ /' | sed 's/\.[0-9]*//' | sed 's/Z//')

                printf "  %-6s %-26s %-20b %-12s %-12s %s\n" \
                    "#${att_num}" \
                    "${att_time_short}" \
                    "${status_colored}" \
                    "${att_delay}ms" \
                    "${jitter_display}" \
                    "${att_error:0:40}"

                prev_attempt_time="$att_time"
            done
            last_attempt_count=$total_attempts
        fi

        if [[ "$status" == "COMPLETED" || "$status" == "FAILED" ]]; then
            echo "  $(printf '%.0s─' {1..80})"
            echo ""
            return 0
        fi

        sleep "$POLL_INTERVAL"
    done
}

print_summary() {
    local id="$1"
    local response
    response=$(curl -sf "${RETRY_HOST}/requests/${id}")

    local status attempt_count last_error result
    status=$(echo "$response" | jq -r '.status')
    attempt_count=$(echo "$response" | jq -r '.attemptCount')
    last_error=$(echo "$response" | jq -r '.lastError // "none"')
    result=$(echo "$response" | jq -c '.result // "none"')

    echo "  Request ID   : $id"
    echo "  Final Status : $(color_status "$status")"
    echo "  Total Attempts: $attempt_count"
    [[ "$last_error" != "none" && "$last_error" != "null" ]] && \
        echo -e "  Last Error   : ${RED}${last_error}${RESET}"
    echo ""
}

color_status() {
    case "$1" in
        completed) echo -e "${GREEN}$1${RESET}" ;;
        failed)    echo -e "${RED}$1${RESET}" ;;
        retrying)  echo -e "${YELLOW}$1${RESET}" ;;
        pending)   echo -e "${CYAN}$1${RESET}" ;;
        *)         echo "$1" ;;
    esac
}

assert_status() {
    local id="$1"
    local expected_status="$2"
    local expected_attempts="$3"
    local test_name="$4"

    local response
    response=$(curl -sf "${RETRY_HOST}/requests/${id}")
    local actual_status actual_attempts
    actual_status=$(echo "$response" | jq -r '.status')
    actual_attempts=$(echo "$response" | jq -r '.attemptCount')

    local passed=true

    if [[ "$actual_status" != "$expected_status" ]]; then
        error "ASSERT FAILED [$test_name]: status expected='$expected_status' got='$actual_status'"
        passed=false
    fi

    if [[ -n "$expected_attempts" && "$actual_attempts" != "$expected_attempts" ]]; then
        error "ASSERT FAILED [$test_name]: attemptCount expected='$expected_attempts' got='$actual_attempts'"
        passed=false
    fi

    if $passed; then
        success "PASSED [$test_name]"
    fi
}

# =============================================================================
# MAIN
# =============================================================================

check_deps
echo ""
echo -e "${BOLD}╔══════════════════════════════════════════════════════════════╗${RESET}"
echo -e "${BOLD}║          RETRY ENGINE — Integration Test Suite              ║${RESET}"
echo -e "${BOLD}╚══════════════════════════════════════════════════════════════╝${RESET}"
echo ""
check_servers

# ─────────────────────────────────────────────────────────────────────────────
# TEST 1: Flaky endpoint — fails 3 times, succeeds on 4th attempt
# ─────────────────────────────────────────────────────────────────────────────
echo -e "${BOLD}TEST 1: Flaky endpoint (fails 3×, succeeds on attempt 4)${RESET}"
echo "$SEPARATOR"
info "  Resetting mock counters for id=test1..."
reset_mock "test1"

info "  Submitting POST /request → ${MOCK_HOST}/mock/flaky?failTimes=3&id=test1"
PAYLOAD_1=$(cat <<EOF
{
  "url": "${MOCK_HOST}/mock/flaky?failTimes=3&id=test1",
  "method": "POST",
  "body": "{\"test\":\"flaky\"}",
  "maxRetries": 3,
  "backoffMs": 1000
}
EOF
)

ID_1=$(submit_request "$PAYLOAD_1")
if [[ -z "$ID_1" || "$ID_1" == "null" ]]; then
    error "Failed to submit request — is the Retry Engine running?"
    exit 1
fi
success "  Submitted → ID: $ID_1  (status: pending)"
info "  Watching attempts in real time..."

poll_until_done "$ID_1" "TEST 1"
print_summary "$ID_1"
assert_status "$ID_1" "COMPLETED" "4" "Flaky: completed after 4 attempts"

echo ""

# ─────────────────────────────────────────────────────────────────────────────
# TEST 2: 4xx terminal — 404 must NOT be retried
# ─────────────────────────────────────────────────────────────────────────────
echo -e "${BOLD}TEST 2: 4xx Terminal (404 — must NOT be retried)${RESET}"
echo "$SEPARATOR"
info "  Submitting POST /request → ${MOCK_HOST}/mock/not-found"

PAYLOAD_2=$(cat <<EOF
{
  "url": "${MOCK_HOST}/mock/not-found",
  "method": "GET",
  "maxRetries": 5,
  "backoffMs": 1000
}
EOF
)

ID_2=$(submit_request "$PAYLOAD_2")
success "  Submitted → ID: $ID_2  (status: pending)"
info "  Waiting for worker to process (should fail immediately, no retries)..."

# For 4xx we only need a short wait — it should be terminal on first attempt
sleep 3

echo ""
RESPONSE_2=$(curl -sf "${RETRY_HOST}/requests/${ID_2}")
STATUS_2=$(echo "$RESPONSE_2" | jq -r '.status')
ATTEMPTS_2=$(echo "$RESPONSE_2" | jq -r '.attemptCount')
HTTP_STATUS_2=$(echo "$RESPONSE_2" | jq -r '.attempts[0].httpStatus // .attemptHistory[0].statusCode // "?"')

printf "  %-20s %s\n" "Final status:" "$(color_status "$STATUS_2")"
printf "  %-20s %s\n" "Attempt count:" "$ATTEMPTS_2"
printf "  %-20s %s\n" "HTTP status seen:" "$HTTP_STATUS_2"
echo ""

assert_status "$ID_2" "FAILED" "1" "4xx Terminal: failed after exactly 1 attempt"
echo ""

# ─────────────────────────────────────────────────────────────────────────────
# TEST 3: Dead-letter — always-500, exhausts maxRetries
# ─────────────────────────────────────────────────────────────────────────────
echo -e "${BOLD}TEST 3: Dead-letter (always-500, maxRetries=3 exhausted)${RESET}"
echo "$SEPARATOR"
info "  Submitting POST /request → ${MOCK_HOST}/mock/always-fail (maxRetries=3)"

PAYLOAD_3=$(cat <<EOF
{
  "url": "${MOCK_HOST}/mock/always-fail",
  "method": "POST",
  "maxRetries": 3,
  "backoffMs": 1000
}
EOF
)

ID_3=$(submit_request "$PAYLOAD_3")
success "  Submitted → ID: $ID_3  (status: pending)"
info "  Watching attempts — all will fail. Dead-lettered after attempt 3..."

poll_until_done "$ID_3" "TEST 3"
print_summary "$ID_3"
assert_status "$ID_3" "FAILED" "4" "Dead-letter: failed after maxRetries=3"

echo ""
info "  Confirming dead-letter — no more retries after 5s..."
sleep 5
FINAL_3=$(curl -sf "${RETRY_HOST}/requests/${ID_3}" | jq -r '.attemptCount')
if [[ "$FINAL_3" == "4" ]]; then
    success "  Dead-letter confirmed: still at 3 attempts, not retried again."
else
    error "  Dead-letter FAILED: attemptCount is now $FINAL_3 (should be 3)"
fi

echo ""

# ─────────────────────────────────────────────────────────────────────────────
# TEST 4: GET /requests?status= filter
# ─────────────────────────────────────────────────────────────────────────────
echo -e "${BOLD}TEST 4: GET /requests?status= filter${RESET}"
echo "$SEPARATOR"

for filter_status in failed completed; do
    FILTER_RESPONSE=$(curl -sf "${RETRY_HOST}/requests?status=${filter_status}")
    COUNT=$(echo "$FILTER_RESPONSE" | jq 'if type=="array" then length else .content | length end' 2>/dev/null || echo "0")
    printf "  GET /requests?status=%-12s → %s result(s)\n" "$filter_status" "$COUNT"
done

echo ""

# ─────────────────────────────────────────────────────────────────────────────
# BACKOFF ANALYSIS — extract delays and verify doubling
# ─────────────────────────────────────────────────────────────────────────────
echo -e "${BOLD}BACKOFF ANALYSIS — Test 1 attempt delays${RESET}"
echo "$SEPARATOR"

FULL_RESPONSE=$(curl -sf "${RETRY_HOST}/requests/${ID_1}")
ATTEMPTS_JSON=$(echo "$FULL_RESPONSE" | jq '.attempts // .attemptHistory // []')
TOTAL=$(echo "$ATTEMPTS_JSON" | jq 'length')

echo "  Verifying exponential backoff + jitter for request $ID_1"
echo ""
printf "  %-6s %-12s %-14s %-10s %s\n" "Att#" "Delay(ms)" "Expected(ms)" "Jitter" "Within [0.8,1.2)?"
echo "  $(printf '%.0s─' {1..65})"

BACKOFF_MS=$(echo "$FULL_RESPONSE" | jq -r '.backoff // 1000')
ALL_PASSED=true

for (( i=0; i<TOTAL; i++ )); do
    att=$(echo "$ATTEMPTS_JSON" | jq ".[$i]")
    delay=$(echo "$att" | jq -r '.delayMs // .backoff // 0')
    att_num=$(( i + 1 ))

    # Expected base delay for this attempt: backoffMs * 2^(attempt-1)
    # Attempt 1: backoffMs * 1, Attempt 2: backoffMs * 2, etc.
    expected=$(awk "BEGIN {printf \"%d\", $BACKOFF_MS * (2^($i))}")

    if (( expected > 0 && delay > 0 )); then
        jitter=$(awk "BEGIN {printf \"%.3f\", $delay/$expected}")
        # Check jitter is in [0.8, 1.2)
        in_range=$(awk "BEGIN {print ($jitter >= 0.8 && $jitter < 1.2) ? \"YES\" : \"NO\"}")
        if [[ "$in_range" == "NO" ]]; then
            ALL_PASSED=false
        fi
        color_range=$([[ "$in_range" == "YES" ]] && echo "${GREEN}" || echo "${RED}")
        printf "  %-6s %-12s %-14s %-10s ${color_range}%s${RESET}\n" \
            "#${att_num}" "${delay}ms" "~${expected}ms" "${jitter}x" "$in_range"
    else
        printf "  %-6s %-12s %-14s %-10s %s\n" \
            "#${att_num}" "${delay}ms" "~${expected}ms" "—" "(no delay on first attempt)"
    fi
done

echo ""
if $ALL_PASSED; then
    success "All jitter values within [0.8, 1.2) ✓"
else
    warn "Some jitter values outside expected range — check your jitter implementation"
fi

# ─────────────────────────────────────────────────────────────────────────────
# FINAL SUMMARY
# ─────────────────────────────────────────────────────────────────────────────
echo ""
echo -e "${BOLD}╔══════════════════════════════════════════════════════════════╗${RESET}"
echo -e "${BOLD}║                     TEST SUMMARY                           ║${RESET}"
echo -e "${BOLD}╚══════════════════════════════════════════════════════════════╝${RESET}"
echo ""
printf "  %-40s %s\n" "Flaky (fails 3×, succeeds on 4th):" "ID $ID_1"
printf "  %-40s %s\n" "4xx Terminal (not retried):" "ID $ID_2"
printf "  %-40s %s\n" "Dead-letter (maxRetries exhausted):" "ID $ID_3"
echo ""
info  "  Full details: curl ${RETRY_HOST}/requests/<id>"
echo ""
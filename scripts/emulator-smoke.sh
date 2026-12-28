#!/usr/bin/env bash
# Deterministic, offline Android emulator smoke check for Story Link.
# Exercises launch plus two ACTION_SEND text/plain deliveries into the running app.
set -euo pipefail

PKG="com.belacca.storylink"
ACTIVITY="$PKG/.MainActivity"
REPORT="${EMULATOR_SMOKE_REPORT:-emulator-smoke-report.txt}"
: > "$REPORT"

log() {
    echo "$*" | tee -a "$REPORT"
}

fail() {
    echo "FAIL: $*" | tee -a "$REPORT" >&2
    exit 1
}

run_as_root() {
    if adb shell id -u 2>/dev/null | grep -q '^0$'; then
        adb shell "$@"
    else
        adb shell "$@"
    fi
}

dismiss_ime() {
    adb shell input keyevent 111 >/dev/null 2>&1 || true
}

dump_ui() {
    local out="$1"
    dismiss_ime
    sleep 1
    adb shell uiautomator dump /sdcard/storylink-ui.xml >/dev/null
    adb shell cat /sdcard/storylink-ui.xml > "$out"
}

wait_for_text() {
    local expected="$1"
    local label="$2"
    local dump_file="$3"
    local deadline=$((SECONDS + 20))
    while [ "$SECONDS" -lt "$deadline" ]; do
        dump_ui "$dump_file"
        if grep -Fq "$expected" "$dump_file"; then
            log "PASS: $label"
            return 0
        fi
        sleep 1
    done
    log "UI text nodes:"
    grep -o 'text="[^"]*"' "$dump_file" | head -80 | tee -a "$REPORT" || true
    if [ -n "${EMULATOR_SCREENSHOT:-}" ]; then
        adb exec-out screencap -p > "$EMULATOR_SCREENSHOT" || true
    fi
    fail "$label (missing text: $expected)"
}

log "device: $(adb shell getprop ro.product.model | tr -d '\r')"
log "android: $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"
log "package version: $(adb shell dumpsys package "$PKG" | grep -m1 versionName | tr -d '\r' | xargs || true)"

adb logcat -c

# Confirm Android resolves the declared ACTION_SEND text/plain share target.
if adb shell cmd package query-activities -a android.intent.action.SEND -t text/plain \
    > /tmp/storylink-share-resolvers.txt 2>/dev/null; then
    if grep -Fq "$PKG" /tmp/storylink-share-resolvers.txt; then
        log "PASS: package manager resolves Story Link as an ACTION_SEND text/plain target"
    else
        cat /tmp/storylink-share-resolvers.txt >> "$REPORT" || true
        fail "Story Link is not resolvable as an ACTION_SEND text/plain target"
    fi
else
    log "WARN: cmd package query-activities unavailable; continuing with direct share delivery"
fi

# Cold launch through ACTION_SEND with an invalid YouTube-host link (no network request).
adb shell am start -W -n "$ACTIVITY" \
    -a android.intent.action.SEND \
    -t text/plain \
    --es android.intent.extra.TEXT 'https://www.youtube.com/@channel' \
    > /tmp/storylink-start1.txt
cat /tmp/storylink-start1.txt | tee -a "$REPORT"

if ! adb shell dumpsys activity activities \
    | grep -E 'mResumedActivity|topResumedActivity' \
    | grep -F "$PKG" | grep -Fq "MainActivity"; then
    fail "Story Link activity is not the active activity after share launch"
fi
log "PASS: app launched from ACTION_SEND"

wait_for_text "Create Story Card" "UI shows Story Link controls" /tmp/storylink-ui1.xml
wait_for_text "Paste a single YouTube video link" \
    "invalid shared channel link shows actionable feedback" /tmp/storylink-ui1.xml
if grep -Fq "https://www.youtube.com/@channel" /tmp/storylink-ui1.xml; then
    log "PASS: first share text populated the link field"
else
    log "WARN: first share text not visible in UI dump (EditText may redact offscreen text)"
fi

# Second share into the already-running singleTop Activity (deterministic onNewIntent).
adb shell am start -W -n "$ACTIVITY" \
    -a android.intent.action.SEND \
    -t text/plain \
    --es android.intent.extra.TEXT 'not-a-YouTube-link' \
    > /tmp/storylink-start2.txt
cat /tmp/storylink-start2.txt | tee -a "$REPORT"

wait_for_text "No YouTube video link found" \
    "second share into running app replaces the result with fresh feedback" \
    /tmp/storylink-ui2.xml

if adb logcat -d -s AndroidRuntime:E | grep -Fq "FATAL EXCEPTION"; then
    adb logcat -d -s AndroidRuntime:E | tee -a "$REPORT"
    fail "AndroidRuntime fatal exception detected"
fi
log "PASS: no AndroidRuntime fatal exception"

if [ -n "${EMULATOR_SCREENSHOT:-}" ]; then
    adb exec-out screencap -p > "$EMULATOR_SCREENSHOT"
    log "screenshot: $EMULATOR_SCREENSHOT"
fi

log "EMULATOR SMOKE PASSED"

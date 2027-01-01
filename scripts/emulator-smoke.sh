#!/usr/bin/env bash
# Deterministic, offline Android emulator smoke check for Story Link.
# Exercises launcher startup with manual URL entry plus cold and warm ACTION_SEND deliveries.
set -euo pipefail

PKG="com.belacca.storylink"
ACTIVITY="$PKG/.MainActivity"
REPORT="${EMULATOR_SMOKE_REPORT:-emulator-smoke-report.txt}"
TMP_DIR="${RUNNER_TEMP:-/tmp}"
: > "$REPORT"

log() {
    echo "$*" | tee -a "$REPORT"
}

fail() {
    echo "FAIL: $*" | tee -a "$REPORT" >&2
    exit 1
}

hide_keyboard() {
    if adb shell dumpsys input_method 2>/dev/null | grep -q 'mInputShown=true'; then
        adb shell input keyevent 4 >/dev/null 2>&1 || true
        sleep 1
    fi
}

dump_ui() {
    local out="$1"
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

tap_id() {
    local resource_id="$1"
    local ui_file="$TMP_DIR/storylink-ui.xml"
    dump_ui "$ui_file"
    local coords
    coords="$(python3 - "$ui_file" "$resource_id" <<'PY'
import re
import sys

xml = open(sys.argv[1], encoding="utf-8", errors="replace").read()
target = sys.argv[2]
for node in re.findall(r"<node[^>]*>", xml):
    if f'resource-id="{target}"' in node:
        bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        if bounds:
            left, top, right, bottom = map(int, bounds.groups())
            print((left + right) // 2, (top + bottom) // 2)
            raise SystemExit(0)
raise SystemExit(1)
PY
)" || {
        echo "Available resource ids:" >&2
        grep -o 'resource-id="[^"]*"' "$ui_file" | head -40 >&2 || true
        fail "could not find UI element $resource_id"
    }
    adb shell input tap $coords
}

wait_for_resumed() {
    local label="$1"
    local deadline=$((SECONDS + 20))
    while [ "$SECONDS" -lt "$deadline" ]; do
        if adb shell dumpsys activity activities \
            | grep -E 'mResumedActivity|topResumedActivity' \
            | grep -F "$PKG" | grep -Fq "MainActivity"; then
            log "PASS: $label"
            return 0
        fi
        sleep 1
    done
    adb shell dumpsys activity activities | tail -80 | tee -a "$REPORT" >&2 || true
    fail "Story Link MainActivity is not the active activity ($label)"
}

log "device: $(adb shell getprop ro.product.model | tr -d '\r')"
log "android: $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"
log "package version: $(adb shell dumpsys package "$PKG" | grep -m1 versionName | tr -d '\r' | xargs || true)"

adb logcat -c

# Confirm the package manager resolves Story Link's launcher activity from MAIN/LAUNCHER.
RESOLVE_OUTPUT="$(adb shell cmd package resolve-activity --brief \
    -a android.intent.action.MAIN \
    -c android.intent.category.LAUNCHER \
    -p "$PKG" 2>&1 || true)"
if ! printf '%s' "$RESOLVE_OUTPUT" | grep -Fq "$PKG" \
    || ! printf '%s' "$RESOLVE_OUTPUT" | grep -Fq "MainActivity"; then
    RESOLVE_OUTPUT="$(adb shell cmd package resolve-activity --brief \
        -a android.intent.action.MAIN \
        -c android.intent.category.LAUNCHER \
        "$PKG" 2>&1 || true)"
fi
printf '%s\n' "$RESOLVE_OUTPUT" | tee -a "$REPORT"
if printf '%s' "$RESOLVE_OUTPUT" | grep -Fq "$PKG" \
    && printf '%s' "$RESOLVE_OUTPUT" | grep -Fq "MainActivity"; then
    log "PASS: package manager resolves Story Link from ACTION_MAIN/CATEGORY_LAUNCHER"
else
    fail "Story Link is not resolvable from ACTION_MAIN/CATEGORY_LAUNCHER"
fi

# Cold normal launch through the launcher category, without naming MainActivity.
adb shell am force-stop "$PKG"
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 \
    > /tmp/storylink-launcher-start.txt 2>&1
cat /tmp/storylink-launcher-start.txt | tee -a "$REPORT"
wait_for_resumed "app launched from launcher category without an explicit component"
wait_for_text "Create Story Card" "normal launcher launch shows Story Link controls" /tmp/storylink-ui-launcher.xml
wait_for_text "Paste a YouTube watch, youtu.be, or Shorts link" \
    "normal launcher launch shows initial paste guidance" /tmp/storylink-ui-launcher.xml

# Verify manual URL entry works from the launcher UI (no share intent involved).
tap_id "$PKG:id/link_input"
adb shell "input text 'https://youtu.be/dQw4w9WgXcQ'"
hide_keyboard
wait_for_text "dQw4w9WgXcQ" "manual YouTube URL entry populates the link field" /tmp/storylink-ui-manual.xml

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

# Cold share launch through ACTION_SEND with an invalid link (no network).
adb shell am force-stop "$PKG"
adb shell am start -W -n "$ACTIVITY" \
    -a android.intent.action.SEND \
    -t text/plain \
    --es android.intent.extra.TEXT 'https://www.youtube.com/@channel' \
    > /tmp/storylink-start1.txt
cat /tmp/storylink-start1.txt | tee -a "$REPORT"
wait_for_resumed "app cold-started from ACTION_SEND"

wait_for_text "Create Story Card" "UI shows Story Link controls after share" /tmp/storylink-ui1.xml
wait_for_text "Paste a single YouTube video link" \
    "invalid shared channel link shows actionable feedback" /tmp/storylink-ui1.xml
if grep -Fq "https://www.youtube.com/@channel" /tmp/storylink-ui1.xml; then
    log "PASS: first share text populated the link field"
else
    log "WARN: first share text not visible in UI dump (EditText may redact offscreen text)"
fi

# Warm share into the already-running singleTop Activity (deterministic onNewIntent).
adb shell am start -W -n "$ACTIVITY" \
    -a android.intent.action.SEND \
    -t text/plain \
    --es android.intent.extra.TEXT 'not-a-YouTube-link' \
    > /tmp/storylink-start2.txt
cat /tmp/storylink-start2.txt | tee -a "$REPORT"
wait_for_resumed "app warm-started from ACTION_SEND into the running activity"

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

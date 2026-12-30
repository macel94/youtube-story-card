#!/usr/bin/env bash
# Capture Play Store phone screenshots from a headless Android emulator.
set -euo pipefail

PKG="com.belacca.storylink"
ACTIVITY="$PKG/.MainActivity"
OUT_DIR="${SCREENSHOT_DIR:-store-screenshots}"
TMP_DIR="${RUNNER_TEMP:-/tmp}"
mkdir -p "$OUT_DIR"

dump_ui() {
    local out="$1"
    sleep 1
    adb shell uiautomator dump /sdcard/storylink-ui.xml >/dev/null
    adb shell cat /sdcard/storylink-ui.xml > "$out"
    if grep -Fq "isn't responding" "$out"; then
        local dialog_coords
        dialog_coords="$(python3 - "$out" <<'PY'
import re
import sys
xml = open(sys.argv[1], encoding="utf-8", errors="replace").read()
for node in re.findall(r"<node[^>]*>", xml):
    if 'text="Wait"' in node:
        bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
        if bounds:
            left, top, right, bottom = map(int, bounds.groups())
            print((left + right) // 2, (top + bottom) // 2)
            raise SystemExit(0)
raise SystemExit(1)
PY
)" || dialog_coords=""
        if [ -n "$dialog_coords" ]; then
            adb shell input tap $dialog_coords
            sleep 2
            adb shell uiautomator dump /sdcard/storylink-ui.xml >/dev/null
            adb shell cat /sdcard/storylink-ui.xml > "$out"
        fi
    fi
}

wait_for_text() {
    local expected="$1"
    local label="$2"
    local deadline=$((SECONDS + 60))
    local ui_file="$TMP_DIR/storylink-ui.xml"
    while [ "$SECONDS" -lt "$deadline" ]; do
        dump_ui "$ui_file"
        if grep -Fq "$expected" "$ui_file"; then
            echo "PASS: $label"
            return 0
        fi
        sleep 1
    done
    echo "UI text nodes:" >&2
    grep -o 'text="[^"]*"' "$ui_file" | head -80 >&2 || true
    echo "FAIL: $label (missing text: $expected)" >&2
    return 1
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
        echo "Could not find UI element: $resource_id" >&2
        echo "Available resource ids:" >&2
        grep -o 'resource-id="[^"]*"' "$ui_file" >&2 | head -40 || true
        return 1
    }
    adb shell input tap $coords
}

hide_keyboard() {
    if adb shell dumpsys input_method 2>/dev/null | grep -q 'mInputShown=true'; then
        adb shell input keyevent 4 >/dev/null 2>&1 || true
        sleep 1
    fi
}

capture() {
    local name="$1"
    adb exec-out screencap -p > "$OUT_DIR/$name"
    echo "captured $OUT_DIR/$name"
}

echo "device: $(adb shell getprop ro.product.model | tr -d '\r')"
echo "display: $(adb shell wm size | tr -d '\r')"
echo "android: $(adb shell getprop ro.build.version.release | tr -d '\r') (API $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"

# Shot 1: app home screen with a pasted YouTube link.
adb shell am force-stop "$PKG"
adb shell am start -W -n "$ACTIVITY" >/dev/null
wait_for_text "Create Story Card" "app launched"
tap_id "$PKG:id/link_input"
adb shell "input text 'https://www.youtube.com/watch?v=aqz-KE-bpKQ'"
hide_keyboard
sleep 2
capture "01-paste-youtube-link.png"

# Shot 2: loaded preview for Big Buck Bunny (Creative Commons).
tap_id "$PKG:id/create_button"
wait_for_text "Preview ready." "first video preview loaded"
sleep 2
capture "02-story-card-preview.png"

# Shot 3: saved-to-gallery confirmation.
tap_id "$PKG:id/save_button"
wait_for_text "Saved to Pictures/StoryLink" "card saved to gallery"
sleep 2
capture "03-saved-to-gallery.png"

# Shot 4: loaded preview for a second video via ACTION_SEND.
adb shell am force-stop "$PKG"
adb shell am start -W -n "$ACTIVITY" \
    -a android.intent.action.SEND \
    -t text/plain \
    --es android.intent.extra.TEXT 'https://youtu.be/jNQXAC9IVRw' >/dev/null
wait_for_text "Preview ready." "second video preview loaded"
sleep 2
capture "04-share-to-story-card.png"

echo "SCREENSHOTS CAPTURED"

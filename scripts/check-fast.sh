#!/usr/bin/env bash
# SDK-free, offline URL/timestamp acceptance check using only a JDK.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if ! command -v javac >/dev/null 2>&1 || ! command -v java >/dev/null 2>&1; then
    echo "check-fast: JDK javac/java not found; install a JDK or run this check in CI." >&2
    exit 127
fi

TMP_DIR="$(mktemp -d)"
cleanup() {
    rm -rf "$TMP_DIR"
}
trap cleanup EXIT

START_MS="$(date +%s%3N)"
javac --release 17 -d "$TMP_DIR" \
    app/src/main/java/com/belacca/storylink/YoutubeLink.java \
    app/src/main/java/com/belacca/storylink/RequestGate.java \
    scripts/FastLinkCheck.java
java -cp "$TMP_DIR" com.belacca.storylink.FastLinkCheck
END_MS="$(date +%s%3N)"
echo "check-fast: passed in $((END_MS - START_MS)) ms (no Gradle, Android SDK, or network)"

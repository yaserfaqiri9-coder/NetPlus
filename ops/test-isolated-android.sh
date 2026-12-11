#!/usr/bin/env bash
# Run unit tests with a throwaway localhost trust anchor when no lab CA is configured.
set -euo pipefail
cd "$(dirname "$0")/.."
export ARIANAGAME_STAGING_BUILD=true
cert=app/src/debug/res/raw/jahan_lab.der
if ! compgen -G 'app/src/debug/res/raw/jahan_lab.*' >/dev/null; then
  mkdir -p "$(dirname "$cert")"
  temp=$(mktemp -d)
  trap 'rm -f "$cert" "$temp/anchor.der"; rmdir "$temp"' EXIT
  openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj '/CN=Jahan unit tests only' \
    -keyout /dev/null -outform DER -out "$temp/anchor.der" 2>/dev/null
  cp "$temp/anchor.der" "$cert"
fi
bash gradlew --no-daemon :app:testDebugUnitTest

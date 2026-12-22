#!/usr/bin/env bash
# Fails if a Chapa secret or a reference to one is in the Android app source or a built APK.
# Usage: scripts/check-no-secrets.sh [path/to/app.apk ...]
set -euo pipefail

cd "$(dirname "$0")/.."
PATTERN='CHASECK|CHAPA_SECRET|BuildConfig\.CHAPA'
status=0

if grep -RInE "$PATTERN" app/src app/build.gradle.kts; then
  echo "FAIL: Chapa secret reference found in app source (see above)." >&2
  status=1
fi

for apk in "$@"; do
  if [[ ! -f "$apk" ]]; then
    echo "FAIL: APK not found: $apk" >&2
    status=1
    continue
  fi
  # Scan every file inside the APK (dex, resources, assets) for the pattern.
  if unzip -p "$apk" | strings | grep -qE "$PATTERN"; then
    echo "FAIL: Chapa secret reference found inside $apk" >&2
    status=1
  fi
done

if [[ $status -eq 0 ]]; then
  echo "OK: no Chapa secret references found."
fi
exit $status

#!/usr/bin/env bash
# Atomic Lattice QA adapter: probe ADB device state for Lattice Condition routing.
# Prints ONLY 'connected' or 'offline' (no trailing newline) and always exits 0.
set -euo pipefail

DEV="${REX_ADB_DEVICE:-127.0.0.1:15555}"
state=""

if command -v adb >/dev/null 2>&1; then
  if command -v timeout >/dev/null 2>&1; then
    state="$(timeout 5 adb -s "$DEV" get-state 2>/dev/null | tr -d '\r\n[:space:]' || true)"
  else
    state="$(adb -s "$DEV" get-state 2>/dev/null | tr -d '\r\n[:space:]' || true)"
  fi
fi

if [[ "$state" == "device" ]]; then
  printf 'connected'
else
  printf 'offline'
fi
exit 0

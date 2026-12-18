#!/usr/bin/env bash
# Non-intrusive ADB visual QA capture for ch.onixresearch.rexbridge.
# Read-only: captures current foreground screen and window/view bounds without
# sending KEYCODE_HOME, unlocking the device, or injecting any input events.
set -euo pipefail

DEV="${ADB_SERIAL:-127.0.0.1:15555}"
OUT="/tmp/rex-visual-qa"

usage() {
  cat <<'EOF'
Usage: scripts/visual-qa.sh [--device <serial>] [--out <dir>]

Options:
  --device, -s <serial>  ADB device serial (default: 127.0.0.1:15555)
  --out, -o <dir>        Output directory (default: /tmp/rex-visual-qa)
  -h, --help             Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --device|-s)
      if [[ $# -lt 2 || -z "$2" ]]; then
        echo "error: $1 requires a device serial" >&2
        exit 2
      fi
      DEV="$2"
      shift 2
      ;;
    --out|-o)
      if [[ $# -lt 2 || -z "$2" ]]; then
        echo "error: $1 requires an output directory" >&2
        exit 2
      fi
      OUT="$2"
      shift 2
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "error: unknown argument: $1" >&2
      usage >&2
      exit 2
      ;;
  esac
done

for cmd in adb file; do
  if ! command -v "$cmd" >/dev/null 2>&1; then
    echo "error: required command not found in PATH: $cmd" >&2
    exit 1
  fi
done

mkdir -p "$OUT"
RAW_PNG="$OUT/.screen.raw.$$"
OUT_PNG="$OUT/screen.png"
OUT_BOUNDS="$OUT/bounds.txt"

trap 'rm -f "$RAW_PNG"' EXIT

adb -s "$DEV" exec-out screencap -p > "$RAW_PNG"
if [[ ! -s "$RAW_PNG" ]]; then
  echo "error: empty screencap output from device $DEV" >&2
  exit 1
fi

PNG_OFFSET="$(LC_ALL=C grep -aobF -- $'\x89PNG\r' "$RAW_PNG" | head -n 1 | cut -d: -f1 || true)"
if [[ -z "$PNG_OFFSET" ]]; then
  echo "error: screencap output did not contain a PNG signature (device=$DEV)" >&2
  exit 1
fi

if [[ "$PNG_OFFSET" -gt 0 ]]; then
  tail -c +"$((PNG_OFFSET + 1))" "$RAW_PNG" > "$OUT_PNG"
else
  mv -f "$RAW_PNG" "$OUT_PNG"
fi

FOCUS_LINES="$(adb -s "$DEV" shell dumpsys window | tr -d '\r' | grep -E 'mCurrentFocus|mFocusedApp' || true)"
TOP_DUMP="$(adb -s "$DEV" shell dumpsys activity top | tr -d '\r' || true)"

{
  echo "# Visual QA Capture ($(date -u +%Y-%m-%dT%H:%M:%SZ))"
  echo "# Device: $DEV"
  echo ""
  echo "## Window Focus"
  if [[ -n "$FOCUS_LINES" ]]; then
    printf '%s\n' "$FOCUS_LINES"
  else
    echo "(none)"
  fi
  echo ""
  echo "## View Bounds (ch.onixresearch.rexbridge)"
  if printf '%s\n' "$TOP_DUMP" | grep -q 'ch\.onixresearch\.rexbridge'; then
    printf '%s\n' "$TOP_DUMP" | awk '
      /^TASK / { in_pkg = ($0 ~ /ch\.onixresearch\.rexbridge/) }
      /^[[:space:]]*ACTIVITY / {
        if ($0 ~ /ch\.onixresearch\.rexbridge/) {
          in_pkg = 1
        } else {
          in_pkg = 0
        }
      }
      in_pkg { print }
    '
  else
    echo "(ch.onixresearch.rexbridge is not the top activity; top headers only)"
    printf '%s\n' "$TOP_DUMP" | grep -E '^(TASK|[[:space:]]*ACTIVITY) ' | head -n 10 || true
  fi
} > "$OUT_BOUNDS"

file "$OUT_PNG"
echo "Bounds: $OUT_BOUNDS"
exit 0

#!/usr/bin/env bash
# Atomic Lattice QA adapter: install APK on target ADB device, verify zero fatal crashes,
# capture non-intrusive visual QA bounds, and validate SessionWindowActivity geometry when foreground.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
DEV="${REX_ADB_DEVICE:-127.0.0.1:15555}"
OUT_DIR="${REX_BRIDGE_OUT_DIR:-$HOME/.cache/rex-bridge-android}"
APK_PATH="${REX_BRIDGE_APK:-$OUT_DIR/rex-bridge-debug.apk}"
QA_DIR="${REX_VISUAL_QA_DIR:-${TMPDIR:-/tmp}/rex-visual-qa}"
PKG="ch.onixresearch.rexbridge"

if ! command -v adb >/dev/null 2>&1; then
  echo "error: adb not found in PATH" >&2
  exit 1
fi
if [[ ! -f "$APK_PATH" ]]; then
  echo "error: APK not found at $APK_PATH" >&2
  exit 1
fi

state="$(adb -s "$DEV" get-state 2>/dev/null | tr -d '\r\n[:space:]' || true)"
if [[ "$state" != "device" ]]; then
  echo "error: ADB device $DEV is not connected (state=${state:-unknown})" >&2
  exit 1
fi

# Clear logcat ring before install so we detect newly introduced fatal exceptions only.
adb -s "$DEV" logcat -c 2>/dev/null || true

echo "==> installing $APK_PATH onto $DEV" >&2
adb -s "$DEV" install -r -t "$APK_PATH" >&2

# Brief settle window without hijacking the foreground app.
sleep 1

echo "==> checking logcat for fatal AndroidRuntime exceptions in $PKG" >&2
crash_log="$(adb -s "$DEV" logcat -d -s AndroidRuntime:E 2>/dev/null | tr -d '\r' || true)"
fatal_hits=0
if printf '%s\n' "$crash_log" | grep -q "$PKG"; then
  echo "error: fatal AndroidRuntime:E exception referencing $PKG:" >&2
  printf '%s\n' "$crash_log" | grep -C 5 "$PKG" >&2 || true
  fatal_hits=1
fi
if (( fatal_hits > 0 )); then
  exit 1
fi

echo "==> running non-intrusive visual QA capture" >&2
bash "$REPO_ROOT/scripts/visual-qa.sh" --device "$DEV" --out "$QA_DIR" >&2

BOUNDS_FILE="$QA_DIR/bounds.txt"
SCREEN_PNG="$QA_DIR/screen.png"
if [[ ! -f "$BOUNDS_FILE" ]]; then
  echo "error: visual-qa.sh did not produce $BOUNDS_FILE" >&2
  exit 1
fi

session_fg="false"
bounds_checked="false"
if grep -qE '(mCurrentFocus|mFocusedApp).*ch\.onixresearch\.rexbridge/.*SessionWindowActivity' "$BOUNDS_FILE"; then
  session_fg="true"
  bounds_checked="true"

  # Parse dumpsys activity top view hierarchy using indentation-tracked parent offsets.
  # Asserts:
  #   1. session_island_capsule exists and abs_top >= 0 (on-screen)
  #   2. if session_smart_chips_scroll is VISIBLE ('V') with non-zero area, it does NOT
  #      overlap session_ghostty_view.
  awk '
    /app:id\/(session_island_capsule|session_smart_chips_scroll|session_ghostty_view)/ || /\{[0-9a-fA-F]+ [VIG]\./ {
      if (match($0, /^[[:space:]]*/)) {
        indent = RLENGTH
      } else {
        indent = 0
      }
      if (match($0, / ([VIG])\.[A-Za-z0-9_.]+ [A-Za-z0-9_.]+ (-?[0-9]+),(-?[0-9]+)-(-?[0-9]+),(-?[0-9]+)/, m)) {
        vis = m[1]
        l = m[2] + 0; t = m[3] + 0; r = m[4] + 0; b = m[5] + 0

        # Pop stack to find parent at strictly smaller indentation
        while (sp > 0 && st_indent[sp] >= indent) {
          sp--
        }
        px = (sp > 0) ? st_x[sp] : 0
        py = (sp > 0) ? st_y[sp] : 0

        al = px + l; at = py + t; ar = px + r; ab = py + b

        sp++
        st_indent[sp] = indent
        st_x[sp] = al
        st_y[sp] = at

        if ($0 ~ /app:id\/session_island_capsule([^A-Za-z0-9_]|$)/) {
          has_island = 1; island_vis = vis; island_t = at; island_b = ab
        }
        if ($0 ~ /app:id\/session_smart_chips_scroll([^A-Za-z0-9_]|$)/) {
          has_chips = 1; chips_vis = vis; chips_l = al; chips_t = at; chips_r = ar; chips_b = ab
        }
        if ($0 ~ /app:id\/session_ghostty_view([^A-Za-z0-9_]|$)/) {
          has_term = 1; term_vis = vis; term_l = al; term_t = at; term_r = ar; term_b = ab
        }
      }
    }
    END {
      if (!has_island) {
        print "error: SessionWindowActivity foreground but session_island_capsule not found in bounds.txt" > "/dev/stderr"
        exit 1
      }
      if (island_t < 0) {
        printf "error: session_island_capsule off-screen (top=%d < 0)\n", island_t > "/dev/stderr"
        exit 1
      }
      if (has_chips && has_term && chips_vis == "V" && term_vis == "V") {
        chips_area = (chips_r > chips_l) && (chips_b > chips_t)
        term_area = (term_r > term_l) && (term_b > term_t)
        if (chips_area && term_area) {
          overlaps = (chips_l < term_r && chips_r > term_l && chips_t < term_b && chips_b > term_t)
          if (overlaps) {
            printf "error: session_smart_chips_scroll [%d,%d-%d,%d] overlaps session_ghostty_view [%d,%d-%d,%d]\n", \
              chips_l, chips_t, chips_r, chips_b, term_l, term_t, term_r, term_b > "/dev/stderr"
            exit 1
          }
        }
      }
    }
  ' "$BOUNDS_FILE"
fi

dev_esc="${DEV//\"/\\\"}"
screen_esc="${SCREEN_PNG//\"/\\\"}"
bounds_esc="${BOUNDS_FILE//\"/\\\"}"

printf '{"stage":"device-smoke-and-visual-qa","status":"pass","device":"%s","apk_installed":true,"fatal_exceptions":0,"session_window_foreground":%s,"bounds_checked":%s,"screenshot":"%s","bounds_file":"%s"}\n' \
  "$dev_esc" "$session_fg" "$bounds_checked" "$screen_esc" "$bounds_esc"

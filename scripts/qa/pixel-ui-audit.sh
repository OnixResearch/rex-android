#!/usr/bin/env bash
# Atomic Lattice QA adapter: live Pixel UI visual & geometry audit powered by
# pure-Java PixelVisualAudit.java (pairwise sibling overlap, clipping, DPI-scaled
# touch targets, Swiss dock alignment, PNG OLED & blank-frame sanity, and fatal crashes).
#
# Supports local ADB or remote SSH tunnel via REX_ADB_SSH_HOST (e.g. workstation),
# opt-in multi-screen walkthrough (REX_UI_ACTIVE_WALKTHROUGH=1), and offline synthetic
# testing via --xml-file <path> and/or --png-file <path> --screen-size <WxH>.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
AUDIT_JAVA_SRC="$REPO_ROOT/tests/java/PixelVisualAudit.java"
AUDIT_CACHE_DIR="${REX_PIXEL_AUDIT_CACHE:-${TMPDIR:-/tmp}/rex-pixel-audit-classes}"

DEV="${REX_ADB_DEVICE:-127.0.0.1:15555}"
SSH_HOST="${REX_ADB_SSH_HOST:-}"
OUT_DIR="${REX_UI_AUDIT_OUT:-${TMPDIR:-/tmp}/rex-pixel-ui-audit}"
WALKTHROUGH="${REX_UI_ACTIVE_WALKTHROUGH:-0}"
PKG="ch.onixresearch.rexbridge"
REMOTE_XML="/sdcard/rex_ui_audit.xml"

SYNTHETIC_XML=""
SYNTHETIC_PNG=""
SYNTHETIC_SIZE=""
SYNTHETIC_DENSITY="390"
SYNTHETIC_EXPECT_OLED="0"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --xml-file)
      [[ $# -ge 2 ]] || { echo "error: --xml-file requires a path" >&2; exit 2; }
      SYNTHETIC_XML="$2"
      shift 2
      ;;
    --png-file)
      [[ $# -ge 2 ]] || { echo "error: --png-file requires a path" >&2; exit 2; }
      SYNTHETIC_PNG="$2"
      shift 2
      ;;
    --screen-size)
      [[ $# -ge 2 ]] || { echo "error: --screen-size requires WxH" >&2; exit 2; }
      SYNTHETIC_SIZE="$2"
      shift 2
      ;;
    --density)
      [[ $# -ge 2 ]] || { echo "error: --density requires a positive DPI integer" >&2; exit 2; }
      SYNTHETIC_DENSITY="$2"
      shift 2
      ;;
    --expect-oled)
      SYNTHETIC_EXPECT_OLED="1"
      shift
      ;;
    --out)
      [[ $# -ge 2 ]] || { echo "error: --out requires a directory" >&2; exit 2; }
      OUT_DIR="$2"
      shift 2
      ;;
    --device)
      [[ $# -ge 2 ]] || { echo "error: --device requires a serial" >&2; exit 2; }
      DEV="$2"
      shift 2
      ;;
    --ssh-host)
      [[ $# -ge 2 ]] || { echo "error: --ssh-host requires a hostname" >&2; exit 2; }
      SSH_HOST="$2"
      shift 2
      ;;
    *)
      echo "error: unknown argument: $1" >&2
      exit 2
      ;;
  esac
done

json_escape() {
  local s="$1"
  s="${s//\\/\\\\}"
  s="${s//\"/\\\"}"
  s="${s//$'\n'/ }"
  s="${s//$'\r'/}"
  printf '%s' "$s"
}

find_jdk_home() {
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/javac" && -x "${JAVA_HOME}/bin/java" ]]; then
    printf '%s' "$JAVA_HOME"
    return 0
  fi
  if command -v javac >/dev/null 2>&1 && command -v java >/dev/null 2>&1; then
    local javac_real
    javac_real="$(readlink -f "$(command -v javac)")"
    printf '%s' "$(dirname "$(dirname "$javac_real")")"
    return 0
  fi
  local candidate
  for candidate in \
    /nix/store/*-openjdk-headless-21*/bin/javac \
    /nix/store/*-openjdk-21*/bin/javac \
    /nix/store/*-openjdk-headless-17*/bin/javac \
    /nix/store/*-openjdk-17*/bin/javac \
    /nix/store/*-openjdk-*/bin/javac; do
    if [[ -x "$candidate" ]]; then
      local bin_dir
      bin_dir="$(dirname "$candidate")"
      if [[ -x "$bin_dir/java" ]]; then
        printf '%s' "$(dirname "$bin_dir")"
        return 0
      fi
    fi
  done
  return 1
}

JDK_HOME="$(find_jdk_home)" || {
  echo "error: unable to locate JDK (set JAVA_HOME or install openjdk)" >&2
  exit 1
}

ensure_visual_audit_compiled() {
  if [[ ! -f "$AUDIT_JAVA_SRC" ]]; then
    echo "error: missing $AUDIT_JAVA_SRC" >&2
    exit 1
  fi
  mkdir -p "$AUDIT_CACHE_DIR"
  local class_file="$AUDIT_CACHE_DIR/PixelVisualAudit.class"
  if [[ -f "$class_file" && "$class_file" -nt "$AUDIT_JAVA_SRC" ]]; then
    return 0
  fi
  local tmp_classes
  tmp_classes="$(mktemp -d "${TMPDIR:-/tmp}/rex-pixel-audit-build-XXXXXX")"
  if ! "$JDK_HOME/bin/javac" \
    --release 17 \
    -Xlint:deprecation \
    -Werror \
    -d "$tmp_classes" \
    "$AUDIT_JAVA_SRC" >&2; then
    rm -rf "$tmp_classes"
    return 1
  fi
  rm -f "$AUDIT_CACHE_DIR"/PixelVisualAudit*.class
  cp -f "$tmp_classes"/PixelVisualAudit*.class "$AUDIT_CACHE_DIR/"
  rm -rf "$tmp_classes"
}

json_num() {
  local json="$1"
  local key="$2"
  local default_val="$3"
  local val
  val="$(printf '%s' "$json" | grep -oE "\"${key}\":-?[0-9]+(\.[0-9]+)?" | head -n 1 | cut -d: -f2 || true)"
  if [[ -n "$val" ]]; then
    printf '%s' "$val"
  else
    printf '%s' "$default_val"
  fi
}

json_bool() {
  local json="$1"
  local key="$2"
  local default_val="$3"
  local val
  val="$(printf '%s' "$json" | grep -oE "\"${key}\":(true|false)" | head -n 1 | cut -d: -f2 || true)"
  if [[ -n "$val" ]]; then
    printf '%s' "$val"
  else
    printf '%s' "$default_val"
  fi
}

run_pixel_visual_audit() {
  ensure_visual_audit_compiled
  "$JDK_HOME/bin/java" \
    -Djava.awt.headless=true \
    -cp "$AUDIT_CACHE_DIR" \
    PixelVisualAudit "$@"
}

load_audit_metrics() {
  local json="$1"
  M_REX_NODES="$(json_num "$json" "rex_nodes" "0")"
  M_CLICKABLE_CHECKED="$(json_num "$json" "clickable_checked" "0")"
  M_CLIPPING_VIOLATIONS="$(json_num "$json" "clipping_violations" "0")"
  M_PAIRWISE_OVERLAP_VIOLATIONS="$(json_num "$json" "pairwise_overlap_violations" "0")"
  M_SEMANTIC_OVERLAP_VIOLATIONS="$(json_num "$json" "semantic_overlap_violations" "0")"
  M_OVERLAP_VIOLATIONS="$(json_num "$json" "overlap_violations" "0")"
  M_TOUCH_TARGET_VIOLATIONS="$(json_num "$json" "touch_target_violations" "0")"
  M_DOCK_CHILDREN="$(json_num "$json" "dock_children" "0")"
  M_DOCK_ALIGNMENT_VIOLATIONS="$(json_num "$json" "dock_alignment_violations" "0")"
  M_AIRPLAY_CX="$(json_num "$json" "airplay_cx" "-1")"
  M_AIRPLAY_CY="$(json_num "$json" "airplay_cy" "-1")"
  M_MEAN_LUMA="$(json_num "$json" "mean_luma" "0.00")"
  M_OLED_DARK_RATIO="$(json_num "$json" "oled_dark_ratio" "0.0000")"
  M_UNIQUE_COLORS="$(json_num "$json" "unique_quantized_colors" "0")"
  M_BLANK_FRAME="$(json_bool "$json" "blank_frame" "false")"
  M_PNG_VIOLATIONS="$(json_num "$json" "png_violations" "0")"
}

# Offline synthetic XML and/or PNG audit mode
if [[ -n "$SYNTHETIC_XML" || -n "$SYNTHETIC_PNG" ]]; then
  if [[ -n "$SYNTHETIC_XML" && ! -f "$SYNTHETIC_XML" ]]; then
    echo "error: XML file not found: $SYNTHETIC_XML" >&2
    exit 1
  fi
  if [[ -n "$SYNTHETIC_PNG" && ! -f "$SYNTHETIC_PNG" ]]; then
    echo "error: PNG file not found: $SYNTHETIC_PNG" >&2
    exit 1
  fi
  [[ "$SYNTHETIC_SIZE" =~ ^([0-9]+)x([0-9]+)$ ]] || {
    echo "error: --screen-size WxH is required with --xml-file / --png-file" >&2
    exit 2
  }
  sw="${BASH_REMATCH[1]}"
  sh="${BASH_REMATCH[2]}"
  [[ "$SYNTHETIC_DENSITY" =~ ^[0-9]+$ && "$SYNTHETIC_DENSITY" -gt 0 ]] || {
    echo "error: --density must be a positive integer (got: $SYNTHETIC_DENSITY)" >&2
    exit 2
  }

  audit_args=(--width "$sw" --height "$sh" --density "$SYNTHETIC_DENSITY")
  if [[ -n "$SYNTHETIC_XML" ]]; then
    audit_args+=(--xml "$SYNTHETIC_XML")
  fi
  if [[ -n "$SYNTHETIC_PNG" ]]; then
    audit_args+=(--png "$SYNTHETIC_PNG")
  fi
  if [[ "$SYNTHETIC_EXPECT_OLED" == "1" ]]; then
    audit_args+=(--expect-oled)
  fi

  set +e
  audit_json="$(run_pixel_visual_audit "${audit_args[@]}")"
  rc=$?
  set -e

  load_audit_metrics "$audit_json"
  status_str="pass"
  if (( rc != 0 )); then
    status_str="fail"
  fi
  printf '{"stage":"pixel-ui-audit","mode":"synthetic","status":"%s","screen_width":%d,"screen_height":%d,"density_dpi":%d,"rex_nodes":%d,"clickable_checked":%d,"clipping_violations":%d,"pairwise_overlap_violations":%d,"semantic_overlap_violations":%d,"overlap_violations":%d,"touch_target_violations":%d,"dock_children":%d,"dock_alignment_violations":%d,"mean_luma":%s,"oled_dark_ratio":%s,"unique_quantized_colors":%d,"blank_frame":%s,"png_violations":%d}\n' \
    "$status_str" "$sw" "$sh" "$SYNTHETIC_DENSITY" \
    "$M_REX_NODES" "$M_CLICKABLE_CHECKED" "$M_CLIPPING_VIOLATIONS" \
    "$M_PAIRWISE_OVERLAP_VIOLATIONS" "$M_SEMANTIC_OVERLAP_VIOLATIONS" \
    "$M_OVERLAP_VIOLATIONS" "$M_TOUCH_TARGET_VIOLATIONS" \
    "$M_DOCK_CHILDREN" "$M_DOCK_ALIGNMENT_VIOLATIONS" \
    "$M_MEAN_LUMA" "$M_OLED_DARK_RATIO" "$M_UNIQUE_COLORS" \
    "$M_BLANK_FRAME" "$M_PNG_VIOLATIONS"
  exit "$rc"
fi

adb_cmd() {
  if [[ -n "$SSH_HOST" ]]; then
    local remote_cmd="adb -s '$DEV'"
    local arg
    for arg in "$@"; do
      if [[ "$arg" == *"'"* ]]; then
        echo "error: unsupported single quote in remote adb argument" >&2
        exit 2
      fi
      remote_cmd+=" '$arg'"
    done
    ssh -o ConnectTimeout=8 -o BatchMode=yes "$SSH_HOST" "$remote_cmd"
  else
    adb -s "$DEV" "$@"
  fi
}

parse_png_dimensions() {
  local png_path="$1"
  od -An -tu1 -N 24 "$png_path" | awk '
    {
      for (i = 1; i <= NF; i++) {
        b[++n] = $i + 0
      }
    }
    END {
      if (n < 24) exit 1
      if (b[1] != 137 || b[2] != 80 || b[3] != 78 || b[4] != 71 ||
          b[5] != 13 || b[6] != 10 || b[7] != 26 || b[8] != 10) {
        exit 1
      }
      w = ((b[17] * 256 + b[18]) * 256 + b[19]) * 256 + b[20]
      h = ((b[21] * 256 + b[22]) * 256 + b[23]) * 256 + b[24]
      if (w <= 0 || h <= 0) exit 1
      printf "%d %d\n", w, h
    }
  '
}

# Live device mode
if [[ -z "$SSH_HOST" ]] && ! command -v adb >/dev/null 2>&1; then
  echo "error: adb not found in PATH and REX_ADB_SSH_HOST is unset" >&2
  exit 1
fi
if [[ -n "$SSH_HOST" ]] && ! command -v ssh >/dev/null 2>&1; then
  echo "error: ssh not found in PATH" >&2
  exit 1
fi

state="$(adb_cmd get-state 2>/dev/null | tr -d '\r\n[:space:]' || true)"
if [[ "$state" != "device" ]]; then
  echo "error: Pixel ADB target $DEV (ssh=${SSH_HOST:-local}) is not connected (state=${state:-offline})" >&2
  exit 1
fi

mkdir -p "$OUT_DIR"
ensure_visual_audit_compiled

get_wm_size() {
  local raw override_line phys_line line
  raw="$(adb_cmd shell wm size | tr -d '\r')"
  override_line="$(printf '%s\n' "$raw" | grep -E 'Override size:[[:space:]]*[0-9]+x[0-9]+' | tail -n 1 || true)"
  phys_line="$(printf '%s\n' "$raw" | grep -E 'Physical size:[[:space:]]*[0-9]+x[0-9]+' | tail -n 1 || true)"
  line="${override_line:-$phys_line}"
  if [[ "$line" =~ ([0-9]+)x([0-9]+) ]]; then
    printf '%s %s\n' "${BASH_REMATCH[1]}" "${BASH_REMATCH[2]}"
  else
    echo "error: unable to parse wm size output: $raw" >&2
    return 1
  fi
}

get_wm_density() {
  local raw override_line phys_line line
  raw="$(adb_cmd shell wm density | tr -d '\r')"
  override_line="$(printf '%s\n' "$raw" | grep -E 'Override density:[[:space:]]*[0-9]+' | tail -n 1 || true)"
  phys_line="$(printf '%s\n' "$raw" | grep -E 'Physical density:[[:space:]]*[0-9]+' | tail -n 1 || true)"
  line="${override_line:-$phys_line}"
  if [[ "$line" =~ ([0-9]+) ]]; then
    printf '%s\n' "${BASH_REMATCH[1]}"
  else
    echo "error: unable to parse wm density output: $raw" >&2
    return 1
  fi
}

check_logcat_crashes() {
  local crash_log
  crash_log="$(adb_cmd logcat -d -s AndroidRuntime:E 2>/dev/null | tr -d '\r' || true)"
  if printf '%s\n' "$crash_log" | grep -q "$PKG"; then
    echo "error: fatal AndroidRuntime:E crash detected for $PKG:" >&2
    printf '%s\n' "$crash_log" | grep -C 5 "$PKG" >&2 || true
    return 1
  fi
  return 0
}

is_display_awake() {
  local power_info win_info
  power_info="$(adb_cmd shell dumpsys power 2>/dev/null | tr -d '\r' | grep -m 1 'mWakefulness=' || true)"
  if [[ "$power_info" == *"Asleep"* || "$power_info" == *"Dozing"* ]]; then
    return 1
  fi
  win_info="$(adb_cmd shell dumpsys window 2>/dev/null | tr -d '\r' | grep -m 1 'mScreenOnFully=' || true)"
  if [[ "$win_info" == *"mScreenOnFully=false"* ]]; then
    return 1
  fi
  return 0
}

capture_and_audit_screen() {
  local label="$1"
  local allow_sleep_blank="${2:-0}"
  local raw_png="$OUT_DIR/${label}.raw.png"
  local clean_png="$OUT_DIR/${label}.png"
  local xml_file="$OUT_DIR/${label}.xml"

  local wm_w wm_h wm_dpi
  read -r wm_w wm_h < <(get_wm_size)
  wm_dpi="$(get_wm_density)"

  local display_awake="true"
  if ! is_display_awake; then
    display_awake="false"
  fi

  # Capture screencap PNG and strip any non-PNG preamble before \x89PNG
  adb_cmd exec-out screencap -p > "$raw_png"
  local offset
  offset="$(LC_ALL=C grep -aob $'\x89PNG' "$raw_png" | head -n 1 | cut -d: -f1 || true)"
  if [[ -z "$offset" ]]; then
    echo "error: screencap for '$label' did not contain a PNG signature" >&2
    rm -f "$raw_png"
    return 1
  fi
  tail -c "+$((offset + 1))" "$raw_png" > "$clean_png"
  rm -f "$raw_png"

  local png_w png_h
  if ! read -r png_w png_h < <(parse_png_dimensions "$clean_png"); then
    echo "error: invalid PNG header in $clean_png" >&2
    return 1
  fi

  if ! { (( png_w == wm_w && png_h == wm_h )) || (( png_w == wm_h && png_h == wm_w )); }; then
    echo "error: PNG dimensions ${png_w}x${png_h} do not match wm size ${wm_w}x${wm_h}" >&2
    return 1
  fi

  # Dump uiautomator XML, pull cleanly, and delete temp file on device
  if ! adb_cmd shell uiautomator dump "$REMOTE_XML" >/dev/null 2>&1; then
    sleep 1
    adb_cmd shell uiautomator dump "$REMOTE_XML" >/dev/null 2>&1 || {
      adb_cmd shell rm -f "$REMOTE_XML" >/dev/null 2>&1 || true
      echo "error: uiautomator dump failed on '$label'" >&2
      return 1
    }
  fi
  adb_cmd exec-out cat "$REMOTE_XML" > "$xml_file"
  adb_cmd shell rm -f "$REMOTE_XML" >/dev/null 2>&1 || true

  if ! grep -q '<hierarchy' "$xml_file"; then
    echo "error: pulled uiautomator XML for '$label' missing <hierarchy>" >&2
    return 1
  fi

  local audit_args=(
    --xml "$xml_file"
    --png "$clean_png"
    --width "$png_w"
    --height "$png_h"
    --density "$wm_dpi"
    --package "$PKG"
  )
  local expect_oled="false"
  if [[ "$display_awake" == "true" ]] && grep -q "package=\"${PKG}\"" "$xml_file"; then
    audit_args+=(--expect-oled)
    expect_oled="true"
  elif [[ "$display_awake" == "false" && "$allow_sleep_blank" == "1" ]]; then
    audit_args+=(--allow-blank)
  fi

  local audit_json
  audit_json="$(run_pixel_visual_audit "${audit_args[@]}")"
  load_audit_metrics "$audit_json"

  LAST_WM_W="$wm_w"
  LAST_WM_H="$wm_h"
  LAST_WM_DPI="$wm_dpi"
  LAST_PNG_W="$png_w"
  LAST_PNG_H="$png_h"
  LAST_PNG_PATH="$clean_png"
  LAST_EXPECT_OLED="$expect_oled"
  LAST_DISPLAY_AWAKE="$display_awake"
}

LAST_WM_W=0
LAST_WM_H=0
LAST_WM_DPI=390
LAST_PNG_W=0
LAST_PNG_H=0
LAST_PNG_PATH=""
LAST_EXPECT_OLED="false"
LAST_DISPLAY_AWAKE="true"

focus_line="$(adb_cmd shell dumpsys window 2>/dev/null | tr -d '\r' | grep -E 'mCurrentFocus|mFocusedApp' | head -n 2 | tr '\n' ' ' | sed 's/[[:space:]]\+/ /g; s/^ //; s/ $//' || true)"
check_logcat_crashes

if [[ "$WALKTHROUGH" == "1" ]]; then
  screens_audited=0
  total_rex_nodes=0
  total_clickable=0

  # 1. LauncherActivity
  adb_cmd shell am start -W -n "$PKG/.LauncherActivity" >/dev/null 2>&1
  sleep 1
  capture_and_audit_screen "walkthrough-launcher"
  check_logcat_crashes
  screens_audited=$((screens_audited + 1))
  total_rex_nodes=$((total_rex_nodes + M_REX_NODES))
  total_clickable=$((total_clickable + M_CLICKABLE_CHECKED))
  airplay_cx="$M_AIRPLAY_CX"
  airplay_cy="$M_AIRPLAY_CY"

  # 2. AirPlaySheetActivity (tap launcher_btn_airplay when visible, else am start fallback)
  if (( airplay_cx >= 0 && airplay_cy >= 0 )); then
    adb_cmd shell input tap "$airplay_cx" "$airplay_cy" >/dev/null 2>&1 || true
  else
    adb_cmd shell am start -n "$PKG/.AirPlaySheetActivity" >/dev/null 2>&1 || true
  fi
  sleep 1
  capture_and_audit_screen "walkthrough-airplay"
  check_logcat_crashes
  screens_audited=$((screens_audited + 1))
  total_rex_nodes=$((total_rex_nodes + M_REX_NODES))
  total_clickable=$((total_clickable + M_CLICKABLE_CHECKED))
  adb_cmd shell input keyevent KEYCODE_BACK >/dev/null 2>&1 || true
  sleep 1

  # 3. SessionWindowActivity (bring existing session task forward if present)
  if adb_cmd shell dumpsys activity activities 2>/dev/null | tr -d '\r' | grep -q "$PKG/.SessionWindowActivity"; then
    adb_cmd shell am start -W -n "$PKG/.SessionWindowActivity" >/dev/null 2>&1 || true
    sleep 1
    capture_and_audit_screen "walkthrough-session"
    check_logcat_crashes
    screens_audited=$((screens_audited + 1))
    total_rex_nodes=$((total_rex_nodes + M_REX_NODES))
    total_clickable=$((total_clickable + M_CLICKABLE_CHECKED))
  fi

  printf '{"stage":"pixel-ui-audit","status":"pass","screen_state":"walkthrough_complete","walkthrough":true,"screens_audited":%d,"device":"%s","ssh_host":"%s","wm_width":%d,"wm_height":%d,"wm_density":%d,"png_width":%d,"png_height":%d,"expect_oled":%s,"mean_luma":%s,"oled_dark_ratio":%s,"unique_quantized_colors":%d,"blank_frame":%s,"rex_nodes":%d,"clickable_checked":%d,"clipping_violations":0,"pairwise_overlap_violations":0,"semantic_overlap_violations":0,"overlap_violations":0,"touch_target_violations":0,"dock_alignment_violations":0,"png_violations":0,"fatal_exceptions":0,"screenshot":"%s"}\n' \
    "$screens_audited" "$(json_escape "$DEV")" "$(json_escape "${SSH_HOST:-local}")" \
    "$LAST_WM_W" "$LAST_WM_H" "$LAST_WM_DPI" "$LAST_PNG_W" "$LAST_PNG_H" \
    "$LAST_EXPECT_OLED" "$M_MEAN_LUMA" "$M_OLED_DARK_RATIO" "$M_UNIQUE_COLORS" "$M_BLANK_FRAME" \
    "$total_rex_nodes" "$total_clickable" "$(json_escape "$LAST_PNG_PATH")"
  exit 0
fi

# Non-intrusive live capture (NEVER wakes or hijacks focus)
capture_and_audit_screen "live-screen" 1
check_logcat_crashes

screen_state="non_rex_foreground"
if [[ "$LAST_DISPLAY_AWAKE" == "false" ]]; then
  screen_state="display_off"
elif (( M_REX_NODES > 0 )); then
  screen_state="rex_foreground"
fi

printf '{"stage":"pixel-ui-audit","status":"pass","screen_state":"%s","display_awake":%s,"walkthrough":false,"device":"%s","ssh_host":"%s","focus":"%s","wm_width":%d,"wm_height":%d,"wm_density":%d,"png_width":%d,"png_height":%d,"expect_oled":%s,"mean_luma":%s,"oled_dark_ratio":%s,"unique_quantized_colors":%d,"blank_frame":%s,"rex_nodes":%d,"clickable_checked":%d,"clipping_violations":0,"pairwise_overlap_violations":0,"semantic_overlap_violations":0,"overlap_violations":0,"touch_target_violations":0,"dock_children":%d,"dock_alignment_violations":0,"png_violations":0,"fatal_exceptions":0,"screenshot":"%s"}\n' \
  "$screen_state" "$LAST_DISPLAY_AWAKE" "$(json_escape "$DEV")" "$(json_escape "${SSH_HOST:-local}")" \
  "$(json_escape "$focus_line")" \
  "$LAST_WM_W" "$LAST_WM_H" "$LAST_WM_DPI" "$LAST_PNG_W" "$LAST_PNG_H" \
  "$LAST_EXPECT_OLED" "$M_MEAN_LUMA" "$M_OLED_DARK_RATIO" "$M_UNIQUE_COLORS" "$M_BLANK_FRAME" \
  "$M_REX_NODES" "$M_CLICKABLE_CHECKED" "$M_DOCK_CHILDREN" "$(json_escape "$LAST_PNG_PATH")"

#!/usr/bin/env bash
# Atomic Lattice QA adapter: build APK via build.sh and verify signing, 16KB zipalign, and key assets.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
OUT_DIR="${REX_BRIDGE_OUT_DIR:-$HOME/.cache/rex-bridge-android}"
OUT_APK="$OUT_DIR/rex-bridge-debug.apk"

find_jdk_home() {
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/javac" && -x "${JAVA_HOME}/bin/jar" ]]; then
    printf '%s' "$JAVA_HOME"
    return 0
  fi
  if command -v javac >/dev/null 2>&1 && command -v jar >/dev/null 2>&1; then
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
      if [[ -x "$bin_dir/jar" && -x "$bin_dir/keytool" ]]; then
        printf '%s' "$(dirname "$bin_dir")"
        return 0
      fi
    fi
  done
  return 1
}

find_sdk_root() {
  if [[ -n "${ANDROID_SDK_ROOT:-}" \
        && -x "$ANDROID_SDK_ROOT/build-tools/35.0.0/apksigner" \
        && -x "$ANDROID_SDK_ROOT/build-tools/35.0.0/zipalign" \
        && -f "$ANDROID_SDK_ROOT/platforms/android-35/android.jar" ]]; then
    printf '%s' "$ANDROID_SDK_ROOT"
    return 0
  fi
  local candidate
  for candidate in \
    /nix/store/*-androidsdk/libexec/android-sdk \
    /nix/store/*-android-sdk-*/libexec/android-sdk; do
    if [[ -x "$candidate/build-tools/35.0.0/apksigner" \
          && -x "$candidate/build-tools/35.0.0/zipalign" \
          && -f "$candidate/platforms/android-35/android.jar" ]]; then
      printf '%s' "$candidate"
      return 0
    fi
  done
  return 1
}

if detected_jdk="$(find_jdk_home)"; then
  export JAVA_HOME="$detected_jdk"
  export PATH="$JAVA_HOME/bin:$PATH"
fi

if detected_sdk="$(find_sdk_root)"; then
  export ANDROID_SDK_ROOT="$detected_sdk"
fi

export REX_BRIDGE_OUT_DIR="$OUT_DIR"
bash "$REPO_ROOT/build.sh" >&2

if [[ ! -f "$OUT_APK" ]]; then
  echo "error: built APK not found at $OUT_APK" >&2
  exit 1
fi

if [[ -z "${ANDROID_SDK_ROOT:-}" ]]; then
  ANDROID_SDK_ROOT="$(find_sdk_root)" || {
    echo "error: unable to locate Android SDK 35 build-tools for APK verification" >&2
    exit 1
  }
fi
BUILD_TOOLS="$ANDROID_SDK_ROOT/build-tools/35.0.0"

echo "==> verifying apksigner signature" >&2
"$BUILD_TOOLS/apksigner" verify --verbose "$OUT_APK" >&2

echo "==> verifying 16KB page-aligned zipalign (-c -P 16 4)" >&2
"$BUILD_TOOLS/zipalign" -c -P 16 4 "$OUT_APK" >&2

echo "==> verifying embedded native JNI & Inter variable font" >&2
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/jar" ]]; then
  apk_entries="$("$JAVA_HOME/bin/jar" tf "$OUT_APK")"
elif command -v unzip >/dev/null 2>&1; then
  apk_entries="$(unzip -Z1 "$OUT_APK")"
else
  echo "error: neither jar nor unzip available to inspect APK entries" >&2
  exit 1
fi

if ! printf '%s\n' "$apk_entries" | grep -qx 'lib/arm64-v8a/librex_ghostty.so'; then
  echo "error: missing lib/arm64-v8a/librex_ghostty.so inside $OUT_APK" >&2
  exit 1
fi
if ! printf '%s\n' "$apk_entries" | grep -qx 'assets/fonts/inter-var.ttf'; then
  echo "error: missing assets/fonts/inter-var.ttf inside $OUT_APK" >&2
  exit 1
fi

apk_bytes="$(wc -c < "$OUT_APK" | tr -d '[:space:]')"
apk_path_esc="${OUT_APK//\\/\\\\}"
apk_path_esc="${apk_path_esc//\"/\\\"}"

printf '{"stage":"build-and-verify-apk","status":"pass","apk_path":"%s","apk_bytes":%d,"apksigner_verified":true,"zipalign_16kb":true,"has_librex_ghostty":true,"has_inter_var_font":true}\n' \
  "$apk_path_esc" "$apk_bytes"

#!/usr/bin/env bash
# Atomic Lattice QA adapter: aapt2 + javac (-Werror) + d8 + pure-Java RexBridgeTestRunner.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"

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

find_sdk_paths() {
  local bt="" jar="" candidate
  if [[ -n "${ANDROID_SDK_ROOT:-}" ]]; then
    [[ -x "$ANDROID_SDK_ROOT/build-tools/35.0.0/aapt2" ]] && bt="$ANDROID_SDK_ROOT/build-tools/35.0.0"
    [[ -f "$ANDROID_SDK_ROOT/platforms/android-35/android.jar" ]] && jar="$ANDROID_SDK_ROOT/platforms/android-35/android.jar"
  fi
  if [[ -z "$bt" || -z "$jar" ]]; then
    for candidate in \
      /nix/store/*-androidsdk/libexec/android-sdk \
      /nix/store/*-android-sdk-*/libexec/android-sdk; do
      if [[ -z "$bt" && -x "$candidate/build-tools/35.0.0/aapt2" && -x "$candidate/build-tools/35.0.0/d8" ]]; then
        bt="$candidate/build-tools/35.0.0"
      fi
      if [[ -z "$jar" && -f "$candidate/platforms/android-35/android.jar" ]]; then
        jar="$candidate/platforms/android-35/android.jar"
      fi
      [[ -n "$bt" && -n "$jar" ]] && break
    done
  fi
  if [[ -z "$bt" || -z "$jar" ]]; then
    return 1
  fi
  BUILD_TOOLS="$bt"
  ANDROID_JAR="$jar"
}

JAVA_HOME="$(find_jdk_home)" || {
  echo "error: unable to locate JDK (set JAVA_HOME or install openjdk)" >&2
  exit 1
}
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

BUILD_TOOLS=""
ANDROID_JAR=""
find_sdk_paths || {
  echo "error: unable to locate Android SDK 35 (set ANDROID_SDK_ROOT)" >&2
  exit 1
}

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/rex-unit-test-XXXXXX")"
trap 'rm -rf "$WORK_DIR"' EXIT
mkdir -p "$WORK_DIR/gen" "$WORK_DIR/classes" "$WORK_DIR/dex" "$WORK_DIR/test-classes"

echo "==> [1/5] aapt2 compile" >&2
"$BUILD_TOOLS/aapt2" compile \
  --dir "$REPO_ROOT/res" \
  -o "$WORK_DIR/res.zip" >&2

echo "==> [2/5] aapt2 link" >&2
"$BUILD_TOOLS/aapt2" link \
  -o "$WORK_DIR/res.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$REPO_ROOT/AndroidManifest.xml" \
  --java "$WORK_DIR/gen" \
  -R "$WORK_DIR/res.zip" \
  --auto-add-overlay \
  --min-sdk-version 31 \
  --target-sdk-version 35 >&2

echo "==> [3/5] javac (--release 17 -Xlint:deprecation -Werror)" >&2
mapfile -t JAVA_FILES < <(find "$WORK_DIR/gen" "$REPO_ROOT/src" -type f -name '*.java' | sort)
"$JAVA_HOME/bin/javac" \
  --release 17 \
  -Xlint:deprecation \
  -Werror \
  -classpath "$ANDROID_JAR" \
  -d "$WORK_DIR/classes" \
  "${JAVA_FILES[@]}" >&2

echo "==> [4/5] d8 (--min-api 31)" >&2
mapfile -t CLASS_FILES < <(find "$WORK_DIR/classes" -type f -name '*.class' | sort)
"$BUILD_TOOLS/d8" \
  --min-api 31 \
  --lib "$ANDROID_JAR" \
  --output "$WORK_DIR/dex" \
  "${CLASS_FILES[@]}" >&2
dex_bytes="$(wc -c < "$WORK_DIR/dex/classes.dex" | tr -d '[:space:]')"

echo "==> [5/5] compile & run RexBridgeTestRunner" >&2
"$JAVA_HOME/bin/javac" \
  --release 17 \
  -Xlint:deprecation \
  -Werror \
  -classpath "$WORK_DIR/classes:$ANDROID_JAR" \
  -d "$WORK_DIR/test-classes" \
  "$REPO_ROOT/tests/java/RexBridgeTestRunner.java" >&2

runner_out="$WORK_DIR/runner.out"
set +e
"$JAVA_HOME/bin/java" \
  -cp "$WORK_DIR/test-classes:$WORK_DIR/classes:$ANDROID_JAR" \
  RexBridgeTestRunner "$REPO_ROOT" > "$runner_out"
runner_rc=$?
set -e

grep -v '^{"suite":' "$runner_out" >&2 || true
summary_line="$(grep '^{"suite":' "$runner_out" | tail -n 1 || true)"

if (( runner_rc != 0 )); then
  [[ -n "$summary_line" ]] && echo "$summary_line" >&2
  exit "$runner_rc"
fi

if [[ -z "$summary_line" ]]; then
  echo "error: RexBridgeTestRunner did not emit JSON summary" >&2
  exit 1
fi

passed_count="$(printf '%s' "$summary_line" | grep -oE '"passed":[0-9]+' | grep -oE '[0-9]+')"
failed_count="$(printf '%s' "$summary_line" | grep -oE '"failed":[0-9]+' | grep -oE '[0-9]+')"

printf '{"stage":"compile-and-unit-test","suite":"rex-bridge-tests","status":"pass","passed":%d,"failed":%d,"javac_files":%d,"dex_bytes":%d}\n' \
  "$passed_count" "$failed_count" "${#JAVA_FILES[@]}" "$dex_bytes"

# Agent Notes — `OnixResearch/rex-android`

## Overview
Native Android 16 Teenage Engineering OP-XY / Field / EP-133 industrial HOME launcher and per-session Rex terminal app (`ch.onixresearch.rexbridge`) built specifically for Pixel 9 Pro Fold (`comet`) and Android 12–16 devices.

- **Teenage Engineering OP-XY / EP-133 Matte Black & Circular OP-1 Key Design System**:
  - **True Neutral Monochrome Palette** (pure `R=G=B` grays — zero blue-slate mud, zero neon rainbow): Pitch OLED Black (`te_carbon` / `te_well` `#000000`), Neutral Anodized Graphite (`te_deck` `#0F0F0F`, cards `#111111`, `te_keycap` `#181818`, `te_keycap_raised` `#222222`, `te_keycap_bevel` `#2E2E2E`), quiet `1dp` hairlines (`te_hairline` `#242424`, `te_border_active` `#3A3A3A`), and warm chalk ink (`te_bone` `#F2F1ED`, `te_gray` `#8A8A88`, `te_gray_dim` `#555553`). `res/values-v34/colors.xml` locks API 34+ devices to these exact neutral OP-XY surfaces so Material You dynamic color never tints them.
  - **ONE Signature Accent — TE Vermilion Orange**: `te_orange` `#FF4500` (`te_orange_dim` `#261108`, `te_orange_soft` `#22FF4500`) for primary trigger controls and active indicators, paired only with restrained hardware status LEDs (`te_mint` `#2EBD6E`, `te_ochre` `#E5A93C`, muted steel blue `te_cyan` `#7890A8`, `te_red` `#E53935`) and muted OP-1 4-encoder host dots.
  - **Tactile Circular OP-1 Physical Keys & Calm Matte Surfaces**: Home/Dock tiles and icon actions use circular matte OP-1 physical round buttons (`bg_icon_circle` `#181818` with `1dp` `#282828` rim; `bg_icon_circle_accent` crisp `#FF4500` trigger with `#000000` icon). Containers use calm rounded matte geometry (`28dp` floating dock pill, `24dp` search pills, `18dp`–`24dp` pill switches, `20dp` top-corner `#0F0F0F` sheets, `14dp` `#111111` cards, `8dp` low-profile `#171717` hardware keys, and a gentle translucent `#55000000 -> #18000000 -> #88000000` home vignette).
  - **Swiss Neo-Grotesque Typography**: Use calm sentence-case `sans-serif` / `sans-serif-light` / `sans-serif-medium` for dates, headers, labels, buttons, and sheets. Reserve `monospace` strictly for terminal buffers and numeric telemetry. Never use `//` decorative slashes, ALL-CAPS hacker banners, 3-layer CSS bevels, loud orange borders around inactive pills, frosted glass blur, or bright neon gradients.
  - Legacy `m3_*` and `oled_*` color aliases remain mapped to `te_*` tokens for 100% compatibility.
- **Native `libghostty-vt` JNI**: `jni/rex_ghostty_jni.c` links statically against cross-compiled `libghostty-vt` (`aarch64-linux-android.31`, SIMD enabled) into 16KB page-aligned `lib/arm64-v8a/librex_ghostty.so`.
- **Zero-dependency pure-SDK build**: Compiles directly with Android SDK 35 (`aapt2`, `javac --release 17`, NDK r27 `aarch64-linux-android31-clang`, `d8`, `zipalign -P 16`, `apksigner`) with no Gradle or AndroidX bloat.

## Build & Verification
- Fast incremental local build (uses cached `libghostty-vt-android-arm64` in `~/.cache/rex-bridge-android/`):
  ```bash
  bash build.sh
  ```
- Hermetic Nix flake build:
  ```bash
  nix build --option builders '' --no-link
  ```
- Always verify 16KB page alignment on Android 16 (`zipalign -c -P 16 -v 4 ~/.cache/rex-bridge-android/rex-bridge-debug.apk`).
- Install on Pixel 9 Pro Fold (`comet`, ADB serial `127.0.0.1:15555`):
  ```bash
  adb -s 127.0.0.1:15555 install -r -t ~/.cache/rex-bridge-android/rex-bridge-debug.apk
  ```
- Never hijack the device screen with `KEYCODE_HOME` if Britton is actively in another app (`dumpsys window | grep mCurrentFocus`).

## Testing & Lattice Verification
- **Lattice 0.1.0 Verification DAG**: `workflows/rex-android-verify.ncl` orchestrates the full verification pipeline via native `Shell`, `Merge`, and `Condition` nodes (parallel `static-contracts` + `compile-unit-tests` -> `gate-merge` (`all`) -> `build-and-verify-apk` -> `probe-device` -> `device-gate` (`eq:connected` / `ne:connected`) -> live Pixel `device-smoke-visual-qa` or `skip-device-offline` -> `final-report` (`collect`)). See `workflows/README.md` for `lattice import`, `lattice authority inspect`, reviewed `authority.ncl` generation, and `lattice run` commands.
- **Pure-Java Unit & Contract Suite**: `tests/java/RexBridgeTestRunner.java` runs directly on host JDK 21 against compiled Android SDK 35 classes and repo XML/source contracts (SpotlightEngine calculator & quick actions, ContinuityClient OTP extraction, AirPlayBridge endpoints, OP-XY anti-slop palette locks, `AGENTS.md` size ratchet `<= 22,000` bytes, and AndroidManifest/layout regression guards). Invoked atomically by `scripts/qa/compile-and-unit-test.sh`.
- **Hermetic Nix Flake Checks**:
  ```bash
  nix flake check --option builders ''
  ```
  Runs `checks.x86_64-linux.static-contracts`, `checks.x86_64-linux.unit-tests`, and `checks.x86_64-linux.apk` in the Nix sandbox.

## Architecture Highlights
- **Terminal**: `GhosttyNative`, `GhosttyTerminalView` (zero-copy `DirectByteBuffer` + per-ctx `frame_gen`, atomic refcounted handles, `CaskaydiaCove` ligatures, Kitty Graphics Protocol PNG/RGBA, critically damped 120Hz elastic trail cursor, `DECCKM` + exact mouse modes, Mosh predictive local echo, viewport smart-chip scanner), `RexSocketClient` (direct TLS WS + `observeOnly` passive mode + RTT ping), `RexSessionPool` (0ms switching + `<16ms` disk VT cache).
- **Fold Session Window**: `SessionWindowActivity` (unfolded 2-pane live split canvas, `Sensor.TYPE_HINGE_ANGLE` Tabletop deck, floating non-resizing attention & toast overlay stack, `SpeachesVoiceClient` Whisper dictation + fallback, `HapticTrackpadView`, MediaStore camera/whiteboard upload).
- **Pixel Home & Non-Terminal OS**: `LauncherActivity`, `LauncherWidgetHost` (`AppWidgetHost`), `ThemedIconFactory` (`AdaptiveIconDrawable.getMonochrome` + Web App & Fold App Pair badges), `BadgeNotificationListener` (live unread badges, inline quick-reply with API 34+ BAL opt-in, `MediaSession` controls), `AppShortcutsHelper`, `AtAGlanceEngine`, `SpotlightEngine` (calculator/units/hex, contacts, recent screenshots, torch/settings, fuzzy acronym scoring), `AlphaScrubberView`, and standalone `WebAppWindowActivity`.

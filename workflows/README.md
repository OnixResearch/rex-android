# Rex Android Verification Workflows (Lattice 0.1.0)

This directory contains typed **Lattice** Nickel DAGs using native `Shell`, `Merge`, and `Condition` nodes:

- `workflows/rex-android-verify.ncl` — full single-repo build, unit-test, APK 16 KB alignment, and live Pixel install/smoke DAG for `OnixResearch/rex-android`.
- `workflows/cross-ui-verify.ncl` — cross-device 6-pack unified theming & UI verification DAG spanning `node3` desktop (`onix-core` `design-tokens.ncl`, Niri/Rio/Noctalia) and Pixel 9 Pro Fold (`rex-android` `ThemePackRegistry.java`, 37-test contract/WCAG suite, `PixelVisualAudit`).

## 1. `rex-android-verify.ncl` Graph Topology

```text
static-contracts (shell) ----\
                              +--> gate-merge (merge: all)
compile-unit-tests (shell) --/         |
                                       v
                               build-and-verify-apk (shell, 300s)
                                       |
                                       v
                               probe-device (shell)
                                       |
                                       v
                               device-gate (condition)
                                /                   \
                      [eq:connected]            [eq:offline]
                              v                       v
                 device-smoke-visual-qa     skip-device-offline
                               \                     /
                                v                   v
                              final-report (merge: collect)
```

- **Nodes 1–2 (`static-contracts`, `compile-unit-tests`)** run in parallel.
- **Node 3 (`gate-merge`, `merge_policy = "all"`)** requires both upstream stages to succeed before building the APK.
- **Node 4 (`build-and-verify-apk`)** builds `rex-bridge-debug.apk` and verifies `apksigner`, `zipalign -c -P 16 4`, `librex_ghostty.so`, and bundled fonts.
- **Node 5 (`probe-device`)** probes `${REX_ADB_DEVICE:-127.0.0.1:15555}` and emits `connected` or `offline` (no trailing newline).
- **Node 6 (`device-gate`, `condition`)** routes mutually exclusively on `eq:connected` vs `eq:offline`.
- **Nodes 7–8** run live Pixel install + smoke + visual QA when connected, or emit `{"device":"offline","status":"skipped-no-adb-device"}` when offline.
- **Node 9 (`final-report`, `merge_policy = "collect"`)** collects whichever conditional branch executed into the durable Lattice run artifact.

## 2. Import & Inspect Workflow (Lattice 0.1.0 `--config`)

Run from the repository root (note: Lattice 0.1.0 uses `--config <config.ncl>` with `data_dir` configured inside `config.ncl`, and `eq:connected` / `eq:offline` condition predicates rather than `ne:`):

```bash
STATE_DIR="${XDG_STATE_HOME:-$HOME/.local/state}/rex-android-lattice"
mkdir -p "$STATE_DIR"

cat > "$STATE_DIR/config.ncl" <<EOF
{
  data_dir = "$STATE_DIR/data",
  default_timeout_secs = 300,
  shell = "sh",
}
EOF

lattice --config "$STATE_DIR/config.ncl" import workflows/rex-android-verify.ncl
lattice --config "$STATE_DIR/config.ncl" workflow show rex-android-verify --output json
```

Inspect exact workflow revision, machine identity, policy ref, and required per-node effect grants (read-only; grants no authority):

```bash
lattice --config "$STATE_DIR/config.ncl" authority inspect rex-android-verify \
  > "$STATE_DIR/authority-requirements.json"
cat "$STATE_DIR/authority-requirements.json"
```

## 3. Generate a Time-Bounded Reviewed `authority.ncl` & Run

After reviewing `authority-requirements.json`, mint a time-bounded operator profile (1 hour below) bound to the exact `workflow_revision`:

```bash
LATTICE_REPO="${LATTICE_REPO:-$HOME/git/OnixResearch/lattice}"
deadline_ms=$(( ($(date -u +%s) + 3600) * 1000 ))

cat > "$STATE_DIR/authority.ncl" <<EOF
let contracts = import "$LATTICE_REPO/contracts/standalone-effect-authority.ncl" in
let required = import "authority-requirements.json" in
{
  schema = required.schema,
  workflow_revision = required.workflow_revision,
  machine_identity = required.machine_identity,
  policy_ref = required.policy_ref,
  grants = required.grants,
  expires_at_unix_ms = $deadline_ms,
  roots = {},
} | contracts.StandaloneEffectAuthorityProfile
EOF

cat > "$STATE_DIR/config.ncl" <<EOF
{
  data_dir = "$STATE_DIR/data",
  effect_authority = "$STATE_DIR/authority.ncl",
  default_timeout_secs = 300,
  shell = "sh",
}
EOF
```

### Host-only run (`offline` branch)

When no ADB device is attached (or by pointing `REX_ADB_DEVICE` at an unreachable target):

```bash
lattice --config "$STATE_DIR/config.ncl" run rex-android-verify \
  --env REX_ADB_DEVICE=127.0.0.1:1 \
  --progress text \
  --output json
```

### Live Pixel 9 Pro Fold run (`connected` branch)

With the Pixel reachable over ADB tunnel `127.0.0.1:15555`:

```bash
lattice --config "$STATE_DIR/config.ncl" run rex-android-verify \
  --env REX_ADB_DEVICE=127.0.0.1:15555 \
  --progress text \
  --output json
```

> For quick one-off local developer runs without writing `authority.ncl`, `lattice --config "$STATE_DIR/config.ncl" run rex-android-verify --allow-local-effects --output json` explicitly authorizes local shell effects for the current workflow revision.

### Export / Round-Trip Verification

```bash
lattice --config "$STATE_DIR/config.ncl" export --expanded rex-android-verify /tmp/rex-android-verify.exported.ncl
```

## 4. Hermetic Nix Flake Checks

For sandboxed host verification without ADB or Lattice state:

```bash
nix flake check --option builders ''
```

This evaluates and builds:
- `checks.x86_64-linux.static-contracts` — bash syntax, `AGENTS.md` size ratchet, OP-XY palette & anti-slop guards
- `checks.x86_64-linux.unit-tests` — full Android SDK 35 `aapt2` + `javac --release 17 -Xlint:deprecation -Werror` + `d8` + `RexBridgeTestRunner` (37 tests covering 6-pack WCAG 2.1 contrast & hex parity via `ThemePackRegistryTest`, touch-target, folded/unfolded dual-pane layout, OP-XY regression, and `PixelVisualAudit` self-tests)
- `checks.x86_64-linux.apk` — full hermetic `rex-bridge-debug.apk` build with cross-compiled `libghostty-vt`

## 5. `cross-ui-verify.ncl` Cross-Device UI & 6-Pack Theme Parity DAG (`node3` + Pixel)

`workflows/cross-ui-verify.ncl` verifies 6-pack unified theming WCAG 2.1 + byte-for-byte desktop ↔ Pixel parity, exhaustive multi-monitor `node3` Niri/Rio/Noctalia pixel-strip bar collision geometry, and exhaustive Pixel `PixelVisualAudit` `uiautomator`/OLED PNG geometry in a single 9-node Lattice 0.1.0 DAG:

```text
pixel-ui-contracts (shell) ----\
node3-desktop-ui (shell) ------+--> ui-gate-merge (merge: all)
cross-palette-parity (shell) --/            |
                                            v
                                    probe-pixel (shell)
                                            |
                                            v
                                    pixel-gate (condition)
                                      /               \
                            [eq:connected]          [eq:offline]
                                    v                   v
                       pixel-live-ui-audit       skip-pixel-offline
                                     \                 /
                                      v               v
                                 final-ui-report (merge: collect)
```

- **Node 1 (`pixel-ui-contracts`)**: runs `scripts/qa/compile-and-unit-test.sh` (37 pure-Java unit tests including `ThemePackRegistryTest` 6-pack WCAG 2.1 contrast + hex parity + desktop `/api/status` theme sync conflict resolution, circular touch-target, keybar ordering, folded/unfolded dual-pane & tabletop layout, `LauncherActivity` wiring, OP-XY regression, and `PixelVisualAudit` self-tests).
- **Node 2 (`node3-desktop-ui`)**: runs `"${ONIX_CORE_DIR:-$HOME/git/onix-core}/tests/desktop-ui/node3-ui-audit.sh"` — exhaustive multi-monitor audit across every enabled Niri output (`HDMI-A-1`, `eDP-1`, etc.) using pure-Java `DesktopVisualAudit`:
  - Per-output `grim` PNG pixel-strip **top-bar section collision detector** (verifies clean unoccupied gap `>= 18 * scale` px separating `start`, `center`, and `end` widget clusters),
  - **Flush top-bar corner-ear detector** (samples `10 * scale × 10 * scale` below-bar corner triangles vs adjacent wallpaper),
  - Non-blank frame entropy check, all-workspace Niri window geometry sanity, live `noctalia` process/config/journal health, and **live-vs-repo deployment drift** reporting (`ASPEN3_STRICT_LIVE=1` to hard-fail on drift).
- **Node 3 (`cross-palette-parity`)**: runs `scripts/qa/cross-palette-parity.sh` (zero `python3` dependency, `shellcheck`-clean) — enforces the **6-pack desktop ↔ Pixel parity gate** plus OP-XY regressions:
  - **100% 6-Pack Parity (`onix-core` `inventory/home-profiles/brittonr/base/design-tokens.ncl` ↔ `src/ch/onixresearch/rexbridge/ThemePackRegistry.java`)**: verifies exact pack order and byte-for-byte parity (case-insensitive hex normalization) across all 6 canonical packs (`op-xy`, `op-1-field`, `braun-tp1`, `e-ink-focus`, `kanagawa`, `tokyo-night`) — **162 tokens total (27 per pack)**: `id`, `label`, `mode` (`dark`/`light`), `pair`, `wallpaper.pattern` (`braun-grille`/`etched-grid`/`micro-grid`/`paper-fiducials`), 5 `surface` hexes (`canvas`, `panel`, `elevated`, `hairline`, `selection`), 4 `ink` hexes (`primary`, `muted`, `subtle`, `inverse`), 6 `accent` hexes (`primary`, `secondary`, `tertiary`, `ok`, `warn`, `err`), and all 7 canonical `hostSpaces` hexes (`workstation`, `node3`, `node1`, `node2`, `britton-air`, `instantfill-vm`, `cproof-brittonr`). Automatically reads `git -C "$ONIX_CORE_DIR" show origin/main:...` when the local checkout is behind `origin/main`.
  - **OP-XY Base, Encoder & ANSI-16 Checks**: verifies Pixel `colors.xml` + `GhosttyTerminalView.java` against Desktop `niri.nix` + `rio.nix` + `plugins/rex-fleet/widget.luau` for base OP-XY tokens (`#000000`, `#F2F1ED`, `#FF4500`, `#242424`), all 6 OP-1 encoder host accents, all 16 ANSI tones, and zero retired mud/neon hexes (`#06b6d4`, `#00b4d8`, `#0b0b0d`, `#18181c`) across all desktop and Pixel token sources.
  - Emits structured JSON (`{"stage":"cross-palette-parity","status":"pass","packs_verified":6,"tokens_checked":162,...,"mismatches":[]}`) and exits non-zero on ANY drift.
- **Node 4 (`ui-gate-merge`, `merge_policy = "all"`)**: requires all three upstream UI gates to pass.
- **Node 5 (`probe-pixel`)**: probes Pixel ADB state either locally (`scripts/qa/probe-device.sh`) or remotely over SSH when `REX_ADB_SSH_HOST` is set (e.g. `REX_ADB_SSH_HOST=workstation`).
- **Node 6 (`pixel-gate`, `condition`)**: routes mutually exclusively on `eq:connected` vs `eq:offline` (Lattice 0.1.0 compatible; never `ne:`).
- **Node 7 (`pixel-live-ui-audit`)**: runs `scripts/qa/pixel-ui-audit.sh` powered by cached pure-Java `tests/java/PixelVisualAudit.java`:
  - Captures `wm size` + `wm density` (e.g. `1080x2424 @ 390dpi` folded, `390/420dpi` unfolded), PNG screencap, `uiautomator` XML, and zero `AndroidRuntime:E` fatal crashes.
  - **XML geometry checks**: zero clipping/off-screen clickable bounds, **generalized pairwise interactive sibling overlap detection** (`area > 4px^2` across every parent container), explicit semantic non-overlap guards (`session_smart_chips_scroll` vs `session_ghostty_view`, `session_btn_camera` vs `session_keybar_scroll`, `launcher_btn_airplay` vs `launcher_btn_customize`), **DPI-scaled minimum touch-target gates** (`>= 24dp` interactive, `>= 32dp` square circular icon buttons within `|w - h| <= 4px`), and Swiss `launcher_dock` horizontal alignment (`<= 4px` top/height delta).
  - **PNG pixel & OLED checks**: exact `W × H` match, mean luminance, pure/near-black OLED ratio (`luma <= 18`), quantized color entropy / blank-frame detection, and `--expect-oled` (`oled_dark_ratio >= 0.35`) when Rex is in the foreground.
  - Non-intrusive by default (detects sleeping/dozing display cleanly without waking the phone); opt-in `REX_UI_ACTIVE_WALKTHROUGH=1` walks `LauncherActivity` -> `AirPlaySheetActivity` -> `SessionWindowActivity` and audits all 3 screens.
- **Node 8 (`skip-pixel-offline`)**: emits `{"device":"offline","status":"skipped-no-pixel-adb"}`.
- **Node 9 (`final-ui-report`, `merge_policy = "collect"`)**: collects the active branch output into the durable Lattice artifact.

### 6-Pack WCAG 2.1 Contrast & Parity Contract Summary

Both desktop (`onix-core`) and Android (`rex-android`) enforce identical WCAG 2.1 relative-luminance contrast thresholds across all 6 canonical hardware theme packs (`op-xy`, `op-1-field`, `braun-tp1`, `e-ink-focus`, `kanagawa`, `tokyo-night`):

| Token Pair | Minimum Contrast | Enforcement |
| --- | --- | --- |
| `ink.primary` on `surface.canvas` | `>= 7.0` (WCAG AAA) | `design-tokens.ncl` (`WcagContrast`) + `ThemePackRegistryTest` |
| `ink.muted` on `surface.canvas` | `>= 4.5` (WCAG AA) | `design-tokens.ncl` (`WcagContrast`) + `ThemePackRegistryTest` |
| `accent.primary` on `surface.canvas` | `>= 3.5` | `design-tokens.ncl` (`WcagContrast`) + `ThemePackRegistryTest` |
| Every `hostSpaces.*` (7 hosts) on `surface.panel` | `>= 3.0` | `design-tokens.ncl` (`WcagContrast`) + `ThemePackRegistryTest` |
| All 162 tokens across 6 packs (desktop ↔ Pixel) | Exact byte-for-byte parity | `scripts/qa/cross-palette-parity.sh` (Node 3 of `cross-ui-verify.ncl`) |

Run the 6-pack parity gate standalone:

```bash
bash scripts/qa/cross-palette-parity.sh
```

### Import, Inspect & Run `cross-ui-verify`

```bash
STATE_DIR="${XDG_STATE_HOME:-$HOME/.local/state}/rex-android-lattice"
mkdir -p "$STATE_DIR"

cat > "$STATE_DIR/config.ncl" <<EOF
{
  data_dir = "$STATE_DIR/data",
  default_timeout_secs = 300,
  shell = "sh",
}
EOF

lattice --config "$STATE_DIR/config.ncl" import workflows/cross-ui-verify.ncl
lattice --config "$STATE_DIR/config.ncl" workflow show cross-ui-verify --output json
lattice --config "$STATE_DIR/config.ncl" authority inspect cross-ui-verify
```

From `node3` reaching the Pixel via `workstation` ADB tunnel:

```bash
lattice --config "$STATE_DIR/config.ncl" run cross-ui-verify \
  --allow-local-effects \
  --env ONIX_CORE_DIR="$HOME/git/onix-core" \
  --env REX_ADB_SSH_HOST=workstation \
  --env REX_ADB_DEVICE=127.0.0.1:15555 \
  --progress text \
  --output json
```

### Offline Synthetic XML & PNG Audit Self-Tests

```bash
# Audit a uiautomator XML dump at 390dpi
bash scripts/qa/pixel-ui-audit.sh --xml-file /path/to/uiautomator.xml --screen-size 1080x2424 --density 390

# Audit a captured Pixel OLED PNG screenshot
bash scripts/qa/pixel-ui-audit.sh --png-file /path/to/screenshot.png --screen-size 1080x2424 --expect-oled
```

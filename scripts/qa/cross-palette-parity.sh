#!/usr/bin/env bash
# Atomic Lattice QA adapter: cross-repo 6-pack design-tokens.ncl <-> ThemePackRegistry.java
# parity gate plus OP-XY palette & OP-1 encoder host-accent parity between Pixel (rex-android)
# and Desktop (onix-core). Zero python3 dependency.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ONIX_CORE_DIR="${ONIX_CORE_DIR:-$HOME/git/onix-core}"

PIXEL_COLORS_FILE="$REPO_ROOT/res/values/colors.xml"
PIXEL_GHOSTTY_FILE="$REPO_ROOT/src/ch/onixresearch/rexbridge/GhosttyTerminalView.java"
PIXEL_THEME_REGISTRY_FILE="$REPO_ROOT/src/ch/onixresearch/rexbridge/ThemePackRegistry.java"

DESIGN_TOKENS_REL="inventory/home-profiles/brittonr/base/design-tokens.ncl"
NIRI_REL="inventory/home-profiles/brittonr/noctalia/niri.nix"
RIO_REL="inventory/home-profiles/brittonr/noctalia/rio.nix"
WIDGET_REL="inventory/home-profiles/brittonr/noctalia/plugins/rex-fleet/widget.luau"

if [[ ! -f "$PIXEL_COLORS_FILE" ]]; then
  echo "error: missing Pixel colors file: $PIXEL_COLORS_FILE" >&2
  exit 1
fi
if [[ ! -f "$PIXEL_GHOSTTY_FILE" ]]; then
  echo "error: missing Pixel GhosttyTerminalView.java: $PIXEL_GHOSTTY_FILE" >&2
  exit 1
fi
if [[ ! -f "$PIXEL_THEME_REGISTRY_FILE" ]]; then
  echo "error: missing Pixel ThemePackRegistry.java: $PIXEL_THEME_REGISTRY_FILE" >&2
  exit 1
fi
if [[ ! -d "$ONIX_CORE_DIR" ]]; then
  echo "error: ONIX_CORE_DIR does not exist: $ONIX_CORE_DIR" >&2
  exit 1
fi

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/rex-palette-parity-XXXXXX")"
trap 'rm -rf "$WORK_DIR"' EXIT

ONIX_CORE_SOURCE="worktree"
USE_ORIGIN_MAIN=0
if git -C "$ONIX_CORE_DIR" rev-parse --verify origin/main >/dev/null 2>&1; then
  behind_count="$(git -C "$ONIX_CORE_DIR" rev-list --count HEAD..origin/main 2>/dev/null || printf '0')"
  if (( behind_count > 0 )) \
    && git -C "$ONIX_CORE_DIR" cat-file -e "origin/main:$RIO_REL" 2>/dev/null \
    && git -C "$ONIX_CORE_DIR" cat-file -e "origin/main:$DESIGN_TOKENS_REL" 2>/dev/null; then
    USE_ORIGIN_MAIN=1
    ONIX_CORE_SOURCE="git:origin/main"
  elif [[ ! -f "$ONIX_CORE_DIR/$DESIGN_TOKENS_REL" ]] \
    && git -C "$ONIX_CORE_DIR" cat-file -e "origin/main:$DESIGN_TOKENS_REL" 2>/dev/null; then
    USE_ORIGIN_MAIN=1
    ONIX_CORE_SOURCE="git:origin/main"
  fi
fi

materialize_onix_file() {
  local rel="$1"
  local dest="$2"
  if (( USE_ORIGIN_MAIN == 1 )); then
    git -C "$ONIX_CORE_DIR" show "origin/main:$rel" > "$dest"
  else
    if [[ ! -f "$ONIX_CORE_DIR/$rel" ]]; then
      echo "error: missing desktop file: $ONIX_CORE_DIR/$rel" >&2
      return 1
    fi
    cp "$ONIX_CORE_DIR/$rel" "$dest"
  fi
}

DESKTOP_TOKENS_FILE="$WORK_DIR/design-tokens.ncl"
DESKTOP_NIRI_FILE="$WORK_DIR/niri.nix"
DESKTOP_RIO_FILE="$WORK_DIR/rio.nix"
DESKTOP_WIDGET_FILE="$WORK_DIR/widget.luau"

materialize_onix_file "$DESIGN_TOKENS_REL" "$DESKTOP_TOKENS_FILE"
materialize_onix_file "$NIRI_REL" "$DESKTOP_NIRI_FILE"
materialize_onix_file "$RIO_REL" "$DESKTOP_RIO_FILE"
materialize_onix_file "$WIDGET_REL" "$DESKTOP_WIDGET_FILE"

failures=0
declare -a MISMATCHES=()

fail() {
  local msg="$*"
  echo "FAIL: $msg" >&2
  MISMATCHES+=("$msg")
  failures=$((failures + 1))
}

json_escape() {
  local s="$1"
  s="${s//\\/\\\\}"
  s="${s//\"/\\\"}"
  s="${s//$'\t'/\\t}"
  s="${s//$'\r'/\\r}"
  s="${s//$'\n'/\\n}"
  printf '%s' "$s"
}

format_mismatches_json() {
  local out="["
  local i
  for (( i = 0; i < ${#MISMATCHES[@]}; i++ )); do
    if (( i > 0 )); then
      out+=","
    fi
    out+="\"$(json_escape "${MISMATCHES[$i]}")\""
  done
  out+="]"
  printf '%s' "$out"
}

assert_grep_ci_file() {
  local label="$1"
  local pattern="$2"
  local file_path="$3"
  if ! grep -qiE "$pattern" "$file_path"; then
    fail "$label (expected pattern: $pattern)"
  fi
}

# ==============================================================================
# 0. Canonical 6-Pack Desktop (design-tokens.ncl) <-> Pixel (ThemePackRegistry.java)
#    Byte-for-byte parity (case-insensitive hex normalization) across all 6 packs:
#    op-xy, op-1-field, braun-tp1, e-ink-focus, kanagawa, tokyo-night.
# ==============================================================================

extract_desktop_tokens() {
  awk '
    function strip_comment(line,    i, c, in_str, esc, out) {
      in_str = 0
      esc = 0
      out = ""
      for (i = 1; i <= length(line); i++) {
        c = substr(line, i, 1)
        if (esc) {
          out = out c
          esc = 0
          continue
        }
        if (in_str) {
          if (c == "\\") esc = 1
          else if (c == "\"") in_str = 0
          out = out c
        } else {
          if (c == "\"") {
            in_str = 1
            out = out c
          } else if (c == "#") {
            break
          } else {
            out = out c
          }
        }
      }
      return out
    }
    function trim(s) {
      sub(/^[[:space:]]+/, "", s)
      sub(/[[:space:]]+$/, "", s)
      return s
    }
    function norm_val(val) {
      if (val ~ /^#[0-9A-Fa-f]{6}$/) {
        return toupper(val)
      }
      return val
    }
    BEGIN {
      in_packs = 0
      depth = 0
      current_pack = ""
      current_section = ""
    }
    {
      line = trim(strip_comment($0))
      if (line == "") next

      if (!in_packs) {
        if (line ~ /^packs([[:space:]]*\|[^=]*)?[[:space:]]*=[[:space:]]*\{$/) {
          in_packs = 1
          depth = 1
        }
        next
      }

      if (depth == 1) {
        if (line ~ /^\}/) {
          in_packs = 0
          depth = 0
          next
        }
        if (line ~ /^"[^"]+"[[:space:]]*=[[:space:]]*\{$/) {
          p = line
          sub(/^"/, "", p)
          sub(/".*$/, "", p)
          current_pack = p
          depth = 2
          print "__pack__\t" current_pack "\t" current_pack
          next
        }
      } else if (depth == 2) {
        if (line ~ /^\}/) {
          current_pack = ""
          depth = 1
          next
        }
        if (line ~ /^[A-Za-z0-9_]+[[:space:]]*=[[:space:]]*\{$/) {
          sec = line
          sub(/[[:space:]]*=.*$/, "", sec)
          current_section = sec
          depth = 3
          next
        }
        if (line ~ /^[A-Za-z0-9_]+[[:space:]]*=[[:space:]]*"[^"]*",?$/) {
          k = line
          sub(/[[:space:]]*=.*$/, "", k)
          v = line
          sub(/^[^=]*=[[:space:]]*"/, "", v)
          sub(/",?$/, "", v)
          if (k == "id" || k == "label" || k == "mode" || k == "pair") {
            print current_pack "\t" k "\t" norm_val(v)
          }
          next
        }
      } else if (depth >= 3) {
        if (line ~ /\{$/) {
          depth++
          next
        }
        if (line ~ /^\}/) {
          depth--
          if (depth == 2) current_section = ""
          next
        }
        if (depth == 3 && line ~ /^"?[A-Za-z0-9_-]+"?[[:space:]]*=[[:space:]]*"[^"]*",?$/) {
          k = line
          sub(/[[:space:]]*=.*$/, "", k)
          gsub(/^"|"$/, "", k)
          v = line
          sub(/^[^=]*=[[:space:]]*"/, "", v)
          sub(/",?$/, "", v)
          if (current_section == "surface" \
              || current_section == "ink" \
              || current_section == "accent" \
              || current_section == "hostSpaces" \
              || (current_section == "wallpaper" && k == "pattern")) {
            print current_pack "\t" current_section "." k "\t" norm_val(v)
          }
          next
        }
      }
    }
  ' "$1"
}

extract_pixel_tokens() {
  awk '
    function strip_line_comment(line,    i, c, nxt, in_str, esc, out) {
      in_str = 0
      esc = 0
      out = ""
      for (i = 1; i <= length(line); i++) {
        c = substr(line, i, 1)
        if (esc) {
          out = out c
          esc = 0
          continue
        }
        if (in_str) {
          if (c == "\\") esc = 1
          else if (c == "\"") in_str = 0
          out = out c
        } else {
          if (c == "\"") {
            in_str = 1
            out = out c
          } else if (c == "/" && substr(line, i + 1, 1) == "/") {
            break
          } else {
            out = out c
          }
        }
      }
      return out
    }
    function trim(s) {
      sub(/^[[:space:]]+/, "", s)
      sub(/[[:space:]]+$/, "", s)
      return s
    }
    function resolve_str(tok,    s) {
      s = trim(tok)
      if (s ~ /^".*"$/) {
        return substr(s, 2, length(s) - 2)
      }
      if (s in consts) {
        return consts[s]
      }
      return "UNRESOLVED:" s
    }
    function norm_java_hex(tok,    s) {
      s = trim(tok)
      if (s ~ /^0[xX][Ff][Ff][0-9A-Fa-f]{6}$/) {
        return "#" toupper(substr(s, 5, 6))
      }
      return "INVALID_HEX:" s
    }
    function split_top_args(expr, out_arr,    i, c, in_str, esc, pdepth, cur, n) {
      in_str = 0
      esc = 0
      pdepth = 0
      cur = ""
      n = 0
      for (i = 1; i <= length(expr); i++) {
        c = substr(expr, i, 1)
        if (esc) {
          cur = cur c
          esc = 0
          continue
        }
        if (in_str) {
          if (c == "\\") esc = 1
          else if (c == "\"") in_str = 0
          cur = cur c
        } else {
          if (c == "\"") {
            in_str = 1
            cur = cur c
          } else if (c == "(") {
            pdepth++
            cur = cur c
          } else if (c == ")") {
            pdepth--
            cur = cur c
          } else if (c == "," && pdepth == 0) {
            n++
            out_arr[n] = trim(cur)
            cur = ""
          } else {
            cur = cur c
          }
        }
      }
      if (trim(cur) != "") {
        n++
        out_arr[n] = trim(cur)
      }
      return n
    }
    function count_parens(line,    i, c, in_str, esc, delta) {
      in_str = 0
      esc = 0
      delta = 0
      for (i = 1; i <= length(line); i++) {
        c = substr(line, i, 1)
        if (esc) { esc = 0; continue }
        if (in_str) {
          if (c == "\\") esc = 1
          else if (c == "\"") in_str = 0
        } else {
          if (c == "\"") in_str = 1
          else if (c == "(") delta++
          else if (c == ")") delta--
        }
      }
      return delta
    }
    BEGIN {
      in_pack = 0
      pack_pdepth = 0
      pack_buf = ""
      pack_count = 0
      in_hostmap = 0
      host_count = 0
    }
    {
      line = trim(strip_line_comment($0))
      if (line == "") next

      if (line ~ /^public static final String [A-Za-z0-9_]+[[:space:]]*=[[:space:]]*"[^"]*";$/) {
        cname = line
        sub(/^public static final String /, "", cname)
        sub(/[[:space:]]*=.*$/, "", cname)
        cval = line
        sub(/^[^"]*"/, "", cval)
        sub(/";$/, "", cval)
        consts[cname] = cval
        next
      }

      if (!in_hostmap && line ~ /^private static Map<String,[[:space:]]*Integer>[[:space:]]+hostMap\(/) {
        in_hostmap = 1
        next
      }
      if (in_hostmap) {
        if (line ~ /^return[[:space:]]+map;/) {
          in_hostmap = 0
          next
        }
        if (line ~ /^map\.put\("[^"]+",/) {
          hk = line
          sub(/^map\.put\("/, "", hk)
          sub(/".*$/, "", hk)
          host_count++
          host_keys[host_count] = hk
        }
        next
      }

      if (!in_pack && line ~ /^list\.add\(new Pack\(/) {
        in_pack = 1
        pack_buf = line
        pack_pdepth = count_parens(line)
        if (pack_pdepth == 0) {
          pack_count++
          raw_packs[pack_count] = pack_buf
          in_pack = 0
          pack_buf = ""
        }
        next
      }

      if (in_pack) {
        pack_buf = pack_buf " " line
        pack_pdepth += count_parens(line)
        if (pack_pdepth <= 0) {
          pack_count++
          raw_packs[pack_count] = pack_buf
          in_pack = 0
          pack_buf = ""
        }
        next
      }
    }
    END {
      key_names[6]  = "surface.canvas"
      key_names[7]  = "surface.panel"
      key_names[8]  = "surface.elevated"
      key_names[9]  = "surface.hairline"
      key_names[10] = "surface.selection"
      key_names[11] = "ink.primary"
      key_names[12] = "ink.muted"
      key_names[13] = "ink.subtle"
      key_names[14] = "ink.inverse"
      key_names[15] = "accent.primary"
      key_names[16] = "accent.secondary"
      key_names[17] = "accent.tertiary"
      key_names[18] = "accent.ok"
      key_names[19] = "accent.warn"
      key_names[20] = "accent.err"

      for (p = 1; p <= pack_count; p++) {
        body = raw_packs[p]
        sub(/^list\.add\(new Pack\(/, "", body)
        sub(/\)\);$/, "", body)
        delete args
        argc = split_top_args(body, args)
        if (argc != 22) {
          print "__error__\tpack_" p "\tinvalid_arg_count:" argc
          continue
        }
        pid = resolve_str(args[1])
        print "__pack__\t" pid "\t" pid
        print pid "\tid\t" pid
        print pid "\tlabel\t" resolve_str(args[2])
        print pid "\tmode\t" resolve_str(args[4])
        print pid "\tpair\t" resolve_str(args[5])
        for (i = 6; i <= 20; i++) {
          print pid "\t" key_names[i] "\t" norm_java_hex(args[i])
        }
        print pid "\twallpaper.pattern\t" resolve_str(args[21])

        hm = args[22]
        if (hm ~ /^hostMap\(.*\)$/) {
          sub(/^hostMap\(/, "", hm)
          sub(/\)$/, "", hm)
          delete hargs
          hargc = split_top_args(hm, hargs)
          if (hargc != host_count || host_count == 0) {
            print "__error__\t" pid "\thostmap_arity:" hargc "_vs_" host_count
          } else {
            for (h = 1; h <= host_count; h++) {
              print pid "\thostSpaces." host_keys[h] "\t" norm_java_hex(hargs[h])
            }
          }
        } else {
          print "__error__\t" pid "\tmissing_hostmap"
        }
      }
    }
  ' "$1"
}

DESKTOP_TSV="$WORK_DIR/desktop-tokens.tsv"
PIXEL_TSV="$WORK_DIR/pixel-tokens.tsv"

extract_desktop_tokens "$DESKTOP_TOKENS_FILE" > "$DESKTOP_TSV"
extract_pixel_tokens "$PIXEL_THEME_REGISTRY_FILE" > "$PIXEL_TSV"

declare -A DESKTOP_TOK=()
declare -A PIXEL_TOK=()
declare -a DESKTOP_PACK_ORDER=()
declare -a PIXEL_PACK_ORDER=()

while IFS=$'\t' read -r pack key val; do
  if [[ "$pack" == "__pack__" ]]; then
    DESKTOP_PACK_ORDER+=("$key")
  elif [[ "$pack" == "__error__" ]]; then
    fail "desktop design-tokens.ncl parse error (${key}: ${val})"
  elif [[ -n "$pack" && -n "$key" ]]; then
    DESKTOP_TOK["$pack|$key"]="$val"
  fi
done < "$DESKTOP_TSV"

while IFS=$'\t' read -r pack key val; do
  if [[ "$pack" == "__pack__" ]]; then
    PIXEL_PACK_ORDER+=("$key")
  elif [[ "$pack" == "__error__" ]]; then
    fail "pixel ThemePackRegistry.java parse error (${key}: ${val})"
  elif [[ -n "$pack" && -n "$key" ]]; then
    PIXEL_TOK["$pack|$key"]="$val"
  fi
done < "$PIXEL_TSV"

EXPECTED_PACKS=(
  op-xy
  op-1-field
  braun-tp1
  e-ink-focus
  kanagawa
  tokyo-night
)

EXPECTED_PACK_KEYS=(
  id
  label
  mode
  pair
  wallpaper.pattern
  surface.canvas
  surface.panel
  surface.elevated
  surface.hairline
  surface.selection
  ink.primary
  ink.muted
  ink.subtle
  ink.inverse
  accent.primary
  accent.secondary
  accent.tertiary
  accent.ok
  accent.warn
  accent.err
  hostSpaces.workstation
  hostSpaces.node3
  hostSpaces.node1
  hostSpaces.node2
  hostSpaces.britton-air
  hostSpaces.instantfill-vm
  hostSpaces.cproof-brittonr
)

expected_order_csv="$(IFS=,; printf '%s' "${EXPECTED_PACKS[*]}")"
desktop_order_csv="$(IFS=,; printf '%s' "${DESKTOP_PACK_ORDER[*]}")"
pixel_order_csv="$(IFS=,; printf '%s' "${PIXEL_PACK_ORDER[*]}")"

if [[ "$desktop_order_csv" != "$expected_order_csv" ]]; then
  fail "desktop design-tokens.ncl pack list mismatch: got=[$desktop_order_csv] expected=[$expected_order_csv]"
fi
if [[ "$pixel_order_csv" != "$expected_order_csv" ]]; then
  fail "pixel ThemePackRegistry.java pack list mismatch: got=[$pixel_order_csv] expected=[$expected_order_csv]"
fi

packs_verified=0
tokens_checked=0

for pack in "${EXPECTED_PACKS[@]}"; do
  pack_ok=1
  for key in "${EXPECTED_PACK_KEYS[@]}"; do
    tokens_checked=$((tokens_checked + 1))
    dval="${DESKTOP_TOK["$pack|$key"]:-__MISSING__}"
    pval="${PIXEL_TOK["$pack|$key"]:-__MISSING__}"
    if [[ "$dval" == "__MISSING__" || "$pval" == "__MISSING__" || "$dval" != "$pval" ]]; then
      fail "6-pack drift ${pack}.${key}: desktop=${dval} pixel=${pval}"
      pack_ok=0
      continue
    fi
    if [[ "$key" == "mode" && "$dval" != "dark" && "$dval" != "light" ]]; then
      fail "6-pack invalid mode ${pack}.mode=${dval}"
      pack_ok=0
    fi
    if [[ "$key" == "wallpaper.pattern" ]]; then
      case "$dval" in
        braun-grille|etched-grid|micro-grid|paper-fiducials) ;;
        *)
          fail "6-pack invalid wallpaper.pattern ${pack}.wallpaper.pattern=${dval}"
          pack_ok=0
          ;;
      esac
    fi
  done
  if (( pack_ok == 1 )); then
    packs_verified=$((packs_verified + 1))
  fi
done

# ==============================================================================
# 1. Base OP-XY tokens (#000000, #F2F1ED, #FF4500, #242424)
# ==============================================================================
assert_grep_ci_file "Pixel colors.xml te_carbon=#FF000000" 'name="te_carbon">#FF000000<' "$PIXEL_COLORS_FILE"
assert_grep_ci_file "Pixel colors.xml te_bone=#FFF2F1ED" 'name="te_bone">#FFF2F1ED<' "$PIXEL_COLORS_FILE"
assert_grep_ci_file "Pixel colors.xml te_orange=#FFFF4500" 'name="te_orange">#FFFF4500<' "$PIXEL_COLORS_FILE"
assert_grep_ci_file "Pixel colors.xml te_hairline=#FF242424" 'name="te_hairline">#FF242424<' "$PIXEL_COLORS_FILE"

assert_grep_ci_file "Pixel GhosttyTerminalView bg=0x000000" 'OPXY_DEFAULT_BG_RGB[[:space:]]*=[[:space:]]*0x000000\b' "$PIXEL_GHOSTTY_FILE"
assert_grep_ci_file "Pixel GhosttyTerminalView fg=0xF2F1ED" 'OPXY_DEFAULT_FG_RGB[[:space:]]*=[[:space:]]*0xF2F1ED\b' "$PIXEL_GHOSTTY_FILE"
assert_grep_ci_file "Pixel GhosttyTerminalView cursor=0xFFFF4500" 'OPXY_VERMILION[[:space:]]*=[[:space:]]*0xFFFF4500\b' "$PIXEL_GHOSTTY_FILE"
assert_grep_ci_file "Pixel GhosttyTerminalView hairline=0xFF242424" 'OPXY_HAIRLINE[[:space:]]*=[[:space:]]*0xFF242424\b' "$PIXEL_GHOSTTY_FILE"

assert_grep_ci_file "Desktop rio.nix background=#000000" 'background[[:space:]]*=[[:space:]]*"#000000"' "$DESKTOP_RIO_FILE"
assert_grep_ci_file "Desktop rio.nix foreground=#F2F1ED" 'foreground[[:space:]]*=[[:space:]]*"#F2F1ED"' "$DESKTOP_RIO_FILE"
assert_grep_ci_file "Desktop rio.nix cursor=#FF4500" 'cursor[[:space:]]*=[[:space:]]*"#FF4500"' "$DESKTOP_RIO_FILE"
assert_grep_ci_file "Desktop rio.nix selection-background=#242424" 'selection-background[[:space:]]*=[[:space:]]*"#242424"' "$DESKTOP_RIO_FILE"

# ==============================================================================
# 2. All 6 OP-1 encoder host accents across Pixel colors.xml, niri.nix, widget.luau
# ==============================================================================
niri_uses_design_tokens=0
if grep -qE 'config\.onix\.designTokens\.active' "$DESKTOP_NIRI_FILE" \
  && grep -qE 'rexSpacePalette[[:space:]]*=[[:space:]]*activeTokens\.hostSpaces' "$DESKTOP_NIRI_FILE"; then
  niri_uses_design_tokens=1
fi

check_host_accent() {
  local short_name="$1"
  local pixel_token="$2"
  local desktop_key="$3"
  local hex="$4"

  assert_grep_ci_file "Pixel colors.xml ${pixel_token} (${short_name})=#FF${hex}" \
    "name=\"${pixel_token}\">#FF${hex}<" "$PIXEL_COLORS_FILE"
  if (( niri_uses_design_tokens == 1 )); then
    # niri.nix derives rexSpacePalette from design-tokens.ncl (already parity-checked in section 0).
    assert_grep_ci_file "Desktop niri.nix binds rexSpacePalette.\"${desktop_key}\" (${short_name})" \
      "rexSpacePalette\\.\"${desktop_key}\"" "$DESKTOP_NIRI_FILE"
  else
    assert_grep_ci_file "Desktop niri.nix ${desktop_key} (${short_name})=#${hex}" \
      "\"${desktop_key}\"[[:space:]]*=[[:space:]]*\"#${hex}\"" "$DESKTOP_NIRI_FILE"
  fi
  assert_grep_ci_file "Desktop widget.luau ${desktop_key} (${short_name})=#${hex}" \
    "\\[\"${desktop_key}\"\\][[:space:]]*=[[:space:]]*\"#${hex}\"" "$DESKTOP_WIDGET_FILE"
}

check_host_accent "bd" "te_host_desktop" "workstation" "FF4500"
check_host_accent "a3" "te_host_node3" "node3" "7890A8"
check_host_accent "a1" "te_host_node1" "node1" "2EBD6E"
check_host_accent "a2" "te_host_node2" "node2" "E5A93C"
check_host_accent "air" "te_host_air" "britton-air" "A8A8A4"
check_host_accent "vm/if" "te_host_vm" "instantfill-vm" "8E8E93"

# ==============================================================================
# 3. Exact 16-color OP-XY ANSI parity between Pixel GhosttyTerminalView & Desktop Rio
# ==============================================================================
ANSI_16_HEXES=(
  141414 D9534F 4CAF78 E0A84B 6F8FA8 B08498 6CA39E D8D6D0
  555553 FF4500 2EBD6E E5A93C 8BA9C2 C49BB0 88BCB6 F2F1ED
)
for hex in "${ANSI_16_HEXES[@]}"; do
  assert_grep_ci_file "Pixel GhosttyTerminalView ANSI #${hex}" "0xFF${hex}" "$PIXEL_GHOSTTY_FILE"
  assert_grep_ci_file "Desktop rio.nix ANSI #${hex}" "\"#${hex}\"" "$DESKTOP_RIO_FILE"
done

# ==============================================================================
# 4. Zero retired neon/mud hexes (#06b6d4, #00b4d8, #0b0b0d, #18181c) on either side
# ==============================================================================
RETIRED_REGEX='(#(FF)?|0x(FF)?)(06b6d4|00b4d8|0b0b0d|18181c)\b'
retired_hits=0
check_no_retired() {
  local label="$1"
  local file_path="$2"
  local matches
  matches="$(grep -niE "$RETIRED_REGEX" "$file_path" || true)"
  if [[ -n "$matches" ]]; then
    fail "Retired neon/mud hex detected in $label: $(printf '%s' "$matches" | head -n 3 | tr '\n' ' ')"
    retired_hits=$((retired_hits + 1))
  fi
}

check_no_retired "rex-android/res/values/colors.xml" "$PIXEL_COLORS_FILE"
check_no_retired "rex-android/GhosttyTerminalView.java" "$PIXEL_GHOSTTY_FILE"
check_no_retired "rex-android/ThemePackRegistry.java" "$PIXEL_THEME_REGISTRY_FILE"
check_no_retired "onix-core/$DESIGN_TOKENS_REL" "$DESKTOP_TOKENS_FILE"
check_no_retired "onix-core/$NIRI_REL" "$DESKTOP_NIRI_FILE"
check_no_retired "onix-core/$RIO_REL" "$DESKTOP_RIO_FILE"
check_no_retired "onix-core/$WIDGET_REL" "$DESKTOP_WIDGET_FILE"

mismatches_json="$(format_mismatches_json)"

if (( failures > 0 )); then
  printf '{"stage":"cross-palette-parity","status":"fail","onix_core_source":"%s","packs_verified":%d,"tokens_checked":%d,"failures":%d,"retired_hex_hits":%d,"mismatches":%s}\n' \
    "$ONIX_CORE_SOURCE" "$packs_verified" "$tokens_checked" "$failures" "$retired_hits" "$mismatches_json"
  exit 1
fi

printf '{"stage":"cross-palette-parity","status":"pass","onix_core_source":"%s","packs_verified":%d,"tokens_checked":%d,"base_tokens_checked":4,"host_accents_checked":6,"ansi16_checked":16,"retired_hex_hits":0,"mismatches":[]}\n' \
  "$ONIX_CORE_SOURCE" "$packs_verified" "$tokens_checked"

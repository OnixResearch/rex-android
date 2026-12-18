#!/usr/bin/env bash
# Atomic Lattice QA adapter: static syntax, Rule-Size Ratchet, and OP-XY anti-slop contracts.
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
AGENTS_MAX_BYTES=22000
MUD_HEX_REGEX='(0B0B0D|141417|18181C|1C1C21|2E2E36|34343E|00B4D8|00C2FF|A855F7)'

# 1. Bash syntax check on build.sh and scripts/**/*.sh
mapfile -t SH_FILES < <(
  {
    printf '%s\n' "$REPO_ROOT/build.sh"
    find "$REPO_ROOT/scripts" -type f -name '*.sh'
  } | sort -u
)

scripts_checked=0
for f in "${SH_FILES[@]}"; do
  if [[ ! -f "$f" ]]; then
    echo "error: expected shell script missing: $f" >&2
    exit 1
  fi
  bash -n "$f"
  scripts_checked=$((scripts_checked + 1))
done

# 2. Rule-Size Ratchet: AGENTS.md <= 22,000 bytes
agents_md="$REPO_ROOT/AGENTS.md"
if [[ ! -f "$agents_md" ]]; then
  echo "error: missing AGENTS.md" >&2
  exit 1
fi
agents_md_bytes="$(wc -c < "$agents_md" | tr -d '[:space:]')"
if (( agents_md_bytes > AGENTS_MAX_BYTES )); then
  echo "error: AGENTS.md is ${agents_md_bytes} bytes (max ${AGENTS_MAX_BYTES})" >&2
  exit 1
fi

# 3. Zero decorative ' // ' slashes in res/ XML and src/ Java string literals
slash_hits=0
res_slash_matches="$(grep -rnF --include='*.xml' -- ' // ' "$REPO_ROOT/res" || true)"
if [[ -n "$res_slash_matches" ]]; then
  echo "error: decorative ' // ' found in res/ XML:" >&2
  printf '%s\n' "$res_slash_matches" >&2
  slash_hits=$((slash_hits + $(printf '%s\n' "$res_slash_matches" | wc -l)))
fi

src_slash_matches="$(grep -rnE --include='*.java' -- '"[^"]* // [^"]*"' "$REPO_ROOT/src" || true)"
if [[ -n "$src_slash_matches" ]]; then
  echo "error: decorative ' // ' found in src/ Java string literals:" >&2
  printf '%s\n' "$src_slash_matches" >&2
  slash_hits=$((slash_hits + $(printf '%s\n' "$src_slash_matches" | wc -l)))
fi

if (( slash_hits > 0 )); then
  exit 1
fi

# 4. Zero retired blue-slate mud / neon hexes in res/ and src/
mud_matches="$(grep -rniE -- "$MUD_HEX_REGEX" "$REPO_ROOT/res" "$REPO_ROOT/src" || true)"
if [[ -n "$mud_matches" ]]; then
  echo "error: retired mud/neon hex color found:" >&2
  printf '%s\n' "$mud_matches" >&2
  exit 1
fi

printf '{"stage":"static-contracts","status":"pass","scripts_checked":%d,"agents_md_bytes":%d,"decorative_slash_hits":0,"mud_hex_hits":0}\n' \
  "$scripts_checked" "$agents_md_bytes"

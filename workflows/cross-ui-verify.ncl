# Typed Lattice 0.1.0 Cross-Device UI & 6-Pack Theme Parity Verification DAG
# spanning node3 Desktop (`onix-core`) + Pixel 9 Pro Fold (`rex-android`).
#
# Topology (9 nodes, 9 edges):
#   1. pixel-ui-contracts (shell) ----\
#   2. node3-desktop-ui (shell) ------+--> 4. ui-gate-merge (merge: all)
#   3. cross-palette-parity (shell) --/            |
#                                                  v
#                                          5. probe-pixel (shell)
#                                                  |
#                                                  v
#                                          6. pixel-gate (condition)
#                                            /               \
#                                  [eq:connected]          [eq:offline]
#                                          v                   v
#                             7. pixel-live-ui-audit    8. skip-pixel-offline
#                                           \                 /
#                                            v               v
#                                       9. final-ui-report (merge: collect)

let Port = { id | Number, label | String, type_tag | String } in
let Node = {
  id | Number,
  label | String,
  x | Number,
  y | Number,
  input_ports | Array Port,
  output_ports | Array Port,
} in
let Edge = { source | Number, target | Number } in
let EnvVar = { key | String, value | String } in
let SecretEnvVar = { name | String, provider | String, key | String, field | Array String } in
let ConditionBranch = { label | String, predicate | String } in
let NodeConfig = {
  node_id | Number,
  kind | String,
  command | String | default = "",
  cwd | Array String | default = [],
  env | Array EnvVar | default = [],
  secret_env | Array SecretEnvVar | default = [],
  http_method | String | default = "",
  url | String | default = "",
  headers | Array EnvVar | default = [],
  body | Array String | default = [],
  file_operation | String | default = "",
  file_path | String | default = "",
  file_content | Array String | default = [],
  overwrite | Bool | default = false,
  allowed_roots | Array String | default = [],
  condition_branches | Array ConditionBranch | default = [],
  merge_policy | String | default = "",
  merge_required_inputs | Array String | default = [],
  timeout_secs | Number | default = 60,
  pipe_stdin | Bool | default = false,
} in
let Meta = { name | String, description | String, created | String, modified | String } in
let Workflow = {
  meta | Meta,
  nodes | Array Node,
  edges | Array Edge,
  configs | Array NodeConfig,
} in
let shell_node = fun n_id n_label n_x n_y n_base_port => {
  id = n_id,
  label = n_label,
  x = n_x,
  y = n_y,
  input_ports = [
    { id = n_base_port, label = "stdin", type_tag = "string" },
  ],
  output_ports = [
    { id = n_base_port + 1, label = "stdout", type_tag = "string" },
    { id = n_base_port + 2, label = "stderr", type_tag = "string" },
    { id = n_base_port + 3, label = "exit", type_tag = "exitcode" },
  ],
} in
let shell_config = fun c_node_id c_command c_timeout_secs => {
  node_id = c_node_id,
  kind = "shell",
  command = c_command,
  timeout_secs = c_timeout_secs,
  pipe_stdin = false,
} in
(
{
  meta = {
    name = "cross-ui-verify",
    description = "Exhaustive cross-device 6-pack theming & UI verification DAG spanning node3 desktop (Niri/Rio/Noctalia multi-monitor pixel-strip bar collision & corner-ear audit + live-vs-repo drift), 6-pack desktop design-tokens.ncl <-> Pixel ThemePackRegistry.java byte-for-byte parity (162 tokens across op-xy, op-1-field, braun-tp1, e-ink-focus, kanagawa, tokyo-night + OP-XY ANSI-16/encoder/retired-hex guards), and Pixel 9 Pro Fold (rex-android 37-test contract + 6-pack WCAG 2.1 suite + pure-Java PixelVisualAudit pairwise sibling overlap, DPI-scaled touch targets, Swiss dock alignment, and OLED PNG audit).",
    created = "2026-12-09T00:00:00Z",
    modified = "2026-12-09T16:30:00Z",
  },
  nodes = [
    shell_node 1 "pixel-ui-contracts" 0 0 10,
    shell_node 2 "node3-desktop-ui" 0 14 20,
    shell_node 3 "cross-palette-parity" 0 28 30,
    {
      id = 4,
      label = "ui-gate-merge",
      x = 30,
      y = 14,
      input_ports = [
        { id = 40, label = "pixel_ui_contracts", type_tag = "any" },
        { id = 41, label = "node3_desktop_ui", type_tag = "any" },
        { id = 42, label = "cross_palette_parity", type_tag = "any" },
      ],
      output_ports = [
        { id = 43, label = "merged", type_tag = "any" },
      ],
    },
    shell_node 5 "probe-pixel" 60 14 50,
    {
      id = 6,
      label = "pixel-gate",
      x = 90,
      y = 14,
      input_ports = [
        { id = 60, label = "value", type_tag = "any" },
      ],
      output_ports = [
        { id = 61, label = "connected", type_tag = "any" },
        { id = 62, label = "offline", type_tag = "any" },
      ],
    },
    shell_node 7 "pixel-live-ui-audit" 120 6 70,
    shell_node 8 "skip-pixel-offline" 120 22 80,
    {
      id = 9,
      label = "final-ui-report",
      x = 150,
      y = 14,
      input_ports = [
        { id = 90, label = "pixel_live_ui_audit", type_tag = "any" },
        { id = 91, label = "skip_pixel_offline", type_tag = "any" },
      ],
      output_ports = [
        { id = 92, label = "merged", type_tag = "any" },
      ],
    },
  ],
  edges = [
    { source = 11, target = 40 },
    { source = 21, target = 41 },
    { source = 31, target = 42 },
    { source = 43, target = 50 },
    { source = 51, target = 60 },
    { source = 61, target = 70 },
    { source = 62, target = 80 },
    { source = 71, target = 90 },
    { source = 81, target = 91 },
  ],
  configs = [
    shell_config 1 "bash scripts/qa/compile-and-unit-test.sh" 180,
    shell_config 2 "bash \"${ONIX_CORE_DIR:-$HOME/git/onix-core}/tests/desktop-ui/node3-ui-audit.sh\"" 120,
    shell_config 3 "bash scripts/qa/cross-palette-parity.sh" 60,
    {
      node_id = 4,
      kind = "merge",
      merge_policy = "all",
      merge_required_inputs = ["pixel_ui_contracts", "node3_desktop_ui", "cross_palette_parity"],
      timeout_secs = 0,
    },
    shell_config 5 "if [ -n \"${REX_ADB_SSH_HOST:-}\" ]; then dev=\"${REX_ADB_DEVICE:-127.0.0.1:15555}\"; ssh -o ConnectTimeout=5 -o BatchMode=yes \"$REX_ADB_SSH_HOST\" \"adb -s '$dev' get-state\" 2>/dev/null | tr -d '\\r\\n[:space:]' | grep -qx device && printf 'connected' || printf 'offline'; else bash scripts/qa/probe-device.sh; fi" 30,
    {
      node_id = 6,
      kind = "condition",
      condition_branches = [
        { label = "connected", predicate = "eq:connected" },
        { label = "offline", predicate = "eq:offline" },
      ],
      timeout_secs = 0,
    },
    shell_config 7 "bash scripts/qa/pixel-ui-audit.sh" 180,
    shell_config 8 "printf '{\"device\":\"offline\",\"status\":\"skipped-no-pixel-adb\"}\\n'" 15,
    {
      node_id = 9,
      kind = "merge",
      merge_policy = "collect",
      merge_required_inputs = ["pixel_live_ui_audit", "skip_pixel_offline"],
      timeout_secs = 0,
    },
  ],
}
) | Workflow

# Typed Lattice 0.1.0 verification DAG for OnixResearch/rex-android.
#
# Topology:
#   1. static-contracts (shell) ----\
#                                    +--> 3. gate-merge (merge: all)
#   2. compile-unit-tests (shell) --/         |
#                                             v
#                                     4. build-and-verify-apk (shell, 300s)
#                                             |
#                                             v
#                                     5. probe-device (shell)
#                                             |
#                                             v
#                                     6. device-gate (condition)
#                                       /             \
#                             [eq:connected]       [eq:offline]
#                                     v                 v
#                        7. device-smoke-visual-qa   8. skip-device-offline
#                                      \               /
#                                       v             v
#                                     9. final-report (merge: collect)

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
    name = "rex-android-verify",
    description = "Typed Lattice verification DAG for rex-android: parallel static contracts + Java compile/unit tests, merge gate, APK build + 16KB alignment check, ADB device probe, conditional live Pixel visual QA or offline skip, and collected final report.",
    created = "2026-12-09T00:00:00Z",
    modified = "2026-12-09T00:00:00Z",
  },
  nodes = [
    shell_node 1 "static-contracts" 0 0 10,
    shell_node 2 "compile-unit-tests" 0 14 20,
    {
      id = 3,
      label = "gate-merge",
      x = 28,
      y = 7,
      input_ports = [
        { id = 30, label = "static_contracts", type_tag = "any" },
        { id = 31, label = "compile_unit_tests", type_tag = "any" },
      ],
      output_ports = [
        { id = 32, label = "merged", type_tag = "any" },
      ],
    },
    shell_node 4 "build-and-verify-apk" 56 7 40,
    shell_node 5 "probe-device" 84 7 50,
    {
      id = 6,
      label = "device-gate",
      x = 112,
      y = 7,
      input_ports = [
        { id = 60, label = "value", type_tag = "any" },
      ],
      output_ports = [
        { id = 61, label = "connected", type_tag = "any" },
        { id = 62, label = "offline", type_tag = "any" },
      ],
    },
    shell_node 7 "device-smoke-visual-qa" 140 0 70,
    shell_node 8 "skip-device-offline" 140 14 80,
    {
      id = 9,
      label = "final-report",
      x = 168,
      y = 7,
      input_ports = [
        { id = 90, label = "device_qa", type_tag = "any" },
        { id = 91, label = "offline_skip", type_tag = "any" },
      ],
      output_ports = [
        { id = 92, label = "merged", type_tag = "any" },
      ],
    },
  ],
  edges = [
    { source = 11, target = 30 },
    { source = 21, target = 31 },
    { source = 32, target = 40 },
    { source = 41, target = 50 },
    { source = 51, target = 60 },
    { source = 61, target = 70 },
    { source = 62, target = 80 },
    { source = 71, target = 90 },
    { source = 81, target = 91 },
  ],
  configs = [
    shell_config 1 "bash scripts/qa/static-contracts.sh" 60,
    shell_config 2 "bash scripts/qa/compile-and-unit-test.sh" 180,
    {
      node_id = 3,
      kind = "merge",
      merge_policy = "all",
      merge_required_inputs = ["static_contracts", "compile_unit_tests"],
      timeout_secs = 0,
    },
    shell_config 4 "bash scripts/qa/build-and-verify-apk.sh" 300,
    shell_config 5 "bash scripts/qa/probe-device.sh" 30,
    {
      node_id = 6,
      kind = "condition",
      condition_branches = [
        { label = "connected", predicate = "eq:connected" },
        { label = "offline", predicate = "eq:offline" },
      ],
      timeout_secs = 0,
    },
    shell_config 7 "bash scripts/qa/device-smoke-and-visual-qa.sh" 180,
    shell_config 8 "printf '{\"device\":\"offline\",\"status\":\"skipped-no-adb-device\"}\\n'" 15,
    {
      node_id = 9,
      kind = "merge",
      merge_policy = "collect",
      merge_required_inputs = ["device_qa", "offline_skip"],
      timeout_secs = 0,
    },
  ],
}
) | Workflow

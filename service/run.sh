#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=env.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/env.sh"

echo "Running CursorAgentHelper in the foreground."
echo "  Type 'exit' + Enter to stop all workers and quit (Ctrl+C also works)."
echo "  Java:   ${JAVA_BIN:-"(not found)"}"
echo "  Jar:    ${JAR_PATH}"
echo "  Config: ${CONFIG_DIR}"
echo "  State:  ${STATE_DIR}"
echo

if [[ -z "${JAVA_BIN}" ]]; then
  echo "ERROR: java not found. Set JAVA_HOME or JAVA_BIN." >&2
  exit 1
fi
if [[ ! -f "${JAR_PATH}" ]]; then
  echo "ERROR: jar not found: ${JAR_PATH}" >&2
  echo "Build first: mvn -q package" >&2
  exit 1
fi

mkdir -p "${CONFIG_DIR}" "${STATE_DIR}" "${LOG_DIR}"

export PATH="${CURSOR_AGENT_DIR:+${CURSOR_AGENT_DIR}:}${PATH}"

exec "${JAVA_BIN}" -jar "${JAR_PATH}" \
  --config-dir "${CONFIG_DIR}" \
  --state-dir "${STATE_DIR}" \
  --log-dir "${LOG_DIR}" \
  --agent-command "${AGENT_COMMAND}" \
  --interactive

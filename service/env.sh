#!/usr/bin/env bash
# Shared settings for CursorAgentHelper. Source from runtime/service/*.sh
# (populated by `mvn package`). APP_HOME is the runtime folder.

set -euo pipefail

SERVICE_NAME="${SERVICE_NAME:-cursor-agent-helper}"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_HOME="$(cd "${SCRIPT_DIR}/.." && pwd)"

JAR_PATH="${JAR_PATH:-${APP_HOME}/executable/agent-runner.jar}"
CONFIG_DIR="${CONFIG_DIR:-${APP_HOME}/config}"
STATE_DIR="${STATE_DIR:-${APP_HOME}/state}"
LOG_DIR="${LOG_DIR:-${APP_HOME}/state/log}"
AGENT_COMMAND="${AGENT_COMMAND:-agent}"

if [[ -z "${JAVA_BIN:-}" ]]; then
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
    JAVA_BIN="${JAVA_HOME}/bin/java"
  elif command -v java >/dev/null 2>&1; then
    JAVA_BIN="$(command -v java)"
  else
    JAVA_BIN=""
  fi
fi

# Optional: prepend Cursor agent install dir when present (Linux/macOS layouts vary).
if [[ -z "${CURSOR_AGENT_DIR:-}" ]]; then
  for candidate in \
    "${HOME}/.local/bin" \
    "${HOME}/.cursor-agent" \
    /usr/local/bin
  do
    if [[ -x "${candidate}/agent" || -x "${candidate}/cursor-agent" ]]; then
      CURSOR_AGENT_DIR="${candidate}"
      break
    fi
  done
fi
CURSOR_AGENT_DIR="${CURSOR_AGENT_DIR:-}"

UNIT_NAME="${UNIT_NAME:-cursor-agent-helper.service}"
UNIT_SRC="${UNIT_SRC:-${SCRIPT_DIR}/cursor-agent-helper.service}"
SYSTEMD_USER="${SYSTEMD_USER:-0}"

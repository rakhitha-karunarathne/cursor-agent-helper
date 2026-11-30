#!/usr/bin/env bash
# Minimal stand-in for the Cursor agent CLI used in Docker smoke tests.
# Records argv, writes a pid file under --data-dir, and sleeps until killed.
set -euo pipefail

ARGS_FILE="${MOCK_AGENT_ARGS_FILE:-/tmp/mock-agent-last-args.txt}"
printf '%s\n' "$@" > "${ARGS_FILE}"

DATA_DIR=""
NAME="worker"
prev=""
for arg in "$@"; do
  if [[ "${prev}" == "--data-dir" ]]; then
    DATA_DIR="${arg}"
  elif [[ "${prev}" == "--name" ]]; then
    NAME="${arg}"
  fi
  prev="${arg}"
done

if [[ -n "${DATA_DIR}" ]]; then
  mkdir -p "${DATA_DIR}"
  echo $$ > "${DATA_DIR}/mock-agent.pid"
  echo "mock-agent started name=${NAME} pid=$$" >> "${DATA_DIR}/mock-agent.log"
fi

# Stay alive like a real worker until the supervisor stops us.
while true; do
  sleep 3600
done

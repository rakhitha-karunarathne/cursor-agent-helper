#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=env.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/env.sh"

echo "Stopping systemd unit \"${UNIT_NAME}\" (Java shutdown hook stops all agents)..."

if [[ "${SYSTEMD_USER}" == "1" ]]; then
  systemctl --user stop "${UNIT_NAME}"
else
  if [[ "$(id -u)" -ne 0 ]]; then
    echo "ERROR: system stop requires root (or set SYSTEMD_USER=1)." >&2
    exit 1
  fi
  systemctl stop "${UNIT_NAME}"
fi

echo "Stopped \"${UNIT_NAME}\""

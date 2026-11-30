#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=env.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/env.sh"

echo "Starting systemd unit \"${UNIT_NAME}\"..."

if [[ "${SYSTEMD_USER}" == "1" ]]; then
  systemctl --user start "${UNIT_NAME}"
  systemctl --user --no-pager status "${UNIT_NAME}" || true
else
  if [[ "$(id -u)" -ne 0 ]]; then
    echo "ERROR: system start requires root (or set SYSTEMD_USER=1)." >&2
    exit 1
  fi
  systemctl start "${UNIT_NAME}"
  systemctl --no-pager status "${UNIT_NAME}" || true
fi

echo "Started \"${UNIT_NAME}\""

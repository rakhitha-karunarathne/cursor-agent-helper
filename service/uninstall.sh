#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=env.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/env.sh"

echo "Uninstalling systemd unit \"${UNIT_NAME}\"..."

if [[ "${SYSTEMD_USER}" == "1" ]]; then
  systemctl --user stop "${UNIT_NAME}" 2>/dev/null || true
  systemctl --user disable "${UNIT_NAME}" 2>/dev/null || true
  rm -f "${HOME}/.config/systemd/user/${UNIT_NAME}"
  systemctl --user daemon-reload
else
  if [[ "$(id -u)" -ne 0 ]]; then
    echo "ERROR: system uninstall requires root (or set SYSTEMD_USER=1)." >&2
    exit 1
  fi
  systemctl stop "${UNIT_NAME}" 2>/dev/null || true
  systemctl disable "${UNIT_NAME}" 2>/dev/null || true
  rm -f "/etc/systemd/system/${UNIT_NAME}"
  systemctl daemon-reload
fi

echo "Removed \"${UNIT_NAME}\""

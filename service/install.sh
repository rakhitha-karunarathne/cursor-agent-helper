#!/usr/bin/env bash
set -euo pipefail
# shellcheck source=env.sh
source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/env.sh"

echo "Installing systemd unit \"${UNIT_NAME}\"..."

if [[ -z "${JAVA_BIN}" ]]; then
  echo "ERROR: java not found. Set JAVA_HOME or JAVA_BIN." >&2
  exit 1
fi
if [[ ! -f "${JAR_PATH}" ]]; then
  echo "ERROR: jar not found: ${JAR_PATH}" >&2
  echo "Build first: mvn -q package" >&2
  exit 1
fi
if [[ ! -f "${UNIT_SRC}" ]]; then
  echo "ERROR: unit template not found: ${UNIT_SRC}" >&2
  exit 1
fi

mkdir -p "${CONFIG_DIR}" "${STATE_DIR}" "${LOG_DIR}"

ENV_FILE="${APP_HOME}/service/env.file"
cat > "${ENV_FILE}" <<EOF
JAVA_BIN=${JAVA_BIN}
JAR_PATH=${JAR_PATH}
CONFIG_DIR=${CONFIG_DIR}
STATE_DIR=${STATE_DIR}
LOG_DIR=${LOG_DIR}
AGENT_COMMAND=${AGENT_COMMAND}
PATH=${CURSOR_AGENT_DIR:+${CURSOR_AGENT_DIR}:}/usr/local/bin:/usr/bin:/bin
EOF

# Render unit with absolute paths from this runtime.
RENDERED="$(mktemp)"
sed \
  -e "s|@APP_HOME@|${APP_HOME}|g" \
  -e "s|@JAVA_BIN@|${JAVA_BIN}|g" \
  -e "s|@JAR_PATH@|${JAR_PATH}|g" \
  -e "s|@CONFIG_DIR@|${CONFIG_DIR}|g" \
  -e "s|@STATE_DIR@|${STATE_DIR}|g" \
  -e "s|@LOG_DIR@|${LOG_DIR}|g" \
  -e "s|@AGENT_COMMAND@|${AGENT_COMMAND}|g" \
  -e "s|@ENV_FILE@|${ENV_FILE}|g" \
  "${UNIT_SRC}" > "${RENDERED}"

if [[ "${SYSTEMD_USER}" == "1" ]]; then
  UNIT_DIR="${HOME}/.config/systemd/user"
  mkdir -p "${UNIT_DIR}"
  cp "${RENDERED}" "${UNIT_DIR}/${UNIT_NAME}"
  systemctl --user daemon-reload
  systemctl --user enable "${UNIT_NAME}"
  echo "Installed user unit: ${UNIT_DIR}/${UNIT_NAME}"
  echo "Start with: SYSTEMD_USER=1 $(dirname "${BASH_SOURCE[0]}")/start.sh"
else
  if [[ "$(id -u)" -ne 0 ]]; then
    echo "ERROR: system install requires root (or set SYSTEMD_USER=1)." >&2
    rm -f "${RENDERED}"
    exit 1
  fi
  cp "${RENDERED}" "/etc/systemd/system/${UNIT_NAME}"
  systemctl daemon-reload
  systemctl enable "${UNIT_NAME}"
  echo "Installed system unit: /etc/systemd/system/${UNIT_NAME}"
  echo "Start with: $(dirname "${BASH_SOURCE[0]}")/start.sh"
fi

rm -f "${RENDERED}"
echo "  Java:   ${JAVA_BIN}"
echo "  Jar:    ${JAR_PATH}"
echo "  Config: ${CONFIG_DIR}"
echo "  State:  ${STATE_DIR}"
echo "  Env:    ${ENV_FILE}"

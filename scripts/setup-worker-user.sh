#!/usr/bin/env bash
# Create the shared worker OS principal for ADR-016 isolation on a Linux host.
# Run as root. Default username: agentworker.
set -euo pipefail

USER_NAME="${1:-agentworker}"
RUNTIME_ROOT="${2:-}"

if [[ "$(id -u)" -ne 0 ]]; then
  echo "Run as root (needed for useradd/chown)." >&2
  exit 1
fi

if ! id -u "$USER_NAME" >/dev/null 2>&1; then
  useradd --system --create-home --home-dir "/home/${USER_NAME}" --shell /usr/sbin/nologin "$USER_NAME"
  echo "Created user ${USER_NAME}"
else
  echo "User ${USER_NAME} already exists"
fi

if [[ -n "$RUNTIME_ROOT" ]]; then
  RUNTIME_ROOT="$(cd "$RUNTIME_ROOT" && pwd)"
  mkdir -p "${RUNTIME_ROOT}/checkout" "${RUNTIME_ROOT}/state" "${RUNTIME_ROOT}/config"
  # Helper (root or service account) keeps ownership of runtime roots; per-worker
  # homes are chowned on each start by the helper when WORKER_OS_USER is set.
  chmod 755 "${RUNTIME_ROOT}" "${RUNTIME_ROOT}/checkout" "${RUNTIME_ROOT}/state" "${RUNTIME_ROOT}/config" || true
  echo "Prepared runtime dirs under ${RUNTIME_ROOT}"
fi

if ! command -v runuser >/dev/null 2>&1 && [[ ! -x /usr/sbin/runuser ]]; then
  echo "Warning: runuser not found — install util-linux before enabling WORKER_OS_USER." >&2
fi

cat <<EOF
Next:
  export WORKER_OS_USER=${USER_NAME}
  # or: java -jar … --worker-os-user ${USER_NAME}
  # Helper process must be able to chown and runuser (typically root / CAP_SETUID).
  # Windows: isolation not supported yet — leave WORKER_OS_USER unset.
EOF

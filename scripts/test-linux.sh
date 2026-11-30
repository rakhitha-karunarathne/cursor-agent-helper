#!/usr/bin/env bash
# Build the Linux test image and run unit + linux-docker smoke tests inside it.
# From Windows: Git Bash or PowerShell with Docker Desktop on PATH.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IMAGE="${IMAGE:-cursor-agent-helper-test:local}"

if ! command -v docker >/dev/null 2>&1; then
  echo "ERROR: docker not found on PATH." >&2
  echo "Add Docker Desktop resources\\bin to PATH, then re-run." >&2
  exit 1
fi

# Git Bash path /d/dev/... → Docker Desktop volume D:/dev/...
to_docker_path() {
  local p="$1"
  if [[ "${p}" =~ ^/([a-zA-Z])/(.*)$ ]]; then
    local drive
    drive="$(echo "${BASH_REMATCH[1]}" | tr '[:lower:]' '[:upper:]')"
    echo "${drive}:/${BASH_REMATCH[2]}"
  else
    echo "${p}"
  fi
}

MOUNT_ROOT="$(to_docker_path "${ROOT}")"

echo "==> Building ${IMAGE}"
docker build -f "$(to_docker_path "${ROOT}/docker/Dockerfile")" -t "${IMAGE}" "${MOUNT_ROOT}"

echo "==> Running mvn test (with RUN_LINUX_SMOKE=1) inside container"
# MSYS_NO_PATHCONV: Git Bash must not rewrite /workspace to a Windows path.
MSYS_NO_PATHCONV=1 docker run --rm \
  -e RUN_LINUX_SMOKE=1 \
  -v "${MOUNT_ROOT}:/workspace" \
  -w /workspace \
  "${IMAGE}" \
  bash -lc 'sed -i "s/\r$//" docker/mock-agent.sh 2>/dev/null || true; mvn -q test'

echo "==> Linux tests passed"

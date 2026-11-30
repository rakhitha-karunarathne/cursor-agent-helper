#!/usr/bin/env bash
# Smoke-test Docker image GitHub tooling (git + gh + entrypoint without secrets).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
IMAGE="${IMAGE:-cursor-agent-helper-test:local}"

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

if ! command -v docker >/dev/null 2>&1; then
  echo "ERROR: docker not found on PATH." >&2
  exit 1
fi

MOUNT_ROOT="$(to_docker_path "${ROOT}")"

echo "==> Building ${IMAGE}"
docker build -f "$(to_docker_path "${ROOT}/docker/Dockerfile")" -t "${IMAGE}" "${MOUNT_ROOT}"

echo "==> Assert git and gh exist"
docker run --rm --entrypoint bash "${IMAGE}" -lc 'command -v git && git --version && command -v gh && gh --version'

echo "==> Entrypoint with no token leaves git usable"
docker run --rm --entrypoint /usr/local/bin/entrypoint-git.sh "${IMAGE}" \
  bash -lc 'git config --global --get credential.helper >/dev/null 2>&1 && exit 1 || git --version'

echo "==> Entrypoint with GH_TOKEN installs credential helper"
docker run --rm -e GH_TOKEN=dummy-not-a-real-token --entrypoint /usr/local/bin/entrypoint-git.sh "${IMAGE}" \
  bash -lc 'test -x /usr/local/bin/git-credential-github-token && git config --global --get credential.helper | grep -q git-credential-github-token'

echo "==> Docker git tooling smoke passed"

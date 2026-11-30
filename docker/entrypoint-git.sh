#!/usr/bin/env bash
# Wire GitHub HTTPS token and/or SSH mounts, then exec the container CMD.
set -euo pipefail

TOKEN="${GH_TOKEN:-${GITHUB_TOKEN:-}}"

if [[ -n "${TOKEN}" ]]; then
  export GH_TOKEN="${TOKEN}"
  export GITHUB_TOKEN="${TOKEN}"

  umask 077

  # Explicit helper so https://github.com remotes work non-interactively.
  cat > /usr/local/bin/git-credential-github-token <<'HELPER'
#!/usr/bin/env bash
# Git credential helper: supplies GH_TOKEN / GITHUB_TOKEN for github.com hosts.
set -euo pipefail
token="${GH_TOKEN:-${GITHUB_TOKEN:-}}"
if [[ -z "${token}" ]]; then
  exit 0
fi
op="${1:-}"
if [[ "${op}" != "get" ]]; then
  exit 0
fi
protocol=""
host=""
while IFS= read -r line; do
  [[ -z "${line}" ]] && break
  case "${line}" in
    protocol=*) protocol="${line#protocol=}" ;;
    host=*) host="${line#host=}" ;;
  esac
done
if [[ "${protocol}" == "https" && ( "${host}" == "github.com" || "${host}" == "gist.github.com" ) ]]; then
  echo "username=x-access-token"
  echo "password=${token}"
fi
HELPER
  chmod 700 /usr/local/bin/git-credential-github-token
  git config --global credential.helper /usr/local/bin/git-credential-github-token

  # Also drop .netrc for tools that prefer it (curl, some git builds).
  cat > /root/.netrc <<EOF
machine github.com
login x-access-token
password ${TOKEN}
machine gist.github.com
login x-access-token
password ${TOKEN}
EOF
  chmod 600 /root/.netrc
fi

if [[ -n "${GIT_AUTHOR_NAME:-}" ]]; then
  git config --global user.name "${GIT_AUTHOR_NAME}"
fi
if [[ -n "${GIT_AUTHOR_EMAIL:-}" ]]; then
  git config --global user.email "${GIT_AUTHOR_EMAIL}"
fi
if [[ -n "${GIT_COMMITTER_NAME:-}" ]]; then
  git config --global user.name "${GIT_COMMITTER_NAME}"
fi
if [[ -n "${GIT_COMMITTER_EMAIL:-}" ]]; then
  git config --global user.email "${GIT_COMMITTER_EMAIL}"
fi

# SSH: host mounts keys at /root/.ssh (or /home/agent/.ssh).
for ssh_dir in /root/.ssh /home/agent/.ssh; do
  if [[ -d "${ssh_dir}" ]]; then
    chmod 700 "${ssh_dir}" 2>/dev/null || true
    find "${ssh_dir}" -type f \( -name 'id_*' -o -name '*.pem' \) ! -name '*.pub' \
      -exec chmod 600 {} \; 2>/dev/null || true
    if [[ ! -f "${ssh_dir}/known_hosts" ]] || [[ ! -s "${ssh_dir}/known_hosts" ]]; then
      ssh-keyscan -t rsa,ecdsa,ed25519 github.com >> "${ssh_dir}/known_hosts" 2>/dev/null || true
      chmod 644 "${ssh_dir}/known_hosts" 2>/dev/null || true
    fi
    # Remote Docker via DOCKER_HOST=ssh://user@host[:port] (no-op if mount is :ro — put host in known_hosts first)
    if [[ "${DOCKER_HOST:-}" == ssh://* ]]; then
      _dh="${DOCKER_HOST#ssh://}"
      _dh="${_dh#*@}"
      _port=""
      if [[ "${_dh}" == *:* ]]; then
        _port="${_dh##*:}"
        _dh="${_dh%%:*}"
      fi
      if [[ -n "${_dh}" ]]; then
        if [[ -n "${_port}" ]]; then
          ssh-keyscan -p "${_port}" -t rsa,ecdsa,ed25519 "${_dh}" >> "${ssh_dir}/known_hosts" 2>/dev/null || true
        else
          ssh-keyscan -t rsa,ecdsa,ed25519 "${_dh}" >> "${ssh_dir}/known_hosts" 2>/dev/null || true
        fi
        chmod 644 "${ssh_dir}/known_hosts" 2>/dev/null || true
      fi
    fi
  fi
done

exec "$@"

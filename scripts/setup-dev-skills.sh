#!/usr/bin/env bash
# Restore Cursor agent skills declared in skills-lock.json into .agents/skills/.
# Safe to re-run. Requires Node.js 22.20+ (for npx skills) and network access.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "${ROOT}"

if [[ ! -f skills-lock.json ]]; then
  echo "ERROR: skills-lock.json missing at repo root." >&2
  exit 1
fi

if ! command -v npx >/dev/null 2>&1; then
  echo "ERROR: npx not found. Install Node.js 22.20+ and retry." >&2
  exit 1
fi

echo "==> Restoring project skills from skills-lock.json (agent: cursor)"
npx --yes skills@1.9.1 experimental_install -a cursor --frozen-lockfile

echo "==> Done. Skills are under .agents/skills/ (gitignored)."
echo "    Optional next step in Cursor: ask BMad to run setup if _bmad/ needs refresh."
echo "    Retention: never delete _bmad-output/ or UI mockups under it; this script does not touch them."

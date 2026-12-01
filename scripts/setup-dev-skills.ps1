# Restore Cursor agent skills declared in skills-lock.json into .agents/skills/.
# Safe to re-run. Requires Node.js 22.20+ (for npx skills) and network access.
$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $PSScriptRoot
Set-Location $Root

if (-not (Test-Path "skills-lock.json")) {
    Write-Error "skills-lock.json missing at repo root."
}

if (-not (Get-Command npx -ErrorAction SilentlyContinue)) {
    Write-Error "npx not found. Install Node.js 22.20+ and retry."
}

Write-Host "==> Restoring project skills from skills-lock.json (agent: cursor)"
npx --yes skills@1.9.1 experimental_install -a cursor --frozen-lockfile
if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

Write-Host "==> Done. Skills are under .agents/skills/ (gitignored)."
Write-Host "    Optional next step in Cursor: ask BMad to run setup if _bmad/ needs refresh."
Write-Host "    Retention: never delete _bmad-output/ or UI mockups under it; this script does not touch them."

# Development environment setup

AI- and human-readable bootstrap for working on this repository in Cursor (or another skills-aware IDE).

## Goal

Restore the project’s declared agent skills from `skills-lock.json` without committing skill trees. After setup, `.agents/skills/` exists locally and is gitignored.

## Prerequisites

| Tool | Why |
|------|-----|
| **JDK 21+** and **Maven 3.9+** | Build and test the Java supervisor |
| **Git** | Clone, PR workflow |
| **Node.js 22.20+** (`npx` on PATH) | Skills CLI restore |
| **Network** | First restore downloads pinned skill commits |
| **Cursor** (recommended) | Loads skills from `.agents/skills/` |

Docker is optional (Linux smoke / Compose); see [USAGE.md](./USAGE.md).

## One-shot skill restore (required for agent workflows)

From the repo root:

**Windows (PowerShell)**

```powershell
.\scripts\setup-dev-skills.ps1
```

**Linux / macOS / Git Bash**

```bash
bash scripts/setup-dev-skills.sh
```

**Equivalent command** (what the scripts run):

```bash
npx --yes skills@1.9.1 experimental_install -a cursor --frozen-lockfile
```

`--frozen-lockfile` installs exactly what `skills-lock.json` pins (source + commit + hash). Do not edit skill files under `.agents/skills/` expecting them to stay in git — they are derived.

### AI agent instructions

When the user asks to set up the development environment, or when required skills are missing under `.agents/skills/`:

1. Confirm `skills-lock.json` exists at the repo root.
2. Run `scripts/setup-dev-skills.ps1` on Windows PowerShell, or `bash scripts/setup-dev-skills.sh` otherwise.
3. If `npx` is missing, tell the user to install Node.js 22.20+; do not invent skill file contents.
4. After a successful restore, optional: if the user wants BMAD project config refreshed, have them ask **BMad** to run setup (writes/updates `_bmad/`; do not delete `_bmad/custom/` answers).
5. Then verify the product build with `mvn test` (and `bash scripts/test-linux.sh` when changing fleet/admin/isolation).

## Build and verify the product

```bash
mvn test
mvn package
```

Day-to-day run/service/Compose: [USAGE.md](./USAGE.md). Project agent rules: [AGENTS.md](../AGENTS.md).

## Changing which skills the repo wants

1. Add/remove/update with the skills CLI, for example:
   - `npx skills add <source> -s <skill-name> -a cursor -y`
   - `npx skills remove <skill-name> -y`
   - `npx skills update -p -y`
2. Commit the updated **`skills-lock.json` only** (not `.agents/skills/`).
3. Teammates (or a clean checkout) re-run `scripts/setup-dev-skills.*`.

## Layout reminder

| Path | In git? | Role |
|------|---------|------|
| `skills-lock.json` | Yes | Manifest of skills + pinned commits |
| `.agents/skills/` | No | Local restore target (regenerable from lockfile) |
| `_bmad/config.toml`, `_bmad/scripts/`, `_bmad/method/` | Yes | Project BMAD config/scripts |
| `_bmad/custom/*.user.toml` | No | Personal BMAD answers (local only) |
| `_bmad/render/*` (except `.gitignore`) | No | Skill-render cache (regenerable) |
| `_bmad-output/` | Yes | Planning/UX/design artifacts — **never gitignore or delete**; archive only under `_bmad-output/.archive/` with explicit ask |
| `_bmad-output/**/mockups/` | Yes | Rendered UI mockups — same retention rule; not the same as `_bmad/render/` |

Root `.gitignore` carries explicit `!/_bmad-output/**` keep rules so these trees stay tracked even if someone adds a broad ignore later. Skill restore (`setup-dev-skills.*`) and BMAD setup must not remove `_bmad-output/` or mockups.

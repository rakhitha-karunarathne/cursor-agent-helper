<!-- bmad:context -->
<!-- Verified 2026-11-30 against 87fcab3. Managed by bmad-project-context; edits inside this block are replaced on refresh. Keep anything you want preserved outside the markers. -->

## agent_runner

Cursor Agent Helper — Java 21/Maven supervisor for Cursor My Machines workers (Windows, Linux, Docker). The runtime supervisor and fleet admin console (HTTP UI/API on `:7400`) are shipped; prefer small admin/fleet follow-ups over drive-by supervisor refactors. Planning and deeper docs live in `docs/` (start at `docs/index.md`).

## Policy

- Never push to main; open a PR instead.
- Treat `src/main/java` supervisor behavior as settled unless the task explicitly changes runtime lifecycle; prefer admin/fleet work over drive-by supervisor refactors.
- Follow existing package and naming patterns in `com.agentrunner`; keep diffs small and focused.
- Never commit secrets (`docker/.env`, API keys, tokens). Do not write secrets into `runtime/state/`.
- Before architecture or ops changes, read the relevant file under `docs/` (`USAGE`, `ARCHITECTURE`, `DECISIONS`, `DESIGN`, `FLEET-WORKFLOWS`, `FLEET-UI`).
- Never delete `_bmad-output/` content or rendered UI mockups (e.g. `_bmad-output/**/mockups/`). Keep them in git; do not gitignore them (root `.gitignore` has keep rules). Prefer updating in place; archive only under `_bmad-output/.archive/` when the user explicitly asks. Do not remove these trees during BMAD setup, skill restore, doc consolidation, or "cleanup". `_bmad/render/` skill-render cache is regenerable and may stay ignored.

## Where things are

- Supervisor code: `src/main/java/com/agentrunner/`
- Ops runtime root (after `mvn package`): `runtime/` — workspace notes in `runtime/AGENTS.md`
- Fleet admin contract: `docs/FLEET-WORKFLOWS.md`, `docs/FLEET-UI.md`
- Docker: `docker/`; service script sources: `service/`

## Running and verifying

- Need JDK 21+ and Maven 3.9+.
- Iterate with `mvn test`; ship with `mvn package` (publishes into `runtime/`).
- Linux OS tests: `bash scripts/test-linux.sh` (Docker); bare `mvn test` on Windows skips Linux smoke unless `RUN_LINUX_SMOKE=1`.
- Fleet/admin and isolation changes: verify with local Docker (`scripts/test-linux.sh` and/or Compose), not Windows-only tests.
- Day-to-day run/service/Compose steps: follow `docs/USAGE.md` rather than inventing flags.

## Conventions that differ from defaults

- Operators use published `runtime/service` and `runtime/executable` after `mvn package`; edit sources under `service/` and `src/`, not gitignored published copies.
- Fleet admin is UI/API only over JSON config + git under `runtime/` — never kill OS processes to stop workers; delete trees only under `runtime/checkout/` when `work_directory` is under checkout. No Ask admin agent; no fleet-manager meta-agent.


<!-- /bmad:context -->

## Local agent skills

Restore packs pinned in `skills-lock.json` with `scripts/setup-dev-skills.ps1` (Windows) or `bash scripts/setup-dev-skills.sh`. Do not commit `.agents/skills/`. Details: `docs/DEV-SETUP.md`.

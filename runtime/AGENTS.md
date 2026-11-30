# runtime workspace

This folder is the CursorAgentHelper runtime root for **worker** agents.

- **Service scripts:** `service/` (`install` / `start` / `stop` / `run` — `.cmd` on Windows, `.sh` on Linux after `mvn package`)
- **Worker configs:** `config/workers/*.json` (one worker per file)
- **Other config:** files under `config/` root are fine; they are not treated as workers
- **Admin auth:** `admin/admin-auth.json` (console credentials; not under `state/`)
- **Checkouts:** `checkout/<name>/`

Fleet **admin** is the web UI / HTTP API (see repo `docs/FLEET-WORKFLOWS.md` and `docs/FLEET-UI.md`). Do not run a fleet-manager meta-agent here.

## Design docs

Repo-level documentation:

- `../docs/ARCHITECTURE.md`
- `../docs/DECISIONS.md`
- `../docs/DESIGN.md`
- `../docs/FLEET-WORKFLOWS.md`
- `../docs/FLEET-UI.md`
- `../docs/USAGE.md`

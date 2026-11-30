# runtime workspace

This folder is the CursorAgentHelper runtime root.

- **Service scripts:** `service/` (`install` / `start` / `stop` / `run` — `.cmd` on Windows, `.sh` on Linux after `mvn package`)
- **Worker configs:** `config/*.json`
- **Checkouts:** `checkout/<name>/`
- **Fleet manager skill:** `.agents/skills/fleet-manager/SKILL.md`

When acting as the fleet-manager worker, follow the `fleet-manager` skill for
checkout, create/enable/disable/delete agents, and safe checkout deletion.

## Design docs

Repo-level documentation (read-only for this worker unless asked to update docs):

- `../docs/ARCHITECTURE.md`
- `../docs/DECISIONS.md`
- `../docs/DESIGN.md`
- `../docs/FLEET-MANAGER.md`
- `../docs/USAGE.md`

# runtime workspace

This folder is the CursorAgentHelper runtime root.

- **Service scripts:** `service\` (run `install.cmd` / `start.cmd` / `stop.cmd` from here after `mvn package`)
- **Worker configs:** `config\*.json`
- **Checkouts:** `checkout\<name>\`
- **Fleet manager skill:** `.agents/skills/fleet-manager/SKILL.md`

When acting as the fleet-manager worker, follow the `fleet-manager` skill for
checkout, create/enable/disable/delete agents, and safe checkout deletion.

## Design docs (BMAD)

Repo-level documentation (read-only for this worker unless asked to update docs):

- `../_bmad-output/project-knowledge/` — architecture, ops, source tree
- `../_bmad-output/design/` — narrative, ADRs, fleet-manager contract

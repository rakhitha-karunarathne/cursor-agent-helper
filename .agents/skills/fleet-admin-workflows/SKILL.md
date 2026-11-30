---
name: fleet-admin-workflows
description: >
  Implement or extend fleet admin HTTP APIs and the Agents web UI using the
  shared fleet workflow contract. Use when building /api/agents or fleet
  console UX. Do not add Ask/prompt admin or a fleet-manager meta-agent.
---

# Fleet admin workflows

When implementing or changing **admin fleet APIs** or the **Agents UI**, follow
the canonical docs — do not invent parallel operations or a second mutation model.

## Read first

| Doc | Role |
|-----|------|
| `docs/FLEET-WORKFLOWS.md` | Workflow IDs, file/git steps, HTTP |
| `docs/FLEET-UI.md` | Screens, controls, control→API map |
| `docs/FLEET-MANAGER.md` | Retired meta-agent (do not revive) |
| `docs/DECISIONS.md` ADR-015–017 | UI-only admin; worker principal; per-worker logs |

## Product shape

- **Only front:** authenticated admin HTTP + Agents UI (`/api/agents*`, including logs).
- **Agents = workers only** (checkout / work-directory workers).
- **Out of scope:** Ask / `POST /api/prompt`, fleet-manager meta-agent.

## Rules for implementers

- **No database** — configuration and status are JSON files under `runtime/`
  (`config/workers/*.json`, `state/**`) plus git checkouts.
- Mutation path is file/git under `runtime/` only; never kill OS processes for
  fleet control.
- Never return `api_key` values; expose `hasApiKey` only.
- Name is immutable in MVP; edit fields are `enabled`, `work_directory`, `api_key`, `connect_workspace`.
- Per-worker state home: `runtime/state/<name>/` (`worker.json`, `data/`,
  `out.log`, `err.log`); UI uses `fleet.logs` / `GET /api/agents/{name}/logs`
  (sandbox under that home only).
- Plan worker OS user ≠ helper (ADR-016); helper retains read/rotate on all homes.
- Match UI controls to the map in `docs/FLEET-UI.md`.
- **Verify in local Docker:** `bash scripts/test-linux.sh` after code changes;
  exercise the console with `docker compose -f docker/docker-compose.yml up --build`
  when HTTP/UI is involved. Do not ship on Windows-only `mvn test` alone.

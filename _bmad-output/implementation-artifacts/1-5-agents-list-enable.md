# Story 1.5: Agents list + enable toggle

Status: done

## Story

As an operator,
I want to list workers and toggle enabled from the Agents page,
so that I can see fleet status and start/stop workers via config reconcile without killing OS processes.

## Acceptance Criteria

1. **Given** a valid admin JWT (gates cleared), **when** `GET /api/agents`, **then** response is `{ "agents": [ { name, workDirectory, enabled, running, hasApiKey } ] }` with **no** `api_key` values.
2. **Given** Agents UI `/`, **when** loaded, **then** table shows Name, Enabled, Running, Work directory (truncated + title), API key Yes/No, Actions placeholders as needed.
3. **Given** enable toggle, **when** flipped, **then** `PATCH /api/agents/{name}` with `{ "enabled": true|false }` updates `runtime/config/<name>.json`; helper reconcile starts/stops within existing debounce — **no** process kill from admin code.
4. **Given** empty config dir, **when** UI loads, **then** “No workers yet.” + **Add agent** control (link/button; create form may wait for 1.6).
5. **Given** unauthenticated request, **when** calling agents API, **then** `401`.
6. Auto-refresh ~5s while tab visible (or Refresh button minimum).
7. Tests: list shape, hasApiKey bool, PATCH enabled, path isolation of config dir.

## Tasks / Subtasks

- [x] Implement `fleet.list` service over `config/*.json` + `state/index.json` running join (AC: #1)
- [x] Implement partial `fleet.edit` for `enabled` (AC: #3)
- [x] HTTP routes + JWT gate (AC: #1, #5)
- [x] Agents table UI per FLEET-UI / mockup (AC: #2, #4, #6)
- [x] Tests (AC: #7)

## Dev Notes

- Canonical steps: [Source: docs/FLEET-WORKFLOWS.md] `fleet.list`, `fleet.edit`
- UI map: [Source: docs/FLEET-UI.md] Agents home
- Workers only — ignore/do not special-case fleet-manager.
- Use existing `ConfigLoader` / `WorkerConfig` / `StateStore` read paths; do not invent a DB.
- `running` from state index when present.

### Project Structure Notes

- Depends on 1.2 (JWT); ideally 1.3 gates so UI isn’t usable with defaults
- Prefer `com.agentrunner.admin` fleet service types
- Do not kill processes — file mutation only

### References

- [Source: docs/FLEET-WORKFLOWS.md] — list/edit
- [Source: docs/FLEET-UI.md] — Agents table
- [Source: .agents/skills/fleet-admin-workflows/SKILL.md]
- [Source: docs/DECISIONS.md] ADR-015

## Dev Agent Record

### Agent Model Used

Composer

### Debug Log References

None.

### Completion Notes List

- `FleetService` lists `config/*.json` joined with `StateStore` (`running` when status is `running`); `hasApiKey` from non-empty config `api_key` only — never echoed
- Partial `fleet.edit`: `PATCH /api/agents/{name}` with `{enabled}` only; atomic config rewrite; no process kills
- `AdminHttpServer.start` now takes `configDir`; App passes both dirs
- Agents UI: table + enable toggle, Refresh, 5s auto-refresh while Agents view visible, empty state + Add agent placeholder for 1.6
- Tests: list shape, hasApiKey, PATCH enabled, 401 without JWT, TempDir config isolation

### File List

- `src/main/java/com/agentrunner/admin/FleetService.java`
- `src/main/java/com/agentrunner/admin/AdminApi.java`
- `src/main/java/com/agentrunner/admin/AdminHttpServer.java`
- `src/main/java/com/agentrunner/App.java`
- `src/main/resources/web/index.html`
- `src/main/resources/web/app.js`
- `src/main/resources/web/app.css`
- `src/test/java/com/agentrunner/admin/FleetAgentsApiTest.java`
- `src/test/java/com/agentrunner/admin/AdminAuthApiTest.java`
- `src/test/java/com/agentrunner/admin/AdminHttpServerTest.java`
- `src/test/java/com/agentrunner/admin/TotpGatesTest.java`
- `src/test/java/com/agentrunner/admin/AccountTotpDevicesTest.java`
- `_bmad-output/implementation-artifacts/1-5-agents-list-enable.md`
- `_bmad-output/implementation-artifacts/sprint-status.yaml`

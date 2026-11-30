# Story 1.5: Agents list + enable toggle

Status: ready-for-dev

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

- [ ] Implement `fleet.list` service over `config/*.json` + `state/index.json` running join (AC: #1)
- [ ] Implement partial `fleet.edit` for `enabled` (AC: #3)
- [ ] HTTP routes + JWT gate (AC: #1, #5)
- [ ] Agents table UI per FLEET-UI / mockup (AC: #2, #4, #6)
- [ ] Tests (AC: #7)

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

### Debug Log References

### Completion Notes List

### File List

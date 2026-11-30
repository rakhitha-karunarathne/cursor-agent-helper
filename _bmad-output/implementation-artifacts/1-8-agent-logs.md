# Story 1.8: Agent logs viewer (`fleet.logs`)

Status: done

## Story

As an operator,
I want to view a worker’s stdout/stderr tail in the console,
so that I can debug workers without direct filesystem access or cross-reading other workers’ logs.

## Acceptance Criteria

1. **Given** valid JWT, **when** `GET /api/agents/{name}/logs?stream=out|err&tail=…`, **then** response includes a tail of `runtime/state/<name>/out.log` or `err.log` (ADR-017 layout).
2. **Given** path tricks (`..`, absolute escapes), **when** requested, **then** `400`/`404` — never read outside `state/<sanitized-name>/`.
3. **Given** missing log file, **when** requested, **then** empty content or documented `404` (pick one; test it).
4. **Given** Logs UI, **when** opened from row action, **then** stdout/stderr toggle, Refresh, monospace tail, Back to Agents.
5. Helper account reads logs; UI never reads host FS directly.
6. Tests: sandbox escape attempts, out vs err, tail limit cap.

## Tasks / Subtasks

- [x] Implement `fleet.logs` reader using `WorkerLayout` paths (AC: #1–3, #5)
- [x] HTTP route (AC: #1–2)
- [x] Logs UI per mockup (AC: #4)
- [x] Tests (AC: #6)

## Dev Notes

- [Source: docs/FLEET-WORKFLOWS.md] fleet.logs
- [Source: docs/DECISIONS.md] ADR-017
- Existing `WorkerLayout` / log rotation — reuse; do not revive shared `state/log/` as the primary path.
- Legacy paths may still exist; prefer new layout, fall back only if product already supports legacy reads elsewhere.

### Project Structure Notes

- Depends on 1.5
- Touch log read only; do not change rotator policy unless required for path correctness

### References

- [Source: docs/FLEET-UI.md] — Logs
- [Source: src/main/java/com/agentrunner/WorkerLayout.java]
- [Source: _bmad-output/ux-quick-fleet-admin/mockups/console.html] — logs screen

## Dev Agent Record

### Agent Model Used

Composer

### Debug Log References

None.

### Completion Notes List

- `FleetService.readLogs`: `WorkerLayout.activeLog` + `requireInsideHome`; home must be a direct child of state root (rejects `..` escape); missing file → empty `content`
- Default tail 500, hard cap 5000; response `{ name, stream, path, content, tail }`
- `GET /api/agents/{name}/logs?stream=out|err&tail=…` → 400 on invalid stream / path escape
- Logs UI: stdout/stderr toggle, Refresh, monospace dark tail, Back to Agents; UI calls API only
- Tests: sandbox escape (`..`), out vs err isolation from sibling, tail cap, missing file empty content

### File List

- `src/main/java/com/agentrunner/admin/FleetService.java`
- `src/main/java/com/agentrunner/admin/AdminApi.java`
- `src/main/resources/web/index.html`
- `src/main/resources/web/app.js`
- `src/main/resources/web/app.css`
- `src/test/java/com/agentrunner/admin/FleetAgentsApiTest.java`
- `_bmad-output/implementation-artifacts/1-8-agent-logs.md`
- `_bmad-output/implementation-artifacts/sprint-status.yaml`

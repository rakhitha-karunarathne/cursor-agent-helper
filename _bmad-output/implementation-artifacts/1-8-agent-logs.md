# Story 1.8: Agent logs viewer (`fleet.logs`)

Status: ready-for-dev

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

- [ ] Implement `fleet.logs` reader using `WorkerLayout` paths (AC: #1–3, #5)
- [ ] HTTP route (AC: #1–2)
- [ ] Logs UI per mockup (AC: #4)
- [ ] Tests (AC: #6)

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

### Debug Log References

### Completion Notes List

### File List

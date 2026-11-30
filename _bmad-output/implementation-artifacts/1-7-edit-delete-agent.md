# Story 1.7: Edit + delete agent

Status: ready-for-dev

## Story

As an operator,
I want to edit worker fields and delete workers (optionally deleting checkout),
so that I can maintain the fleet without renaming in place or killing processes from the UI.

## Acceptance Criteria

1. **Given** existing agent, **when** `PATCH /api/agents/{name}` with allowed fields only (`enabled`, `workDirectory`/`work_directory`, `apiKey`/`api_key`), **then** config updates; unknown fields / rename rejected.
2. **Given** empty `apiKey` on PATCH, **when** applied, **then** existing key unchanged; response uses `hasApiKey` never the secret.
3. **Given** work directory change while enabled, **when** saved, **then** UI warns “Worker will restart if enabled.”; helper existing reconcile restarts — admin does not kill PIDs.
4. **Given** `DELETE /api/agents/{name}?deleteCheckout=false`, **when** called, **then** config disabled then removed; checkout left unless `deleteCheckout=true`.
5. **Given** `deleteCheckout=true`, **when** `work_directory` is under `runtime/checkout/`, **then** that tree may be deleted; **otherwise** refuse with clear error.
6. Edit UI: name read-only; Enabled; Work directory; API key placeholder “Unchanged”.
7. Delete UI: confirm modal; checkbox **Also delete local checkout** off by default; enable checkbox only when path under checkout.
8. Tests: patch fields, refuse rename, delete sandbox refuse outside checkout, hasApiKey.

## Tasks / Subtasks

- [ ] Complete `fleet.edit` beyond enabled-only (AC: #1–3)
- [ ] Implement `fleet.delete` (AC: #4–5)
- [ ] Edit + Delete UI (AC: #6–7)
- [ ] Tests (AC: #8)

## Dev Notes

- [Source: docs/FLEET-WORKFLOWS.md] edit/delete preconditions and steps
- [Source: docs/FLEET-UI.md] Edit / Delete sections
- [Source: docs/DESIGN.md] least privilege for deletion
- Name immutable — rename = delete + create.

### Project Structure Notes

- Depends on 1.5
- Reuse create path helpers for resolving checkout root

### References

- [Source: docs/FLEET-WORKFLOWS.md] — fleet.edit, fleet.delete
- [Source: docs/DECISIONS.md] ADR-015

## Dev Agent Record

### Agent Model Used

### Debug Log References

### Completion Notes List

### File List

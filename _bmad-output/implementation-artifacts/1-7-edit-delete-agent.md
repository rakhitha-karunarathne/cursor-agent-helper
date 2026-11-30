# Story 1.7: Edit + delete agent

Status: done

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

- [x] Complete `fleet.edit` beyond enabled-only (AC: #1–3)
- [x] Implement `fleet.delete` (AC: #4–5)
- [x] Edit + Delete UI (AC: #6–7)
- [x] Tests (AC: #8)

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

Composer

### Debug Log References

None.

### Completion Notes List

- `FleetService.editAgent`: patch enabled / work_directory / api_key; blank apiKey leaves stored key; response `{ name, workDirectory, enabled, hasApiKey }` never echoes secret
- `FleetService.deleteAgent`: sandbox-check checkout delete first, then disable + remove config; optional recursive delete only under checkout root
- `PATCH /api/agents/{name}` accepts camel/snake aliases; refuses `name` (rename) and unknown fields
- `DELETE /api/agents/{name}?deleteCheckout=false|true` → `{ name, configRemoved, checkoutDeleted }`
- Edit modal: name read-only, restart warning, API key placeholder “Unchanged”
- Delete modal: checkout checkbox enabled only when `canDeleteCheckout` from list
- Tests: patch fields + empty key + rename/unknown refuse; delete sandbox refuse outside checkout; hasApiKey

### File List

- `src/main/java/com/agentrunner/admin/FleetService.java`
- `src/main/java/com/agentrunner/admin/AdminApi.java`
- `src/main/resources/web/index.html`
- `src/main/resources/web/app.js`
- `src/main/resources/web/app.css`
- `src/test/java/com/agentrunner/admin/FleetAgentsApiTest.java`
- `_bmad-output/implementation-artifacts/1-7-edit-delete-agent.md`
- `_bmad-output/implementation-artifacts/sprint-status.yaml`

# Story 1.6: Add agent (`fleet.create`)

Status: ready-for-dev

## Story

As an operator,
I want to add a worker by name + git URL from the console,
so that the helper clones into `checkout/<name>` and writes `config/<name>.json` without manual file edits.

## Acceptance Criteria

1. **Given** valid JWT, **when** `POST /api/agents` with `{ name, gitUrl, branch?, enabled?, apiKey? }`, **then** workflow `fleet.create` runs: sanitize name, clone/fetch into `checkout/<name>`, write config with absolute `work_directory`.
2. **Given** duplicate name or invalid name, **when** create is called, **then** API fails with clear error; no partial config for invalid name.
3. **Given** clone failure, **when** create is called, **then** error returned; do not leave a misleading enabled worker config (or document cleanup behavior and test it).
4. **Given** Add agent UI, **when** submitted, **then** button shows **Cloning…** until response; success returns to Agents list; failure keeps form + server message.
5. Fields: Name, Git URL, Branch optional, Enabled default on, API key optional password input — match mockup screen Add agent.
6. Response never echoes `api_key`; `201` + `{ name, workDirectory, enabled }` (+ reconcile-pending note OK).
7. Tests: happy path with temp git repo, duplicate name, invalid name pattern.

## Tasks / Subtasks

- [ ] Implement `fleet.create` file/git steps (AC: #1–3, #6)
- [ ] `POST /api/agents` (AC: #1, #6)
- [ ] Add agent UI + navigation from toolbar (AC: #4–5)
- [ ] Tests with local git fixture (AC: #7)

## Dev Notes

- [Source: docs/FLEET-WORKFLOWS.md] `fleet.create` steps exactly — do not invent alternate checkout layouts.
- Name pattern `[A-Za-z0-9._-]+`.
- UI: [Source: EXPERIENCE.md] § G; mockup `screen-add`.
- Git must be on PATH (ADR-011); Docker smoke deferred to 1.9 but unit tests can use host git.
- Never commit secrets; api key write-only into config JSON under gitignored `runtime/config/`.

### Project Structure Notes

- Depends on 1.5
- Checkout delete sandbox rules matter more in 1.7; create only writes under `checkout/<name>/`

### References

- [Source: docs/FLEET-WORKFLOWS.md] — fleet.create
- [Source: docs/FLEET-UI.md] — Add agent
- [Source: _bmad-output/ux-quick-fleet-admin/mockups/console.html] — Add agent screen

## Dev Agent Record

### Agent Model Used

### Debug Log References

### Completion Notes List

### File List

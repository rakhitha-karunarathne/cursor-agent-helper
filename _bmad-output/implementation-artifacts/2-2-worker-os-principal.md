# Story 2.2: Worker OS principal ≠ helper (ADR-016)

Status: ready-for-dev

## Story

As an operator,
I want worker processes to run as a dedicated OS user distinct from the helper,
so that a compromised worker cannot freely read helper admin secrets and sibling worker homes.

## Acceptance Criteria

1. **Given** isolation enabled on Linux/Docker, **when** a worker is spawned, **then** it runs as the configured worker OS user (shared `agentworker`-style account is enough — not per-worker users yet).
2. **Given** filesystem ACLs/permissions documented and applied, **when** a worker runs, **then** it can write its `checkout/<name>/` and `state/<name>/` tree; helper retains access for spawn/stop/rotate/admin log read.
3. **Given** Windows, **when** isolation is not yet wired, **then** behavior remains documented as deferred or best-effort — Linux/Docker are first targets.
4. USAGE documents setup (user creation, ACL commands, Compose user notes).
5. Existing tests still pass; add Linux-focused tests or smoke notes for principal separation where automatable.
6. Spawning sets the worker principal explicitly when isolation is enabled — no silent no-op when config says enabled.

## Tasks / Subtasks

- [ ] Config flag / env for worker OS user (AC: #1, #6)
- [ ] `ProcessController` / `OsSupport` spawn path for Linux (`user` / `setuid` / `runuser` / Docker `USER` strategy — choose one and document) (AC: #1, #6)
- [ ] Permission/ACL guidance + optional helper script (AC: #2, #4)
- [ ] Windows deferral notes (AC: #3)
- [ ] Tests or Docker verification notes (AC: #5)

## Dev Notes

- [Source: docs/DECISIONS.md] ADR-016 — Accepted; implementation was deferred
- Related: ADR-017 per-worker state homes already landed — build on that layout
- **Treat supervisor spawn changes as in-scope for this story only**; keep diff focused
- One OS user per worker is explicitly out of scope until multi-tenant need
- Never weaken admin JWT auth as a substitute for OS isolation

### Project Structure Notes

- Likely UPDATE: `ProcessController`, `OsSupport`, Docker image/entrypoint, USAGE
- Prefer feature-flagged isolation so default remains backward compatible until configured

### References

- [Source: docs/DECISIONS.md] ADR-016, ADR-017
- [Source: docs/ARCHITECTURE.md]
- [Source: AGENTS.md] — prefer admin/fleet unless task explicitly changes lifecycle (this story does)

## Dev Agent Record

### Agent Model Used

### Debug Log References

### Completion Notes List

### File List

# Story 2.2: Worker OS principal ≠ helper (ADR-016)

Status: done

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

- [x] Config flag / env for worker OS user (AC: #1, #6)
- [x] `ProcessController` / `OsSupport` spawn path for Linux (`runuser`) (AC: #1, #6)
- [x] Permission/ACL guidance + `scripts/setup-worker-user.sh` (AC: #2, #4)
- [x] Windows deferral notes — fail loudly (AC: #3)
- [x] Tests or Docker verification notes (AC: #5)

## Dev Notes

- Strategy: `runuser -u <user> -- <agent…>` + `chown -R` of state home and work_directory before start.
- Default remains off (backward compatible).

### References

- [Source: docs/DECISIONS.md] ADR-016, ADR-017
- [Source: docs/USAGE.md] §12

## Dev Agent Record

### Agent Model Used

Composer

### Debug Log References

### Completion Notes List

- `--worker-os-user` / `WORKER_OS_USER`; Docker image user `agentworker`; compose overlay `docker-compose.isolation.yml`
- Windows: IllegalStateException if isolation enabled

### File List

- `src/main/java/com/agentrunner/OsSupport.java`
- `src/main/java/com/agentrunner/ProcessController.java`
- `src/main/java/com/agentrunner/App.java`
- `src/test/java/com/agentrunner/WorkerOsPrincipalTest.java`
- `docker/Dockerfile`, `docker/docker-compose.isolation.yml`
- `scripts/setup-worker-user.sh`
- `docs/USAGE.md`, `docs/DECISIONS.md`

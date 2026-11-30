# Story 1.9: Console Docker smoke + USAGE

Status: done

## Story

As an operator,
I want documented ports, bootstrap credentials, and Docker smoke steps for the admin console,
so that fleet/admin changes are verified on Linux containers—not Windows-only `mvn test`.

## Acceptance Criteria

1. **Given** Epic 1 console features merged, **when** I follow USAGE, **then** I can start Compose, open the console URL, complete login gates (or documented test overrides), and hit Agents.
2. **Given** `bash scripts/test-linux.sh`, **when** run on Docker Desktop, **then** existing tests still pass; add/adjust smoke coverage for admin HTTP health or auth bootstrap if feasible without flaking.
3. USAGE documents: bind address/port, env vars, default admin bootstrap + **must change password**, auth file location, warning not to commit auth/secrets.
4. Compose publishes the admin port when HTTP is enabled; ephemeral runtime (ADR-018) still applies unless persist overlay used.
5. No secrets written into repo docs as real passwords beyond well-known **initial default** clearly marked for first-login change.

## Tasks / Subtasks

- [x] Update `docs/USAGE.md` § fleet admin with runbook (AC: #1, #3–5)
- [x] Expose port in `docker/docker-compose.yml` (or document overlay) (AC: #4)
- [x] Extend Linux smoke / note manual console checklist in USAGE (AC: #2)
- [x] Cross-link FLEET-UI verification section (AC: #1)

## Dev Notes

- Verification gate already stated: [Source: docs/FLEET-UI.md] § Verification; [Source: docs/USAGE.md] Docker section
- ADR-018 ephemeral dirs — console recreate loses auth file unless persist; document that clearly.
- Do not implement Cloudflare here (story 2.1).

### Project Structure Notes

- Depends on 1.3–1.8 being functionally complete enough to smoke
- Docs-only + compose/port wiring; avoid supervisor refactors

### References

- [Source: docs/USAGE.md]
- [Source: docs/DECISIONS.md] ADR-013, ADR-018
- [Source: AGENTS.md] — Docker verification for fleet/admin

## Dev Agent Record

### Agent Model Used

Composer (bmad-build oneshot)

### Debug Log References

### Completion Notes List

- Expanded USAGE §11 with bind/flags/env, bootstrap (username admin + must-change-password), auth path, secrets warning, ephemeral vs persist, console smoke checklist + optional curl 200.
- Compose publishes `7400:7400` and sets `ADMIN_BIND=0.0.0.0`; documented localhost preference for host/tunnels.
- FLEET-UI § Verification and README ops pointers updated; no flaky automated admin smoke added.
- Sprint: 1-9 done; epic-1 done (retrospective remains backlog).

### File List

- docs/USAGE.md
- docs/FLEET-UI.md
- docker/docker-compose.yml
- README.md
- _bmad-output/implementation-artifacts/sprint-status.yaml
- _bmad-output/implementation-artifacts/1-9-console-docker-usage.md

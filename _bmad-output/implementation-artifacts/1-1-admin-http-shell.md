# Story 1.1: Admin HTTP listener + static console shell

Status: done

## Story

As an operator,
I want the helper to listen on an HTTP port and serve a static console shell,
so that I can open the admin UI in a browser without a separate web server.

## Acceptance Criteria

1. **Given** the helper starts with admin HTTP enabled, **when** I open `http://<host>:<port>/`, **then** I receive static HTML for the console (placeholder or login shell) with content-type `text/html`.
2. **Given** static assets under the console web root, **when** I request CSS/JS paths, **then** they are served with correct MIME types and `404` for missing files (no path escape outside the web root).
3. **Given** admin HTTP is disabled or bind fails, **when** the helper starts, **then** worker supervision still runs and the failure is logged clearly (no silent swallow).
4. **Given** `App` lifecycle, **when** shutdown runs, **then** the HTTP listener stops cleanly with the orchestrator.
5. Unit/integration tests cover path sandboxing and a basic `GET /` 200.

## Tasks / Subtasks

- [x] Add admin HTTP server (JDK `HttpServer` or equivalent — prefer no heavy framework) (AC: #1–4)
  - [x] Config: bind address + port via CLI/env (document defaults in story 1.9; pick sensible defaults now e.g. `127.0.0.1:7400`)
  - [x] Flag to enable/disable admin HTTP (default on for local, document later)
- [x] Static file handler rooted at classpath or `runtime/` web dir; publish via Maven if needed (AC: #1–2)
- [x] Minimal HTML shell matching mockup brand “Agent Helper” (can be stub until 1.2–1.3 wires routes) (AC: #1)
- [x] Wire start/stop into `App` without breaking config watcher / orchestrator (AC: #3–4)
- [x] Tests for sandbox + `GET /` (AC: #5)

## Dev Notes

- **Do not** change worker spawn/reconcile behavior. HTTP is additive.
- Package under `com.agentrunner` — e.g. `admin` or `web` subpackage matching existing style.
- No database. No Ask/`/api/prompt`.
- UX visual direction: dense light ops console — [Source: `_bmad-output/ux-quick-fleet-admin/EXPERIENCE.md` § Visual direction]
- Mockup structure: [Source: `_bmad-output/ux-quick-fleet-admin/mockups/console.html`]
- Stack: Java 21, existing Jackson only; add deps only if justified (prefer JDK HTTP).
- Verify later in Docker (full gate in 1.9); host `mvn test` OK for this story’s unit tests.

### Project Structure Notes

- Supervisor code: `src/main/java/com/agentrunner/`
- Prefer NEW types for HTTP; UPDATE `App.java` (+ Args) only to start/stop server
- Static UI source: e.g. `src/main/resources/web/` or `web/` copied into runtime on package — follow existing Maven antrun patterns in `pom.xml`

### References

- [Source: docs/FLEET-UI.md] — MVP stack: static HTML/CSS/JS from helper
- [Source: docs/ARCHITECTURE.md] — Fleet admin UI/API box
- [Source: docs/DECISIONS.md] ADR-015 — UI-only admin
- [Source: .agents/skills/fleet-admin-workflows/SKILL.md]

## Dev Agent Record

### Agent Model Used

Composer

### Debug Log References

Bugbot review on uncommitted diff; fixed invalid ADMIN_PORT/--admin-port handling, try/finally lifecycle, HEAD error bodies, %2e%2e traversal test.

### Completion Notes List

- JDK `HttpServer` serves classpath `web/`; default `127.0.0.1:7400`; `--no-admin-http` / `ADMIN_HTTP=0` disables; bind/parse failures log and continue supervision.
- `mvn test` green.

### File List

- `src/main/java/com/agentrunner/admin/AdminHttpServer.java`
- `src/main/java/com/agentrunner/App.java`
- `src/main/resources/web/index.html`
- `src/main/resources/web/app.css`
- `src/test/java/com/agentrunner/admin/AdminHttpServerTest.java`
- `_bmad-output/implementation-artifacts/1-1-admin-http-shell.md`
- `_bmad-output/implementation-artifacts/sprint-status.yaml`

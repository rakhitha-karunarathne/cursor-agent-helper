# Story 1.2: Admin credential store + password login + JWT

Status: ready-for-dev

## Story

As an operator,
I want username/password authentication that issues a short-lived JWT,
so that fleet admin APIs and UI are protected without a database.

## Acceptance Criteria

1. **Given** no admin auth file yet, **when** the helper first needs credentials, **then** it bootstraps a default admin user + default password into JSON under `runtime/` (path documented; never commit the file) and sets `mustChangePassword=true`.
2. **Given** valid username/password, **when** `POST` login credentials, **then** the API returns a mid-auth token **or** proceeds per TOTP state (if no devices yet, allow gated JWT with claims for gates — coordinate with 1.3; minimum: password verified + session handle).
3. **Given** invalid credentials, **when** login is attempted, **then** response is generic failure (no user enumeration) and no JWT is issued.
4. **Given** a valid JWT, **when** calling a protected stub route (e.g. `GET /api/agents` returning empty until 1.5), **then** request succeeds; **without** JWT → `401`.
5. Passwords stored only as a strong hash (e.g. bcrypt/argon2 or PBKDF2); never plaintext in JSON or logs.
6. JWT is short-lived; no “remember me”; UI stores token in memory or `sessionStorage` only.
7. Tests cover bootstrap, bad password, JWT accept/reject.

## Tasks / Subtasks

- [ ] Auth JSON store under `runtime/` (e.g. `runtime/state/admin-auth.json` or `runtime/config/.admin-auth.json` — prefer helper-only path not in `checkout/`) (AC: #1, #5)
- [ ] Password hash + verify; default bootstrap once (AC: #1, #5)
- [ ] Login API aligned with FLEET-UI routes (`/api/auth/login` or equivalent — document chosen paths in Dev Agent Record) (AC: #2–3)
- [ ] JWT issue/validate (HMAC with secret from env or generated file under runtime; never log secret) (AC: #4, #6)
- [ ] Protect `/api/*` except login/public static (AC: #4)
- [ ] Minimal login UI page from mockup screen 1 (AC: UX)
- [ ] Tests (AC: #7)

## Dev Notes

- Auth details were intentionally left out of FLEET-WORKFLOWS; this story owns the auth HTTP shape — keep it small and document in `docs/` only if USAGE needs operator steps (full docs in 1.9).
- Claims to plan for 1.3: `mustChangePassword`, `mustEnrollTotp`, `sub`/username.
- Mid-auth before TOTP: use a short-lived one-time token distinct from full JWT if cleaner.
- **No DB.** File JSON only. [Source: docs/FLEET-UI.md § Auth assumptions]
- Copy: “Invalid username or password.” [Source: EXPERIENCE.md § Login]
- Do not implement TOTP in this story beyond leaving hooks/claims.

### Project Structure Notes

- Depends on 1.1 HTTP server
- NEW: auth store, JWT util, login handlers
- UPDATE: static UI login form; filter/middleware on API

### References

- [Source: docs/FLEET-UI.md] — Auth assumptions, `/login`
- [Source: _bmad-output/ux-quick-fleet-admin/EXPERIENCE.md] — Flow A (partial)
- [Source: docs/DECISIONS.md] ADR-015, ADR-003

## Dev Agent Record

### Agent Model Used

### Debug Log References

### Completion Notes List

### File List

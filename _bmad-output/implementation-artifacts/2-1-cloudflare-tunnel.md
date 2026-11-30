# Story 2.1: Cloudflare Tunnel remote access

Status: deferred

<!-- Operator will configure cloudflared against localhost. Product development continues on 127.0.0.1:7400. Revisit for USAGE sample docs when needed. -->

## Story

As an operator,
I want to expose the admin console through a Cloudflare Tunnel,
so that I can manage the fleet remotely without publishing the helper’s raw port on the public internet.

## Acceptance Criteria

1. **Given** a working local console (Epic 1), **when** I follow new USAGE (or docs) steps, **then** I can run `cloudflared` (or equivalent) to a stable hostname hitting the same UI.
2. Docs cover: tunnel install, pointing to local bind (`127.0.0.1:<port>`), TLS at Cloudflare edge, **no** special remote chrome in the UI.
3. Security notes: tunnel still requires password + TOTP; recommend binding helper HTTP to localhost when using a tunnel; do not disable auth.
4. Optional sample config snippet under `docs/` or `docker/` — no committed secrets/tokens.
5. Same UI/API; no duplicate “remote admin” product surface.

## Tasks / Subtasks

- [ ] Write operator runbook (USAGE or short `docs/TUNNEL.md` linked from index) (AC: #1–3)
- [ ] Sample `cloudflared` config template without secrets (AC: #4)
- [ ] Confirm login/TOTP/Agents work via tunnel hostname (manual checklist in doc) (AC: #5)

## Dev Notes

- [Source: docs/FLEET-UI.md] — “Remote access via Cloudflare Tunnel; same UI”
- Prefer documentation + light config samples over baking cloudflared into the Java helper.
- Compose sidecar optional; not required if host `cloudflared` is simpler for MVP.

### Project Structure Notes

- Depends on Epic 1 console usable locally
- Avoid changing auth model

### References

- [Source: docs/FLEET-UI.md] — Auth assumptions / remote access
- [Source: docs/USAGE.md] — ops docs home

## Dev Agent Record

### Agent Model Used

### Debug Log References

### Completion Notes List

### File List

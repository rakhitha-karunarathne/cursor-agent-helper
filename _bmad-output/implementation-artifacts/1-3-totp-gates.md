# Story 1.3: Multi-device TOTP + first-login gates

Status: done

## Story

As an operator,
I want forced password change and enrollment of at least one TOTP device before reaching Agents,
so that default credentials cannot administer the fleet unprotected.

## Acceptance Criteria

1. **Given** `mustChangePassword`, **when** I hold a session, **then** Agents/fleet APIs return forbidden until password change succeeds; UI shows gate `/password/change` with no shell nav (Sign out OK).
2. **Given** password gate completed and device count is 0, **when** I use the console, **then** `/totp/enroll` gate is required: device name (default “Primary”), QR + manual secret, confirm 6-digit code → device stored; secret never re-shown later.
3. **Given** ≥1 enrolled device, **when** I login with password, **then** I must submit a 6-digit code from **any** enrolled device before receiving a full admin JWT.
4. **Given** wrong TOTP, **when** verify is attempted, **then** stay on step with “That code didn’t work. Try again.” and clear digits.
5. **Given** gates cleared, **when** I open `/`, **then** shell nav (Agents | Account | Logout) is available (Agents page may still be stub until 1.5).
6. Each device has its own secret; login accepts any device’s current code.
7. Tests: enroll confirm, multi-device accept, wrong code, gate blocking of `/api/agents`.

## Tasks / Subtasks

- [x] TOTP device records in auth JSON: `{ id, label, secret, createdAt }` (AC: #2, #6)
- [x] Enroll start (issue secret/QR otpauth URI) + confirm (AC: #2)
- [x] Login TOTP verify against any device (AC: #3–4, #6)
- [x] Gate flags on JWT/session; enforce on API (AC: #1, #5)
- [x] UI screens: TOTP verify, password gate, enroll — match mockup + EXPERIENCE copy (AC: #1–5)
- [x] Tests (AC: #7)

## Dev Notes

- Soft cap ~10 devices (enforce or note for 1.4). Backup codes **out of MVP**.
- QR: server returns otpauth URI and/or PNG; mockup uses placeholder — real QR encoding OK via small lib or client-side from URI.
- Mid-auth token from 1.2 must not unlock fleet APIs.
- [Source: EXPERIENCE.md] Flows B–C; Screens password gate + TOTP enroll
- [Source: docs/FLEET-UI.md] Multi-device model

### Project Structure Notes

- Depends on 1.2
- Account device **management** UI/API for add/remove later is story 1.4; this story must support first enroll + login verify

### References

- [Source: docs/FLEET-UI.md] — Auth, gates, routes
- [Source: _bmad-output/ux-quick-fleet-admin/EXPERIENCE.md] — § B, C; multi-TOTP
- [Source: _bmad-output/ux-quick-fleet-admin/mockups/console.html] — screens 2–4

## Dev Agent Record

### Agent Model Used

Composer

### Debug Log References

Bugbot: fleet gates re-read store (not JWT claims alone); enroll confirm synchronized; UI clears secret DOM after confirm.

### Completion Notes List

- Routes: `POST /api/auth/password`, `/api/auth/totp/enroll/start|confirm`, `/api/auth/totp/verify` (midToken), `GET /api/auth/session`
- Mid-auth JWT `purpose=mid` after password when devices exist; mid cannot access fleet APIs
- Fleet APIs require full JWT + live `!mustChangePassword && !mustEnrollTotp`

### File List

- `src/main/java/com/agentrunner/admin/Totp.java`
- `src/main/java/com/agentrunner/admin/AdminAuthStore.java`
- `src/main/java/com/agentrunner/admin/AdminJwt.java`
- `src/main/java/com/agentrunner/admin/AdminApi.java`
- `src/main/resources/web/*`
- `src/test/java/com/agentrunner/admin/TotpGatesTest.java`

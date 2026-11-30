# Story 1.4: Account password change + TOTP device management

Status: done

## Story

As an operator,
I want to change my password anytime and add/remove authenticator devices from Account,
so that I can rotate credentials and keep backup authenticators without reinstalling the helper.

## Acceptance Criteria

1. **Given** gates cleared, **when** I open `/account`, **then** I see Password section (current + new + confirm) and Authenticator devices table (Name, Added, Remove).
2. **Given** valid current password + matching new passwords, **when** I change password, **then** hash updates; toast “Password updated.” (or force re-login if sessions rotate).
3. **Given** Add device, **when** I supply required password (+ existing TOTP if count ≥ 1), name, then confirm QR/code, **then** a new device row appears; old secrets never re-shown.
4. **Given** Remove device when ≥2 devices exist, **when** I confirm with password + TOTP, **then** that device is removed and its codes stop working.
5. **Given** only one device, **when** I try Remove, **then** action is blocked: “Add another device before removing this one.”
6. Soft cap ~10 devices: hide/disable Add at cap.
7. Tests for add, remove, last-device block, password change.

## Tasks / Subtasks

- [x] Account password change API (anytime path; reuse hash rules from 1.2) (AC: #2)
- [x] Device list / add / remove APIs (AC: #3–6)
- [x] Account UI per mockup screen 6/7 + reuse enroll UI from 1.3 (AC: #1–6)
- [x] Tests (AC: #7)

## Dev Notes

- Rename device: MVP name-at-add only (EXPERIENCE open questions).
- [Source: EXPERIENCE.md] Flows D–E; Account states
- [Source: docs/FLEET-UI.md] Account sections
- Shell nav required; gate pages must not appear here.

### Project Structure Notes

- Depends on 1.3
- Reuse enroll confirm handlers where possible

### References

- [Source: _bmad-output/ux-quick-fleet-admin/EXPERIENCE.md] — § D, E
- [Source: docs/FLEET-UI.md] — `/account`, `/account/totp/add`

## Dev Agent Record

### Agent Model Used

Composer

### Debug Log References

None.

### Completion Notes List

- Routes: `GET /api/auth/totp/devices` (id/label/createdAt only); `DELETE|POST …/devices/{id}` with password+code; enroll/start requires password+code when device count ≥ 1
- `POST /api/auth/password` accepts optional `currentPassword`; required when `mustChangePassword` is already false (Account anytime path); forced gate unchanged
- Account shell view: Password section + devices table; Add device reuses enroll start/confirm; soft cap disables Add at `MAX_TOTP_DEVICES` (10); last-device remove blocked with exact copy
- Secrets never returned from list/confirm/remove; DOM cleared after add confirm

### File List

- `src/main/java/com/agentrunner/admin/AdminAuthStore.java`
- `src/main/java/com/agentrunner/admin/AdminApi.java`
- `src/main/resources/web/index.html`
- `src/main/resources/web/app.js`
- `src/main/resources/web/app.css`
- `src/test/java/com/agentrunner/admin/AccountTotpDevicesTest.java`
- `_bmad-output/implementation-artifacts/1-4-account-totp-devices.md`
- `_bmad-output/implementation-artifacts/sprint-status.yaml`

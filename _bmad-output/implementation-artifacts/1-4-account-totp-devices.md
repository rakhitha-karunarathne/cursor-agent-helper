# Story 1.4: Account password change + TOTP device management

Status: ready-for-dev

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

- [ ] Account password change API (anytime path; reuse hash rules from 1.2) (AC: #2)
- [ ] Device list / add / remove APIs (AC: #3–6)
- [ ] Account UI per mockup screen 6/7 + enroll enroll UI from 1.3 (AC: #1–6)
- [ ] Tests (AC: #7)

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

### Debug Log References

### Completion Notes List

### File List

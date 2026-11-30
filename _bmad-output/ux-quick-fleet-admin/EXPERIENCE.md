---
name: Agent Helper Fleet Admin
status: shipped
template: ux-quick
sources:
  - docs/FLEET-UI.md
  - docs/FLEET-WORKFLOWS.md
  - docs/DECISIONS.md
updated: 2026-11-30
---

# Agent Helper — Fleet Admin Experience

Compact UX spine for the authenticated ops console: **login**, **password change (first + later)**, **optional multi-device TOTP**, and **fleet (Agents)** pages. Visual tokens live lightly below; **`docs/FLEET-UI.md` wins** on shipped behavior. Product ops API: `docs/FLEET-WORKFLOWS.md`.

## Foundation

- **Form factor:** Desktop-first responsive web (operator may tunnel localhost). Phone usable for TOTP/login; Agents table is best on `md+`.
- **Stack intent:** Static HTML/CSS/JS from the Java helper — dense ops console, not a marketing site.
- **Auth:** Username + password → short-lived JWT; TOTP step only when ≥1 device enrolled. No “remember me.” Default admin; **forced password change** on first login. TOTP enroll is **optional** from Account.
- **TOTP model:** **Multiple devices** — each enrolled authenticator is a named factor with its **own** secret. At login, **any** enrolled device’s current code is valid. Operator can add/remove devices later from Account (including the last — then login is password-only again).
- **Persistence:** No DB in the UX; auth + fleet data via JSON under `runtime/` (`admin/admin-auth.json`, `config/workers/*.json`, `state/**`).

## Information Architecture

| Surface | Route | Auth | Purpose |
|---------|-------|------|---------|
| Login — credentials | `/login` | public | Username + password |
| Login — TOTP | `/login/totp` | mid-auth | 6-digit code (any enrolled device; only if enrolled) |
| Password change (gate) | `/password/change` | JWT + `mustChangePassword` | Forced new password; **no** shell nav |
| TOTP enroll | `/totp/enroll` | JWT (Account) | Optional device QR + verify |
| Agents (fleet) | `/` | JWT, password gate cleared | Worker list / CRUD / logs |
| Add agent | `/agents/add` (or modal) | JWT | `fleet.create` form — name, git, branch, enabled, api key |
| Account | `/account` | JWT | Later password change; TOTP **device list** / add / remove |
| Add TOTP device | `/account/totp/add` (or modal) | JWT | Label + QR + confirm (same enroll UI) |

**Shell** (only when password gate cleared): title **Agent Helper** · nav **Agents** · **Account** · **Logout**.

```
/login → /login/totp? → gate password? → / (Agents)
                                         └─ /account (password + optional TOTP devices)
```

→ Wire mockup: `mockups/console.html`. Prefer `docs/FLEET-UI.md` if this spine conflicts.

## Voice and Tone

| Do | Don't |
|----|-------|
| “Sign in” | “Welcome back! 🚀” |
| “Enter the 6-digit code from your authenticator app.” | “Please validate your MFA token.” |
| “No workers yet.” | “Your fleet awaits provisioning!” |
| “Cloning…” / “Worker will restart if enabled.” | Vague “Processing…” |
| Exact server error when safe | Blame the user |

## Key flows

### A. Sign-in (happy path)

1. Open `/login` — username + password → **Continue**.
2. If TOTP enrolled → `/login/totp` — 6 digits → **Verify**.
3. Receive JWT; if `mustChangePassword` → `/password/change` (blocked until done).
4. Land on **Agents** `/`. TOTP enroll is never a login gate.

**Failure:** wrong password / wrong TOTP — stay on step, inline error, clear password or code field. Lockout messaging if API returns rate-limit (show wait hint, disable submit briefly).

### B. Forced password change

1. Gate page: **New password**, **Confirm**, **Update password**.
2. Success → Agents. No skip. No shell nav / Logout only if product allows abort to login (prefer **Sign out** link).

### C. First TOTP device (optional, Account)

1. From Account when device count is 0: **Add authenticator** (optional **Device name**, default “Primary”).
2. Show QR (from API) + **manual secret** (monospace, copy).
3. User adds app → enters 6-digit confirm → **Enable authenticator**.
4. Success → device appears; later logins require a code. Skip forever is fine.

### D. Account — change password later

Anytime after gates (shell available):

1. Section **Password:** **Current password**, **New password**, **Confirm**.
2. **Change password** → toast “Password updated.”
3. If API invalidates sessions → redirect `/login` with “Password changed. Sign in again.”
4. Same field rules as the gate (mismatch / policy errors). This is the **ongoing** path; the gate is only first login.

### E. Account — manage multiple TOTP devices

**Model:** each row is one device `{ id, label, createdAt }` (never show secrets after enroll).

| Action | Behavior |
|--------|----------|
| **Add device** | Form: **Device name** → API issues new secret/QR → confirm 6-digit → device appears in list. Cancel returns to Account. Require **current password** (and optionally any existing TOTP if count ≥ 1) before showing QR. |
| **Rename** | Inline edit label (optional MVP+; if cut, name is set only at add). |
| **Remove** | Confirm modal: password + code from **any remaining** device (or the device being removed). On success, row gone. |
| **Remove last device** | Allowed after password + TOTP confirm — login becomes password-only again. |
| **Login** | Copy: “Enter a code from any enrolled authenticator.” Server accepts any device. |

Empty device list is normal until the operator enrolls from Account.

### F. Fleet — Agents

Unchanged product shape from `docs/FLEET-UI.md`: table, enable toggle, Add / Edit / Delete / Logs. Workers only.

### G. Add agent — `fleet.create`

1. From Agents toolbar **Add agent** → form (full page or modal; mockup uses full page under shell).
2. Fields: **Name**, **Git URL**, **Branch** (optional), **Enabled** (default on), **API key** (optional, password).
3. Hint under name: `[A-Za-z0-9._-]+`. Lead notes checkout lands at `checkout/<name>`.
4. **Create agent** → button **Cloning…** + disabled until `POST /api/agents` returns.
5. Success → Agents list (new row). Failure → keep form + server message; re-enable submit.
6. **Cancel** → Agents with no write.

## Screens and states

### Login — credentials (`/login`)

| State | Treatment |
|-------|-----------|
| Default | Title “Agent Helper”; fields Username, Password; primary **Continue** |
| Loading | Button disabled, “Signing in…” |
| Error | Banner or field error: “Invalid username or password.” |
| Empty submit | Native/required hints; no network call |

### Login — TOTP (`/login/totp`)

| State | Treatment |
|-------|-----------|
| Default | Lead: “Enter a code from any enrolled authenticator.” 6-digit input; **Verify**; **Back** clears mid-auth |
| Loading | “Verifying…” |
| Error | “That code didn’t work. Try again.” Clear digits |
| Expired mid-auth | Redirect `/login` with “Session expired. Sign in again.” |

### Password change gate (`/password/change`)

| State | Treatment |
|-------|-----------|
| Default | Explain first-login: “Choose a new password before continuing.” |
| Mismatch | “Passwords don’t match.” |
| Policy fail | Server message (min length etc.) |
| Success | Advance automatically |

### TOTP enroll / add device (`/totp/enroll` or `/account/totp/add`)

| State | Treatment |
|-------|-----------|
| Auth step | Current password (+ TOTP if adding while devices already exist) |
| Loading QR | Skeleton for QR block |
| Ready | Device name; QR + secret; Confirm code; **Enable authenticator** |
| Error verify | “Code didn’t match. Check the app clock and try again.” |
| Success | Gate → Agents; Account add → device list + toast “Device added.” |

### Account (`/account`)

| State | Treatment |
|-------|-----------|
| Default | **Password** section + **Authenticator devices** table |
| Password success | Toast “Password updated.” (or re-login if session rotated) |
| Devices empty | Should not appear after first enroll; if seen, CTA **Add authenticator** |
| Devices listed | Columns: Name, Added, **Remove** |
| Add device | Primary **Add device** → enroll UI (cancellable) |
| Remove confirm | “Remove **{name}**? Codes from that app will stop working.” Password + TOTP |
| Remove last blocked | Inline/banner: “Add another device before removing this one.” |

### Agents (`/`)

| State | Treatment |
|-------|-----------|
| Loading | Table skeleton or “Loading workers…” |
| Empty | “No workers yet.” + **Add agent** |
| Error | Banner above table |
| Logs | Panel: stdout/stderr toggle, monospace tail, Refresh |

### Add agent (`/agents/add`)

| State | Treatment |
|-------|-----------|
| Default | Shell nav; fields Name, Git URL, Branch, Enabled (checked), API key; **Create agent** + **Cancel** |
| Validation | Name pattern hint; empty name/git → no POST |
| Loading | Primary disabled, label **Cloning…** |
| Error | Inline/server message; form retained |
| Success | Navigate to Agents |

## Component patterns (behavioral)

| Pattern | Rules |
|---------|--------|
| Gate pages | Full-page form, product title only, **Sign out** secondary; no Agents nav |
| Mid-auth TOTP | No JWT yet; back clears server mid-auth token/cookie |
| Destructive | Modal + explicit confirm; Remove TOTP device and Delete agent |
| Secrets | Password inputs; never show stored worker `api_key`; TOTP secret shown **only** during that device’s enroll |
| Multi-TOTP | Independent secrets per device; login verifies against **any**; UI never re-shows old secrets |
| Session | On `401`, clear JWT → `/login` |

## Interaction notes

- Tab order through forms; Enter submits primary.
- Modals: focus trap; Esc closes non-gate modals only.
- TOTP field: paste-friendly, auto-submit optional when 6 digits entered.
- Agents table: keyboard focus on actions where cheap; toggles are real buttons/switches.

## Visual direction (MVP)

- **Inherit ops-console density:** light surface, hairline borders, compact table, system-ui / one sober sans — **not** marketing hero, **not** purple-glow AI defaults.
- Single accent for primary buttons (neutral blue-gray or teal); status via text + badge, not color alone.
- Monospace for paths, secrets, log tails.

→ `mockups/console.html` for click-through structure.

## Open questions

| Question | Owner | Default if unanswered |
|----------|-------|------------------------|
| Light vs dark console | Product | **Light** MVP; dark later |
| Backup codes for TOTP | Product | **Out of MVP** (secret copy during each device enroll only) |
| Sign out on gate pages | Product | **Yes** — return to `/login` |
| Max TOTP devices | Product | Soft cap **10**; hide Add when at cap |
| Rename device | Product | **MVP:** name at add only; rename later optional |
| Remove last device | Product | **Block** until another device exists |

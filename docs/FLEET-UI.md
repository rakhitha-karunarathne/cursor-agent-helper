# Fleet web UI

**Last updated:** 2026-11-30  
**Ops contract:** [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md)  
**UX spine (flows, states, copy):** [`_bmad-output/ux-quick-fleet-admin/EXPERIENCE.md`](../_bmad-output/ux-quick-fleet-admin/EXPERIENCE.md)  
**Mockup:** [`_bmad-output/ux-quick-fleet-admin/mockups/console.html`](../_bmad-output/ux-quick-fleet-admin/mockups/console.html)

UX contract for the authenticated fleet console: **login / password / TOTP** plus structured **Agents** CRUD for **worker** agents only. All fleet admin happens here (and the matching HTTP API). No Ask/prompt UI. No fleet-manager meta-agent.

MVP stack: static HTML/CSS/JS served by the Java helper — clean, dense ops console, not a marketing landing.

**No database.** The UI reads and writes fleet data through the API over JSON files under `runtime/` (`config/workers/*.json`, `state/**`). Do not design screens or flows that assume a DB.

## Auth assumptions

- Password → short-lived JWT; **TOTP only when ≥1 device enrolled** (no “remember me”).
- Default admin; forced first-login **password change**. TOTP enroll is **optional** (Account).
- **Multiple TOTP devices:** each device has its own secret; login accepts a code from **any** enrolled device. Account can **add** / **remove** devices (including the last — then login is password-only again).
- **Later password change** on Account (current + new + confirm), separate from the first-login gate.
- JWT in memory or `sessionStorage`; on `401` clear token and return to login.
- Remote access is operator-owned (e.g. tunnel to localhost); same UI, no special remote chrome. Productized Cloudflare Tunnel docs remain deferred.

## Information architecture

| Route | Purpose |
|-------|---------|
| `/login` | Username + password |
| `/login/totp` | Mid-auth 6-digit TOTP |
| `/password/change` | Forced password change (gate; no shell nav) |
| `/totp/enroll` | Optional first device (Account; QR + confirm) |
| `/` | **Agents** home (default after gates) |
| `/account` | Later password change; TOTP **device list** / add / remove |
| `/account/totp/add` | Add another TOTP device (or modal on Account) |

**Shell** (only after gates cleared): product title **Agent Helper**; nav **Agents** | **Account**; **Logout**. No sidebar. No Ask link.

```
/login → /login/totp? → /password/change? → / (Agents)
                                                      └─ /account
```

## Screens

### Login — credentials

- Title **Agent Helper**; Username; Password; **Continue**.
- Errors on-form (“Invalid username or password.”). Loading disables submit.

### Login — TOTP

- After valid password, if ≥1 device enrolled: 6-digit field; lead **“Enter a code from any enrolled authenticator.”**; **Verify**; **Back** clears mid-auth.
- Error: “That code didn’t work. Try again.”

### Password change (gate)

- Shown when `mustChangePassword`. No Agents nav; optional **Sign out**.
- New + Confirm; **Update password**. Blocks until success.

### TOTP enroll (optional, Account)

- Not a login gate. Add from Account when desired (first device needs no existing TOTP; later devices need password + code).
- QR + manual secret (copy) + confirm code; **Enable authenticator**.

### Account — password (anytime)

- **Current password**, **New password**, **Confirm** → **Change password**.
- Success toast; re-login if the API rotates the session.

### Account — authenticator devices (anytime)

- Table: **Name**, **Added**, **Remove**.
- **Add device** → password (+ existing TOTP if any) → name → QR/secret → confirm → row added.
- **Remove** → confirm with password + TOTP; codes from that app stop working.
- Soft cap ~10 devices. Removing the last device returns login to password-only.

### Agents home — `fleet.list` / partial `fleet.edit`

**API:** `GET /api/agents`; enable toggle → `PATCH /api/agents/{name}`.

| Column | Behavior |
|--------|----------|
| Name | Text |
| Enabled | Toggle → `fleet.edit` (`enabled`) |
| Running | Badge from state (`running`) |
| Work directory | Truncated; full path in `title` |
| Connect workspace | Yes / No (`connectWorkspace`) |
| API key | Yes / No only (`hasApiKey`) |
| Actions | **Edit**, **Delete**, **Logs** |

- Toolbar: **Add agent** (primary), **Refresh**. Auto-refresh ~5s while the tab is visible.
- Empty state: “No workers yet” + **Add agent**.
- Errors: banner above the table (clone failure, permission, helper down).

### Add agent — `fleet.create`

**API:** `POST /api/agents`.

Form (modal or full page): **Name**, **Git URL**, **Branch** (optional), **Enabled** (default on), **Connect workspace** (default off → `--connect-workspace`), **API key** (optional, password input).

- Hint name pattern: `[A-Za-z0-9._-]+`.
- Submit → loading **Cloning…** until the POST returns.
- Success → Agents list with new row highlighted.
- Failure → keep form + server message.

### Edit — `fleet.edit`

**API:** `PATCH /api/agents/{name}`.

Side panel or inline expand:

- **Name** read-only.
- **Enabled**, **Connect workspace**, **Work directory**, **API key** (empty = leave unchanged; placeholder “Unchanged”).
- Restart warning when enabled: work directory, API key, or connect workspace changes restart the worker.
- Save → success banner/toast. Never show the stored key.

### Delete — `fleet.delete`

**API:** `DELETE /api/agents/{name}?deleteCheckout=…`.

Modal: “Remove **{name}** from the fleet?”

- Checkbox **Also delete local checkout** — off by default; enable only when `workDirectory` is under `checkout/`.
- Confirm → row removed on success.

### Logs — `fleet.logs`

**API:** `GET /api/agents/{name}/logs?stream=out|err&tail=…`.

- Open from row **Logs** (panel or `/agents/{name}/logs`).
- Toggle **stdout** / **stderr**; **Refresh**; monospace read-only tail.
- Helper serves file bytes; UI never reads the filesystem directly.

## Control → workflow / auth map

| UI control | API / behavior |
|------------|----------------|
| Login Continue | Auth password step |
| TOTP Verify | Auth TOTP step → JWT |
| Password gate | Auth change-password |
| TOTP enroll | Auth enroll / confirm |
| Account password change | Auth change-password (anytime) |
| Add / remove TOTP device | Auth TOTP device APIs |
| Agents table / Refresh | `fleet.list` → `GET /api/agents` |
| Enabled toggle | `fleet.edit` → `PATCH /api/agents/{name}` |
| Add / Edit / Delete / Logs | `fleet.create` / `edit` / `delete` / `logs` |

## Accessibility and density

- Keyboard-reachable controls; focus trap in modals.
- Prefer table + forms over cards; status via text/badge, not color alone.
- No hero or marketing layout.
- Gate pages: no shell nav; Sign out allowed.

## Verification

Before considering admin UI/API work complete:

1. Run `bash scripts/test-linux.sh` on local Docker (required for fleet/admin — host Windows `mvn test` alone is not enough).
2. Smoke the console via `docker compose -f docker/docker-compose.yml up --build` (admin port `7400` published; ephemeral runtime unless persist overlay is intentional — recreating the container re-bootstraps auth).

Operator runbook (bind/port, `ADMIN_*`, bootstrap login, persist overlay, checklist): [USAGE.md](./USAGE.md) §11 Fleet admin (UI). Compose bring-up also covered in [USAGE.md](./USAGE.md) §6.

## Out of scope (this contract)

- Ask / `/api/prompt` / any admin AI agent in `runtime/`
- Fleet-manager meta-agent
- TOTP backup codes (MVP: secret shown only during enroll)
- Multi-user RBAC; agent rename (use delete + create)

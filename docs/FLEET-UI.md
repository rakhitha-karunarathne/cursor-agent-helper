# Fleet web UI

**Last updated:** 2026-11-30  
**Ops contract:** [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md)

UX contract for the authenticated fleet console: structured **Agents** CRUD for **worker** agents only. All fleet admin happens here (and the matching HTTP API). No Ask/prompt UI. No fleet-manager meta-agent.

MVP stack: static HTML/CSS/JS served by the Java helper — clean, dense ops console, not a marketing landing.

**No database.** The UI reads and writes fleet data through the API over JSON files under `runtime/` (`config/*.json`, `state/**`). Do not design screens or flows that assume a DB.

## Auth assumptions

- Password + TOTP → short-lived JWT (no “remember me”).
- Default admin; forced password change on first login (`mustChangePassword`).
- JWT in memory or `sessionStorage`; on `401` clear token and return to login.
- Remote access via Cloudflare Tunnel; same UI, no special remote chrome.

## Information architecture

| Route | Purpose |
|-------|---------|
| `/login` | Username/password then TOTP |
| `/` | **Agents** home (default after auth) |
| `/account` | Change password; TOTP enrolled status |

**Shell:** product title **Agent Helper**; nav **Agents**; **Logout**. No sidebar. No Ask link.

```
Login / TOTP → Shell
                 ├─ Agents (/)  → Add | Edit | Delete
                 └─ Account (/account)
```

## Screens

### Login

1. Username + password; errors stay on-form.
2. TOTP step (6-digit).
3. If `mustChangePassword`, block nav until new password is set, then continue to Agents.

### Agents home — `fleet.list` / partial `fleet.edit`

**API:** `GET /api/agents`; enable toggle → `PATCH /api/agents/{name}`.

| Column | Behavior |
|--------|----------|
| Name | Text |
| Enabled | Toggle → `fleet.edit` (`enabled`) |
| Running | Badge from state (`running`) |
| Work directory | Truncated; full path in `title` |
| API key | Yes / No only (`hasApiKey`) |
| Actions | **Edit**, **Delete**, **Logs** |

- Toolbar: **Add agent** (primary), **Refresh**. Auto-refresh ~5s while the tab is visible.
- Empty state: “No workers yet” + **Add agent**.
- Errors: banner above the table (clone failure, permission, helper down).

### Add agent — `fleet.create`

**API:** `POST /api/agents`.

Form (modal or full page): **Name**, **Git URL**, **Branch** (optional), **Enabled** (default on), **API key** (optional, password input).

- Hint name pattern: `[A-Za-z0-9._-]+`.
- Submit → loading **Cloning…** until the POST returns.
- Success → Agents list with new row highlighted.
- Failure → keep form + server message.

### Edit — `fleet.edit`

**API:** `PATCH /api/agents/{name}`.

Side panel or inline expand:

- **Name** read-only.
- **Enabled**, **Work directory**, **API key** (empty = leave unchanged; placeholder “Unchanged”).
- Path change warning: “Worker will restart if enabled.”
- Save → success banner/toast. Never show the stored key.

### Delete — `fleet.delete`

**API:** `DELETE /api/agents/{name}?deleteCheckout=…`.

Modal: “Remove **{name}** from the fleet?”

- Checkbox **Also delete local checkout** — off by default; enable only when `workDirectory` is under `checkout/`.
- Confirm → row removed on success.

### Logs — `fleet.logs`

**API:** `GET /api/agents/{name}/logs?stream=out|err&tail=…`.

- Open from row **Logs** (panel or `/agents/{name}/logs`).
- Toggle **stdout** / **stderr**; **Refresh**; show last N lines in a monospace read-only view.
- Optional: list rotated `*.old.log` in that worker’s log dir (download/view later; MVP = active tail).
- Helper serves file bytes; UI never reads the filesystem directly.

### Account

- Change password; show whether TOTP is enrolled. Minimal.

## Control → workflow map

| UI control | Workflow / API |
|------------|----------------|
| Agents table load / Refresh / auto-refresh | `fleet.list` → `GET /api/agents` |
| Enabled toggle | `fleet.edit` → `PATCH /api/agents/{name}` |
| Add agent submit | `fleet.create` → `POST /api/agents` |
| Edit save | `fleet.edit` → `PATCH /api/agents/{name}` |
| Delete confirm | `fleet.delete` → `DELETE /api/agents/{name}` |
| Logs open / refresh / stream toggle | `fleet.logs` → `GET /api/agents/{name}/logs` |

## Accessibility and density

- Keyboard-reachable controls; focus trap in modals.
- Prefer table + forms over cards; status via text/badge, not color alone.
- No hero or marketing layout.

## Verification

Before considering admin UI/API work complete: run `bash scripts/test-linux.sh` on local Docker, and smoke the console via `docker compose -f docker/docker-compose.yml up --build` (ephemeral runtime unless persist overlay is intentional). See [USAGE.md](./USAGE.md) §6.

## Out of scope (this contract)

- Ask / `/api/prompt` / any admin AI agent in `runtime/`
- Fleet-manager meta-agent
- Implementing the Java server, static assets, Tunnel wiring, or multi-user RBAC
- Agent rename (use delete + create)

# Fleet workflows

**Last updated:** 2026-11-30  
**UX:** [FLEET-UI.md](./FLEET-UI.md)

Shared operations for managing **worker** agents under `runtime/`. The only admin front is the authenticated HTTP API + web UI. There is no Ask/prompt admin agent and no fleet-manager meta-agent — every configured agent is a normal worker bound to a checkout (or other work directory).

All ops use these workflow IDs and the same file/git mutation path. None invent parallel ops. None kill OS processes — the helper reconciles `config/workers/*.json` (~400 ms debounce).

**No database.** Fleet configuration and runtime status are JSON files only (`runtime/config/workers/*.json`, `runtime/state/**`). Do not introduce SQLite or another DB for fleet ops.

## Front

| Front | Status | How it runs |
|-------|--------|-------------|
| Admin HTTP API + UI | **Only** | Structured `GET/POST/PATCH/DELETE /api/agents*` (auth required) |

**Out of scope:** `POST /api/prompt`, web Ask UI, Cursor fleet-manager My Machines worker / skill. Historical note: [FLEET-MANAGER.md](./FLEET-MANAGER.md) (retired).

## Invariants

1. Paths stay under the runtime layout ([ARCHITECTURE.md](./ARCHITECTURE.md)).
2. No `taskkill` / `kill` for fleet control.
3. Delete checkout trees only when `work_directory` resolves under `runtime/checkout/`.
4. Never commit secrets; never return `api_key` values from list/edit responses (`hasApiKey` bool only).
5. Persist fleet data only as JSON (and git checkouts); no database.
6. Only **workers** appear in the fleet — no special meta-agent role.

## Naming

- Worker name = config filename stem (`config/workers/<name>.json`).
- Sanitize: `[A-Za-z0-9._-]+` only.
- Checkout folder should match `<name>` unless an edit moves `work_directory`.
- Prefer absolute paths in JSON `work_directory`.

## Worker JSON

```json
{
  "work_directory": "D:\\dev\\agent_runner\\runtime\\checkout\\my-repo",
  "enabled": true,
  "api_key": "",
  "connect_workspace": false
}
```

Editable via `fleet.edit`: `enabled`, `work_directory`, `api_key` (write-only), `connect_workspace`. **Name is immutable** (rename = `fleet.delete` + `fleet.create`). Changing `connect_workspace` while enabled restarts the worker (same as `work_directory` / auth).

---

## `fleet.list`

**Goal:** Enumerate configured workers and whether they appear running.

**Inputs:** none.

**Preconditions:** `runtime/config/` readable; `runtime/state/index.json` optional.

**Steps:**

1. Scan `runtime/config/workers/*.json`.
2. For each file, read `work_directory`, `enabled`; set `hasApiKey` if `api_key` is non-empty (do not return the key).
3. Join `runtime/state/index.json` when present to set `running` (PID / known running entry).

**Outputs:** array of `{ name, workDirectory, enabled, running, hasApiKey, connectWorkspace }`.

**Errors:** I/O failure reading config/state → fail the call with a clear message.

**HTTP:** `GET /api/agents` — authenticated admin. Response: `{ "agents": [ … ] }`.

**UI:** Agents home table ([FLEET-UI.md](./FLEET-UI.md)).

---

## `fleet.create`

**Goal:** Ensure a git checkout exists, then create an enabled (or explicitly disabled) worker config.

**Inputs:**

| Field | Required | Notes |
|-------|----------|--------|
| `name` | yes | sanitized `[A-Za-z0-9._-]+` |
| `gitUrl` | yes | clone URL |
| `branch` | no | `-b` when cloning / checkout target when repo exists |
| `enabled` | no | default `true` |
| `apiKey` | no | written only if supplied |
| `connectWorkspace` | no | default `false` → JSON `connect_workspace` |

**Preconditions:** `config/workers/<name>.json` must **not** exist. Reject duplicate name.

**Steps:**

1. Validate and sanitize `name`.
2. Target dir: `checkout/<name>/` (absolute).
3. If that directory is already a git repo: `git fetch` and checkout the requested branch (or default). Else: `git clone <gitUrl> checkout/<name>` (add `-b <branch>` when set).
4. Write `config/workers/<name>.json` with absolute `work_directory`, `enabled`, optional `api_key`, `connect_workspace`.
5. Helper picks up the file within ~1s.

**Outputs:** `{ name, workDirectory, enabled, connectWorkspace }` plus short note that reconcile is pending.

**Errors:** name invalid; config exists; clone/fetch/checkout failed; path not writable.

**HTTP:** `POST /api/agents`  
Body: `{ "name", "gitUrl", "branch?", "enabled?", "apiKey?", "connectWorkspace?" }`  
Response: `201` + output object.

**UI:** Add agent form (loading “Cloning…”).

---

## `fleet.edit`

**Goal:** Patch allowed fields on an existing worker.

**Inputs:** `name` + patch of only: `enabled`, `workDirectory` / `work_directory`, `apiKey` / `api_key`, `connectWorkspace` / `connect_workspace`. Empty `apiKey` means leave unchanged.

**Preconditions:** `config/workers/<name>.json` exists. Refuse unknown fields and any rename.

**Steps:**

1. Load existing JSON.
2. Apply allowed patch fields.
3. Write file back.
4. If `work_directory`, `connect_workspace`, or effective API key changed while enabled, helper restarts the worker.

**Outputs:** `{ name, workDirectory, enabled, hasApiKey, connectWorkspace }` — never echo the key.

**Errors:** missing agent; unknown field; I/O failure.

**HTTP:** `PATCH /api/agents/{name}`  
Body: `{ "enabled?", "workDirectory?", "apiKey?", "connectWorkspace?" }`  
Response: `200` + output object.

**UI:** Edit panel; enable toggle on the table is a one-field `fleet.edit`.

---

## `fleet.delete`

**Goal:** Stop and remove a worker config; optionally delete its checkout.

**Inputs:**

| Field | Required | Notes |
|-------|----------|--------|
| `name` | yes | |
| `deleteCheckout` | no | default `false` |

**Preconditions:** Prefer config present. Checkout delete only if `work_directory` is under `runtime/checkout/`.

**Steps:**

1. If `config/workers/<name>.json` exists: set `enabled: false`, then delete the file.
2. If `deleteCheckout`: verify canonical path prefix under `checkout/`; delete only that tree. Otherwise refuse and explain.
3. Helper stops the worker after config removal.

**Outputs:** `{ name, configRemoved, checkoutDeleted }`.

**Errors:** missing agent (when config already gone and no checkout action); checkout outside sandbox.

**HTTP:** `DELETE /api/agents/{name}?deleteCheckout=false`  
Response: `200` + output object.

**UI:** Confirm modal + checkout checkbox.

---

## HTTP summary

Requires authenticated admin (password → short-lived JWT; TOTP only when ≥1 device is enrolled). Auth details: [FLEET-UI.md](./FLEET-UI.md).

| Workflow | Method / path |
|----------|----------------|
| `fleet.list` | `GET /api/agents` |
| `fleet.create` | `POST /api/agents` |
| `fleet.edit` | `PATCH /api/agents/{name}` |
| `fleet.delete` | `DELETE /api/agents/{name}?deleteCheckout=false` |
| `fleet.logs` | `GET /api/agents/{name}/logs?stream=out\|err&tail=…` |

---

## `fleet.logs`

**Goal:** Let the admin UI read a worker’s stdout/stderr (and list rotated files) without giving workers cross-access to each other’s logs.

**Inputs:** `name`; `stream` = `out` \| `err` (default `out`); `tail` = max lines or bytes (implementation default, capped).

**Preconditions:** Authenticated admin. Paths resolved only under `runtime/state/<sanitized-name>/` (no `..` escape).

**Steps:**

1. Resolve `state/<name>/out.log` or `err.log`.
2. Return a tail of the active file (and optionally metadata for sibling `*.old.log`).
3. Helper account must be able to read all worker state homes; worker principals should only write their own `state/<name>/` (ADR-016 / ADR-017).

**Outputs:** `{ name, stream, path, content }` (and optional `rotated: […]`).

**Errors:** unknown agent / missing log file → empty content or `404` as documented by the API; path escape → `400`.

**HTTP:** `GET /api/agents/{name}/logs?stream=out&tail=500`

**UI:** Agent log viewer panel ([FLEET-UI.md](./FLEET-UI.md)).

## Related

- [FLEET-UI.md](./FLEET-UI.md) — screens and controls mapped to these IDs  
- [USAGE.md](./USAGE.md) — config reconcile and ops  
- [DECISIONS.md](./DECISIONS.md) ADR-016, ADR-017  

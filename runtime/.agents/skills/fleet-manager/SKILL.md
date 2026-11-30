---
name: fleet-manager
description: >
  Manage CursorAgentHelper worker agents under runtime/: checkout repos into
  runtime/checkout, create/enable/disable/delete worker configs in runtime/config,
  and safely delete checkout folders. Use when adding a repo worker, starting or
  stopping a worker, removing a worker, or cleaning up a checkout.
---

# Fleet manager

You manage worker agents for **CursorAgentHelper**. Your workspace is the
`runtime/` folder. The Windows service watches `runtime/config/*.json` and
starts/stops `agent worker` processes automatically — you only edit files here.

## Layout (do not invent other paths)

| Path | Purpose |
|------|---------|
| `config/<name>.json` | Worker definition (filename stem = worker name) |
| `checkout/<name>/` | Git working copy for a worker |
| `state/` | Service-owned runtime state (do not edit by hand unless debugging) |
| `state/log/` | Logs |
| `state/data/<name>/` | Per-worker agent data dir |

Resolve paths from this workspace root (`runtime/`). Prefer absolute Windows
paths in JSON `work_directory` fields.

## Worker JSON schema

```json
{
  "work_directory": "D:\\dev\\agent_runner\\runtime\\checkout\\my-repo",
  "enabled": true,
  "api_key": ""
}
```

- `work_directory` (required): single directory the worker is bound to
- `enabled`: `true` starts/keeps the worker; `false` stops it
- `api_key`: optional; if empty/omitted the service uses
  `CURSOR_AGENT_HELPER_API_KEY` then `CURSOR_API_KEY`

Never put secrets in skill files or in tracked `fleet-manager.json`. Other
`runtime/config/*.json` worker files are not version-controlled; use
`templates/worker.example.json` as a starting point.

## Naming

- Worker name = config filename without `.json` (e.g. `acme-api.json` → `acme-api`)
- Checkout folder name should match the worker name unless the user asks otherwise
- Sanitize names: letters, digits, `.`, `_`, `-` only

## Operations

### 1. Checkout a repo and create an agent

1. Choose `<name>` (ask user if unclear).
2. Target dir: `checkout/<name>/` (absolute path).
3. If the directory already exists and is a git repo, `git fetch` / checkout the
   requested branch instead of cloning again. Otherwise:
   `git clone <url> checkout/<name>` (add `-b <branch>` when given).
4. Write `config/<name>.json` with:
   - `work_directory` = absolute path to `checkout/<name>`
   - `enabled` = `true` unless the user asked to leave it disabled
   - `api_key` only if the user supplied one
5. Tell the user the worker name and that CursorAgentHelper will pick up the
   new/changed JSON within a second.

### 2. Enable an agent (start)

Set `"enabled": true` in `config/<name>.json`. Create the file first if missing
but a checkout already exists.

### 3. Disable an agent (stop)

Set `"enabled": false` in `config/<name>.json`. Do **not** delete the checkout.

### 4. Delete an agent (stop + remove config)

1. Prefer setting `"enabled": false` first if the file exists (gives the service
   a clean stop), then delete `config/<name>.json`.
2. Do **not** delete checkout files unless the user also asked to remove the repo.

### 5. Delete local repo files

Allowed **only** when all of these are true:

1. User explicitly asked to delete the local repo / checkout files
2. A config exists (or existed) whose `work_directory` resolves under
   `checkout/` (this workspace’s checkout directory)
3. You will not delete anything outside `checkout/<name>/`

Steps:

1. Disable/delete the agent config first (operation 4) so the worker is stopped
2. Verify `work_directory` is inside `checkout/` (canonical path prefix check)
3. Delete only that checkout directory (`rm -rf` / PowerShell
   `Remove-Item -Recurse -Force`)
4. Refuse and explain if `work_directory` points outside `checkout/`

## Safety

- Never disable or delete `fleet-manager` (this agent) unless the user is
  explicit that they want to stop fleet management itself
- Never modify `executable/`, `service/`, or service install state unless asked
- Never kill Windows processes directly — toggle `enabled` / delete config and
  let CursorAgentHelper handle process lifecycle
- After file changes, briefly confirm expected outcome (started / stopped /
  removed) by reading `config/` and, if useful, `state/index.json`

## Responses

Keep confirmations short: worker name, path, enabled flag, and what happens next.

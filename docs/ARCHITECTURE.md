# Architecture — Cursor Agent Helper

**Last updated:** 2026-11-30

## 1. System context

```
┌─────────────────────┐     JSON create/edit/delete      ┌──────────────────────┐
│ Fleet admin UI/API  │ ───────────────────────────────► │ runtime/config/workers/*.json │
│ (authenticated)     │      + git clone under checkout/ └──────────┬───────────┘
└─────────────────────┘                                              │
                                                                     ▼
                                                          ┌──────────────────────┐
                                                          │  agent-runner (JVM)  │
                                                          │  CursorAgentHelper   │
                                                          └──────────┬───────────┘
                                                                     │ spawn/stop
                                                                     ▼
                                                          ┌──────────────────────┐
                                                          │ agent worker start   │
                                                          │ --worker-dir         │
                                                          │ --data-dir           │
                                                          └───────────────────────┘
```

The supervisor is a **watcher + process controller**. It does not embed the Cursor agent runtime.

## 2. In-process components

| Component | Responsibility |
|-----------|----------------|
| `App` | CLI args, wiring, admin HTTP, shutdown hook, interactive `exit` |
| `ConfigWatcher` | FS events, debounce, health interval |
| `ConfigLoader` | Parse `config/workers/*.json` |
| `WorkerOrchestrator` | Reconcile desired ↔ running |
| `ProcessController` | Build command, env, start/stop process tree (optional `runuser` on Linux) |
| `OsSupport` | OS detection, Git-on-PATH helpers, worker OS-user spawn |
| `StateStore` | Persist per-worker homes + `index.json` |
| `WorkerLayout` | Paths under `state/<name>/` |
| `ApiKeyResolver` | Worker auth cascade |
| `LogRotator` | Size/age log maintenance |
| `admin.*` | Console: JWT/password/TOTP, `FleetService` file/git ops, static UI |

## 3. Control flows

### 3.1 Bootstrap

1. Load per-worker `state/<name>/worker.json` (and legacy `state/<name>.json` if present); skip `index.json` / auth files
2. Adopt alive PIDs; drop stale state
3. Optionally start admin HTTP (`AdminHttpServer` on `--admin-bind`/`--admin-port`)
4. `reconcileAll()` against `config/workers/`

### 3.2 Config change (debounced ~400 ms)

| Event | Action |
|-------|--------|
| New/modified + `enabled: true` | Start (or restart if dir/auth/`connect_workspace` changed) |
| `enabled: false` | Stop |
| Deleted | Stop |
| `work_directory` change while enabled | Stop old → start new |
| Auth fingerprint change while enabled | Stop → start |

### 3.3 Supervisor stop

Shutdown hook → `stopAll()`:

- **Windows:** `taskkill /T /F` per PID (NSSM gives ~15s graceful window)
- **Linux / Docker:** `ProcessHandle.destroy` then `destroyForcibly` on the tree

### 3.4 Health tick (default 10 s)

`reapDead()` + `LogRotator.maintain()`.

## 4. Process model

**Windows** (non-`.exe` agent):

```text
cmd.exe /c agent worker --worker-dir <abs> --data-dir <state>/<name>/data --name <name> start
```

**Linux / Unix** (default shared principal):

```text
agent worker --worker-dir <abs> --data-dir <state>/<name>/data --name <name> [--connect-workspace] start
```

`--connect-workspace` is added when worker JSON `connect_workspace` is `true`.

**Linux / Docker with `WORKER_OS_USER` set** (ADR-016): helper `chown`s the worker home and checkout, then:

```text
runuser -u <user> -- agent worker --worker-dir <abs> --data-dir <state>/<name>/data --name <name> [--connect-workspace] start
```

Env on the child:

- `CURSOR_DATA_DIR` = per-worker data dir
- `CURSOR_API_KEY` = resolved key when present
- `PATH` enriched so `git` is findable (`OsSupport.ensureGitOnPath`)

Child working directory = `work_directory`.

## 5. Host runtimes

| Host | How the supervisor stays up |
|------|-----------------------------|
| Windows | NSSM service `CursorAgentHelper`, or `run.cmd` foreground |
| Linux | systemd unit `cursor-agent-helper.service`, or `run.sh` |
| Docker | `docker/docker-compose.yml` (ephemeral in-container runtime; optional persist / git / docker-sock|docker-ssh overlays) |

`mvn package` publishes jar + `service/*.cmd` + `service/*.sh` + systemd unit into `runtime/`.

## 6. Persistence

### Config (operator / admin UI)

```json
{
  "work_directory": "/path/to/checkout",
  "enabled": true,
  "api_key": ""
}
```

Filename stem = worker name. Worker configs live under `runtime/config/workers/` (gitignored; JSON only; no database). Fleet admin: [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md).

### Admin (helper-owned)

| Path | Purpose |
|------|---------|
| `admin/admin-auth.json` | Console username, password hash, JWT secret, TOTP devices |

### State (service-owned)

| Path | Purpose |
|------|---------|
| `state/index.json` | Human summary (helper-owned) |
| `state/<name>/worker.json` | Running snapshot (no secrets) |
| `state/<name>/data/` | Cursor worker data + lock |
| `state/<name>/out.log`, `err.log` | Streams (+ rotated `*.old.log` in same dir) |

## 7. Auth

**Workers** (API key cascade):

1. JSON `api_key` (non-blank)  
2. `CURSOR_AGENT_HELPER_API_KEY`  
3. `CURSOR_API_KEY`  

Fingerprint in state: `api_key_source` = `config:<hash>` \| `env:<hash>` \| `none`. Secrets never written to state.

**Console** (separate from worker keys): password → short-lived JWT; TOTP only when ≥1 device is enrolled. See [FLEET-UI.md](./FLEET-UI.md) and [USAGE.md](./USAGE.md) §11.

## 8. Logging

- Per-worker home: `state/<name>/` (`worker.json`, `data/`, `out.log`, `err.log`)
- Rotate active `*.log` at **10 MB** → `name.log.yyyy-MM-dd-HHmmss.old.log` (same dir)
- Locked files: copy + truncate
- Delete `*.old.log` older than **30 days**
- NSSM file rotation disabled (`AppRotateFiles 0`)
- Admin UI tails via `GET /api/agents/{name}/logs` (helper reads all worker homes)

## 9. Repository layout

```
cursor-agent-helper/
├── pom.xml
├── src/main|test/java/com/agentrunner/
├── service/                 # .cmd, .sh, systemd unit (source of truth)
├── docker/                  # Dockerfile, compose, mock-agent
├── scripts/test-linux.sh    # Linux tests via Docker
├── templates/
├── docs/                    # This documentation set
└── runtime/                 # Ops root after mvn package
    ├── executable/
    ├── service/
    ├── config/workers/
    ├── admin/               # admin-auth.json
    ├── checkout/
    └── state/<name>/{worker.json,data,out.log,err.log}
```

## 10. Failure modes

| Failure | Mitigation |
|---------|------------|
| Shared data-dir lock under SYSTEM | Per-worker `--data-dir` under `state/<name>/data` |
| Stale `worker.lock` | Delete before start |
| FS event storms | Debounce + OVERFLOW full reconcile |
| My Machines `repos: []` | Git on PATH + real remotes in `work_directory` |
| Service stop leaving agents | Shutdown hook + graceful stop window |
| Compose recreate loses console login | Ephemeral runtime (ADR-018); use persist overlay for `admin/` |

## 11. Non-goals (current)

- Auto-restart of unexpectedly dead enabled workers until a config event or supervisor restart/bootstrap
- Bundling a real Cursor CLI inside the default Docker image (mock agent used for tests/demos)
- First-party Cloudflare Tunnel productization (operators may tunnel localhost themselves)
- Windows worker OS-principal switch (Linux/Docker only today)

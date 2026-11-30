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
| `App` | CLI args, wiring, shutdown hook, interactive `exit` |
| `ConfigWatcher` | FS events, debounce, health interval |
| `ConfigLoader` | Parse worker JSON |
| `WorkerOrchestrator` | Reconcile desired ↔ running |
| `ProcessController` | Build command, env, start/stop process tree |
| `OsSupport` | OS detection, Git-on-PATH helpers |
| `StateStore` | Persist runtime JSON + index |
| `ApiKeyResolver` | Auth cascade |
| `LogRotator` | Size/age log maintenance |

## 3. Control flows

### 3.1 Bootstrap

1. Load `state/*.json` (except `index.json`)
2. Adopt alive PIDs; drop stale state
3. `reconcileAll()` against the config directory

### 3.2 Config change (debounced ~400 ms)

| Event | Action |
|-------|--------|
| New/modified + `enabled: true` | Start (or restart if dir/auth changed) |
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
cmd.exe /c agent worker --worker-dir <abs> --data-dir <state>/data/<name> --name <name> start
```

**Linux / Unix:**

```text
agent worker --worker-dir <abs> --data-dir <state>/data/<name> --name <name> start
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

Filename stem = worker name. Worker configs under `runtime/config/` are gitignored (JSON only; no database). Fleet admin: [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md).

### State (service-owned)

| Path | Purpose |
|------|---------|
| `state/index.json` | Human summary (helper-owned) |
| `state/<name>/worker.json` | Running snapshot (no secrets) |
| `state/<name>/data/` | Cursor worker data + lock |
| `state/<name>/out.log`, `err.log` | Streams (+ rotated `*.old.log` in same dir) |

## 7. Auth

1. JSON `api_key` (non-blank)  
2. `CURSOR_AGENT_HELPER_API_KEY`  
3. `CURSOR_API_KEY`  

Fingerprint in state: `api_key_source` = `config:<hash>` \| `env:<hash>` \| `none`. Secrets never written to state.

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
    ├── config/
    ├── checkout/
    └── state/<name>/{worker.json,data,out.log,err.log}
```

## 10. Failure modes

| Failure | Mitigation |
|---------|------------|
| Shared data-dir lock under SYSTEM | Per-worker `--data-dir` under `state/data` |
| Stale `worker.lock` | Delete before start |
| FS event storms | Debounce + OVERFLOW full reconcile |
| My Machines `repos: []` | Git on PATH + real remotes in `work_directory` |
| Service stop leaving agents | Shutdown hook + graceful stop window |

## 11. Non-goals (current)

- Auto-restart of unexpectedly dead enabled workers until a config event or supervisor restart/bootstrap
- Bundling a real Cursor CLI inside the default Docker image (mock agent used for tests/demos)

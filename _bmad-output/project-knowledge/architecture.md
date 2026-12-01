# Architecture — CursorAgentHelper

**Date:** 2026-11-30

## 1. System Context

```
┌─────────────────────┐     JSON create/edit/delete      ┌──────────────────────┐
│ Fleet-manager agent │ ───────────────────────────────► │ runtime/config/*.json │
│ (work_dir=runtime)  │                                   └──────────┬───────────┘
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
                                                          └──────────────────────┘
```

## 2. Component Diagram (in-process)

| Component | Responsibility |
|-----------|----------------|
| `App` | CLI args, wiring, shutdown hook |
| `ConfigWatcher` | FS events, debounce, health interval |
| `ConfigLoader` | Parse worker JSON |
| `WorkerOrchestrator` | Reconcile desired ↔ running |
| `ProcessController` | Build command, env, kill tree |
| `StateStore` | Persist runtime JSON + index |
| `ApiKeyResolver` | Auth cascade |
| `LogRotator` | Size/age log maintenance |

## 3. Control Flows

### 3.1 Bootstrap

1. Load `state/*.json` (except `index.json`)
2. Adopt alive PIDs; drop stale state
3. `reconcileAll()` against current config dir

### 3.2 Config change (debounced ~400 ms)

| Event | Action |
|-------|--------|
| New/modified + `enabled: true` | Start (or restart if dir/auth changed) |
| `enabled: false` | Stop |
| Deleted | Stop |
| `work_directory` change while enabled | Stop old → start new |
| Auth fingerprint change while enabled | Stop → start |

### 3.3 Service stop

NSSM signals JVM → shutdown hook → `stopAll()` → Windows `taskkill /T /F` per PID → clear state.

### 3.4 Health tick (default 10 s)

`reapDead()` + `LogRotator.maintain()`.

## 4. Process Model

Command shape:

```text
cmd.exe /c agent worker --worker-dir <abs> --data-dir <state>/data/<sanitized> --name <name> start
```

Env:

- `CURSOR_DATA_DIR` = data dir (required isolation; avoids SYSTEM profile shared lock)
- `CURSOR_API_KEY` = resolved key when present

Working directory of the child = `work_directory`.

## 5. Persistence

### Config (operator / fleet-manager owned)

```json
{
  "work_directory": "D:\\...\\runtime\\checkout\\my-repo",
  "enabled": true,
  "api_key": ""
}
```

### State (service owned)

- `state/<name>.json` — full `WorkerRuntime` (no secrets)
- `state/index.json` — summary table for humans
- `state/data/<name>/` — Cursor worker data + lock file
- `state/log/<name>.{out,err}.log` (+ rotated `*.old.log`)
- `state/log/service.{out,err}.log` — NSSM captures JVM console

## 6. Auth

Resolution order:

1. JSON `api_key` (non-blank)
2. `CURSOR_AGENT_HELPER_API_KEY`
3. `CURSOR_API_KEY`

Fingerprint stored as `api_key_source` = `config:<hash>` | `env:<hash>` | `none`.

## 7. Logging

- Rotate active `*.log` (not `*.old.log`) at **10 MB** → `name.log.yyyy-MM-dd-HHmmss.old.log`
- Locked files: copy + truncate
- Delete `*.old.log` older than **30 days**
- NSSM file rotation disabled (`AppRotateFiles 0`)

## 8. Failure Modes & Mitigations

| Failure | Mitigation |
|---------|------------|
| Shared default data dir lock under SYSTEM | Per-worker `--data-dir` under `state/data` |
| Stale `worker.lock` after hard kill | Delete lock before start |
| Windows multi-event FS storms | Debounce + OVERFLOW full reconcile |
| API key in process list | Pass via env only; omit from stored command secrets |
| Service stop leaving agents | Shutdown hook + 15 s NSSM console/window stop timeout |

## 9. Non-Goals (current)

- Auto-restart crashed workers beyond clearing state (next config/health cycle can restart only if still enabled — actually reapDead only clears; enabled worker that dies is NOT auto-restarted until reconcile triggered). **Documented gap:** dead enabled workers stay down until a config event or process restart/bootstrap.
- Multi-OS first-class packaging (Linux paths exist in ProcessController but NSSM scripts are Windows-only)
- Ticket/issue tracker sync for workers

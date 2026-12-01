# Design Narrative — How CursorAgentHelper Took Shape

**Date:** 2026-11-30  
**Audience:** Future humans and agents who need the *why*, not only the *what*.

## Origin intent

Build a **Windows service** (NSSM) that keeps a set of Cursor agent workers aligned with a **folder of JSON configs**. Each file is one worker: `work_directory`, `enabled`, later `api_key`. Filename = service/worker name. The supervisor must react to add / remove / modify, and keep **human-readable state** for debugging.

## Evolution of decisions (session arc)

### 1. Process supervisor, not an in-process agent SDK host

Cursor already ships `agent worker … start`. The smallest complete product is a **watcher + process controller**, not a reimplementation of the agent runtime.

### 2. Java + Maven CLI

Requirement: Java command-line program suitable for NSSM. Implementation stayed a flat `com.agentrunner` package — no frameworks — Jackson only for JSON.

### 3. Auth cascade

Workers need Cursor API authentication when running as a service (often Local System, no interactive login). Order chosen:

1. Per-worker `api_key` in JSON (optional override)
2. `CURSOR_AGENT_HELPER_API_KEY` (service-wide helper default)
3. `CURSOR_API_KEY` (generic Cursor env)

Keys are injected as child `CURSOR_API_KEY` and **never written to state**; only a fingerprint is stored so auth changes force restart.

### 4. Service stop must stop agents

First shutdown hook deliberately left workers running (survive NSSM restarts). Product requirement reversed that: **stop service ⇒ stop agents**. Install scripts give the JVM ~15s console/window stop methods and disable NSSM process-tree kill so the Java hook can finish.

### 5. Shared data-dir lock under SYSTEM

First runs failed with `WorkerDaemonAlreadyRunningError` on  
`C:\WINDOWS\system32\config\systemprofile\...\worker.lock`.  
Cause: every worker shared the default data directory for the service account.

**Fix:** per-worker `--data-dir` / `CURSOR_DATA_DIR` under `state/data/<name>`, and delete stale `worker.lock` before start.

### 6. Runtime layout

Ops needed a stable on-disk contract separate from Maven `target/`:

```
runtime/
  executable/   # jar each build
  service/      # cmd each build
  config/       # control plane (gitignored)
  state/log     # logs
  state/data    # agent data
  checkout/     # cloned repos
```

`mvn package` antrun publishes executable + service scripts. Operators run cmds from `runtime/service`.

### 7. Fleet-manager meta-agent

After the service exists, a worker whose `work_directory` is `runtime/` owns fleet operations via skill instructions: clone into `checkout/<name>`, write `config/<name>.json`, toggle `enabled`, delete config, and delete checkout trees **only** when `work_directory` is under `checkout/`. Process kills remain the supervisor’s job.

### 8. Log policy

Service and worker logs accumulate. Policy: rotate at **10 MB** to `*.log.<date>.old.log`, purge rotated files older than **30 days**. NSSM rotation turned off to keep one naming scheme.

## Principles that stuck

- **Files are the API** — enable/disable/delete via JSON; don’t teach agents to `taskkill`.
- **Debuggable by design** — indented state JSON + `index.json`.
- **Least privilege for deletion** — fleet-manager may wipe only `checkout/…`.
- **Build publishes runtime** — no hand-copying jars into service paths.

## Known gaps (intentional deferrals)

1. **No auto-restart on unexpected worker exit** during a quiet period — health tick clears state but does not re-spawn until bootstrap or a config reconcile event. Could add “restart if enabled && dead” on the health tick later.
2. **Local System vs user account** — API keys preferred; interactive login needs `nssm edit` Log on.
3. **Ponytail/BMAD installs** in the repo are tooling for development; they are not required at runtime for the service itself.

## Related docs

- [Decision Records](./decision-records.md)
- [Fleet Manager Contract](./fleet-manager-contract.md)
- [Architecture](../project-knowledge/architecture.md)

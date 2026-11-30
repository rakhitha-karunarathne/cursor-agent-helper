# Design Narrative — How Cursor Agent Helper Took Shape

**Last updated:** 2026-11-30  
**Audience:** Future humans and agents who need the *why*, not only the *what*.

## Origin intent

Build a supervisor that keeps a set of Cursor agent workers aligned with a **folder of JSON configs**. Each file is one worker: `work_directory`, `enabled`, optional `api_key`. Filename = worker name. The supervisor must react to add / remove / modify, and keep **human-readable state** for debugging. First target was a **Windows NSSM service**; Linux and Docker followed.

## Evolution of decisions

### 1. Process supervisor, not an in-process agent SDK host

Cursor already ships `agent worker … start`. The smallest complete product is a **watcher + process controller**, not a reimplementation of the agent runtime.

### 2. Java + Maven CLI

Requirement: Java command-line program suitable for a Windows service. Implementation stayed a flat `com.agentrunner` package — no frameworks — Jackson only for JSON. That choice also ports cleanly to Linux and containers (JDK 21).

### 3. Auth cascade

Workers need Cursor API authentication when running unattended (Local System, systemd, containers). Order:

1. Per-worker `api_key` in JSON (optional override)
2. `CURSOR_AGENT_HELPER_API_KEY` (helper-wide default)
3. `CURSOR_API_KEY` (generic Cursor env)

Keys are injected as child `CURSOR_API_KEY` and **never written to state**; only a fingerprint is stored so auth changes force restart.

### 4. Service stop must stop agents

An early shutdown hook deliberately left workers running (survive NSSM restarts). Product requirement reversed that: **stop supervisor ⇒ stop agents**. Install scripts give the JVM time to run the hook (NSSM console/window stop methods; systemd `TimeoutStopSec`).

### 5. Shared data-dir lock under SYSTEM

First Windows runs failed with `WorkerDaemonAlreadyRunningError` on the SYSTEM profile’s shared `worker.lock`.

**Fix:** per-worker `--data-dir` / `CURSOR_DATA_DIR` under `state/<name>/data`, and delete stale `worker.lock` before start (later refined by ADR-017).

### 6. Runtime layout

Ops needed a stable on-disk contract separate from Maven `target/`:

```
runtime/
  executable/        # jar each build
  service/           # cmd + sh + unit each build
  config/workers/    # worker JSON control plane (gitignored)
  admin/             # console auth (admin-auth.json)
  state/<name>/      # worker.json, data/, out.log, err.log
  checkout/          # cloned repos
```

`mvn package` antrun publishes executable + service scripts. Operators run from `runtime/service`.

### 7. Fleet admin (UI; meta-agent retired)

Fleet ops (`list` / `create` / `edit` / `delete` / `logs`) are owned by an authenticated admin UI/API that performs the same file/git mutations (clone into `checkout/<name>`, write `config/workers/<name>.json`, toggle `enabled`, delete config, sandboxed checkout delete, sandboxed log read). Every configured agent is a **worker**. The fleet-manager meta-agent and Ask admin prompt are out of scope. Process kills remain the supervisor’s job. Console auth: password change gate on first login; TOTP enrollment optional (required at login only when enrolled).

### 8. Log policy

Rotate at **10 MB** to `*.log.<date>.old.log`, purge rotated files older than **30 days**. Host-level rotation (NSSM) turned off to keep one naming scheme.

### 9. My Machines requires Git on PATH

Workers appeared connected but grayed with `repos: []` when the service account could not run `git` against `--worker-dir`. Fix: ensure Git on PATH for the service and each child process; warn when remotes are missing.

### 10. Linux + Docker port

Same JAR on Linux via `run.sh` / systemd / Compose. `OsSupport` keeps Windows Git paths off Unix. Docker is both a deploy option and the Linux test harness (`mock-agent` + `scripts/test-linux.sh`) because the main development machine is Windows with Docker Desktop.

## Principles that stuck

- **Files are the API** — enable/disable/delete via JSON; don’t teach agents to kill PIDs.
- **Debuggable by design** — indented state JSON + `index.json`.
- **Least privilege for deletion** — admin may wipe only `checkout/…` when `work_directory` is under checkout.
- **Build publishes runtime** — no hand-copying jars into service paths.
- **OS-specific packaging, shared core** — one Java supervisor; host scripts per platform.

## Known gaps (intentional deferrals)

1. **No auto-restart on unexpected worker exit** during a quiet period — health tick clears state but does not re-spawn until bootstrap or a config reconcile event.
2. **Local System / headless accounts** — API keys preferred; interactive login needs account changes (NSSM Log on, systemd user, etc.).
3. **Real Cursor CLI in Docker** — default image uses mock agent; production images must supply a real binary.
4. **Cloudflare Tunnel as a productized story** — deferred; operators may point a tunnel at localhost themselves.
5. **Windows worker OS principal** — ADR-016 isolation is Linux/Docker only today.

## Related docs

- [Decision Records](./DECISIONS.md)
- [Fleet workflows](./FLEET-WORKFLOWS.md) · [Fleet UI](./FLEET-UI.md)
- [Fleet Manager (retired)](./FLEET-MANAGER.md)
- [Architecture](./ARCHITECTURE.md)
- [Usage](./USAGE.md)

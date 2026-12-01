# Decision Records

**Date:** 2026-11-30

## ADR-001 — External `agent worker` processes

**Status:** Accepted  
**Context:** Need managed Cursor agents per work directory.  
**Decision:** Spawn Cursor CLI `agent worker --worker-dir … --data-dir … --name … start`.  
**Consequences:** Depends on CLI install/PATH; Windows needs `taskkill /T` for process trees; isolation via `--data-dir`.

## ADR-002 — JSON config directory as control plane

**Status:** Accepted  
**Context:** Need add/remove/modify without restarting the supervisor.  
**Decision:** One `*.json` per worker; filename stem = name; watch with debounce.  
**Consequences:** Simple mental model; Windows FS event noise requires debounce/OVERFLOW handling.

## ADR-003 — Human-readable file state (not SQLite)

**Status:** Accepted  
**Context:** Debug running fleet without special tools.  
**Decision:** Per-worker JSON + `index.json` under state dir.  
**Consequences:** Easy inspection; must never store secrets there.

## ADR-004 — Auth cascade and fingerprinting

**Status:** Accepted  
**Context:** Service often runs as Local System.  
**Decision:** `api_key` → `CURSOR_AGENT_HELPER_API_KEY` → `CURSOR_API_KEY`; pass via env; fingerprint in state.  
**Consequences:** Auth changes restart workers; empty `api_key` falls through to env.

## ADR-005 — Service stop stops agents

**Status:** Accepted (supersedes earlier “leave agents running”)  
**Context:** Operators expect stop to tear down the fleet.  
**Decision:** Shutdown hook calls `stopAll()`; NSSM gives 15s graceful window; `AppKillProcessTree 0`.  
**Consequences:** Hard NSSM kill before hook finishes can orphan PIDs (check `state/index.json`).

## ADR-006 — Per-worker data directories

**Status:** Accepted  
**Context:** Shared default data dir caused `WorkerDaemonAlreadyRunningError` under SYSTEM.  
**Decision:** `state/data/<sanitized-name>` via `--data-dir` and `CURSOR_DATA_DIR`; clear stale `worker.lock`.  
**Consequences:** Disk use per worker; paths must stay writable by the service account.

## ADR-007 — Runtime publish layout

**Status:** Accepted  
**Context:** Separate build artifacts from ops directories; gitignore secrets/state/checkouts.  
**Decision:** `runtime/{executable,service,config,state,checkout}`; Maven antrun copies jar + cmds.  
**Consequences:** Always `mvn package` before install/start after code or script changes.

## ADR-008 — Log rotation in Java

**Status:** Accepted  
**Context:** Need stable naming and retention.  
**Decision:** 10 MB → `*.log.<timestamp>.old.log`; delete `*.old.log` > 30 days; NSSM rotate off.  
**Consequences:** Locked files use copy+truncate; mid-run rotation may briefly race with writers.

## ADR-009 — Fleet-manager skill (file ops only)

**Status:** Accepted  
**Context:** Need a meta-agent to onboard repos.  
**Decision:** Skill under `runtime/.agents/skills/fleet-manager`; configs + checkouts only; no process kills; delete trees only under `checkout/`.  
**Consequences:** Requires CursorAgentHelper service running to honor config changes.

## ADR-010 — Service name `CursorAgentHelper`

**Status:** Accepted  
**Context:** Stable Windows service identity.  
**Decision:** NSSM service name `CursorAgentHelper` (DisplayName “Cursor Agent Helper”).  
**Consequences:** Reinstall required when renaming from earlier `AgentRunner` prototype.

## ADR-011 — Git must be on the service/worker PATH

**Status:** Accepted  
**Context:** My Machines grays out workers with `repos: []` even when `--worker-dir` is a real checkout. Cursor registers remotes by running git against each worker-dir; LocalSystem often lacks `C:\Program Files\Git\cmd` on PATH.  
**Decision:** Prepend Git cmd dir in NSSM `AppEnvironmentExtra` and in each worker child env (`ensureGitOnPath`). Warn at start if `git remote` is empty.  
**Consequences:** Install must be re-run after this change; fleet-manager’s `runtime/` dir (no git remote) stays non-selectable for repo-backed runs by design.

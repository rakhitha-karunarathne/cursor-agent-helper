# Decision Records

**Last updated:** 2026-11-30

## ADR-001 — External `agent worker` processes

**Status:** Accepted  
**Context:** Need managed Cursor agents per work directory.  
**Decision:** Spawn Cursor CLI `agent worker --worker-dir … --data-dir … --name … start`.  
**Consequences:** Depends on CLI install/PATH; Windows uses `taskkill /T`; Unix uses process-handle destroy; isolation via `--data-dir`.

## ADR-002 — JSON config directory as control plane

**Status:** Accepted  
**Context:** Need add/remove/modify without restarting the supervisor.  
**Decision:** One `*.json` per worker; filename stem = name; watch with debounce.  
**Consequences:** Simple mental model; FS event noise requires debounce/OVERFLOW handling.

## ADR-003 — Human-readable file state (not SQLite)

**Status:** Accepted  
**Context:** Debug running fleet without special tools.  
**Decision:** Per-worker JSON + `index.json` under state dir.  
**Consequences:** Easy inspection; must never store secrets there.

## ADR-004 — Auth cascade and fingerprinting

**Status:** Accepted  
**Context:** Unattended hosts often have no interactive login.  
**Decision:** `api_key` → `CURSOR_AGENT_HELPER_API_KEY` → `CURSOR_API_KEY`; pass via env; fingerprint in state.  
**Consequences:** Auth changes restart workers; empty `api_key` falls through to env.

## ADR-005 — Supervisor stop stops agents

**Status:** Accepted (supersedes earlier “leave agents running”)  
**Context:** Operators expect stop to tear down the fleet.  
**Decision:** Shutdown hook calls `stopAll()`; NSSM ~15s graceful window; `AppKillProcessTree 0`; systemd/Docker rely on JVM shutdown.  
**Consequences:** Hard kill before the hook finishes can orphan PIDs (check `state/index.json`).

## ADR-006 — Per-worker data directories

**Status:** Accepted  
**Context:** Shared default data dir caused `WorkerDaemonAlreadyRunningError` under Local System.  
**Decision:** `state/data/<sanitized-name>` via `--data-dir` and `CURSOR_DATA_DIR`; clear stale `worker.lock`.  
**Consequences:** Disk use per worker; paths must stay writable by the service account.

## ADR-007 — Runtime publish layout

**Status:** Accepted  
**Context:** Separate build artifacts from ops directories; gitignore secrets/state/checkouts.  
**Decision:** `runtime/{executable,service,config,state,checkout}`; Maven antrun copies jar + scripts.  
**Consequences:** Always `mvn package` before install/start after code or script changes.

## ADR-008 — Log rotation in Java

**Status:** Accepted  
**Context:** Need stable naming and retention across hosts.  
**Decision:** 10 MB → `*.log.<timestamp>.old.log`; delete `*.old.log` > 30 days; NSSM rotate off.  
**Consequences:** Locked files use copy+truncate; mid-run rotation may briefly race with writers.

## ADR-009 — Fleet-manager skill (file ops only)

**Status:** Accepted  
**Context:** Need a meta-agent to onboard repos.  
**Decision:** Skill under `runtime/.agents/skills/fleet-manager`; configs + checkouts only; no process kills; delete trees only under `checkout/`.  
**Consequences:** Requires the helper running to honor config changes. See [FLEET-MANAGER.md](./FLEET-MANAGER.md).

## ADR-010 — Windows service name `CursorAgentHelper`

**Status:** Accepted  
**Context:** Stable Windows service identity.  
**Decision:** NSSM service name `CursorAgentHelper` (DisplayName “Cursor Agent Helper”).  
**Consequences:** Reinstall required when renaming from earlier prototypes.

## ADR-011 — Git must be on the worker PATH

**Status:** Accepted  
**Context:** My Machines grays out workers with `repos: []` when git remotes are not registered. LocalSystem often lacks Git; stripped container PATH can too.  
**Decision:** Prepend Git locations in NSSM `AppEnvironmentExtra`, shell `PATH`, and child env via `OsSupport.ensureGitOnPath` (Windows Program Files Git; Unix `/usr/bin` / `/usr/local/bin` when needed). Warn if `git remote` is empty.  
**Consequences:** Reinstall/redeploy after PATH fixes; fleet-manager’s `runtime/` work dir (no product remote) stays non-selectable for repo-backed runs by design.

## ADR-012 — Cross-platform host support (Windows + Linux + Docker)

**Status:** Accepted  
**Context:** Same supervisor should run beyond Windows NSSM.  
**Decision:** Keep Java process logic OS-aware (`OsSupport`); ship parallel `service/*.sh` + systemd unit; offer Docker Compose as a first-class Linux runtime; keep Windows `.cmd`/NSSM.  
**Consequences:** Three install paths to document and test; Docker image defaults to mock agent for safe CI/demos.

## ADR-013 — Linux verification via Docker; mock agent for smoke tests

**Status:** Accepted  
**Context:** Primary development host is Windows with Docker Desktop; Linux tests must not require a real Cursor CLI in CI.  
**Decision:** `scripts/test-linux.sh` builds `docker/Dockerfile` and runs `mvn test` with `RUN_LINUX_SMOKE=1`. `docker/mock-agent.sh` stands in for the CLI. OS-specific unit tests use `@EnabledOnOs`.  
**Consequences:** Production Compose deployments must replace `AGENT_COMMAND` / image contents with a real Cursor agent binary and API key.

## ADR-014 — Docker GitHub auth (HTTPS primary, SSH alternate)

**Status:** Accepted  
**Context:** Agents and fleet-manager inside Docker need to clone/pull/commit/push and run GitHub CLI tasks without interactive login.  
**Decision:** Image installs `git` + `gh`. Entrypoint (`docker/entrypoint-git.sh`) wires `GH_TOKEN` / `GITHUB_TOKEN` into a git credential helper + `.netrc`, sets commit identity from env, and prepares mounted `/root/.ssh` when present. Base Compose stays mock-safe; `docker-compose.git.yml` enables tokens/`AGENT_COMMAND=agent`; `docker-compose.git-ssh.yml` mounts SSH keys.  
**Consequences:** Operators must supply a PAT (or SSH keys) and never bake secrets into the image. Classic PATs need `repo` (and more for Actions); fine-grained tokens need Contents + Pull requests as required. Mock demos need no GitHub credentials.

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
**Decision:** Per-worker `--data-dir` / `CURSOR_DATA_DIR` (originally `state/data/<name>`; now `state/<name>/data` per ADR-017); clear stale `worker.lock`.  
**Consequences:** Disk use per worker; paths must stay writable by the service account.

## ADR-007 — Runtime publish layout

**Status:** Accepted (admin auth path refined)  
**Context:** Separate build artifacts from ops directories; gitignore secrets/state/checkouts.  
**Decision:** `runtime/{executable,service,config,admin,state,checkout}`; Maven antrun copies jar + scripts. Worker JSON lives in `runtime/config/workers/*.json`. Helper-only admin credentials live in `runtime/admin/admin-auth.json` (not under worker `state/`).  
**Consequences:** Always `mvn package` before install/start after code or script changes. Persist overlay must mount `admin` to keep console auth across Docker recreate.

## ADR-008 — Log rotation in Java

**Status:** Accepted (layout refined by ADR-017)  
**Context:** Need stable naming and retention across hosts.  
**Decision:** 10 MB → `*.log.<timestamp>.old.log`; delete `*.old.log` > 30 days; NSSM rotate off.  
**Consequences:** Locked files use copy+truncate; mid-run rotation may briefly race with writers. Active files live under per-worker dirs (ADR-017).

## ADR-009 — Fleet-manager skill (file ops only)

**Status:** Superseded by ADR-015  
**Context:** Need a meta-agent to onboard repos.  
**Decision:** Skill under `runtime/.agents/skills/fleet-manager`; configs + checkouts only; no process kills; delete trees only under `checkout/`.  
**Consequences:** Replaced by admin UI/API over the same file ops. See [FLEET-MANAGER.md](./FLEET-MANAGER.md) (retired).

## ADR-010 — Windows service name `CursorAgentHelper`

**Status:** Accepted  
**Context:** Stable Windows service identity.  
**Decision:** NSSM service name `CursorAgentHelper` (DisplayName “Cursor Agent Helper”).  
**Consequences:** Reinstall required when renaming from earlier prototypes.

## ADR-011 — Git must be on the worker PATH

**Status:** Accepted  
**Context:** My Machines grays out workers with `repos: []` when git remotes are not registered. LocalSystem often lacks Git; stripped container PATH can too.  
**Decision:** Prepend Git locations in NSSM `AppEnvironmentExtra`, shell `PATH`, and child env via `OsSupport.ensureGitOnPath` (Windows Program Files Git; Unix `/usr/bin` / `/usr/local/bin` when needed). Warn if `git remote` is empty.  
**Consequences:** Reinstall/redeploy after PATH fixes; workers need a real git remote in `work_directory` to be selectable for repo-backed runs.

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
**Context:** Agents and admin clone/pull paths inside Docker need to clone/pull/commit/push and run GitHub CLI tasks without interactive login.  
**Decision:** Image installs `git` + `gh`. Entrypoint (`docker/entrypoint-git.sh`) wires `GH_TOKEN` / `GITHUB_TOKEN` into a git credential helper + `.netrc`, sets commit identity from env, and prepares mounted `/root/.ssh` when present. Base Compose stays mock-safe; `docker-compose.git.yml` enables tokens/`AGENT_COMMAND=agent`; `docker-compose.git-ssh.yml` mounts SSH keys.  
**Consequences:** Operators must supply a PAT (or SSH keys) and never bake secrets into the image. Classic PATs need `repo` (and more for Actions); fine-grained tokens need Contents + Pull requests as required. Mock demos need no GitHub credentials.

## ADR-015 — Fleet admin via UI only; workers only

**Status:** Accepted  
**Context:** Remote/admin UX for the fleet should not depend on a My Machines meta-agent or an in-console Ask agent that can see the host. Operators need deterministic list/create/edit/delete.  
**Decision:** Canonical ops live in [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md) (`fleet.list|create|edit|delete|logs`); UX in [FLEET-UI.md](./FLEET-UI.md). The **only** admin front is the authenticated HTTP API + web UI (password → JWT; TOTP optional until enrolled). Every configured agent is a **worker**. **Out of scope:** Ask/`/api/prompt`, fleet-manager meta-agent. Mutation remains file/git only (JSON under `runtime/config/workers`, `runtime/admin`, `runtime/state`, plus checkouts) — **no database**; the helper reconciles configs.  
**Consequences:** Console serves `/api/agents*` + Agents/Account UI from the helper. Remove or ignore leftover `fleet-manager` config/skill. Aligns with ADR-003 (file state, not SQLite). Supersedes ADR-009.

## ADR-016 — Worker OS principal ≠ helper

**Status:** Accepted (Linux/Docker implemented via `WORKER_OS_USER` / `--worker-os-user` + `runuser`; Windows still deferred)  
**Context:** All workers are started from one helper process. If they share the helper’s OS account, a compromised or over-privileged agent can read sibling checkouts, state, and host secrets the helper needs for admin (env files, tokens).  
**Decision:** Run worker processes as a **different OS user** than the helper (a shared dedicated `agentworker`-style account is enough initially). Prefer filesystem ACLs so each worker can write only its `checkout/<name>/` and entire `state/<name>/` tree. The helper account retains access to all of those paths for spawn/stop, rotation, and admin UI. **Defer** one OS user per worker until multi-tenant isolation is required.  
**Consequences:** Opt-in isolation: unset = legacy shared principal. When set on Linux/Docker, helper `chown`s worker homes and wraps the spawn with `runuser`. Setting the flag on Windows fails loudly. See [USAGE.md](./USAGE.md) §12 and `docker/docker-compose.isolation.yml`.

## ADR-017 — Per-worker state homes + admin UI log read

**Status:** Accepted  
**Context:** Shared `state/log` and `state/data` trees make future per-agent OS isolation awkward. Operators still need the helper to rotate logs and the admin UI to view them.  
**Decision:** Give each worker a home under `runtime/state/<name>/` containing `worker.json`, `data/`, `out.log`, and `err.log` (rotated `*.old.log` beside the active logs). `index.json` stays at the state root (helper-only). Helper walks every worker home for rotation (ADR-008 policy unchanged). Admin API exposes authenticated log read (`fleet.logs` / `GET /api/agents/{name}/logs`); UI shows stdout/stderr (tail). Workers must not need access to other workers’ state homes.  
**Consequences:** `WorkerLayout` + `StateStore` / `ProcessController` / `LogRotator` use the new tree; legacy `state/<name>.json` and `state/log/` are still read/maintained when present. Console log viewer sandboxes under `state/<name>/` only.

## ADR-018 — Docker runtime dirs ephemeral by default

**Status:** Accepted  
**Context:** Compose previously always bind-mounted `runtime/config`, `state`, and `checkout` to the host. That helps local debugging but is not required: checkouts are disposable working copies of remotes; config/state are JSON the admin UI can recreate.  
**Decision:** Default `docker/docker-compose.yml` keeps those dirs **inside the container** (including `admin/` for console auth). Opt in to host mounts with `docker/docker-compose.persist.yml` (`config`, `admin`, `state`, `checkout`).  
**Consequences:** `down`/recreate without persist loses local working copies, worker state, and console auth (re-bootstrap); remotes and the helper image remain. Persist overlay keeps host-backed dirs including `admin-auth.json`.

## ADR-019 — Optional Docker engine access (socket XOR SSH)

**Status:** Accepted  
**Context:** Agents in Compose may need to start containers; mounting the helper host’s socket is powerful but local-only; remote hosts need SSH.  
**Decision:** Image ships a Docker **CLI client** only. Two mutually exclusive overlays: `docker-compose.docker-sock.yml` mounts `/var/run/docker.sock`; `docker-compose.docker-ssh.yml` sets `DOCKER_HOST=ssh://…` and mounts `DOCKER_SSH_DIR`. Entrypoint may `ssh-keyscan` the Docker host when the SSH mount is writable.  
**Consequences:** Default Compose has neither. Socket ≈ root on the helper’s Docker host; SSH controls the remote engine (remote bind-mount paths). Do not stack both overlays.

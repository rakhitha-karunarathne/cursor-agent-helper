# Usage guide

Day-to-day operation of **CursorAgentHelper** after `mvn package`. Works on **Windows**, **Linux**, and via **Docker**.

## 1. Build

```bash
mvn test package
```

Produces:

- `target/agent-runner-1.0.0.jar` (shaded)
- `runtime/executable/agent-runner.jar`
- `runtime/service/*.cmd`, `*.sh`, `cursor-agent-helper.service`

Always run scripts from **`runtime/service`**, not the source `service/` folder (`APP_HOME` is `runtime/`).

## 2. Foreground mode

### Windows

```bat
cd runtime\service
run.cmd
```

### Linux

```bash
cd runtime/service
./run.sh
```

| Input | Effect |
|-------|--------|
| `exit` + Enter | Stop all workers, exit process |
| Ctrl+C | Same via JVM shutdown hook |
| Add/edit/delete JSON under `config/` | Live reconcile (~400 ms debounce) |

### Manual java invocation

```bash
java -jar runtime/executable/agent-runner.jar \
  --config-dir runtime/config \
  --state-dir runtime/state \
  --interactive
```

| Flag | Default | Meaning |
|------|---------|---------|
| `--agent-command` | `agent` | Cursor CLI binary/script name |
| `--health-check-seconds` | `10` | Dead PID reap + log rotation interval |
| `--interactive` | off | Read stdin for `exit` |
| `--admin-http` / `--no-admin-http` | on | Enable/disable fleet admin console (see §11) |
| `--admin-bind` / `--admin-port` | `127.0.0.1` / `7400` | Console listen address (see §11) |
| `--worker-os-user` / `WORKER_OS_USER` | unset | Linux/Docker: run workers as this OS user (see §12) |

## 3. Windows service (NSSM)

Requires **Administrator** and **NSSM** on `PATH`.

```bat
cd runtime\service
install.cmd
start.cmd
```

Service name: **`CursorAgentHelper`**.

| Script | Effect |
|--------|--------|
| `start.cmd` | `nssm start` → Java bootstrap starts enabled workers |
| `stop.cmd` | `nssm stop` → shutdown hook stops all workers |
| `uninstall.cmd` | Stop + remove service |

`install.cmd` prepends cursor-agent + Git for Windows to the service `PATH`. Git on PATH is required so workers register remotes (otherwise My Machines shows `repos: []`).

## 4. Linux systemd

```bash
cd runtime/service
sudo ./install.sh
sudo ./start.sh
```

User unit (no root):

```bash
SYSTEMD_USER=1 ./install.sh
SYSTEMD_USER=1 ./start.sh
```

| Script | Effect |
|--------|--------|
| `install.sh` | Render + enable `cursor-agent-helper.service`, write `env.file` |
| `start.sh` / `stop.sh` | `systemctl` start/stop |
| `uninstall.sh` | Disable and remove unit |

Put `CURSOR_AGENT_HELPER_API_KEY=…` in `runtime/service/env.file` for unattended auth.

## 5. Docker Compose

### Demo / tests (mock agent, no GitHub secrets)

```bash
mvn package
docker compose -f docker/docker-compose.yml up --build -d
```

- Image: Eclipse Temurin 21 + `git` + `gh` + Maven + Docker CLI client (no daemon)  
- Default `AGENT_COMMAND=mock-agent` (see `docker/mock-agent.sh`)  
- **Ephemeral runtime (default):** `config` / `admin` / `state` / `checkout` stay inside the container. `docker compose … down -v` or removing the container discards them (working copies and console auth — remotes still have the code).  
- **Host-backed (optional):** add `docker/docker-compose.persist.yml` to bind-mount `../runtime/{config,admin,state,checkout}` when you want to inspect or keep dirs across recreate.

```bash
docker compose -f docker/docker-compose.yml -f docker/docker-compose.persist.yml up --build -d
```

### GitHub-enabled (HTTPS token primary)

1. Copy `docker/.env.example` → `docker/.env` and set `GH_TOKEN`, `GIT_AUTHOR_*`, and `CURSOR_AGENT_HELPER_API_KEY`.
2. Put a real Cursor `agent` on the image `PATH` (or set `AGENT_COMMAND` to its path).
3. Start with the git override:

```bash
docker compose -f docker/docker-compose.yml -f docker/docker-compose.git.yml --env-file docker/.env up --build -d
```

The entrypoint configures HTTPS auth for `github.com` / `gist.github.com` and exports `GH_TOKEN` for `gh`. Classic PATs need at least `repo`; fine-grained tokens need Contents (and Pull requests if you use `gh pr`).

### Optional SSH keys

```bash
# GIT_SSH_DIR must contain a private key and preferably known_hosts
# Windows Docker Desktop example: GIT_SSH_DIR=C:/Users/You/.ssh
docker compose -f docker/docker-compose.yml -f docker/docker-compose.git.yml -f docker/docker-compose.git-ssh.yml --env-file docker/.env up -d
```

Use `git@github.com:…` remotes when relying on SSH. HTTPS remotes still use the token if set.

### Optional Docker engine access (pick one)

Image has a Docker **client** only. Add **one** overlay — not both.

**A — Host socket** (sibling containers on this Docker host; ≈ root on that host):

```bash
docker compose -f docker/docker-compose.yml -f docker/docker-compose.docker-sock.yml up --build -d
docker compose -f docker/docker-compose.yml -f docker/docker-compose.docker-sock.yml exec agent-helper docker info
```

**B — Remote SSH** (daemon on another machine; no `docker.sock`):

1. Set `DOCKER_HOST=ssh://user@docker-host` and `DOCKER_SSH_DIR` (private key + `known_hosts` that includes that host; same folder as `GIT_SSH_DIR` is fine).
2. Remote user must be allowed to run `docker`.

```bash
docker compose -f docker/docker-compose.yml -f docker/docker-compose.docker-ssh.yml --env-file docker/.env up --build -d
docker compose -f docker/docker-compose.yml -f docker/docker-compose.docker-ssh.yml exec agent-helper docker info
```

Combine either with git/persist overlays as needed. With SSH, bind mounts in `docker run` are paths on the **remote** host.

### Verify GitHub tools in a running container

```bash
docker compose -f docker/docker-compose.yml -f docker/docker-compose.git.yml exec agent-helper git --version
docker compose -f docker/docker-compose.yml -f docker/docker-compose.git.yml exec agent-helper gh --version
docker compose -f docker/docker-compose.yml -f docker/docker-compose.git.yml exec agent-helper gh auth status
```

Stop:

```bash
docker compose -f docker/docker-compose.yml down
```

## 6. Testing

### Windows host

```bat
mvn test
```

Runs portable unit tests and `@EnabledOnOs(WINDOWS)` cases. The Linux mock-agent smoke IT is skipped unless `RUN_LINUX_SMOKE=1`.

### Linux tests via Docker (from Windows / WSL / Git Bash)

```bash
bash scripts/test-linux.sh
```

Builds `cursor-agent-helper-test:local` and runs `mvn test` with `RUN_LINUX_SMOKE=1` inside the container (unit tests + mock-agent lifecycle IT).

**Required for fleet/admin changes:** run this script (or an equivalent Compose bring-up) on local Docker before calling the work done. Host `mvn test` on Windows alone is not enough — isolation, state layout, and later HTTP console behavior are verified in the Linux container.

### Compose smoke (optional manual)

```bash
docker compose -f docker/docker-compose.yml up --build -d
docker compose -f docker/docker-compose.yml logs -f
# Admin console (published 7400:7400; ADMIN_BIND=0.0.0.0 inside the container):
#   http://127.0.0.1:7400/  — see §11 for login gates and auth persistence
docker compose -f docker/docker-compose.yml down
```

Ephemeral by default (ADR-018). Add `-f docker/docker-compose.persist.yml` only when you need host-mounted `runtime/` dirs (also keeps `runtime/admin/admin-auth.json` across recreate — see §11).

## 7. Worker configuration

### File naming

`runtime/config/workers/<name>.json` → worker name `<name>`. Non-worker files may live under `runtime/config/` itself; only `workers/` is scanned.

### Schema

```json
{
  "work_directory": "/home/you/my-repo",
  "enabled": true,
  "connect_workspace": false
}
```

| Field | Required | Notes |
|-------|----------|-------|
| `work_directory` | yes | Absolute path; must exist; should be a git checkout with a remote |
| `enabled` | yes | `true` start/keep; `false` stop |
| `api_key` | no | If omitted/blank, env cascade is used |
| `connect_workspace` | no | Default `false` when absent or null. When `true`, spawn adds Cursor CLI `--connect-workspace` |

Worker JSON files under `runtime/config/workers/` are gitignored. Fleet admin is the web UI/API ([FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md)); do not commit secrets in worker configs.

### Live updates

| Change | Result |
|--------|--------|
| Create enabled JSON | Start worker |
| `enabled: false` | Stop worker |
| Delete JSON | Stop worker |
| Change `work_directory` while enabled | Stop old, start new |
| Change `connect_workspace` while enabled | Restart worker |
| Change effective API key | Restart worker |

## 8. Auth cascade

1. JSON `api_key` (non-blank)  
2. `CURSOR_AGENT_HELPER_API_KEY`  
3. `CURSOR_API_KEY`  

Passed to the worker as `CURSOR_API_KEY` only. State files store a fingerprint (`api_key_source`), never the secret.

## 9. State and logs

| Path | Purpose |
|------|---------|
| `runtime/state/index.json` | Human-readable summary |
| `runtime/state/<name>/worker.json` | PID, paths, status for one worker |
| `runtime/state/<name>/data/` | Per-worker `CURSOR_DATA_DIR` |
| `runtime/state/<name>/out.log` | Worker stdout |
| `runtime/state/<name>/err.log` | Worker stderr |

Log rotation: active logs at **10 MB**; rotated `*.old.log` older than **30 days** deleted (helper walks each worker home). Admin UI reads tails via `GET /api/agents/{name}/logs` (see [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md)).

## 10. My Machines picker

| Appearance | Meaning |
|------------|---------|
| Monitor icon, selectable | Self-hosted worker with registered git remote(s) |
| Grayed / `repos: []` | Connected but no remote registered (wrong dir, not a git repo, or Git missing on PATH) |
| Plug icon | Cursor **Cloud** environment (not this helper) |

### Fix grayed workers

1. Confirm `work_directory` is the repo root (`git remote -v`).  
2. Confirm Git is on the helper’s PATH.  
3. Restart the worker (toggle `enabled`, or restart the helper).  
4. Refresh the picker.

## 11. Fleet admin (UI)

Workers are managed via the authenticated admin UI/HTTP API over JSON configs and checkouts — [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md), [FLEET-UI.md](./FLEET-UI.md). No Ask admin agent; no fleet-manager meta-agent. The helper still only reacts to `config/workers/*.json` changes (no process kills from the admin path).

### Bind, flags, and env

| Setting | Default | Notes |
|---------|---------|-------|
| Bind address | `127.0.0.1` | `--admin-bind` or `ADMIN_BIND` |
| Port | `7400` | `--admin-port` or `ADMIN_PORT` (`0` = ephemeral) |
| HTTP enabled | on | `--admin-http` / `ADMIN_HTTP=1` (default); `--no-admin-http` / `ADMIN_HTTP=0` disables |

On a host machine (or the end of a tunnel), keep the default **localhost** bind so the console is not exposed on other interfaces. Compose sets `ADMIN_BIND=0.0.0.0` **inside the container** so the published `7400:7400` mapping is reachable from the host; still open the UI at `http://127.0.0.1:7400/`.

### Bootstrap credentials and auth file

- Auth lives at `runtime/admin/admin-auth.json` (sibling of `config/` / `state/` — not under worker state).
- On first start with no auth file, the process bootstraps username **`admin`** with a default password and sets **must change password**. Change that password on first login before Agents is available. TOTP is optional (Account); if any device is enrolled, login requires a code. Do not treat the bootstrap password as a long-lived secret.
- If an older install still has `runtime/state/admin-auth.json`, the helper moves it to `runtime/admin/` once on startup.
- Gate pages and auth flow: [FLEET-UI.md](./FLEET-UI.md) (Screens / auth map).

**Do not commit** `admin-auth.json`, worker `api_key` values, `docker/.env`, or other secrets. Auth belongs under gitignored `runtime/admin/`; worker secrets stay out of `runtime/state/`.

### Docker: ephemeral auth and persist overlay

Default Compose runtime dirs are **inside the container** (ADR-018). Recreating the container **loses** `admin-auth.json` unless you use the persist overlay:

```bash
docker compose -f docker/docker-compose.yml -f docker/docker-compose.persist.yml up --build -d
```

That bind-mounts host `runtime/admin` (and config/state/checkout), so console auth survives recreate.

### Console smoke checklist

1. `docker compose -f docker/docker-compose.yml up --build -d` (or with persist overlay if you need durable auth).
2. Open `http://127.0.0.1:7400/` — change the default password; enroll TOTP from Account only if you want it.
3. Reach **Agents** and exercise the flows you changed; screen/API expectations are in [FLEET-UI.md](./FLEET-UI.md) (Screens / auth map). Completion gate for fleet/admin work: [FLEET-UI.md](./FLEET-UI.md) § Verification.
4. Fleet/admin code changes still require `bash scripts/test-linux.sh` on local Docker (see §6) — host Windows `mvn test` alone is not enough.
5. Optional lightweight check: `curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:7400/` should return `200` once the container is up (UI shell only; not a substitute for login/Agents smoke).

## 12. Worker OS principal isolation (ADR-016)

By default workers inherit the helper’s OS user. On **Linux/Docker** you can run every worker as a shared dedicated account (e.g. `agentworker`) so a compromised agent cannot freely read helper secrets or sibling homes.

| Mode | Behavior |
|------|----------|
| Unset (default) | Workers spawn as the helper process user (backward compatible) |
| `WORKER_OS_USER=agentworker` or `--worker-os-user agentworker` | Spawn via `runuser -u … --`; helper `chown`s each worker’s `state/<name>/` and `work_directory` before start |
| **Windows** | Not wired yet — setting the flag **fails loudly** at spawn (no silent no-op) |

**Requirements:** helper must be able to `chown` and `runuser` (typically root, or equivalent capabilities). Install `util-linux` for `runuser`. The worker user **must differ** from the helper process user (setting `WORKER_OS_USER` to the same account fails loudly). One OS user per worker is out of scope; shared `agentworker` separates workers from the helper but not from each other.

### Host Linux setup

```bash
sudo bash scripts/setup-worker-user.sh agentworker /path/to/runtime
export WORKER_OS_USER=agentworker
# then start the helper as root/service account that can chown + runuser
```

### Docker

The image creates user `agentworker`. Enable isolation with the overlay (helper stays root):

```bash
docker compose -f docker/docker-compose.yml -f docker/docker-compose.isolation.yml up --build -d
```

Verify a worker PID’s user inside the container (`ps -o user= -p <pid>` should show `agentworker` when isolation is on).

## 13. Troubleshooting

| Symptom | Check |
|---------|--------|
| Jar missing | `mvn package` |
| `agent` not found | Cursor CLI install; PATH / `CURSOR_AGENT_DIR` / `AGENT_COMMAND` |
| Grayed My Machines | Git remote + Git on PATH; restart workers |
| `WorkerDaemonAlreadyRunningError` | Unique `state/<name>/data`; stale `worker.lock` cleared on start |
| Service won’t stop agents | Prefer `stop.cmd` / `stop.sh`; wait for graceful window |
| Linux smoke fails locally | Use `scripts/test-linux.sh` (needs Docker) |
| Console unreachable in Compose | Confirm port `7400` published; container uses `ADMIN_BIND=0.0.0.0` (see §11) |
| Login resets after Compose recreate | Ephemeral state (ADR-018); use persist overlay or expect re-bootstrap |
| Isolation fails on Windows | Unset `WORKER_OS_USER` — Windows principal switch is deferred |
| `runuser` / `chown` errors | Helper needs privileges; install util-linux; see §12 |

## 14. Upgrade

1. Stop helper (`stop.cmd` / `stop.sh` / Compose down / `exit`)  
2. `mvn package`  
3. Start again; re-run `install.cmd` / `install.sh` if service parameters changed  

## 15. Related design docs

- [index.md](./index.md) — documentation map
- [ARCHITECTURE.md](./ARCHITECTURE.md)
- [DECISIONS.md](./DECISIONS.md)
- [DESIGN.md](./DESIGN.md)
- [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md)
- [FLEET-UI.md](./FLEET-UI.md)
- [FLEET-MANAGER.md](./FLEET-MANAGER.md)

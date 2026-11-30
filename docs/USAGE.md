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
  --log-dir runtime/state/log \
  --interactive
```

| Flag | Default | Meaning |
|------|---------|---------|
| `--agent-command` | `agent` | Cursor CLI binary/script name |
| `--health-check-seconds` | `10` | Dead PID reap + log rotation interval |
| `--interactive` | off | Read stdin for `exit` |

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

- Image: Eclipse Temurin 21 + `git` + `gh` + Maven  
- Default `AGENT_COMMAND=mock-agent` (see `docker/mock-agent.sh`)  
- Mounts: `runtime/config`, `runtime/state`, `runtime/checkout`  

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

## 7. Worker configuration

### File naming

`runtime/config/<name>.json` → worker name `<name>`.

### Schema

```json
{
  "work_directory": "/home/you/my-repo",
  "enabled": true
}
```

| Field | Required | Notes |
|-------|----------|-------|
| `work_directory` | yes | Absolute path; must exist; should be a git checkout with a remote |
| `enabled` | yes | `true` start/keep; `false` stop |
| `api_key` | no | If omitted/blank, env cascade is used |

`fleet-manager.json` is the only config file committed to git. Other worker JSON files are gitignored.

### Live updates

| Change | Result |
|--------|--------|
| Create enabled JSON | Start worker |
| `enabled: false` | Stop worker |
| Delete JSON | Stop worker |
| Change `work_directory` while enabled | Stop old, start new |
| Change effective API key | Restart worker |

## 8. Auth cascade

1. JSON `api_key` (non-blank)  
2. `CURSOR_AGENT_HELPER_API_KEY`  
3. `CURSOR_API_KEY`  

Passed to the worker as `CURSOR_API_KEY` only. State files store a fingerprint (`api_key_source`), never the secret.

## 9. State and logs

| Path | Purpose |
|------|---------|
| `runtime/state/<name>.json` | PID, paths, status for one worker |
| `runtime/state/index.json` | Human-readable summary |
| `runtime/state/data/<name>/` | Per-worker `CURSOR_DATA_DIR` |
| `runtime/state/log/<name>.out.log` | Worker stdout |
| `runtime/state/log/<name>.err.log` | Worker stderr |

Log rotation: active logs at **10 MB**; rotated `*.old.log` older than **30 days** deleted.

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

## 11. Fleet manager

Config: `runtime/config/fleet-manager.json`  
Skill: `runtime/.agents/skills/fleet-manager/SKILL.md`

Toggle JSON only—do not teach the fleet-manager to kill worker PIDs directly.

## 12. Troubleshooting

| Symptom | Check |
|---------|--------|
| Jar missing | `mvn package` |
| `agent` not found | Cursor CLI install; PATH / `CURSOR_AGENT_DIR` / `AGENT_COMMAND` |
| Grayed My Machines | Git remote + Git on PATH; restart workers |
| `WorkerDaemonAlreadyRunningError` | Unique `state/data/<name>`; stale `worker.lock` cleared on start |
| Service won’t stop agents | Prefer `stop.cmd` / `stop.sh`; wait for graceful window |
| Linux smoke fails locally | Use `scripts/test-linux.sh` (needs Docker) |

## 13. Upgrade

1. Stop helper (`stop.cmd` / `stop.sh` / Compose down / `exit`)  
2. `mvn package`  
3. Start again; re-run `install.cmd` / `install.sh` if service parameters changed  

## 14. Related design docs

- [index.md](./index.md) — documentation map
- [ARCHITECTURE.md](./ARCHITECTURE.md)
- [DECISIONS.md](./DECISIONS.md)
- [DESIGN.md](./DESIGN.md)
- [FLEET-MANAGER.md](./FLEET-MANAGER.md)

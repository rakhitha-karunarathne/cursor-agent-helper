# Cursor Agent Helper

**Run and manage multiple Cursor My Machines (self-hosted) agents on Windows or Linux from simple JSON config files.**

Cursor Agent Helper is an open-source supervisor for the Cursor Agent CLI. It watches a config folder, starts one `agent worker` per enabled project checkout, and stops workers when you disable or delete their config. Use it to keep several local repositories online for Cursor Cloud Agents / My Machines without opening a terminal for each worker by hand.

Ideal if you want:

- **Multiple Cursor self-hosted workers** on one PC, server, or container host  
- **File-based control** (add JSON → start agent; flip `enabled` → stop)  
- A **Windows service** (NSSM), **Linux systemd** unit, **Docker Compose**, or an interactive foreground process  
- Clear **logs and state** for debugging which agents are running  

> Official Cursor docs: [My Machines (self-hosted workers)](https://cursor.com/docs/cloud-agent/self-hosted/my-machines)

---

## Features

### Config-driven agent lifecycle
Control each worker with a small JSON file. No custom dashboard required—drop a file into `runtime/config/workers/` and the helper starts the matching Cursor agent worker within about a second.

### Multi-repo My Machines on one host
Run many workers at once (one per git checkout). Each worker gets its own name, work directory, and isolated data folder so Cursor can route Cloud Agent tool calls to the right machine and repository.

### Live start, stop, and restart
- **Start** — create or enable a config (`enabled: true`)  
- **Stop** — set `enabled: false` or delete the file  
- **Restart on path change** — update `work_directory` and the old process is replaced  

### Windows, Linux, or Docker
- **Windows:** NSSM service `CursorAgentHelper` or `run.cmd`  
- **Linux:** systemd unit via `install.sh` / `start.sh`, or foreground `run.sh`  
- **Docker:** `docker/docker-compose.yml` for a containerized supervisor (mock agent for tests; point `AGENT_COMMAND` at a real CLI for production)

In interactive mode, type **`exit`** to shut down every worker cleanly (Ctrl+C works too).

### Safe shutdown
Stopping the helper (service stop, systemd stop, container stop, `exit`, or Ctrl+C) terminates **all** managed agent processes—not just the Java supervisor.

### Auth that fits automation
Supports per-worker `api_key`, or environment variables `CURSOR_AGENT_HELPER_API_KEY` / `CURSOR_API_KEY`. Secrets are not written into state files.

### Built for the My Machines picker
Workers are started with `--worker-dir` on real git checkouts and Git on PATH so remotes register correctly. That keeps machines selectable in Cursor’s remote picker instead of grayed out with an empty repo list.

### Human-readable state and rotating logs
Inspect `runtime/state/index.json` for running PIDs and paths. Per-worker stdout/stderr logs rotate at 10 MB and old rotated files are cleaned up after 30 days.

### Fleet admin (web UI)
Operators manage workers through an authenticated admin UI/API over the same JSON configs and checkouts (no database, no meta-agent): list/enable, add (clone), edit/delete, and log tails. First login forces a password change; TOTP is optional (required at login only after enrollment). Default console: `http://127.0.0.1:7400/` (Compose publishes `7400`). Auth file: `runtime/admin/admin-auth.json`. Runbook: [docs/USAGE.md](docs/USAGE.md) §11; contracts: [docs/FLEET-WORKFLOWS.md](docs/FLEET-WORKFLOWS.md), [docs/FLEET-UI.md](docs/FLEET-UI.md).

### Optional Linux worker isolation
On Linux/Docker, set `WORKER_OS_USER` (or use `docker-compose.isolation.yml`) so workers run as a dedicated OS user via `runuser` ([USAGE.md](docs/USAGE.md) §12, ADR-016). Windows isolation is not wired yet.

### Maven publish into a clear runtime layout
`mvn package` builds a shaded JAR and copies Windows `.cmd`, Linux `.sh`, and the systemd unit into `runtime/service/`.

---

## How it works

| You do | Helper does |
|--------|-------------|
| Add `runtime/config/workers/<name>.json` with `enabled: true` | Starts `agent worker --worker-dir … --name <name>` |
| Set `enabled: false` | Stops that worker |
| Delete the JSON | Stops that worker |
| Change `work_directory` while enabled | Restarts on the new path |
| Stop the helper (`exit`, Ctrl+C, `stop.cmd` / `stop.sh`, or Compose stop) | Stops **all** workers |

---

## Prerequisites

- **JDK 21+** and **Maven 3.9+** (or Docker for Linux builds/tests)
- **Cursor Agent CLI** (`agent`) on the host PATH (or `AGENT_COMMAND`)
- **Git** on PATH (needed so My Machines can see each worker’s git remote)
- **Node.js 22.20+** (`npx`) if you develop in Cursor and need the repo’s agent skills
- **Windows service:** NSSM  
- **Linux service:** systemd  
- A **personal Cursor API key** recommended for unattended runs  
  (`CURSOR_AGENT_HELPER_API_KEY` or `CURSOR_API_KEY`, or per-worker `api_key`)

---

## Development setup (agent skills)

Agent skill packs are **not** committed. They are pinned in `skills-lock.json` and restored locally:

```powershell
# Windows
.\scripts\setup-dev-skills.ps1
```

```bash
# Linux / macOS / Git Bash
bash scripts/setup-dev-skills.sh
```

Full steps (AI-readable): [docs/DEV-SETUP.md](docs/DEV-SETUP.md). Then build with `mvn test` / `mvn package` as usual.

---

## Quick start (Windows foreground)

```bat
mvn package
cd runtime\service
run.cmd
```

## Quick start (Linux foreground)

```bash
mvn package
cd runtime/service
./run.sh
```

## Quick start (Windows service)

Run as Administrator:

```bat
mvn package
cd runtime\service
install.cmd
start.cmd
```

## Quick start (Linux systemd)

```bash
mvn package
cd runtime/service
sudo ./install.sh    # or SYSTEMD_USER=1 ./install.sh
sudo ./start.sh
```

## Quick start (Docker Compose)

```bash
mvn package
docker compose -f docker/docker-compose.yml up --build -d
```

By default `config` / `admin` / `state` / `checkout` stay **inside** the container (lost on remove — including admin auth). Add `-f docker/docker-compose.persist.yml` to bind-mount host `runtime/{config,admin,state,checkout}`. Compose publishes the admin console on host port **7400** (`ADMIN_BIND=0.0.0.0` in-container). Open `http://127.0.0.1:7400/` after start. Default image uses a **mock** `agent` for demos/tests.

For real GitHub work (`git` + `gh` with HTTPS token, optional SSH), copy `docker/.env.example` → `docker/.env` and:

```bash
docker compose -f docker/docker-compose.yml -f docker/docker-compose.git.yml --env-file docker/.env up --build -d
```

See [docs/USAGE.md](docs/USAGE.md) (Docker section) and [ADR-014](docs/DECISIONS.md).

---

## Add a worker

Prefer the admin console (**Agents → Add**), or drop a JSON file by hand:

1. Create `runtime/config/workers/<name>.json`.
2. Point `work_directory` at a **git checkout with a remote**:

```json
{
  "work_directory": "/home/you/my-repo",
  "enabled": true,
  "connect_workspace": false
}
```

Set `connect_workspace` to `true` to pass `--connect-workspace` to the Cursor agent worker (also editable in the console).

3. The filename without `.json` is the worker name.

Check status: `runtime/state/index.json` and `runtime/state/<name>/out.log` (or **Logs** in the console).

---

## Authentication

1. `api_key` in the worker JSON (optional)  
2. `CURSOR_AGENT_HELPER_API_KEY`  
3. `CURSOR_API_KEY`  

The helper passes the resolved key to the worker as `CURSOR_API_KEY` and never stores the secret in state.

---

## Testing

| Host | Command |
|------|---------|
| Windows | `mvn test` (portable + Windows OS tests; Linux smoke skipped without env) |
| Linux via Docker | `bash scripts/test-linux.sh` (builds image, runs `mvn test` with `RUN_LINUX_SMOKE=1` + mock-agent lifecycle) |

---

## Project layout

```
cursor-agent-helper/
├── src/                    # Java supervisor + admin console + tests
├── service/                # .cmd / .sh / systemd unit (copied to runtime/service)
├── docker/                 # Dockerfile, compose, mock-agent
├── scripts/                # test-linux.sh, setup-dev-skills.*
├── skills-lock.json        # Pinned agent skills (restore with setup-dev-skills)
├── templates/              # Example worker JSON
├── docs/                   # Architecture, decisions, usage, fleet contracts, DEV-SETUP
└── runtime/                # Operational root after `mvn package`
    ├── config/workers/     # Worker JSON
    ├── admin/              # Console auth
    ├── state/              # Per-worker homes + index
    └── checkout/           # Cloned repos
```

---

## Documentation

- **[docs/index.md](docs/index.md)** — documentation map  
- **[Dev setup](docs/DEV-SETUP.md)** — restore agent skills, first-time contributor bootstrap  
- **[Usage](docs/USAGE.md)** — configs, console, Windows/Linux/Docker ops, isolation, troubleshooting  
- **[Fleet workflows](docs/FLEET-WORKFLOWS.md)** · **[Fleet UI](docs/FLEET-UI.md)**  
- **[Architecture](docs/ARCHITECTURE.md)** · **[Decisions](docs/DECISIONS.md)** · **[Design](docs/DESIGN.md)**  

---

## Keywords

Cursor Agent Helper · Cursor My Machines · self-hosted Cursor agents · Windows Linux Docker agent worker manager · JSON config agent supervisor · NSSM systemd Compose · multi-repo Cursor Cloud Agents · `agent worker` automation

---

## License

See [LICENSE](LICENSE).

# Cursor Agent Helper

**Run and manage multiple Cursor My Machines (self-hosted) agents on Windows from simple JSON config files.**

Cursor Agent Helper is an open-source Windows supervisor for the Cursor Agent CLI. It watches a config folder, starts one `agent worker` per enabled project checkout, and stops workers when you disable or delete their config. Use it to keep several local repositories online for Cursor Cloud Agents / My Machines without opening a terminal for each worker by hand.

Ideal if you want:

- **Multiple Cursor self-hosted workers** on one PC or build machine  
- **File-based control** (add JSON → start agent; flip `enabled` → stop)  
- A **Windows service** (NSSM) or an interactive foreground process  
- Clear **logs and state** for debugging which agents are running  

> Official Cursor docs: [My Machines (self-hosted workers)](https://cursor.com/docs/cloud-agent/self-hosted/my-machines)

---

## Features

### Config-driven agent lifecycle
Control each worker with a small JSON file. No custom dashboard required—drop a file into `runtime/config/` and the helper starts the matching Cursor agent worker within about a second.

### Multi-repo My Machines on one host
Run many workers at once (one per git checkout). Each worker gets its own name, work directory, and isolated data folder so Cursor can route Cloud Agent tool calls to the right machine and repository.

### Live start, stop, and restart
- **Start** — create or enable a config (`enabled: true`)  
- **Stop** — set `enabled: false` or delete the file  
- **Restart on path change** — update `work_directory` and the old process is replaced  

### Windows service or interactive CLI
Install as the **CursorAgentHelper** NSSM service for unattended use, or run `run.cmd` in the foreground. In interactive mode, type **`exit`** to shut down every worker cleanly (Ctrl+C works too).

### Safe shutdown
Stopping the helper (service stop, `exit`, or Ctrl+C) terminates **all** managed agent processes—not just the Java supervisor.

### Auth that fits automation
Supports per-worker `api_key`, or environment variables `CURSOR_AGENT_HELPER_API_KEY` / `CURSOR_API_KEY`. Secrets are not written into state files.

### Built for the My Machines picker
Workers are started with `--worker-dir` on real git checkouts and Git on PATH so remotes register correctly. That keeps machines selectable in Cursor’s remote picker instead of grayed out with an empty repo list.

### Human-readable state and rotating logs
Inspect `runtime/state/index.json` for running PIDs and paths. Per-worker stdout/stderr logs rotate at 10 MB and old rotated files are cleaned up after 30 days.

### Fleet-manager skill (optional)
A dedicated worker can live in `runtime/` and, via the fleet-manager skill, checkout repos and create/enable/disable agent configs by editing files only—without killing processes itself.

### Maven publish into a clear runtime layout
`mvn package` builds a shaded JAR and copies service scripts into `runtime/` so install/run paths stay stable and operational data stays out of git.

---

## How it works

| You do | Helper does |
|--------|-------------|
| Add `runtime/config/<name>.json` with `enabled: true` | Starts `agent worker --worker-dir … --name <name>` |
| Set `enabled: false` | Stops that worker |
| Delete the JSON | Stops that worker |
| Change `work_directory` while enabled | Restarts on the new path |
| Stop the helper (`exit`, Ctrl+C, or `stop.cmd`) | Stops **all** workers |

---

## Prerequisites

- **JDK 21+** and **Maven 3.9+**
- **Cursor Agent CLI** (`agent`) — usually `%LOCALAPPDATA%\cursor-agent`
- **Git for Windows** (needed so My Machines can see each worker’s git remote)
- **NSSM** (only if installing as a Windows service)
- A **personal Cursor API key** recommended when running as Local System  
  (`CURSOR_AGENT_HELPER_API_KEY` or `CURSOR_API_KEY`, or per-worker `api_key`)

---

## Quick start (foreground)

```bat
mvn package
cd runtime\service
run.cmd
```

Type `exit` and press Enter to stop all workers and quit.

## Quick start (Windows service)

Run as Administrator:

```bat
mvn package
cd runtime\service
install.cmd
start.cmd
```

| Script | Action |
|--------|--------|
| `install.cmd` | Register NSSM service `CursorAgentHelper` |
| `start.cmd` | Start service (starts enabled workers) |
| `stop.cmd` | Stop service (stops all workers) |
| `uninstall.cmd` | Remove service |
| `run.cmd` | Foreground / interactive (no NSSM) |

---

## Add a worker

1. Copy a template:

```bat
copy templates\worker.example.json runtime\config\my-repo.json
```

2. Point `work_directory` at a **git checkout with a remote** (required for a selectable My Machines entry):

```json
{
  "work_directory": "D:\\dev\\my-repo",
  "enabled": true
}
```

3. The filename without `.json` is the worker name (`my-repo.json` → `my-repo`).

Check status:

- `runtime\state\index.json`
- `runtime\state\log\<name>.out.log`

Only `runtime/config/fleet-manager.json` is version-controlled. Other worker JSON files stay local (gitignored).

---

## Authentication

Resolution order:

1. `api_key` in the worker JSON (optional)
2. `CURSOR_AGENT_HELPER_API_KEY`
3. `CURSOR_API_KEY`

The helper passes the resolved key to the worker as `CURSOR_API_KEY` and never stores the secret in state.

---

## Project layout

```
cursor-agent-helper/
├── src/                    # Java supervisor
├── service/                # Script source (copied to runtime/service on build)
├── templates/              # Example worker JSON
├── docs/USAGE.md           # Detailed usage guide
├── runtime/                # Operational root after `mvn package`
│   ├── executable/         # agent-runner.jar
│   ├── service/            # install/start/stop/run/uninstall.cmd
│   ├── config/             # Worker JSON control plane
│   ├── state/log|data      # Logs + per-worker agent data (not committed)
│   ├── checkout/           # Optional clones (fleet-manager)
│   └── .agents/skills/     # fleet-manager skill
└── _bmad-output/           # Design / architecture notes
```

---

## Documentation

- **[Usage guide](docs/USAGE.md)** — configs, auth, service ops, troubleshooting, My Machines picker  
- `_bmad-output/project-knowledge/` — architecture overview  
- `_bmad-output/design/` — design narrative and decision records  

---

## Keywords

Cursor Agent Helper · Cursor My Machines · self-hosted Cursor agents · Windows agent worker manager · JSON config agent supervisor · NSSM Cursor service · multi-repo Cursor Cloud Agents · `agent worker` automation

---

## License

See [LICENSE](LICENSE).

# cursor-agent-helper

Config-driven supervisor for [Cursor My Machines](https://cursor.com/docs/cloud-agent/self-hosted/my-machines) workers on Windows.

Drop a JSON file into `runtime/config/`, and **CursorAgentHelper** starts an `agent worker` for that checkout. Edit or delete the file to stop it. Run in the foreground for debugging, or as an NSSM Windows service.

## What it does

| You do | Helper does |
|--------|-------------|
| Add `runtime/config/<name>.json` with `enabled: true` | Starts `agent worker --worker-dir … --name <name>` |
| Set `enabled: false` | Stops that worker |
| Delete the JSON | Stops that worker |
| Change `work_directory` while enabled | Restarts on the new path |
| Stop the helper (`exit`, Ctrl+C, or `stop.cmd`) | Stops **all** workers |

## Prerequisites

- **JDK 21+** and **Maven 3.9+**
- **Cursor Agent CLI** (`agent`) — usually `%LOCALAPPDATA%\cursor-agent`
- **Git for Windows** (workers register remotes for the My Machines picker)
- **NSSM** (only if installing as a Windows service)
- Auth: personal Cursor API key recommended for service/Local System  
  (`CURSOR_AGENT_HELPER_API_KEY` or `CURSOR_API_KEY`, or per-worker `api_key`)

## Quick start (foreground)

```bat
mvn package
cd runtime\service
run.cmd
```

Type `exit` and press Enter to stop all workers and quit (Ctrl+C also works).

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

## Add a worker

1. Copy a template:

```bat
copy templates\worker.example.json runtime\config\my-repo.json
```

2. Edit `work_directory` to a **git checkout** (must have a remote — otherwise My Machines shows the worker grayed with `repos: []`):

```json
{
  "work_directory": "D:\\dev\\my-repo",
  "enabled": true
}
```

3. Filename without `.json` is the worker name (`my-repo.json` → `my-repo`).

Within about a second the helper starts the worker. Check:

- `runtime\state\index.json`
- `runtime\state\log\<name>.out.log`

Only `runtime/config/fleet-manager.json` is version-controlled. Other worker JSON files stay local.

## Auth

Resolution order:

1. `api_key` in the worker JSON (optional)
2. `CURSOR_AGENT_HELPER_API_KEY`
3. `CURSOR_API_KEY`

The resolved key is passed to the child as `CURSOR_API_KEY` and is **never** written to state files.

## Layout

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

`mvn package` publishes the shaded jar to `runtime/executable/agent-runner.jar` and copies `service/*.cmd` → `runtime/service/`.

## Fleet manager

`runtime/config/fleet-manager.json` points a worker at `runtime/`. Its skill (`.agents/skills/fleet-manager`) can checkout repos under `runtime/checkout/` and create/enable/disable worker configs by editing files only — it does not kill processes itself.

## Docs

- **[Usage guide](docs/USAGE.md)** — configs, auth, service ops, troubleshooting, My Machines picker
- `_bmad-output/project-knowledge/` — architecture scan
- `_bmad-output/design/` — narrative and ADRs

## License

See [LICENSE](LICENSE).

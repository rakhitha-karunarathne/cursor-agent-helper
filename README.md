# cursor-agent-helper

Windows service / CLI that watches JSON worker configs and runs Cursor `agent worker` processes (My Machines).

## Quick start

```bat
mvn package
cd runtime\service
run.cmd
```

Or install as a Windows service (Administrator):

```bat
cd runtime\service
install.cmd
start.cmd
```

Foreground interactive mode: type `exit` + Enter to stop all workers.

## Layout

```
runtime/
  executable/     # agent-runner.jar (from mvn package)
  service/        # install/start/stop/run/uninstall.cmd
  config/         # worker JSON (only fleet-manager.json is versioned)
  state/log|data  # runtime state (not versioned)
  checkout/       # optional clones managed by fleet-manager
src/              # Java supervisor
service/          # script source (copied into runtime/service on build)
templates/        # example worker JSON
```

## Worker config

```json
{
  "work_directory": "D:\\dev\\my-repo",
  "enabled": true
}
```

Optional `api_key`, else `CURSOR_AGENT_HELPER_API_KEY`, else `CURSOR_API_KEY`.

## Docs

BMAD design notes: `_bmad-output/design/` and `_bmad-output/project-knowledge/`.

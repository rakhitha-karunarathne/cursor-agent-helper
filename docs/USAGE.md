# Usage guide

This guide covers day-to-day operation of **CursorAgentHelper** after a successful `mvn package`.

## 1. Build

From the repo root:

```bat
mvn test package
```

Produces:

- `target/agent-runner-1.0.0.jar` (shaded)
- `runtime/executable/agent-runner.jar`
- `runtime/service/*.cmd` (from `service/`)

Always run scripts from **`runtime\service`**, not from the source `service\` folder (paths assume `APP_HOME` is `runtime\`).

## 2. Foreground mode

```bat
cd runtime\service
run.cmd
```

What you should see:

- Bootstrap of any `enabled: true` configs under `runtime\config`
- Prompt: type `exit` to quit

| Input | Effect |
|-------|--------|
| `exit` + Enter | Stop all workers, exit process |
| Ctrl+C | Same via JVM shutdown hook |
| Add/edit/delete JSON under `config\` | Live reconcile (~400 ms debounce) |

Environment used by `run.cmd`:

- Prepends `%LOCALAPPDATA%\cursor-agent` and `C:\Program Files\Git\cmd` to `PATH`
- Same `--config-dir`, `--state-dir`, `--log-dir` as the Windows service

### Manual java invocation

```bat
java -jar runtime\executable\agent-runner.jar ^
  --config-dir runtime\config ^
  --state-dir runtime\state ^
  --log-dir runtime\state\log ^
  --interactive
```

Optional flags:

| Flag | Default | Meaning |
|------|---------|---------|
| `--agent-command` | `agent` | Cursor CLI binary/script name |
| `--health-check-seconds` | `10` | Dead PID reap + log rotation interval |
| `--interactive` | off | Read stdin for `exit` |

## 3. Windows service mode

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

### Service account

Default is **Local System**. Prefer API key auth:

```bat
setx CURSOR_AGENT_HELPER_API_KEY "your-personal-user-api-key"
```

(Or set the variable in the NSSM environment UI.)

To use interactive `agent login` instead: `nssm edit CursorAgentHelper` → **Log on** → your Windows user.

### PATH inside the service

`install.cmd` sets:

```text
PATH=<cursor-agent>;C:\Program Files\Git\cmd;%PATH%
```

Git on PATH is required so each worker can register its `git remote`. Without Git, My Machines shows workers with empty `repos: []` (grayed out).

After changing `install.cmd` / `env.cmd`, re-run `install.cmd`.

## 4. Worker configuration

### File naming

`runtime/config/<name>.json` → worker name `<name>`.

Examples: `java-list.json`, `sms_broker_service.json`.

### Schema

```json
{
  "work_directory": "D:\\dev\\my-repo",
  "enabled": true
}
```

| Field | Required | Notes |
|-------|----------|-------|
| `work_directory` | yes | Absolute path; must exist; should be a git checkout with a remote |
| `enabled` | yes | `true` start/keep; `false` stop |
| `api_key` | no | If omitted/blank, env cascade is used |

### Templates

```bat
copy templates\worker.example.json runtime\config\my-repo.json
copy templates\fleet-manager.example.json runtime\config\fleet-manager.json
```

`fleet-manager.json` is the only config file committed to git. All other worker JSON files are gitignored.

### Live updates

| Change | Result |
|--------|--------|
| Create enabled JSON | Start worker |
| `enabled: false` | Stop worker |
| Delete JSON | Stop worker |
| Change `work_directory` while enabled | Stop old, start new |
| Change effective API key | Restart worker |

## 5. Auth cascade

1. JSON `api_key` (non-blank)
2. `CURSOR_AGENT_HELPER_API_KEY`
3. `CURSOR_API_KEY`

Passed to the worker process as `CURSOR_API_KEY` only. State files store a fingerprint (`api_key_source`), never the secret.

My Machines workers need a **personal** user API key (or login). Service-account keys are for pools, not personal My Machines.

## 6. State and logs

| Path | Purpose |
|------|---------|
| `runtime/state/<name>.json` | PID, paths, status for one worker |
| `runtime/state/index.json` | Human-readable summary |
| `runtime/state/data/<name>/` | Per-worker `CURSOR_DATA_DIR` (avoids shared `worker.lock`) |
| `runtime/state/log/<name>.out.log` | Worker stdout |
| `runtime/state/log/<name>.err.log` | Worker stderr |
| `runtime/state/log/service.*.log` | NSSM capture of the Java process |

Log rotation (Java):

- Active logs rotate at **10 MB** → `<file>.yyyy-MM-dd-HHmmss.old.log`
- Rotated `*.old.log` older than **30 days** are deleted

## 7. My Machines picker

Workers appear under **My Machines** on [cursor.com/agents](https://cursor.com/agents).

| Appearance | Meaning |
|------------|---------|
| Monitor icon, selectable | Self-hosted worker with registered git remote(s) |
| Grayed / `repos: []` | Connected but no remote registered (wrong dir, not a git repo, or Git missing on PATH) |
| Plug icon | Cursor **Cloud** environment (not this helper) |

### Fix grayed workers

1. Confirm `work_directory` is the repo root (`git remote -v` works there).
2. Confirm Git is on the helper’s PATH (service reinstall after Git PATH fix, or use `run.cmd`).
3. Restart the worker (toggle `enabled`, or stop/start the helper).
4. Refresh the picker.

`fleet-manager` uses `runtime/` as its work directory (not a product git remote). It may stay non-selectable for repo-backed runs — that is expected.

## 8. Fleet manager

Config: `runtime/config/fleet-manager.json`  
Skill: `runtime/.agents/skills/fleet-manager/SKILL.md`

Intended operations (by editing files):

- Clone into `runtime/checkout/<name>/`
- Write `runtime/config/<name>.json`
- Enable / disable / delete agent configs
- Delete checkout trees **only** when `work_directory` is under `checkout/`

Do not teach the fleet-manager to `taskkill` workers — toggle JSON and let the helper reconcile.

## 9. Troubleshooting

| Symptom | Check |
|---------|--------|
| Jar missing | `mvn package` |
| `agent` not found | Cursor CLI install; PATH / `CURSOR_AGENT_DIR` |
| Grayed My Machines | Git remote + Git on PATH; restart workers |
| `WorkerDaemonAlreadyRunningError` | Unique `state/data/<name>`; stale `worker.lock` should be cleared on start |
| Service won’t stop agents | Prefer `stop.cmd`; wait for 15s graceful window |
| Config change ignored | File must end in `.json` and not start with `.`; wait ~1s |

Useful files:

```text
runtime\state\index.json
runtime\state\log\service.err.log
runtime\state\log\<name>.out.log
```

## 10. Upgrade

1. `runtime\service\stop.cmd` (or `exit` in foreground)
2. `mvn package`
3. `start.cmd` or `run.cmd`  
   Re-run `install.cmd` if service parameters or `env.cmd` changed.

## 11. Related design docs

- `_bmad-output/design/design-narrative.md`
- `_bmad-output/design/decision-records.md`
- `_bmad-output/project-knowledge/architecture.md`

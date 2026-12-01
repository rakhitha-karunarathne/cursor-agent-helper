# Deployment Guide — Windows Service

**Date:** 2026-11-30
**Service name:** `CursorAgentHelper`

## Install

```bat
mvn package
cd /d D:\dev\agent_runner\runtime\service
install.cmd
start.cmd
```

Run elevated (Administrator).

## What install configures

| NSSM setting | Value |
|--------------|-------|
| Application | `java.exe` |
| AppParameters | `-jar …\executable\agent-runner.jar --config-dir …\config --state-dir …\state --log-dir …\state\log --agent-command agent` |
| AppDirectory | `runtime\` |
| Start | `SERVICE_AUTO_START` |
| AppStdout / AppStderr | `state\log\service.*.log` |
| AppRotateFiles | `0` (Java rotates) |
| AppStopMethodConsole/Window | 15000 ms |
| AppKillProcessTree | `0` (Java stops agents) |
| AppEnvironmentExtra | `PATH=<cursor-agent>;C:\Program Files\Git\cmd;%PATH%` |

## Account

Defaults to **Local System**. Prefer API key auth. To use interactive `agent login` identity, `nssm edit CursorAgentHelper` → Log on as your user.

## Ops

| Action | Command |
|--------|---------|
| Start | `runtime\service\start.cmd` |
| Stop (also stops agents) | `runtime\service\stop.cmd` |
| Uninstall | `runtime\service\uninstall.cmd` |

## Health checks

- `runtime\state\index.json` — running workers
- `runtime\state\log\*.log` — worker and service logs
- Windows Services MMC — `CursorAgentHelper` status

## Upgrade

1. `stop.cmd`
2. `mvn package`
3. `start.cmd`  
   Re-run `install.cmd` if service parameters or script env changed.

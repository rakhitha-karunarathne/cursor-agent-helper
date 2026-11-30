# Source Tree Analysis

**Date:** 2026-11-30

## Annotated Structure

```
agent_runner/
├── pom.xml                          # Java 21, shade JAR, antrun → runtime/
├── service/                         # NSSM scripts (source of truth)
│   ├── env.cmd                      # SERVICE_NAME, paths under APP_HOME=runtime
│   ├── install.cmd / start.cmd / stop.cmd / uninstall.cmd
├── src/main/java/com/agentrunner/   # Supervisor implementation
├── src/test/java/com/agentrunner/   # Unit tests (fake processes, rotator, auth)
├── runtime/                         # Operational root (after mvn package)
│   ├── executable/agent-runner.jar
│   ├── service/                     # Published copy of service/*.cmd
│   ├── config/                      # Only fleet-manager.json versioned; other workers local
│   ├── checkout/                    # Repo clones for workers
│   ├── state/log/                   # Logs
│   ├── state/data/<worker>/         # Per-worker CURSOR_DATA_DIR
│   ├── .agents/skills/fleet-manager/
│   └── AGENTS.md
├── _bmad/                           # BMAD v7 config + scripts
└── _bmad-output/                    # Generated planning/knowledge docs
    ├── project-knowledge/           # This documentation set
    └── design/                      # Thought-process / ADR pack
```

## Critical Directories

| Path | Why it matters |
|------|----------------|
| `src/main/java/com/agentrunner` | All supervisor logic |
| `service/` | Edit scripts here; build copies to runtime |
| `runtime/config` | Live control plane for workers |
| `runtime/checkout` | Only place fleet-manager may delete repos |
| `runtime/state` | PID/index state + logs + agent data |

## Intentionally Excluded From Ops Tree

- Repo-root `state/` — local/dev leftover; production uses `runtime/state`
- `.agents/skills` at repo root — BMAD/ponytail install; fleet skill is under `runtime/`

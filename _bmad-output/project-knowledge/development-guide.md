# Development Guide

**Date:** 2026-11-30

## Prerequisites

- JDK 21+ (compiler release 21)
- Maven 3.9+
- For service testing: NSSM, Cursor `agent` CLI, Administrator shell for install

## Build

```bash
mvn test package
```

Publishes:

- `target/agent-runner-1.0.0.jar` (shaded)
- `runtime/executable/agent-runner.jar`
- `runtime/service/*.cmd`

## Run without NSSM (foreground)

```bash
java -jar runtime/executable/agent-runner.jar ^
  --config-dir runtime/config ^
  --state-dir runtime/state ^
  --log-dir runtime/state/log
```

## Edit loop

1. Change Java under `src/main/java`
2. `mvn test package`
3. `runtime\service\stop.cmd` then `start.cmd` (or reinstall if script/env paths changed)

## Edit NSSM scripts

Edit `service/*.cmd` (source of truth), then `mvn package` to refresh `runtime/service`.

## Config for local workers

`runtime/config/fleet-manager.json` is version-controlled. All other worker JSON
files under `runtime/config/` are not. Copy a template for new workers:

```bat
copy templates\worker.example.json runtime\config\my-repo.json
```

Set `enabled: true` on fleet-manager (and any new workers) after the service is up.

## Tests

```bash
mvn test
```

Uses temp dirs and a `FakeProcesses` double — does not call real Cursor CLI.

## BMAD

- Config: `_bmad/config.toml`
- Knowledge docs: `_bmad-output/project-knowledge/`
- Design/ADR pack: `_bmad-output/design/`

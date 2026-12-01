# agent_runner - Project Overview

**Date:** 2026-11-30
**Type:** CLI / infra supervisor (Windows service)
**Architecture:** Config-directory reconciler over Cursor self-hosted workers

## Executive Summary

`agent_runner` turns a folder of small JSON files into a managed fleet of Cursor `agent worker` processes. Operators (or a fleet-manager agent) add/edit/delete configs; the Java service detects changes, starts or stops workers, keeps human-readable state for debugging, and rotates logs. The runnable layout lives under `runtime/`, refreshed on every Maven package.

## Project Classification

- **Repository Type:** Single-package monorepo
- **Project Type(s):** cli, infra
- **Primary Language(s):** Java
- **Architecture Pattern:** Watch → reconcile → spawn/stop OS processes

## Technology Stack Summary

| Layer | Choice |
|-------|--------|
| Language | Java 21 (`maven.compiler.release`) |
| Build | Maven + shade (fat JAR) + antrun publish to `runtime/` |
| JSON | Jackson databind + JSR-310 |
| Service host | NSSM (`CursorAgentHelper`) |
| Worker runtime | Cursor CLI `agent worker … start` |
| Agent skills | `runtime/.agents/skills/fleet-manager` |
| Method tooling | BMAD Method v7 under `_bmad/` |

## Key Features

1. **Config-driven workers** — one JSON per worker; filename = worker name
2. **Live reconcile** — create / modify / delete / enable / disable / work_directory / api_key changes
3. **Isolated worker data dirs** — `runtime/state/data/<name>` avoids shared `worker.lock`
4. **Auth cascade** — config `api_key` → `CURSOR_AGENT_HELPER_API_KEY` → `CURSOR_API_KEY`
5. **Human-readable state** — per-worker JSON + `index.json`
6. **Log rotation** — 10 MB → `*.log.<timestamp>.old.log`; delete rotated files > 30 days
7. **Service stop stops agents** — JVM shutdown hook → `stopAll()`
8. **Fleet manager skill** — checkout repos + manage configs without process kills

## Architecture Highlights

- Single-threaded orchestrator with synchronized reconcile methods
- `WatchService` + 400 ms debounce for Windows FS noise
- Periodic health tick reaps dead PIDs and maintains logs
- Secrets never persisted; only auth fingerprints in state

## Development Overview

### Prerequisites

JDK 21+, Maven, NSSM, Cursor `agent` CLI, optional API key env vars.

### Getting Started

`mvn package` publishes `runtime/executable/agent-runner.jar` and `runtime/service/*.cmd`. Install/start from `runtime/service`.

### Key Commands

- **Build:** `mvn package`
- **Test:** `mvn test`
- **Service install/start/stop:** `runtime\service\install.cmd` / `start.cmd` / `stop.cmd`

## Repository Structure

Source of truth for Java is `src/`; for NSSM scripts is `service/` (copied to `runtime/service` on build). Operational root is `runtime/`. BMAD artifacts live in `_bmad/` and `_bmad-output/`.

## Documentation Map

- [index.md](./index.md)
- [architecture.md](./architecture.md)
- [design narrative](../design/design-narrative.md)

---

_Generated using BMAD Method `document-project` workflow_

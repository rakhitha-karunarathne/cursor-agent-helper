# Component Inventory

**Date:** 2026-11-30

## Java (package `com.agentrunner`)

| Class | Kind | Notes |
|-------|------|-------|
| `App` | Entry | Args, logging, shutdown hook |
| `WorkerOrchestrator` | Domain | Desired-state machine |
| `ConfigWatcher` | Infra | `WatchService` loop |
| `ConfigLoader` | Infra | JSON → `WorkerConfig` |
| `WorkerConfig` | Model | `work_directory`, `enabled`, `api_key` |
| `WorkerRuntime` | Model | Persisted running snapshot |
| `StateStore` | Infra | Files under state dir |
| `ProcessController` | Infra | Spawn/stop Cursor agent |
| `ApiKeyResolver` | Util | Env/config precedence |
| `LogRotator` | Util | Size/age rotation |
| `Json` | Util | Shared ObjectMapper |

## Scripts

| Script | Role |
|--------|------|
| `service/env.cmd` | Shared path/service constants |
| `service/install.cmd` | NSSM register `CursorAgentHelper` |
| `service/start.cmd` / `stop.cmd` / `uninstall.cmd` | Lifecycle |

## Runtime skills

| Skill | Path | Role |
|-------|------|------|
| `fleet-manager` | `runtime/.agents/skills/fleet-manager/SKILL.md` | Checkout + config CRUD + safe delete |

## Tests

| Class | Focus |
|-------|-------|
| `WorkerOrchestratorTest` | Start/stop/restart with `FakeProcesses` |
| `ApiKeyResolverTest` | Auth cascade |
| `LogRotatorTest` | 10 MB rotate + 30-day purge |

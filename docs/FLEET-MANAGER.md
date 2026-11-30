# Fleet Manager Contract

**Last updated:** 2026-11-30  
**Skill:** `runtime/.agents/skills/fleet-manager/SKILL.md`  
**Worker config:** `runtime/config/fleet-manager.json` (version-controlled; other `config/*.json` are not)

## Role

The fleet-manager worker’s `work_directory` is **`runtime/`**. It manages sibling workers by editing files that Cursor Agent Helper watches. It does **not** start/stop OS processes itself.

## Allowed operations

| Operation | How |
|-----------|-----|
| Add agent for a repo | `git clone` → `checkout/<name>/`; write `config/<name>.json` with `enabled: true` |
| Enable / start | Set `enabled: true` |
| Disable / stop | Set `enabled: false` |
| Delete agent | Disable then delete `config/<name>.json` |
| Delete local repo | Only after agent removed/disabled, and only if `work_directory` is under `checkout/` |

## Hard rules

1. Paths stay inside the runtime layout described in the skill and [ARCHITECTURE.md](./ARCHITECTURE.md).
2. Never kill OS processes for fleet control (no `taskkill`, `kill`, etc.).
3. Never delete checkouts whose `work_directory` is outside `checkout/`.
4. Do not disable/delete `fleet-manager` unless the user explicitly requests ending fleet management.
5. Do not commit secrets in worker configs. Only `fleet-manager.json` is tracked under `runtime/config/`; leave `api_key` empty there and use env vars.

## Coupling

Fleet-manager is useless unless the helper is installed and running — config writes are the only signal path to process lifecycle.

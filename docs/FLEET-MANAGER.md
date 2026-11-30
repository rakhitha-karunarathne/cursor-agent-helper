# Fleet manager (retired)

**Last updated:** 2026-11-30  
**Status:** Retired — out of product scope

The Cursor **fleet-manager** My Machines worker (config `runtime/config/fleet-manager.json`, skill `runtime/.agents/skills/fleet-manager/`) is **no longer part of the product**.

- **Agents in the fleet are workers only** (repo / work-directory workers).
- **All fleet admin is the web UI + HTTP API** — [FLEET-WORKFLOWS.md](./FLEET-WORKFLOWS.md), [FLEET-UI.md](./FLEET-UI.md).
- Do not add Ask/prompt admin, and do not revive a meta-agent for fleet ops.

Operators who still have a local `fleet-manager` config should disable and delete it via the admin UI (or remove `runtime/config/fleet-manager.json` and stop that worker) so only real workers remain.

Historical ADR: [ADR-009](./DECISIONS.md) (superseded by ADR-015).

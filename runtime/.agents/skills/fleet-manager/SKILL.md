---
name: fleet-manager
description: >
  RETIRED. Fleet admin is the web UI and HTTP API only. Do not use this skill
  to manage workers. See docs/FLEET-WORKFLOWS.md and docs/FLEET-MANAGER.md.
---

# Fleet manager — retired

This skill is **out of product scope**.

- Fleet agents are **workers only**.
- **All admin** is the authenticated web UI / `/api/agents*` ([docs/FLEET-WORKFLOWS.md](../../../../docs/FLEET-WORKFLOWS.md), [docs/FLEET-UI.md](../../../../docs/FLEET-UI.md)).
- Do not create, enable, or rely on a `fleet-manager` meta-agent.
- If `config/fleet-manager.json` still exists, remove it via the admin UI or delete the file so only workers remain.

Historical note: [docs/FLEET-MANAGER.md](../../../../docs/FLEET-MANAGER.md).

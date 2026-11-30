---
title: Fleet Admin Console — Epics & Stories
status: done
updated: 2026-11-30
sources:
  - docs/FLEET-WORKFLOWS.md
  - docs/FLEET-UI.md
  - docs/DECISIONS.md
  - _bmad-output/ux-quick-fleet-admin/EXPERIENCE.md
  - _bmad-output/implementation-artifacts/sprint-status.yaml
---

# Fleet Admin Console — Epics & Stories

Epic 1 MVP and story **2.2** (worker OS principal) are **done**. Story **2.1** (Cloudflare Tunnel) is **deferred** — operators may tunnel localhost themselves. Tracker: [`sprint-status.yaml`](../implementation-artifacts/sprint-status.yaml). **No database.** Supervisor lifecycle in `src/main/java` stays settled unless a story explicitly touches spawn/isolation.

## Epic 1 — Fleet Admin Console (MVP) — done

**Goal:** Authenticated ops console (password → JWT; multi-device TOTP optional until enrolled) with Agents CRUD + logs, served as static HTML/CSS/JS from the Java helper over JSON under `runtime/`.

**Value:** Operators manage workers without Ask, fleet-manager, or host shell.

**Out of scope:** Ask/`/api/prompt`, fleet-manager meta-agent, TOTP backup codes, multi-user RBAC, agent rename, marketing UI.

| ID | Story | Status |
|----|-------|--------|
| 1.1 | Admin HTTP listener + static console shell | done |
| 1.2 | Admin credential store + password login + JWT | done |
| 1.3 | Multi-device TOTP + first-login password gate (TOTP enroll optional) | done |
| 1.4 | Account password change + TOTP device management | done |
| 1.5 | Agents list + enable toggle (`fleet.list` / partial `edit`) | done |
| 1.6 | Add agent (`fleet.create`) | done |
| 1.7 | Edit + delete agent (`fleet.edit` / `delete`) | done |
| 1.8 | Agent logs viewer (`fleet.logs`) | done |
| 1.9 | Console Docker smoke + USAGE | done |

**Done when:** Operator can sign in (gates cleared), manage Account/TOTP devices, CRUD workers, read logs; verified with `scripts/test-linux.sh` + Compose console smoke.

## Epic 2 — Remote Access & Isolation

**Goal:** Production-shaped remote access and worker OS principal separation.

| ID | Story | Status |
|----|-------|--------|
| 2.1 | Cloudflare Tunnel remote access | deferred |
| 2.2 | Worker OS principal ≠ helper (ADR-016) | done |

**Done when:** Linux/Docker can spawn workers as a non-helper OS user with ACL notes in USAGE (met). Tunnel productization remains deferred.

## Story summaries

### 1.1 Admin HTTP listener + static console shell

As an operator, I want the helper to serve a console over HTTP, so that I can open the admin UI in a browser.

### 1.2 Admin credential store + password login + JWT

As an operator, I want username/password login that issues a JWT, so that fleet APIs are protected.

### 1.3 Multi-device TOTP + first-login gates

As an operator, I want forced password change before Agents, and optional TOTP enrollment (required at login only when enrolled), so that default credentials are not left open without mandating an authenticator on day one.

### 1.4 Account password change + TOTP device management

As an operator, I want to change my password later and add/remove authenticator devices, so that I can rotate credentials safely.

### 1.5 Agents list + enable toggle

As an operator, I want to see workers and toggle enabled, so that I can start/stop via config without killing processes.

### 1.6 Add agent

As an operator, I want to clone a repo and create a worker config from the UI, so that onboarding does not require hand-editing JSON.

### 1.7 Edit + delete agent

As an operator, I want to patch work directory / API key / enabled and remove workers (optional checkout delete), so that I can maintain the fleet safely.

### 1.8 Agent logs viewer

As an operator, I want to read a worker’s stdout/stderr tail in the UI, so that I can debug without filesystem access on the host.

### 1.9 Console Docker smoke + USAGE

As an operator, I want documented ports, default admin bootstrap, and Docker smoke steps, so that local verification matches the verification gate.

### 2.1 Cloudflare Tunnel remote access

As an operator, I want to expose the console via Cloudflare Tunnel, so that I can administer the fleet remotely without opening raw ports.

### 2.2 Worker OS principal ≠ helper (ADR-016)

As an operator, I want workers to run as a dedicated OS user distinct from the helper, so that a compromised worker cannot freely read helper secrets and sibling homes.

## Implementation order (historical)

`1.1 → 1.2 → 1.3 → 1.4` (auth spine) in parallel with `1.5 → 1.6|1.7|1.8` after JWT exists → `1.9` → `2.2`. `2.1` deferred.

## References

- Workflows: [docs/FLEET-WORKFLOWS.md](../../docs/FLEET-WORKFLOWS.md)
- UI: [docs/FLEET-UI.md](../../docs/FLEET-UI.md)
- UX spine: [../ux-quick-fleet-admin/EXPERIENCE.md](../ux-quick-fleet-admin/EXPERIENCE.md)
- Mockup: [../ux-quick-fleet-admin/mockups/console.html](../ux-quick-fleet-admin/mockups/console.html)
- Skill: `.agents/skills/fleet-admin-workflows/SKILL.md`
- Stories: `../implementation-artifacts/`

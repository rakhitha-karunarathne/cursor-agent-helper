---
title: "Agent Helper Fleet Admin — Quick UX"
template: ux-quick
status: draft
updated: 2026-11-30
---

# Agent Helper Fleet Admin — Quick UX

## Goal and surfaces

Single-operator fleet console: sign-in, first-login gates, **later password change**, **multi-device TOTP** (add/remove), Agents + **Add agent**. Target desktop-first static UI from the Java helper.

- Experience spine: [`EXPERIENCE.md`](./EXPERIENCE.md) (**wins on conflict**)
- Click-through structure: [`mockups/console.html`](./mockups/console.html)
- Product IA already sketched in [`docs/FLEET-UI.md`](../../docs/FLEET-UI.md) — auth/TOTP detail expanded here

## Key flow

Operator opens console → login → TOTP (if enrolled) → forced password change (if needed) → Agents. Account for voluntary password change and optional TOTP devices. See EXPERIENCE § Key flows A–E; shipped contract: `docs/FLEET-UI.md`.

## States and microcopy

Tables for empty/loading/error/success live in EXPERIENCE § Screens and states (login, TOTP, password gate, enroll, Account, Agents, Add agent, logs).

## Visual direction and mockups

Dense light ops console (compact table, sober accent, monospace for paths/logs). Mockup: `mockups/console.html`. Dark theme deferred.

## Open questions

See EXPERIENCE § Open questions (light vs dark; backup codes out of MVP; Sign out on gates = yes).

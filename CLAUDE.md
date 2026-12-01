# RikkaHub Agent
### CURRENT STATE (L1 Cache)
@.salvor/active_state.md

> For deep historical context, architecture logs, or context recovery: `.salvor/active_state_verbose.md`

## Project Overview
A fork of RikkaHub that turns the native Android LLM chat client into an on-device agent: device tools, workflows,
scheduled jobs, an in-app browser, a Linux workspace, SSH, on-device LLMs and a Telegram bot, all opt-in. It talks to
LLM provider APIs, search engines and Telegram. The dominant constraint: model-driven tools act on a real device, so
safety layers may only remove rights (`docs/security-model.md`), and the fork must keep absorbing upstream changes.

## Architecture

| Component | Stack | Spoke |
|-----------|-------|-------|
| app | Kotlin / Jetpack Compose (Android application) | @app/CLAUDE.md |
| ai | Kotlin Android library (providers, agent loop) | @ai/CLAUDE.md |
| web-ui | React 19 / React Router / Vite | @web-ui/CLAUDE.md |

Other Gradle modules (no spoke): `common`, `document`, `highlight`, `llama-cpp`, `local-llm`, `material3`, `oauth`,
`search`, `speech`, `videogen`, `web`, `workspace`. Module list: `settings.gradle.kts`.

## Documentation Map

| Document | Purpose | When to Read |
|----------|---------|-------------|
| `RULES.md` | Mandatory working rules | Before any work |
| `.salvor/DOMAIN_REF.md` | Domain logic, business rules, learned failures | Changing core logic |
| `.salvor/INFRA.md` | Running, env vars, build, external APIs | Changing infra/deployment/APIs |
| `.salvor/DEFERRED_TODOS.md` | Deferred findings (out-of-scope, not yet fixed) | Before starting related work |
| `.salvor/decisions/` | Design decisions + load-bearing invariants | Before changing/refactoring anything non-trivial |
| `docs/adr/` | Existing ADRs (canonical in place) | Agent loop, provider context gate |
| `docs/security-model.md` | Tool approval and safety check order (canonical) | Touching tools, approvals, origins, secrets |
| `docs/baseline-and-upstream-sync.md` | Test baseline, migration ledger, upstream sync | Syncing upstream, DB migrations, Windows test failures |
| `app/CLAUDE.md` | app architecture and key files | Working in app/ |
| `ai/CLAUDE.md` | ai architecture and key files | Working in ai/ |
| `web-ui/CLAUDE.md` | web-ui architecture and key files | Working in web-ui/ or web/ |

## Versioning
Owned by `app/build.gradle.kts` (`versionName`, `versionCode`). Salvor keeps no `VERSION.md`.

### SYSTEM DIRECTIVE: TWO-TIER MEMORY MANAGEMENT
You maintain two memory ledgers: `.salvor/active_state.md` (L1, concise) and `.salvor/active_state_verbose.md`
(L2, deep memory).

**L1 — active_state.md**
- **Role:** Primary context for every session. Auto-loaded via `@` import (Claude Code) or read first (other CLIs).
- **Content:** Final confirmed logic, active deltas vs published behavior, infra status, "Learned Failures."
- **Constraints:** MAXIMUM 50 LINES. Dense technical shorthand.
- **Update Trigger:** After every confirmed resolution, milestone, or architectural shift.

**L2 — active_state_verbose.md**
- **Role:** Curated reasoning, condensed logs, evidence, rejected hypotheses.
- **Update Trigger:** Immediately after updating L1.
- **Constraint:** Curated, never a raw dump. Past ~1,500 lines or at a release, condense the oldest resolved sections.
  Do NOT read unless explicitly instructed or during Context Recovery (RULES §1).

**Execution Rules:**
- Routine L1/L2 maintenance is automatic. Promoting a decision, domain learning, learned failure, or deferred finding
  into the durable shared record requires asking first.
- NEVER persist secrets, credentials, PII, or unredacted logs (RULES §9). This repository is public.

### SYSTEM DIRECTIVE: THREE CAPTURE CLASSES (user-gated)
Ask verbatim before persisting (`RULES.md` §2 and §7):
1. **Decision / Domain Learning** — design decision or invariant: `"Record this as a design decision? (yes/no)"` →
   `.salvor/decisions/`; empirical finding: `"Save this as a domain learning? (yes/no)"` →
   `.salvor/domain-learnings/`.
2. **Learned Failure (`LF:<slug>`)** → registered in `.salvor/DOMAIN_REF.md` as part of the above.
3. **Deferred Finding** → `"Log this to .salvor/DEFERRED_TODOS.md? (yes/no)"`

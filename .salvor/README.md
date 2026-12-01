# .salvor/ — RikkaHub Agent's brain

Git-tracked project memory, maintained by Salvor. Shared and Git-tracked does not mean co-canonical: every durable
fact has one canonical owner (RULES §8). Governance and entrypoints live at the repo root (`CLAUDE.md` hub + spokes,
`RULES.md`). Versioning is owned by `app/build.gradle.kts`; there is no `VERSION.md`. This repository is public.

Salvor-Protocol: v1.0.0-beta
<!-- Read by later Salvor setup runs to propose a delta-scoped upgrade of the protocol layer only. -->

| File | What it is |
|------|-----------|
| `active_state.md` | **L1** — ≤50-line current state + Learned Failures (auto-loaded) |
| `active_state_verbose.md` | **L2** — curated deep archive: reasoning, rejected hypotheses |
| `DOMAIN_REF.md` | Current truth + the `LF:` registry |
| `INFRA.md` | Running, configuration, build, external APIs |
| `DEFERRED_TODOS.md` | Out-of-scope findings not yet fixed |
| `domain-learnings/` | Dated, frozen empirical findings |
| `decisions/` | Design decisions + load-bearing invariants |
| `postmortems/` | Incident write-ups |
| `archive/` | EXPERIMENTAL (§10.6) — agents don't read it unless instructed |

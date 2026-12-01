# Design Decisions & Invariants

Dated, frozen records of why the code is shaped as it is and what must stay true. Earlier ADRs remain canonical in
`docs/adr/`.

## Naming
`YYYY-MM-DD-[short-slug].md` — ID `DEC:<kebab-slug>` (RULES §10.1)

## Entry template
- **Structured header** — ID / Subject / Claim (the invariant) / Evidence date / Status.
- **Context**, **Decision**, **Rationale**
- **Invariant** — what must stay true.
- **Coupling / blast radius** — what depends on this (use impact analysis if available, else structural search).
- **Alternatives rejected** — and why.

## Index
| Date | ID | Decision | Subject | Invariant (one-line) | Touches |
|------|----|----------|---------|----------------------|---------|
| 2026-11-30 | DEC:redact-at-loop-exits | [link](2026-11-30-redact-at-loop-exits.md) | agent-loop, secrets | Redact executed inputs at every exit from runAgent | app (UpstreamAgentRunner) |

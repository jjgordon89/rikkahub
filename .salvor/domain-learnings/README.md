# Domain Learnings

Frozen audit trail of discoveries, hypothesis tests, vendor probes and learned failures. Never edited after creation;
`DOMAIN_REF.md` carries the living truth.

## Naming
`YYYY-MM-DD-[CATEGORY]-[OUTCOME].md` — ID `DL:<kebab-slug>` (or `LF:<kebab-slug>`; RULES §10.1)

Categories: `PROBE`, `BAKEOFF`, `LF`, `ARCH`, `MIGRATION`.

## What goes here
- Structured header: ID / Subject / Claim / Evidence date / Status
- Hypothesis (one sentence), evidence, verdict (accepted / falsified / inconclusive)
- Cross-links: spec → commit → L1/L2 entries updated

## Chronological index
| Date | ID | File | Category | Subject | One-line takeaway |
|------|----|------|----------|---------|-------------------|
| 2026-11-30 | LF:partial-message-chunk | [link](2026-11-30-LF-partial-message-chunk.md) | LF | agent-loop, chat-persistence | Chunks merge by index; emit the whole list |

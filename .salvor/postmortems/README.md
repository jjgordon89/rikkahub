# Postmortems

Incident write-ups. Findings feed the `LF:` registry in `.salvor/DOMAIN_REF.md` and/or `.salvor/DEFERRED_TODOS.md`.

## Naming
`YYYY-MM-DD-[SHORT-SLUG].md` — ID `PM:<kebab-slug>` (RULES §10.1)

## Template
- **Structured header** — ID / Subject / Claim / Evidence date / Status.
- **Summary** — what broke, blast radius, duration.
- **Timeline** — UTC-stamped events.
- **Root cause** — the mechanism, not the symptom.
- **Findings → follow-ups** — each tagged `LF:<slug>`, `deferred:<slug>`, or `FIXED` (with commit).
- **What would have caught it earlier**

## Index
| Date | ID | File | Subject | One-line |
|------|----|------|---------|----------|

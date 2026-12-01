# Deferred Findings

Out-of-scope findings not addressed when they surfaced. Severity means "impact if left ~6 months." Capture protocol:
`RULES.md` §7.

<!-- Template:

### deferred:<kebab-slug> — <short title>
- **Subject**: <tags>
- **Where**: <file / location>
- **What**: <the issue>
- **Severity**: <Low | Medium | High>
- **Suggested fix**: <suggestion>
- **Why deferred**: <why it was safe to skip>
-->

## How this file is maintained
1. When you fix one: delete its entry and reference the slug in the fixing commit (`closes deferred:<slug>`).
2. A NEW out-of-scope risk: ask first (RULES §7), then add it.
3. When one becomes urgent: promote it to a ticket and link back.

## Entries

### deferred:safety-hook-order-doc-mismatch — ADR and security model disagree on tool check order
- **Subject**: tool-safety, agent-loop, docs, UpstreamAgentRunner
- **Where**: `docs/adr/2026-11-30-agent-loop.md` ("Hook order"); `docs/security-model.md` ("R17 dual-path loop hook order")
- **What**: the ADR runs loop guard fifth (after origin, emergency stop, self-preservation, HARDLINE); the security model
  runs it first. Which one the code follows has not been checked.
- **Severity**: Medium
- **Suggested fix**: verify the order in `UpstreamAgentRunner`, correct the wrong document, and cover the order with a test
  if none does.
- **Why deferred**: found during Salvor setup; unrelated to scaffolding.

### deferred:ci-skips-phase-branch-pushes — CI does not run on pushes to phase/** branches
- **Subject**: ci, github-actions, branching
- **Where**: `.github/workflows/ci.yml` (`on.push.branches`)
- **What**: push triggers cover `master` and `plan/**` only; `phase-*/**` branches get CI only through a pull request.
- **Severity**: Low
- **Suggested fix**: add `'phase-*/**'` to the push branches, or confirm PR-only CI is intended.
- **Why deferred**: found during Salvor setup; unrelated to scaffolding.

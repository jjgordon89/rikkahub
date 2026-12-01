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

### deferred:upstream-loop-parity-gaps — Upstream agent loop still differs from the legacy loop
- **Subject**: agent-loop, tool-safety, UpstreamAgentRunner
- **Where**: `data/ai/UpstreamAgentRunner.kt`, `ai/agent/AgentLoop.kt`
- **What**: (a) safety-blocked calls that need approval prompt before being refused (legacy denies without asking);
  (b) unknown tool / invalid arguments return a stack trace to the model; (c) a second compaction pause within one run
  is ignored, ending the turn early; (d) denied and answered calls from the current run are not counted by the loop
  guard; (e) no test drives `UpstreamAgentRunner` itself, only its extracted helpers and `runAgent`.
- **Severity**: Medium
- **Suggested fix**: close these and add a runner-level parity test before the flag is enabled or the legacy loop removed.
- **Why deferred**: found while fixing the five reported gaps; outside that scope.

### deferred:ci-skips-phase-branch-pushes — CI does not run on pushes to phase/** branches
- **Subject**: ci, github-actions, branching
- **Where**: `.github/workflows/ci.yml` (`on.push.branches`)
- **What**: push triggers cover `master` and `plan/**` only; `phase-*/**` branches get CI only through a pull request.
- **Severity**: Low
- **Suggested fix**: add `'phase-*/**'` to the push branches, or confirm PR-only CI is intended.
- **Why deferred**: found during Salvor setup; unrelated to scaffolding.

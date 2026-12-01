# DEC:redact-at-loop-exits

- **ID:** DEC:redact-at-loop-exits
- **Subject:** agent-loop, secrets, UpstreamAgentRunner, tool-safety
- **Claim:** In the upstream loop path, executed tool inputs are redacted at every point where they leave `runAgent`.
- **Evidence date:** 2026-11-30
- **Status:** live
- **Contributed-by:** operator-approved

## Context
`AgentLoop` (`:ai`) keeps the raw tool input in its internal message, and `:ai` carries no fork-specific policy. The
legacy loop redacts its own message list after execution; the adapter cannot do that to the loop's internal state.

## Decision
`:app` applies `redactExecutedToolInputs` at each exit instead of changing the `:ai` loop.

## Rationale
Keeps the generic loop close to upstream, so rebases stay cheap. Calls not yet run keep their input, so approval and
execution still work.

## Invariant
Anything that carries loop messages out of `runAgent` must redact first. Current exits in `UpstreamAgentRunner`:
the next provider request (`prepareStep`), every emitted `GenerationChunk` (first run and compaction restart), and the
history handed to `onAfterToolExecution` (compaction). A new exit without redaction leaks typed credentials.

## Coupling / blast radius
`app/.../data/ai/UpstreamAgentRunner.kt`, `UpstreamRunSupport.kt`, `data/security/EphemeralSecrets.kt`
(`SecretInputRedactor`), and any `AgentHooks` method that receives messages (`previewStep` and `finishStep` results
reach the outside only through emitted updates).

## Alternatives rejected
- Redacting inside `AgentLoop` or adding a redaction hook there: more divergence from upstream.
- Redacting before execution: the tool needs the real value.

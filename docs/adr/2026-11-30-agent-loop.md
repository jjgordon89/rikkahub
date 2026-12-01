# ADR: R17 Dual-Path Agent Loop

**Date:** 2026-11-30  
**Status:** Accepted  
**Owners:** @jjgor

## Context

The fork's `GenerationLoop.kt` (1,456 lines / 79 KB in `app/`) is a monolith that mixes model-stepping, retries, approval gating, safety gates (HARDLINE, emergency stop, self-preservation, origin), tool execution, output truncation, secret redaction, compaction callbacks, notices, and UI overlay logic. Every upstream rebase becomes a 1,456-line three-way conflict.

Upstream rikkahub/rikkahub refactored this into `ai/agent/{Agent,AgentLoop,Notices,Retry}` — a generic loop with `AgentHooks` injection points. Porting this into `:ai` behind a dual-path flag is the highest-leverage structural change in Phase 4.

## Decision

Port upstream's agent loop into `:ai` as `me.rerere.ai.agent.{Agent,AgentLoop,Retry}` and make it available behind `ExperimentalFlags.Flag.UpstreamAgentLoop` (default: off).

### Architecture

- **`:ai` module** — generic loop: `AgentRequest`, `AgentHooks`, `AgentEvent`, `AgentFinishReason`, `runAgent`, `RetryPolicy`/`withRetry`. No fork-specific policy. Tested with `AgentLoopTest` + `RetryTest`.
- **`:app` module** — `driveUpstreamAgent` wires fork differentiators into the generic loop via `AgentHooks` and by pre-wrapping each `Tool.execute`; `UpstreamAgentRunner` is its Android adapter:
  - Replay safety (interrupted tools → Denied)
  - Approval review order: origin denial → emergency stop → self-preservation → HARDLINE → fresh auto-approval lookup
  - Tool execution: loop guard, structured error envelopes, per-tool wall-clock timeout, untrusted taint marking
  - Post-execution: output truncation, empty-output normalization, secret-input redaction
  - Notices via `pendingParts()`, compaction via `shouldPause()`, retry status, streaming empty-close handling
- **`GenerationLoop.generateText`** — delegates to `UpstreamAgentRunner` when the flag is on; legacy path unchanged when off.

### Hook order (safety-critical)

On every tool execution (both fresh Auto and persisted Approved calls). The canonical table is in
`docs/security-model.md`, "R17 dual-path loop hook order":

1. Loop guard (`LoopGuard.evaluate` with act-observe reset + freshness TTL)
2. Origin policy (`OriginPolicy.denial`)
3. Emergency stop (`EmergencyStopGate.isStopped`)
4. Self-preservation (`SelfPreservationPolicy.check`)
5. HARDLINE (`HardlineCommandGuard.checkTool`)
6. Wall-clock timeout (`ToolRuntimeLimits.turnBudgetMs` remaining)
7. Tool execution (a throw becomes a `tool_failed` envelope)
8. Untrusted taint marking (`UntrustedTaint.markIfUntrusted`)
9. Empty-output normalization → `"(no output)"`
10. Output truncation (`ToolOutputLimiter.limit`)
11. Secret-input redaction (`SecretInputRedactor.redact`)

Approval is separate: a tool that needs it is first offered to `AgentHooks.isAutoApproved`, and only then held as
Pending.

Nothing in the hook chain grants capability: `toolFilter` can only remove tools from the list it receives.

### Retry

Upstream's `RetryPolicy` (exponential backoff, max 3, IOException-only) is weaker than the fork's classification (retryable 4xx, quota exhaustion, context limits, cancellation-safe). The fork's `shouldRetryGenerationStreamFailure` and `generationStreamRetryDelayMs` are retained in the legacy path. The upstream path uses `settings.retryPolicy()` (`RetryPolicy.NETWORK` when auto-retry is on, `NONE` otherwise). This is a known behavioral difference accepted for the dual-path soak.

### Compaction

`onAfterToolExecution` is invoked from `shouldPause`. When it returns compacted messages, the run ends with `AgentFinishReason.Paused` and the adapter restarts `runAgent` with the compacted history. The compacted list is request-only and never replaces the persisted conversation.

## Alternatives considered

1. **Full merge (delete legacy loop immediately)** — Rejected: too high risk for a single developer; no rollback path if parity isn't proven.
2. **Keep legacy loop forever** — Rejected: every upstream rebase remains a 1,456-line conflict; upstream reliability fixes are inaccessible.
3. **Dual-path with flag (chosen)** — One release of soak with parity tests, then legacy removal.

## Risks

- **Behavioral regression**: Any difference between paths affects every agent surface. Mitigated by parity tests running the same scenarios on both paths.
- **Retry behavior difference**: Upstream's `RetryPolicy` is simpler. The fork's richer classification is preserved in the legacy path. Accepted for the soak period.
- **UI message shape**: The upstream loop emits `UIMessage` with `finishedAt`/`modelId` set per step; the legacy path uses `onGenerationFinish` for similar fields. Tested in `AgentLoopTest`.

## Rollback

Set `ExperimentalFlags.Flag.UpstreamAgentLoop` to `false` (default). The legacy `GenerationLoop` code path is untouched.

## Removal milestone

After one release of dual-path parity with no regressions, delete `GenerationLoop` and make the upstream path unconditional. Remove `UpstreamAgentLoop` flag and its read site.

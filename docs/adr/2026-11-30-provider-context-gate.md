# ADR: Provider context gate (plan R11)

- **Status:** Accepted, behind the `context_gate` experimental flag (off by default)
- **Date:** 2026-11-30
- **Code:** `app/src/main/java/me/rerere/rikkahub/data/ai/context/ProviderContextGate.kt`, called from `GenerationLoop.generateInternal`

## Context

When a request is larger than the model's window, the provider rejects it. Today that error drives one forced compaction (an LLM summary) and a retry. Compaction costs a model call and replaces history with a lossy summary.

## Decision

Before each provider request, after input transformers have run, the gate may shrink **the provider copy** of the request. In order, least lossy first:

1. If the user set `maxTokens` and the input fits with a smaller reply (down to a floor of `max(256, window/16)`), only clamp `maxTokens`.
2. Drop `Reasoning` parts from assistant messages outside the active turn. An assistant message is never left empty.
3. Remove whole completed turns, oldest first, after the first turn.
4. Clamp `maxTokens` if the input now fits only above the floor.
5. If it still does not fit, throw `ProviderContextOverflowException`. Its message contains "maximum context length", so the existing compact-and-retry path handles it.

### Invariants (each covered by `ProviderContextGateTest`)

- The persisted conversation is never edited. The gate returns a new list.
- Leading system messages and anything before the first user message are protected.
- The **first turn** is protected. A compaction summary is always the first user message of a compacted request, so this keeps the summary without the gate needing to know whether compaction ran. The cost is one extra protected turn when there is no summary.
- The active turn (last user message to the end) is protected.
- Removal is turn-atomic. In this codebase a tool call and its result share one `UIMessagePart.Tool`, so a tool exchange cannot be split.
- Every decision is traced (`ProviderContextGateTrace`, counts only) in `ProviderContextGateLog` and summarised in the Doctor.

## Why off by default

The local estimator (`ContextBudgetPlanner`, 3 ASCII chars per token) over-counts typical English by about a third. With the gate on, a request near the limit may be pruned when it would have fit. Turning it on by default needs field data from the Doctor row ("N of the last M requests were pruned").

## Not done

- A "strict lossless" mode separate from "off". With the gate off, nothing is pruned silently, so this is the strict mode for now.
- A second pass before transformers. The single pass sees exactly what is sent, which is what matters for fitting.
- Accurate token counts. A provider tokenizer would remove the over-count above.

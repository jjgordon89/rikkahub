# Phase 0 cost baseline

Provider-reported tokens are not available in this workspace: there is no device session and no API key. Two capture paths are in place.

## Live capture (device)

After a generation reports `TokenUsage`, `ChatService` appends one JSON line to:

`filesDir/diagnostics/token-capture.jsonl`

```json
{"prompt":0,"completion":0,"cached":0}
```

Counts only. No message text. `RequestBreakdownLog` also keeps the last 32 in-memory breakdowns, and attaches provider counts to the latest one.

## Estimated shapes (no provider)

`phaseZeroBenchmarkEstimates()` builds the four shapes from the plan (short chat, 20-step tool run, workflow, sub-agent) and estimates tokens as `(chars + 3) / 4`. `CostBaselineTest` asserts all four exist and that the tool run's output and schema shares are non-zero. These numbers are not `Usage.cachedTokens` and must not be compared to a provider bill.

Re-run on a device with cache-capable providers before treating R4 as a measured cache win.

# Tool security model

How a model-requested tool call is allowed, asked about, or refused. Every layer below can only **remove** rights; none can grant a tool the user has not enabled for the assistant. Covers plan items R5, R6, R12, R15 and R28 on top of the original HARDLINE floor and three-layer approval.

## Order of checks

For each tool call the model makes, `GenerationLoop` checks, in order. The first match wins:

| # | Check | Code | Result |
|---|---|---|---|
| 1 | **Origin policy** (R12): the surface that started this turn may not call this tool | `OriginPolicy.denial` | Denied |
| 2 | **Emergency stop** (R5) is set | `EmergencyStopGate` | Denied |
| 3 | **Self-preservation** (R6): uninstall / force-stop / disable / clear this app, or turn YOLO on | `SelfPreservationPolicy` | Denied |
| 4 | **HARDLINE** command patterns (`rm -rf /`, `mkfs`, …) | `HardlineCommandGuard` | Denied |
| 5 | Tool does not need approval | `Tool.needsApproval` | Runs |
| 6 | **Untrusted-content taint** (R28): the turn read web/SMS/notification/clipboard/email content and this is an egress tool | `UntrustedTaint` | Asks, even under YOLO or an allow-list |
| 7 | `ask_user` | | Asks unless the run is fully headless |
| 8 | YOLO on **and** origin is LocalChat or TrustedWorkflow | `OriginPolicy.yoloApplies` | Runs |
| 9 | Fully headless run (cron, sub-agent, skill test) | `HeadlessConversations.shouldAutoApprove` | Runs |
| 10 | "Allow for this chat" / "Always allow" (never for workspace tools) | `ToolApprovalAllowList`, `ToolApprovalPreferences` | Runs |
| 11 | Otherwise | | Asks |

Checks 1–3 run again immediately before execution, so a call approved earlier is still refused if the origin, emergency stop or self-preservation situation changed.

### R17 dual-path loop hook order

When `ExperimentalFlags.Flag.UpstreamAgentLoop` is on, tool execution goes through `UpstreamAgentRunner` which wraps each `Tool.execute` with the same checks in the same order, plus fork-specific envelopes:

| # | Check | Code | Result |
|---|---|---|---|
| 1 | **Loop guard** (repeated identical calls in-turn) | `LoopGuard.evaluate` | `loop_detected` error envelope |
| 2 | **Origin policy** (R12) | `OriginPolicy.denial` | `origin_denied` error envelope |
| 3 | **Emergency stop** (R5) | `EmergencyStopGate.isStopped` | `emergency_stop` error envelope |
| 4 | **Self-preservation** (R6) | `SelfPreservationPolicy.check` | `self_preservation` error envelope |
| 5 | **HARDLINE** command patterns | `HardlineCommandGuard.checkTool` | `hardline` error envelope |
| 6 | Wall-clock budget | `ToolRuntimeLimits.turnBudgetMs` remaining | `tool_cancelled_wall_clock` error envelope |
| 7 | Tool execution | `Tool.execute` | actual result or `tool_failed` envelope |
| 8 | Untrusted-content taint (R28) | `UntrustedTaint.markIfUntrusted` | marked for subsequent asks |
| 9 | Empty-output normalization | `normalizeEmptyToolOutput` | `"(no output)"` placeholder |
| 10 | Output truncation | `ToolOutputLimiter.limit` | preview + `/tool_outputs/` spill |
| 11 | Secret-input redaction | `SecretInputRedactor.redact` | `[REDACTED]` in emitted and re-sent input |

Before approval, a call that checks 2–5 would refuse is marked Denied without prompting; the same checks run
again at execution. Unknown tools, unparseable arguments and throwing tools return short error envelopes. Between tool
batches the run ends if the turn is over its wall-clock budget or the loop guard has tripped six times. The wrapping
lives in `driveUpstreamAgent` (`UpstreamAgentDriver.kt`).

Nothing in this chain grants capability: `toolFilter` can only remove tools from the list it is given.

## Origin of a turn (R12)

The origin is decided **once per turn**, when the turn starts (`ChatService.handleMessageComplete`), and used for the whole turn:

- A queued message carries the surface that sent it (`QueuedMessage.origin`); it is pinned when its turn starts.
- In-app chat, voice and the browser mini-chat send `LocalChat`. Telegram sends and inline-keyboard approvals send `Telegram`. Web-server sends, regenerate and tool approvals send `WebServer`. In-app regenerate and approvals re-pin `LocalChat`.
- Sub-agents pin `SubAgent` and cron jobs pin `TrustedWorkflow` when their conversation is created.
- With no pin, a fully headless run resolves to `TrustedWorkflow`, a browser-headless one to `Telegram`, anything else to `LocalChat`.

Before 2026-11-30 the web server sent no origin, so web turns resolved to `LocalChat` and got YOLO and privileged tools. Origin was also read per tool call, so a send from another surface could change a running turn's rights. Both are fixed.

## YOLO interaction (YOLO **on**)

"Privileged" = Shizuku, Termux, SSH-host saves, SMS, calls, keystore, APK install. "Tainted egress" = an egress tool after an untrusted read in the same conversation.

| Origin | Privileged tool | Tainted egress | Other approval-needing tool | HARDLINE / self-harm / emergency stop |
|---|---|---|---|---|
| LocalChat | Runs | **Asks** | Runs | Denied |
| TrustedWorkflow (cron) | Runs | Asks; no one can answer, so it waits and fails closed | Runs (headless) | Denied |
| SubAgent | **Denied** | Asks; waits until the sub-agent times out | Runs (headless) | Denied |
| Telegram | **Denied** | Asks (inline keyboard) | **Asks**, YOLO ignored | Denied |
| WebServer | **Denied** | Asks (web approval) | **Asks**, YOLO ignored | Denied |

With YOLO off, the "Runs" cells for LocalChat become "Asks" unless an allow-list entry applies.

## Secrets (R15)

- **Revealed secrets.** `keystore_decrypt` stores `[SECRET_REVEALED:<token>]` in its result. `EphemeralSecrets.materialize` swaps the real value into the next provider request for the same conversation only, as the last step of request assembly, and consumes the token (2-minute TTL, buffer zeroed). The transcript, database, backups, compaction summaries and Telegram only ever see the placeholder. Later requests see `[SECRET_EPHEMERAL_EXPIRED]`. Markers copied into assistant text or into another tool's input are never expanded. Emergency stop discards every outstanding secret.
- **Typed credentials.** Arguments named `password`, `passphrase`, `private_key`, `token`, `api_key`, `secret`, `client_secret`, `access_token`, `refresh_token` (exact key, any nesting) are replaced with `[REDACTED]` when the executed call is written back, before the next request (`SecretInputRedactor`).

## Known gaps

- `ExternalIntent`, `Mcp` and `SystemAssistant` origins exist but no entry point pins them yet; such runs fall back to the headless rules above.
- Taint fails closed in headless runs: a cron job or sub-agent that reads web content and then needs an egress tool stalls instead of running.
- A typed credential is stored, before redaction, while the call is streaming or waiting for approval. A backup taken in that window contains it. "Re-run tool" on a redacted call sends `[REDACTED]` and fails to authenticate.
- A revealed secret briefly exists as a JVM `String` in the outgoing request, and in the provider's own logs. MCP tool results are not covered by `EphemeralSecrets`.
- Workflow direct-mode actions never assemble a request, so `keystore_decrypt` only gives them the placeholder.
- Emergency stop does not reach Termux, SSH or Shizuku processes (other UIDs or remote hosts).

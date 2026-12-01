# LF:partial-message-chunk

- **ID:** LF:partial-message-chunk
- **Subject:** agent-loop, chat-persistence, GenerationChunk, UpstreamAgentRunner
- **Claim:** Anything emitting `GenerationChunk.Messages` must send the whole message list, never only the new message.
- **Evidence date:** 2026-11-30
- **Status:** live
- **Contributed-by:** operator-approved

## Hypothesis
The upstream runner's single-message chunks are incompatible with how the app merges updates.

## Evidence
- `Conversation.updateCurrentMessages` assigns incoming messages to nodes by list index.
- `UpstreamAgentRunner` emitted `listOf(assistantMessage)`; the legacy loop emits the full list.
- `UpstreamAgentDriverTest` ("every update carries the full history…") failed before the fix and passes after.
- Found by code reading. The effect on a stored conversation was not reproduced on a device.

## Verdict
Accepted from code and test: the assistant reply would have been merged into the first node. The path was behind the
`UpstreamAgentLoop` flag (off by default).

## Fix sites
- `app/.../data/ai/UpstreamAgentDriver.kt` — emits `history + message`; after a compaction restart, `history` is the
  compacted list.
- Consumers: `Conversation.updateCurrentMessages`, `ContextCompactionView.mergeGeneratedMessages`,
  `ChatService` chunk handling.

## Why it was missed
`ForkHooksParityTest` exercises `runAgent` with stand-in hooks and never the adapter's output.

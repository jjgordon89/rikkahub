# RikkaHub Agent Domain Reference

Authoritative current truth for domain logic. Artifacts in `.salvor/domain-learnings/` are frozen audit trails.

## Sections
- Tool security: owned by `docs/security-model.md`.
- Upstream loop secrets: redact at every exit from `runAgent` — `DEC:redact-at-loop-exits` in `decisions/`. The exits now live in `UpstreamAgentDriver.kt`.
- Other topics: [empty — populate as work lands]

## Learned Failures (LF:)
[None yet. Entry format: `### LF:<kebab-slug> (YYYY-MM-DD)` with Subject / Claim / Evidence date / Status
(RULES §10.1), root cause, fix sites, and a link to the dated artifact. Never two contradictory `live` entries.]

### LF:partial-message-chunk (2026-11-30)
- Subject: agent-loop, chat-persistence, GenerationChunk
- Claim: `GenerationChunk.Messages` carries the whole list; `Conversation.updateCurrentMessages` merges by index.
- Evidence date: 2026-11-30
- Status: live
- Root cause: upstream adapter emitted only the assistant message. Fix site: `UpstreamAgentDriver.kt`.
- Spec: `domain-learnings/2026-11-30-LF-partial-message-chunk.md`

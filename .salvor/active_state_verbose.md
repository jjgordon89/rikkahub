# RikkaHub Agent Active State — VERBOSE ARCHIVE

L2 cache: curated history of reasoning, rejected hypotheses and condensed evidence pruned from L1. Update right after
L1. Past ~1,500 lines or at a release, condense the oldest resolved sections. No secrets, PII or unredacted logs.

---

## 2026-11-30 — Project initialized
Initial Salvor scaffold: hub-and-spoke CLAUDE.md, L1/L2 cache, RULES.md §0–§10 (strict defaults DISABLED), three
capture classes. Versioning owned by `app/build.gradle.kts` — no VERSION.md scaffolded. Core mode (Serena and GitNexus
CLIs present, no MCP tools in the setup session). Existing docs left canonical in place; adoption deferred.

## 2026-11-30 — Two deferred findings logged
Both surfaced while reading docs and CI config during Salvor setup; neither verified against code. Details in
`.salvor/DEFERRED_TODOS.md`.

## 2026-11-30 — Upstream runner safety fixes
Order check: runner runs loop guard first; security-model was right, ADR wrong (both corrected). Found by reading and
fixed: no secret-input redaction, loop guard blind to in-run calls, `isToolAutoApproved` unused, truncation skipped for
any output containing "error", stack traces from throwing tools, no turn-level cutoff. Helpers in
`data/ai/UpstreamRunSupport.kt`; new hook `AgentHooks.isAutoApproved`. Tests: `:ai` pass; `:app` 1775 run, 69 failed,
all in Windows-only path classes. Not exercised on a device. Remaining: `deferred:upstream-loop-parity-gaps`.

Recorded DEC:redact-at-loop-exits (operator-approved).

## 2026-11-30 — Upstream loop parity gaps closed
Orchestration moved to `UpstreamAgentDriver.kt` (Android-free) and driven by `UpstreamAgentDriverTest` (8 tests, 7 failed
first). Fixed: no prompt for safety-blocked calls; short envelopes for unknown tool / bad args; repeated compaction
restarts with a turn-wide step limit; denied/answered calls counted. Also found and fixed: the runner emitted only the
assistant message while `Conversation.updateCurrentMessages` merges by index, which would have written replies into the
first node. `:ai` pass; `:app` 1783 run, 69 Windows-only failures. Not exercised on a device.

Recorded LF:partial-message-chunk (operator-approved).

## 2026-11-30 — Mistral fix and CI trigger
Local `master` fast-forwarded to `78b86fc1d` (not pushed; `origin/master` has diverged, do not force-push). Ported
upstream `d3ef8174b` by behaviour (R17 Task 5): thinking-block replay for `api.mistral.ai`, stream parser keeps text in
block lists. `:ai` pass; `:app` 1783 run, 69 Windows-only failures. Not tried against the live Mistral API. CI now runs
on `phase-*/**` pushes (closes deferred:ci-skips-phase-branch-pushes); untested until a push.

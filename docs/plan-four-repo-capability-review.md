# Plan — Four-Repository Capability Review & Integration Roadmap (rikkahub-agent)

> **Status:** Draft for review. None of the recommendations below are implemented yet.
> **Date:** 2026-11-29
> **Baseline:** `C:\Users\jjgor\rikkahub-agent` — `2.5.1` (versionCode 187), commit `a88f5854`, branch `master`
> **Review type:** Read-only analysis. No Gradle builds or test suites were executed.
> **Revision 2 (2026-11-29):** Plan review pass. Corrected the Safe Mode and approve-everything claims against the baseline code, added YOLO interaction rules to R5/R6/R12, widened R3, added R26–R31, a Phase −1 baseline-verification step, a cross-cutting engineering section (migrations, flags, acceptance criteria, l10n, permissions) and a re-costed sequencing table.

---

## Sources reviewed

| # | Path | Identity (verified) | Version | VCS state |
|---|------|---------------------|---------|-----------|
| — | `C:\Users\jjgor\rikkahub-agent` | ExTV fork (**baseline**) | `2.5.1` / vc 187, 2026-09-24 | git, 686 app `.kt`, 328 tests |
| 1 | `C:\Users\jjgor\rikkahub` | **Upstream RikkaHub** clone (origin `jjgordon89/rikkahub`, HEAD authored by `re-ovo`) | `3.3.1` / vc 198, 2026-11-27 | git, 4.1 MB app Kotlin |
| 2 | `C:\Users\jjgor\rikkahub-agent-master\rikkahub-agent-master` | Zip export of ExTV master | `2.5.1` / vc 187 | no `.git` |
| 3 | `C:\Users\jjgor\Downloads\rikkahub-agent-dev-master` | Older ExTV **dev** snapshot | `2.1.16` / vc 159 | no `.git` |
| 4 | `C:\Users\jjgor\Downloads\rikkahub-agent-ProMax-master` | `AAAelina/rikkahub-agent` "ProMax" fork | `2.3.1-agent-up244.8` / vc 192 | no `.git` |

## Method

- Module graphs from `settings.gradle.kts`; package/subsystem inventories; LOC and byte profiles per package.
- **Normalized-content diffs** (baseline is CRLF, the zip exports are LF). Raw hashes report ~99% of files as "different"; after newline normalization the real drift is measured. This matters — see Headline finding 1.
- Direct reading of architecture docs, ADRs and audits, then of the safety / execution / memory / agent-loop code itself.
- Grep-based subsystem comparison (HARDLINE, approval, sub-agents, compaction, Dream, Emergency Stop, …) to avoid relying on README claims.

---

## Headline findings

These three findings change the shape of the work and are referenced throughout:

1. **Repo #2 is byte-for-byte identical to the baseline.** After normalizing line endings, real content diffs are `0` across `app` (686 files), `ai`, `workspace`, `search`, `speech`, `common`, `document`, `web`, `material3`, `videogen`, `oauth`, `highlight`, `local-llm` — and `README.md` / `build.gradle.kts` / `settings.gradle.kts` are identical too. It is a redundant download, not a distinct lineage. There is nothing to "update from master".

2. **Repo #1 is not a fork of the fork — it is upstream RikkaHub two major versions ahead** (`3.3.1` vs `2.5.1`). Upstream has independently built agent infrastructure (`ai/agent`, SSH-as-workspace backends, file memory with LLM consolidation, background shells, a conversation inbox, floating chat, Phone Use). Its value is **architectural leverage and rebaseability**, not feature breadth — it has *fewer* device tools than the fork by design.

3. **Repos #3 and #4 carry a custom "Segmented Dual Licensing" licence**, not the project's AGPL-3.0: AGPL applies only to non-commercial / personal / ≤10-user use, otherwise a commercial licence from `re_dev@qq.com` is required. Consequence: mine **ideas**, write independent code, and do not copy files from them.

---

## Table of contents

- Report 1 — Comparison of Capabilities
  - 1.1 Upstream RikkaHub 3.3.1 (`C:\Users\jjgor\rikkahub`)
  - 1.2 Master snapshot — exact duplicate (`C:\Users\jjgor\rikkahub-agent-master`)
  - 1.3 Dev snapshot — older tree 2.1.16 (`C:\Users\jjgor\Downloads\rikkahub-agent-dev-master`)
  - 1.4 ProMax — extended personal fork (`C:\Users\jjgor\Downloads\rikkahub-agent-ProMax-master`)
  - 1.5 Cross-repository comparison — strongest ideas
- Report 2 — Recommendations for rikkahub-agent
  - Tier 1 — high value, relatively low risk (R1–R8)
  - Tier 2 — high value, higher effort or risk (R9–R17)
  - Tier 3 — nice-to-have or experimental (R18–R25)
  - Additions from plan review (R26–R31)
  - Explicitly do not add (and why)
- Cross-cutting engineering requirements
- Top 5 highest-leverage next actions
- Suggested sequencing
- Gaps and limitations of this review

---

# Report 1 — Comparison of Capabilities

## 1.1 `C:\Users\jjgor\rikkahub` — upstream RikkaHub 3.3.1

**Summary.** A clean clone of upstream `rikkahub/rikkahub` at `3.3.1` (2026-11-27), roughly two months newer than the `2.5.1` baseline. It is not an agent fork: it has deliberately **narrowed** the tool surface (11 local tool files vs. ~70) and **deepened** the architecture — the app module holds only 7 packages / 4.1 MB because UI moved to `:ui`, terminal emulation to `:terminal`, and the generation loop to a reusable `me.rerere.ai.agent` package. Its agent-relevant additions are upstream’s own: a file-based memory store with an LLM “dream” consolidation agent, `ConversationConfig` conversation pinning, background shells with foreground-service keep-alive, a `ConversationInbox` merging user messages with runtime notices, SSH as a first-class workspace backend, and a vision/accessibility “Phone Use” tool. **Primary value to the fork: architectural leverage and rebaseability, not feature breadth.**

| Dimension | Baseline `2.5.1-agent` | Upstream `3.3.1` |
|---|---|---|
| Device tool breadth | ✅ ~80+ tools, ~49 opt-in groups, flat `data/ai/tools/local/` | ⚠️ Narrower: `AskUser`, `Calendar`, `ChartDisplay`, `Clipboard`, `Javascript`, `PhoneUse`, `ScreenTime`, `TTS`, `TimeInfo`. No contacts/SMS/NFC/keystore/archive/wallpaper tools |
| Screen control | ⚠️ Discrete `tap/swipe/find_node/global_action/window_tree` + Shizuku | ✅ `PhoneUseTool.kt` (21.7 KB) + `PhoneController` — one goal-level tool with an internal loop |
| Workflows / schedules | ✅ 29 files, 19 triggers, 14 conditions, cron, geofence, boot | ❌ Absent |
| Sub-agents | ✅ `subagent/` (Engine 30 KB, Registry, Run, Tools) | ❌ Absent |
| Memory | ❌ Flat rows (`MemoryEntity` 420 B), injected wholesale | ✅ **File-based** (`MemoryFile`) + `MemoryConsolidator` (436 ln) + `MemoryConsolidationScheduler` (331 ln) + `MemoryContentGuard` + dream foreground service + memory pages |
| Context compaction | ✅ `ContextCompactionPlanner` 25 KB + budget planner + UI (23 refs) | ❌ Absent (only a `feat/context-limit` branch) |
| Long-run reliability | ✅ Retry *classification* (4xx/quota/context-limit/cancel), unified `AgentRun` ledger + boot recovery, image elision | ✅ Retry *structure* (`Retry.kt`, `ensureActive()` pre-retry, no-replay on merge failure), empty-tool-output guard, `BackgroundShellManager` (per-conversation cap, 16 KB read cap, log tail), `ConversationInbox` |
| Observability | ✅ Doctor (5 files, tool-group readiness), BugReportBuilder, ReliabilityTools, `SafeModeActivity` + `CrashHandler` | ⚠️ No Doctor; Safe Mode recovery activity (shared lineage — baseline has it too); lighter diagnostics |
| Security model | ✅ **HARDLINE** (`HardlineCommandGuard`, threat model documented), 3-layer approval, `PathSafetyGuard`, `ContentUriSafetyGuard` | ❌ No HARDLINE, no allow-list table, no origin scoping |
| UX / entry points | ✅ Browser stripe + mini-chat, Telegram, Doctor, workflows UI, Safe Mode | ✅ Floating chat windows, M3 Expressive, memory/consolidation UI, charts, calendar, Safe Mode |
| Extensibility | ✅ Skills (+JS runner, test runner, URL/zip import), MCP | ✅ Skills, MCP (`registry` package), mediagen (image/video), oauth |
| Architecture / rebaseability | ⚠️ `GenerationLoop.kt` **1,456 lines / 79 KB** monolith; all logic in `app` | ✅ `ai/agent/{Agent,AgentLoop,Notices,Retry}.kt`; `:ui`, `:terminal`, backend-abstracted `:workspace` |
| Opt-in model | ✅ Every tool off by default — but note a global auto-approve “YOLO” toggle exists (`ToolApprovalPreferences` `global_auto_approve_yolo`, Settings → Tool approvals) | ⚠️ Per-assistant `LocalToolOption` only; no approval-defaults table |
| Battery / APK weight | ⚠️ Heavy app module (6.8 MB Kotlin) | ✅ Lightest (4.1 MB); `:terminal` adds CMake/native ABI |
| Tests | 328 | 178 |

**Unique strengths / patterns worth considering**

- **`me.rerere.ai.agent` loop.** `EMPTY_TOOL_OUTPUT = "(no output)"` prevents a silent tool from being classified “not executed” and re-run *every step* — a real long-run failure mode. `StreamChunkHandlingException` separates “merge/consumer failed” (never replay the request) from transport failure. `withRetry` calls `currentCoroutineContext().ensureActive()` **before** deciding to retry, so a user Stop surfacing as `IOException("canceled")` is not resurrected. Retries restart merging from `stepStart`, so a partial reply is never concatenated onto a retried one.
- **`UIMessagePart.Notice` + `expandNotices()`** — notices live in the assistant message but expand into synthetic `user` messages *only when assembling the request*, so the provider prefix stays byte-stable (explicitly motivated by prompt-cache consistency). The cheapest token-cost lever found anywhere in the four repos.
- **`ConversationInbox`** — one queue merging `QueuedMessage` and `QueuedNotice`, with `InboxTurn.Message` / `InboxTurn.Notices`, pause state, and notice de-duplication by `key`. Elegant answer to “async event arrives mid-run”.
- **`ConversationConfig`** (141 ln) — pins model/reasoning/search/MCP/workspace/skills at first persist; later chat-page changes apply to the conversation only. Includes stale-reference filtering and `workspaceCwd` invalidation on workspace change. Protects long runs from settings drift.
- **`MemoryConsolidator`** — background LLM pass with hard caps (`MAX_STEPS=32`, `MAX_CONVERSATIONS_PER_RUN=8`, `MAX_SCANNED_CONVERSATIONS=50`, `MAX_TRANSCRIPT_LENGTH=60_000`, 7-day `PENDING_WINDOW_MS`), auto/manual partitioning so manual-only assistants cannot starve the queue, and `MemoryDreamKeepAlive` so the OS does not freeze the pass.
- **`MemoryContentGuard`** (39 ln) — pre-write block on Chinese ID (checksum-validated), SSN, and Luhn-valid card numbers.
- **`WorkspaceBackend` / `SshWorkspaceBackend` / `ProotTermination`** — one workspace abstraction with local PRoot and remote SSH backends; the fork instead has three parallel app-level SSH tools.

**License + Android notes.** AGPL-3.0 (identical full text to baseline). `:terminal` vendors Termux `terminal-emulator` v0.118.0 under **Apache-2.0** (one-way compatible with AGPL), adds a native CMake target (`termux_pty.cpp`, 16 KB page alignment) and sets `unitTests.isReturnDefaultValues`. `:terminal` is a real checked-in directory (Java + C++), not a submodule. No `google-services.json` divergence observed.

**Relevance: High** — the correct upstream to rebase onto and the source of the best low-risk reliability and memory patterns, but adopting it wholesale would *remove* the fork’s differentiators.

---

## 1.2 `C:\Users\jjgor\rikkahub-agent-master\rikkahub-agent-master` — exact duplicate

**Summary.** A downloaded zip of the ExTV master tree at the same `2.5.1` / vc 187 point as the baseline. Verified identical: 686/686 app Kotlin files, and the same for all 13 other modules and the root build files, once CRLF/LF is normalized. No `.git`, so there is no history to mine either. The nested directory (`...\rikkahub-agent-master\rikkahub-agent-master`) suggests a zip-of-a-zip download artifact.

| Dimension | Baseline | Repo #2 |
|---|---|---|
| Device tools, workflows, sub-agents, memory, compaction, reliability, observability, security, UX, extensibility, architecture, opt-in, battery, tests | — | **Identical in every dimension** (0 real diffs; 686/686 app files, 328 tests, `README.md` byte-identical after newline normalization) |

**Unique strengths.** None. The only signal is negative and useful: it proves the baseline is current relative to ExTV master, so *there is nothing to “update from master”*.

**License + Android notes.** AGPL-3.0 full text — same as baseline.

**Relevance: Low** — a redundant duplicate with zero incremental capability; treat it as an accidental fifth copy and drop it from the review set to avoid future confusion.

---

## 1.3 `C:\Users\jjgor\Downloads\rikkahub-agent-dev-master` — older dev snapshot (2.1.16)

**Summary.** An earlier ExTV-era tree (vc 159, `2.1.16`) with 508 app Kotlin files and 105 tests. It predates the `:workspace` and `:speech` modules (it has `:tts`), has no `shizuku` package, no workspace file manager, no Doctor, no sub-agent package. Its file set is a strict subset of the baseline: the only files unique to it are **superseded versions** — `GenerationHandler.kt` (later replaced by `GenerationLoop.kt`), the older `SkillsPage`/`SkillDetailPage` set, `MediaPlayerHolder.kt`, `SettingDisplayPage.kt`, `TerminalView.kt`, and `PlannerCard.kt` (a plan/todo step card that no longer exists in the baseline).

| Dimension | Baseline `2.5.1` | dev `2.1.16` |
|---|---|---|
| Device tools | ✅ ~80+ | ⚠️ ~70, Termux-only shell, no Shizuku, no NFC/archive/keystore groups |
| Workflows / schedules | ✅ 19 triggers + 14 conditions | ⚠️ Smaller set, same shape |
| Sub-agents | ✅ | ⚠️ Present but earlier (`SubAgentEngine` smaller) |
| Memory | Flat rows | ❌ Same/absent |
| Long-run reliability | `GenerationLoop` + `AgentRun` ledger | ❌ `GenerationHandler` (no `AgentRun` ledger) |
| Observability | Doctor | ❌ No Doctor |
| Security | HARDLINE + 3-layer | ✅ HARDLINE present, fewer guards |
| UX | Workspace terminal page via `terminal-view` aar | ⚠️ Its own `TerminalView.kt`; `PlannerCard` plan UI |
| Extensibility | Skills+JS+MCP | ⚠️ Older skills pages |
| Opt-in | ✅ | ✅ |
| Battery/weight | 6.8 MB | Lighter (feature-poor) |
| Tests | 328 | 105 |

**Unique strengths / patterns.** `PlannerCard.kt` is the only genuinely *lost* idea: a per-step plan card (Pending / In-progress / Done with expand-collapse and timing) — a cheap UX win for long agent runs. `TerminalView.kt` is redundant (the baseline already renders terminals via the `termux.terminal.view` aar in `ui/pages/extensions/workspace/WorkspaceTerminalPage.kt`).

**License + Android notes.** ⚠️ **Custom “Segmented Dual Licensing”** (`LICENSE` is not the AGPL text): AGPL-3.0 applies only to non-commercial / personal / ≤10-user use, otherwise a commercial licence from `re_dev@qq.com` is required. This is *not* the licence of the baseline/master/upstream, which carry the plain AGPL-3.0 text. Android compatibility itself is fine (older AGP/target, Android 8+).

**Relevance: Low** — strictly superseded; only the `PlannerCard` UX idea and its licence divergence are worth remembering.

---

## 1.4 `C:\Users\jjgor\Downloads\rikkahub-agent-ProMax-master` — “ProMax” fork

**Summary.** A heavily extended personal fork (`AAAelina/rikkahub-agent`) based on the **older** `2.3.1` lineage (upstream ~2.4.4), grown to ~11.9 MB of app Kotlin across 29 packages and 628 test files. It is not “more tools” — it is a different product thesis: pin one **Owner Assistant** to the device, reachable from the system AI key / voice-interaction surface, a desktop pet, floating QuickCapture screenshots, a **Secret Vault**, and **Dreaming-X**, an offline “cognitive” layer that synthesizes reviewable long-term user/assistant/relationship profiles. Under the hood it is the most rigorously engineered of the four: an origin-scoped capability policy engine, a `HardDeny` floor with eight immutable zones, process-identity-tracked managed executions, an emergency-stop fan-out, a context-projection gate with an explicit ADR, FTS5 memory retrieval, DSML tool-call recovery, and a real diagnostics suite. Its documentation is unusually honest — it lists verification limits (“no test has instantiated Android Room-backed AgentRunDAO together with an actual SubAgentEngine → ChatService generation”) and separates “borrowed concepts” from “rejected implementations”.

| Dimension | Baseline `2.5.1` | ProMax `2.3.1-up244.8` |
|---|---|---|
| Device tools | ✅ ~80+ | ✅ Superset: structured privileged V1/V2, `ApkInstallTool`, `LinuxGrantTools`, display automation; 24 owner tool families / 167 actions |
| Screen / UI automation | ⚠️ Basic + Shizuku | ✅ `accessibility/`, `display/` (`DisplayAutomationRuntime`, bridge wire) |
| Workflows / schedules | ✅ 29 files | ✅ Enhanced: `workflow/execution/` + `WorkflowEmergencyController` |
| Sub-agents | ✅ | ✅ + atomic `reservePending` CAS, lazy-child ledger ids, cancellation finalisation, closeout audit (35 focused / 221 regression tests) |
| Memory | ❌ Flat rows, injected wholesale | ✅✅ FTS5 **top-K** retrieval with a 6,000-char budget + v29→v30 additive migration; plus Dreaming-X (79 files / 1.0 MB) |
| Context / token efficiency | ✅ Compaction planner | ✅✅ Hard gate: provider-only projection, atomic-turn removal, protected prefix, output clamp, `ProviderContextGateTrace`, `STRICT_LOSSLESS` option (ADR 2026-08-12) |
| Long-run reliability | ✅ `AgentRun` ledger + boot recovery | ✅✅ + `ManagedExecutionLedger` with PID/PGID/**start-ticks**, TERM→KILL, `ExecutionConsistencyDoctor`, `ExecutionProbeScheduler`, Termux/SSH/workspace supervisors |
| Observability | ✅ Doctor | ✅✅ `diagnostics/` — `RequestBreakdownDiagnostics` (43 KB), `RuntimeDiagnosticsProvider` (28 KB), `ExecutionConsistencyDoctor`, `ToolCatalogDiagnostics`, `ToolInventoryReport` |
| Security model | ✅ 3-layer + HARDLINE | ✅✅✅ `ToolCallOrigin` (12 origins) → `ToolExecutionGate` (641 ln) → `CapabilityCatalog`/`PolicyEngine`; `HardDenyPolicy` (8 zones: “approval, grants, prompts and `unrestricted` must never change a denial into an allow”); Secret Vault (Keystore+AES-GCM+strong biometric); `EphemeralToolResult` (2-min TTL, zeroing, egress binding); `EmergencyStopCoordinator`; `SelfPreservationPolicy`; `RuntimeSecretRedactor` |
| UX / entry points | ✅ Chat, Telegram, browser, Doctor, workflows | ✅ + system assistant / voice interaction (separate `:assistant-proxy` APK module), desktop pet, QuickCapture, second-user tool library |
| Extensibility | ✅ Skills+JS+MCP | ✅ + plugin runtime (manifest, package installer, host RPC gateway, audit store), deep research coordinator |
| Architecture / rebaseability | ⚠️ Monolith loop; but current base | ❌ 29 packages in `app`, 11.9 MB, **base 2 minor versions behind baseline / 4 behind upstream**, no `:oauth`/`:videogen`/`:llama-cpp`/`snakeyaml` |
| Opt-in model | ✅ Per-assistant toggles | ⚠️ Adds `unrestricted`, second-user profile, owner autonomy — overlapping but *not* the same philosophy |
| Battery / APK weight | ⚠️ | ❌ Heaviest: dream workers, observer workers, probe schedulers, plugin runtime, pet, display automation |
| Tests | 328 | 628 (strongest of the four) |
**Unique strengths / patterns worth considering**

- **Origin-scoped restriction as an additive-only layer.** `ToolCallOrigin.LocalChat / Telegram / WebServer / ExternalIntent / MCP / SystemAssistant / TrustedWorkflow / SubAgent…` with a catalog that can only *remove* tools. Composes cleanly with the existing three layers instead of replacing them.
- **`HardDenyPolicy` with named zones** — formalises HARDLINE into `SELF_PROTECTION`, `SAFETY_CONFIGURATION`, `PRIVILEGED_IDENTITY`, `COMMAND_SAFETY`, … and reuses the fork’s own `HardlineCommandGuard.checkToolParsed`.
- **`EmergencyStopCoordinator`** — persists the safety gate *first*, then stops nine runtimes in parallel, each with an independent `EmergencyStopParticipantResult`, so a partial failure is visible rather than swallowed.
- **`EphemeralToolResultStore`** — one-use token bridging a secret to exactly one provider request; the persisted transcript only ever holds `[SECRET_REVEALED]`.
- **`DsmlToolCallRecovery`** — bounded (64 KB / 20 calls), whitelist-only recovery of tool calls that models emit inside `content`; malformed blocks are removed rather than shown.
- **FTS5 memory retrieval** — top-K, char-budgeted, degrades to an empty block if FTS is unavailable, never merges `__global__` with assistant scope.
- **Process identity for shells** — PID + PGID + `/proc/<pid>/stat` start-ticks, so “kill task” cannot kill a recycled PID, plus TERM→KILL escalation.

**License + Android notes.** ⚠️ **Custom Segmented Dual Licensing** (commercial licence above 10 users / any commercial use) — materially different from the project’s AGPL-3.0. Dependency delta vs. baseline is small and benign (same libraries pinned literally instead of via the version catalog; `sqlite-jdbc` is `testImplementation` only; `androidx.biometric:1.2.0-alpha05` is the one alpha bump). `:assistant-proxy` is a **separate APK module** holding `BIND_VOICE_INTERACTION` and `BIND_SPEECH_RECOGNITION` services in a `:voice_interactor` process — an OEM-fragile design that exists to dodge main-app manifest constraints. Heavier runtime: multiple WorkManager workers, probe schedulers, an extra process.

**Relevance: High (as a pattern mine, not a merge source)** — it holds the best safety, observability and context-budgeting ideas in the set, but its licence, stale base, 11.9 MB monolith and “owner/second-user” authority model make wholesale adoption both legally risky and philosophically wrong for this fork.

---

## 1.5 Cross-repository comparison — strongest ideas

| Idea | Best source | Why it matters for an unattended on-device agent | Baseline status |
|---|---|---|---|
| Empty-tool-output guard | Upstream `AgentLoop.kt` | Stops a silent tool from being re-run every step (runaway loop, token burn) | ❌ |
| Cancel-before-retry (`ensureActive`) + no-replay-on-merge-failure | Upstream `Retry.kt` / `AgentLoop.kt` | Prevents “Stop” from being retried as a network error and duplicated half-replies | ❌ (has classification, lacks these two) |
| `Notice` parts + prefix-stable request assembly | Upstream `Notices.kt` | Cheapest prompt-cache win; lets background events reach the model without invalidating the prefix | ❌ |
| `ConversationInbox` (messages ⊕ runtime notices) | Upstream | Correct ordering for async events (workflow fired, command finished) across turns | ⚠️ `MessageQueue` only |
| `ConversationConfig` pinning | Upstream | Long runs cannot be derailed by settings edits; stabilises cache | ❌ |
| File memory + LLM consolidation + caps + content guard | Upstream | Turns “memory” from a manual list into a bounded, automatic substrate | ❌ |
| FTS5 top-K memory retrieval, char-budgeted | ProMax | Bounded context growth as memory ages; proven additive migration | ❌ |
| Hard context gate with observable, atomic pruning | ProMax | Keeps long sessions alive *without* summarising; every change traced | ⚠️ Compaction only |
| Origin-scoped tool restrictions | ProMax | The right way to harden Telegram/Web/Intent/MCP without new toggles | ❌ |
| Named `HardDeny` zones + self-preservation | ProMax | Prevents the agent from disabling or uninstalling itself; formalises HARDLINE | ⚠️ HARDLINE only |
| Global emergency stop with per-runtime report | ProMax | The missing control for ~ten autonomous execution surfaces | ❌ |
| Ephemeral secret results | ProMax | Secrets never enter the transcript, DB or backups | ❌ |
| Process identity (PID/PGID/start-ticks) + TERM→KILL | ProMax | “Kill task” actually kills the tree; stale tasks detected after restart | ⚠️ background processes only |
| DSML / bounded tool-call recovery | ProMax | Fixes a whole class of OpenAI-compatible models emitting calls in `content` | ❌ |
| Dynamic tool exposure (`ToolExposurePlan`) | ProMax | ~80 tool schemas are a fixed per-request token tax; exposing only relevant groups cuts it | ❌ |
| Per-request token breakdown (`RequestBreakdownDiagnostics`) | ProMax | Makes every cost claim in this plan measurable (system / tools / memory / history / cache hits) | ⚠️ `Usage.cachedTokens` recorded, no breakdown |
| Goal-level screen control (`PhoneUseTool`) | Upstream | One tool with an internal loop vs. many discrete tap/swipe turns | ❌ (decision pending — R30) |
| `WorkspaceBackend` abstraction (local PRoot + SSH) | Upstream | Collapses three parallel SSH tools into one lifecycle | ❌ |
| Agent loop extracted to `:ai` with hooks | Upstream | 1,456-line monolith → ~600 lines of hooks; makes every future rebase cheaper | ❌ |
| `AgentRun` cross-pillar ledger + boot recovery | **Baseline** | Already excellent — keep, extend to process identity | ✅ |
| Retry classification (non-retryable 4xx, quota, context-limit, cancel markers) | **Baseline** | Stronger than upstream’s `IOException`-only policy — do **not** regress it | ✅ |
| Image elision in old tool results | **Baseline** | Keeps base64 JPEGs from being re-encoded every step | ✅ |
| Doctor + tool-group readiness | **Baseline** | Unique in this set; extend with an execution-consistency check instead of replacing | ✅ |
| Plan/todo step card | Repo #3 `PlannerCard.kt` | Cheap legibility win for long runs | ❌ |

---

# Report 2 — Recommendations for rikkahub-agent

**Guiding constraints applied throughout:** every item is opt-in or invisible; nothing may *grant* capability (only restrict); HARDLINE stays authoritative and unpreemptable; no feature may add a background wakeup that runs when the user has not opted in; new runtime weight must be justified against APK size.

Legend — **Effort:** S (<1 day) · M (1–3 days) · L (1–2 weeks) · XL (>2 weeks). **Port type:** full port · selective adaptation · inspiration only.

---

## Tier 1 — High value, relatively low risk (do first)

### R1. Empty-tool-output guard in `GenerationLoop`

- **What.** When a tool returns empty output, substitute a canonical placeholder (`"(no output)"`) before writing the result part back.
- **Why.** A silent tool (`toast`, `dismiss_notification`, a shell command with no stdout) currently looks “unexecuted”; the loop re-executes it on the next step. On an unattended schedule this can burn a whole run’s tokens. Upstream fixed this with one constant.
- **How.** `data/ai/GenerationLoop.kt`, in the tool-result write-back path. Add `private const val EMPTY_TOOL_OUTPUT = "(no output)"` plus a normalisation function; add a unit test beside the existing `GenerationLoop` tests.
- **Effort.** **S.**
- **Risks / mitigations.** A tool that legitimately returns empty to signal success could now look non-empty — acceptable, and preferable to a loop.
- **Acceptance.** Unit test: a tool returning `""` is executed exactly once across a multi-step loop and its result part reads `(no output)`.
- **Depends on.** Nothing.
- **Port type.** Selective adaptation (~15 lines).

### R2. Cancel-safe, no-duplicate retry

- **What.** (a) Call `currentCoroutineContext().ensureActive()` before deciding to retry; (b) treat streaming/merge/consumer failures as non-retryable (never replay the provider request); (c) reset the merge base to the step’s starting message on each attempt.
- **Why.** Baseline’s retry *classification* is better than upstream’s, but it can still resurrect a user Stop that surfaces as `IOException("canceled")`, and a retry can append a second partial reply onto the first. Both are visible, trust-destroying failures in long runs.
- **How.** Extend `shouldRetryGenerationStreamFailure` with the `ensureActive()` pre-check; wrap chunk-merge in a marker exception (upstream’s `StreamChunkHandlingException`) and rethrow its cause without retrying; in `retryGenerationTransportRequest`, restart from the immutable `base` message rather than the mutated attempt.
- **Effort.** **S–M.**
- **Risks / mitigations.** Touching the streaming path is high-blast-radius: gate behind existing tests, add a table-driven test per failure class, keep the existing classification table untouched.
- **Depends on.** Nothing.
- **Port type.** Selective adaptation.

### R3. `MemoryContentGuard` on all memory writes

- **What.** Reject memory writes containing a Chinese national ID (checksum-validated), a US SSN, or a Luhn-valid payment card number; return a clear refusal to the model. **Widened scope (rev 2):** for an agent fork that manages SSH hosts, providers and keystores, the more likely leaks are credentials, so also block: PEM/OpenSSH private-key blocks, common API-key/token shapes (`sk-…`, `ghp_…`, `xox…`, `AIza…`, JWTs, `Bearer …`), IBANs (mod-97 validated) and — as a configurable warn-not-block — E.164 phone numbers.
- **Why.** Memory is the highest-leverage PII sink on the device: it persists, is injected into every prompt, and is included in cloud backups. Baseline will happily memorise a card number.
- **How.** New `data/ai/tools/MemoryContentGuard.kt` (~40 lines for the upstream patterns, ~100 with the widened credential patterns) called from `MemoryRepository.addMemory` / `updateContent` and from the memory tools. Also applies on the consolidation path if R9 lands. The upstream file is AGPL-3.0 and may be ported directly; the credential patterns are new code.
- **Effort.** **S.**
- **Risks / mitigations.** False positives on long digit strings — require the validator to pass (Luhn / mod-11 / mod-97), and make the refusal explain *why* so the model retries without the number. Token-shape patterns must be prefix-anchored to avoid blocking hashes and UUIDs.
- **Acceptance.** Table-driven test: valid card/ID/SSN/IBAN/key fixtures rejected; Luhn-invalid digit runs, git SHAs and UUIDs accepted.
- **Depends on.** Nothing.
- **Port type.** Full port (small, self-contained; upstream version is AGPL-compatible).

### R4. `ConversationConfig` conversation pinning

- **What.** Snapshot chat model, reasoning level, web search, MCP servers, workspace id and enabled skills onto the conversation at first persist; chat-page edits then apply to that conversation only.
- **Why.** Three wins at once: (1) a long run cannot be silently derailed when the user edits the assistant; (2) the provider request prefix stays stable, which is the precondition for prompt-cache hits (direct cost reduction); (3) workspace/model swaps invalidate `workspaceCwd` deterministically instead of failing later.
- **How.** Port `data/model/ConversationConfig.kt` (≈141 lines) plus the `Settings.getAssistantOf(conversation)` / `getChatModelOf(conversation)` / `getStoredAssistantOf` accessors; add `config` to `Conversation` (`data/model/Conversation.kt`) with a default so existing rows deserialize; route reads in `ChatService` / `GenerationLoop` / `ChatToolFactory` through the conversation-scoped accessors. Kotlinx-serialization + a Room column addition only — no destructive migration.
- **Effort.** **M.**
- **Risks / mitigations.** Wide call-site change (Settings → conversation). Mitigate by keeping `Assistant` as the fallback when `config == null` (exactly upstream’s approach) so behaviour is unchanged for old conversations; add tests for stale MCP/skill/workflow ids. Backup export/import must round-trip `config` and accept pre-R4 backups.
- **Acceptance.** (a) Editing the assistant mid-conversation does not change the pinned model for that conversation; (b) measured via R27/Phase −1 metrics, `Usage.cachedTokens` ratio on multi-turn runs does not decrease and should increase on cache-capable providers.
- **Depends on.** Nothing, but R1/R2 are easiest to land first while the loop is being touched.
- **Port type.** Full port (AGPL source).
### R5. Global Emergency Stop

- **What.** A persisted, user-visible kill switch that (1) sets a durable “stopped” gate, then (2) cancels chat generation, sub-agents, workflow runs, scheduled jobs, workspace/background shells, Termux sessions, SSH sessions, Telegram dispatch and browser automation, and (3) blocks new autonomous triggers until cleared.
- **Why.** The fork has roughly ten autonomous execution surfaces (enumerated under *How*) and no single control for them. This is the missing complement to HARDLINE: HARDLINE blocks *categories of command*; Emergency Stop stops *everything now*. It is the feature that makes unattended operation defensible.
- **How.** New `data/safety/EmergencyStopCoordinator.kt` with an `EmergencyStopParticipant` interface and per-participant results. Persist the gate in DataStore (survives process death). Fan out from `ChatService`, `subagent/SubAgentRegistry`, `workflow/WorkflowEngine`, `service/CronJobWorker`, workspace `WorkspaceBackgroundProcesses`, the Termux session registry, the SSH tools, `data/telegram/TelegramBotClient`, `browser/BrowserController`. Surface: notification action (reuse the existing chat-live-update channel family) + a Settings row + `/stop` on Telegram. Wire the gate check into the tool runtime so *no* tool executes while stopped.
- **Effort.** **M.**
- **Risks / mitigations.** Partial failure must be visible — return per-participant reports and show them, never a single boolean. Must not be clearable by the model: gate clearing lives behind a user-only settings action, and R6 guarantees the agent cannot disable it.
- **YOLO interaction.** The stopped gate is checked *before* the YOLO auto-approve branch in `ChatService`; YOLO must never let a tool run while stopped. Clearing the gate does not re-enable YOLO automatically if it was toggled during the stop.
- **Safe Mode interaction.** Entering the existing `SafeModeActivity` (crash loop) should set the same gate, so workflows, cron jobs and boot triggers do not re-arm into a crash loop.
- **Acceptance.** Instrumented/unit test: with the gate set, every participant reports stopped, a new workflow trigger is refused, and a tool call under YOLO is refused.
- **Depends on.** R6 (for the “agent cannot turn it off” guarantee).
- **Port type.** Inspiration + reimplementation (avoid copying ProMax code).

### R6. Self-preservation policy (agent may not disarm itself)

- **What.** A code-owned deny list applied to *every* origin: no force-stop/uninstall/disable of RikkaHub, no revoking its own permissions or accessibility service, no disabling the Shizuku binding, no clearing its data, no editing HARDLINE/approval/Emergency-Stop settings, no deleting the protected conversation.
- **Why.** With Telegram + workflows + system triggers, the agent now acts while the user is asleep. An agent that can disable its own safety floor makes every other guarantee advisory.
- **How.** New `data/safety/SelfPreservationPolicy.kt`, consulted in the same place `HardlineCommandGuard` is (pre-approval, pre-allow-list). Reuse ProMax’s zone *names* for messages (`SELF_PROTECTION`, `SAFETY_CONFIGURATION`) — names only, not code. Add a Doctor check that asserts the policy is loaded.
- **Effort.** **S–M.**
- **Risks / mitigations.** False blocks on legitimate “restart the app” requests — allow explicit user-initiated restart paths that do not pass through the tool runtime.
- **YOLO interaction.** Like HARDLINE, the policy is evaluated in `GenerationLoop` before the YOLO / allow-list branch and is immune to it. The YOLO toggle itself joins the protected `SAFETY_CONFIGURATION` set (the agent may not turn YOLO on).
- **Depends on.** Nothing.
- **Port type.** Inspiration + reimplementation.

### R7. Bounded tool-output discipline (cap + tail + pointer)

- **What.** Route every shell-ish output (Termux, Shizuku, SSH, workspace shell, browser text dumps) through one helper: cap inline bytes (baseline already does 32 KB for the workspace shell), return the **tail**, and write the full output to `filesDir/tool_outputs/{toolCallId}.txt` with a pointer.
- **Why.** Token cost on long runs is dominated by tool output. Upstream independently converged on 16 KB reads / 2 KB notice tails / 32 KB log tails. Unbounded output is also an OOM path — `headless`/`ssh` can emit megabytes.
- **How.** Extract `data/ai/tools/ToolOutputLimiter.kt`; use it in `SshTool`, `SshSftpTool`, `TermuxTool`, `TermuxSessionTool`, `ShizukuCommandRunner` and the workspace shell tools. Keep `search_web` exempt (its JSON feeds citations, as the existing code documents).
- **Effort.** **M.**
- **Risks / mitigations.** Truncating mid-UTF-8 / mid-JSON — truncate on line boundaries and mark the elision explicitly; do not truncate outputs the UI renders structurally. Pointer files need a retention cap (size + age) and must be cleared by Emergency Stop’s “clear data” path and excluded from cloud backup.
- **Forward-compatibility with R16.** Keep `ToolOutputLimiter` a standalone, backend-agnostic helper so the future `WorkspaceBackend` reuses it unchanged rather than re-implementing caps.
- **Depends on.** Nothing.
- **Port type.** Selective adaptation.

### R8. DSML / in-content tool-call recovery (strictly bounded)

- **What.** When an assistant message contains a tool-call signature but no structured tool parts, attempt recovery only under a strict grammar: max 64 KB scanned, max 20 calls, names must be currently exposed tools, malformed blocks removed entirely.
- **Why.** A large share of OpenAI-compatible providers (DeepSeek family, some relays) occasionally serialise the call into `content`. Today that leaks protocol text into the UI or produces a dead turn. Recovery converts a dead turn into progress without spending a new one.
- **How.** New `data/ai/DsmlToolCallRecovery.kt` invoked in the output-transformer stage *before* persisting, gated by an “experimental model compatibility” toggle (off by default). Feed `allowedToolNames` from `ChatToolFactory`.
- **Effort.** **S–M.**
- **Risks / mitigations.** Prompt-injection vector: an attacker could induce “fake tool call” text. Mitigate with the whitelist, the caps, an offline opt-in toggle, and by *never* auto-approving recovered calls (they enter the normal approval path).
- **Depends on.** Nothing.
- **Port type.** Inspiration + reimplementation.

---

## Tier 2 — High value but higher effort or risk

### R9. Memory v2: file-based memory + LLM consolidation (“dream”)

- **What.** Replace the flat `MemoryEntity` list with a per-assistant **memory file tree** and a background consolidation pass that reads only *new* turns and decides what is worth keeping, with hard caps and a foreground keep-alive.
- **Why.** This is where the fork’s “file-based memory” claim becomes real. Benefits: bounded context (only curated facts injected), no manual curation burden, and a genuinely differentiated feature no other Android chat client has. Upstream’s caps (`MAX_STEPS=32`, 8 conversations/run, 50 scanned, 60k transcript chars, 7-day pending window) are the discipline needed for battery and cost.
- **How.** New `data/memory/` package: `MemoryFile` model, file-backed `MemoryRepository`, `MemoryConsolidator`, `MemoryConsolidationScheduler` (idle delay, pending-turn threshold, app-visibility gate), `MemoryConsolidationDAO`/`Entity`, `MemoryPrompts`, `MemoryContentGuard` (R3) wired in, plus an `AssistantMemoryPage` rework and a `MemoryDreamForegroundService` for keep-alive. Expose as **Settings → Memory → “Automatic memory (beta)”**, off by default, per-assistant opt-in, with a visible “what it remembers / forget” UI. Add a hard monthly token budget and never run under battery saver.
- **Effort.** **L.** (~1–2 weeks: migration + scheduler + UI + tests)
- **Risks / mitigations.** (1) *Cost* — background LLM calls: enforce per-run caps, a user-set budget, Wi-Fi-only and charging-only constraints. (2) *Battery* — idle delay + `isAppVisible` gate + WorkManager constraints + foreground service only for the duration of a pass. (3) *Privacy* — R3 guard, no cloud sync of the memory tree by default, exclude from cloud backup or encrypt. (4) *Migration* — additive v(N+1) migration; keep the old table read-only for one release so nothing is lost.
- **Depends on.** R3 (guard), R4 (conversation-scoped model selection for the consolidator), ideally R10.
- **Port type.** Selective adaptation (upstream is AGPL-clean; port carefully rather than re-deriving).

### R10. FTS5 top-K memory retrieval with a prompt budget

- **What.** Retrieve memories by FTS5 relevance against the *current user query*, keep the top-K within a fixed character budget (~6,000), degrade to an empty block if FTS is unavailable, and never merge `__global__` with assistant-exclusive scope.
- **Why.** Baseline injects **every** memory row into every request (`ChatService` → `getGlobalMemories()`). That is a linear context tax that silently eats the window as memory grows, and it dilutes attention. This is a proven additive migration (v29→v30 in ProMax with triggers + backfill, table untouched).
- **How.** Add a Room FTS5 table plus sync triggers mirroring `MemoryEntity` (bundled SQLite with the `simple` tokenizer); `data/repository/MemoryRetriever.kt` owning scope selection, ranking, dedupe, top-K and budget; call it where memory is currently injected. Ship `MemoryRetrieverTest` at the same seam.
- **Effort.** **M.**
- **Risks / mitigations.** FTS tokenisation for CJK needs the `simple` tokenizer — verify against a Chinese-memory fixture. Keep a “show all memories” escape hatch in the UI. Do not break `__global__` semantics.
- **Depends on.** None (works on the current table), and is a quality prerequisite for R9.
- **Port type.** Inspiration + reimplementation.
### R11. Hard context gate with observable pruning

- **What.** Before each provider request (twice: pre-transformers and post-transformers), if the projection exceeds the enforced window, apply an **observable, provider-only** projection: drop historical reasoning, remove whole completed turns atomically, clamp requested output — never edit persisted `UIMessage`s; protect system messages, manual-compaction summaries and the active turn; record every change in a trace; throw a typed overflow error if the protected prefix cannot fit.
- **Why.** Baseline’s compaction is *summarisation* — lossy, LLM-costly, and it rewrites the conversation. A gate that makes a request fit by pruning the *provider copy* avoids compaction entirely in the common case: fewer tokens, fewer summariser calls, no information loss in the transcript. It also converts “generation failed: context too long” into “generation continued”.
- **How.** New `data/ai/context/ProviderContextGate.kt` + `ProviderContextGateTrace`; hook into `GenerationLoop` before the provider call; surface the trace in Doctor/debug surfaces (not the main UI). Add a strict mode for users who want zero silent pruning.
- **Effort.** **L.**
- **Risks / mitigations.** Highest correctness risk in Tier 2: atomic turn removal can orphan a `tool_use`/`tool_result` pair and break the provider. Mitigate with (a) turn-atomic removal only, (b) a `STRICT_LOSSLESS` escape hatch, (c) table-driven tests asserting “no partial exchange ever removed” and “persisted messages unchanged”, (d) keep existing compaction as the fallback.
- **Depends on.** R4 (stable config = stable prefix accounting).
- **Port type.** Inspiration + reimplementation (read ProMax’s ADR for the invariants; write independent code).

### R12. Origin-scoped tool restriction (additive only)

- **What.** Add a `ToolCallOrigin` to `ToolInvocationContext` (`LocalChat`, `TrustedWorkflow`, `SubAgent`, `Telegram`, `WebServer`, `ExternalIntent`, `Mcp`, `SystemAssistant`) and a **restriction-only** table: some origins may not call some tools (install APK, send SMS, place calls, keystore ops, Shizuku, raw Termux, save SSH hosts), and PII reads return redacted results over Telegram/Web.
- **Why.** Right now a Telegram message, a Tasker intent and a typed local message all reach the same tool set. That is the largest residual security gap in the fork’s model, and it cannot be fixed by toggles without forcing users to disable features entirely. Restriction-only means it can never become a privilege escalator, which keeps the three-layer philosophy intact.
- **How.** Extend `data/ai/tools/ToolInvocationContext.kt`; add `data/ai/tools/OriginPolicy.kt` with a static deny map; check it in the tool runtime *after* HARDLINE and *before* approval (so a denial is never a prompt). Populate origin at each entry point: `ChatService` (local), `workflow/WorkflowEngine` (trusted), `subagent/SubAgentEngine`, `data/telegram/*`, the `web` server, `automation/ExternalAutomationDispatcher`, `data/ai/mcp/*`. Settings → Tool approvals gains a read-only “what each entry point can call” view.
- **Effort.** **M–L.**
- **Risks / mitigations.** Breadth of call sites. Mitigate by making origin a required constructor parameter so the compiler finds every site, and default new sites to the *most restrictive* origin. Never introduce an `unrestricted`-style flag (deliberately diverging from ProMax).
- **YOLO interaction.** The baseline already ships a global auto-approve (“YOLO”) toggle. Origin denials are evaluated *before* the YOLO branch and are immune to it; additionally, YOLO should apply only to `LocalChat` and `TrustedWorkflow` by default — a Telegram / WebServer / ExternalIntent / MCP call under YOLO still goes through normal approval. This is the single most important hardening in R12, because “YOLO on + Telegram bot exposed” is today’s widest-open configuration.
- **Acceptance.** Table-driven test over (origin × tool × YOLO on/off): no cell where a denied origin results in execution.
- **Depends on.** Nothing; composes with R5/R6.
- **Port type.** Inspiration + reimplementation.

### R13. Process-identity tracking for shells and background tasks

- **What.** Give every long-running execution a stable execution id plus **PID + PGID + `/proc/<pid>/stat` start-ticks**; escalate TERM→KILL on a timer; detect and reap orphaned processes after process restart; report inconsistencies.
- **Why.** Baseline already has a strong *logical* ledger (`AgentRun` + `AgentRunBootRecovery`) and `WorkspaceBackgroundProcesses`, but not process identity. Killing a recycled PID, or leaving a PRoot tree alive after killing only its leader, are classic Android-agent bugs — and worse here because Shizuku/Termux/SSH all spawn trees. This is exactly the “long-running unattended reliability” the project advertises.
- **How.** New `data/execution/ManagedExecution.kt` + `ManagedExecutionLedger` (Room) + per-runtime supervisors (Termux, SSH, workspace adapter); reuse the boot-recovery hook; add an “execution consistency” Doctor check that flags rows whose PID/start-ticks no longer match.
- **Effort.** **L.**
- **Risks / mitigations.** OEM process-killing and `/proc` visibility vary across Android 8–15. Mitigate with a capability probe and graceful degradation to PGID-only. Must not add a polling wakeup: check only on user action, boot, or Doctor.
- **Avoid throwaway work with R16.** Define an `ExecutionSupervisor` interface shaped after upstream’s `WorkspaceBackend` lifecycle (start / poll / signal / reap) and implement Termux, SSH and workspace supervisors against it, so R16 becomes an adapter swap instead of a rewrite. If that is not done, accept and record that the SSH supervisor is replaced in Phase 4.
- **Depends on.** R5 (emergency stop needs a “stop everything” primitive).
- **Port type.** Inspiration + reimplementation.
### R14. `Notice` parts + `ConversationInbox` for async events

- **What.** Add `UIMessagePart.Notice`, expand notices into synthetic `user` messages only when assembling the request (`expandNotices()`), and add a `ConversationInbox` that merges queued user messages with pending notices into a deterministic next turn (`Message` / `Notices`), with pause and de-dup by key.
- **Why.** Three separate gains: (1) **token cost** — request prefixes stay stable, so prompt caches hit (the largest single efficiency lever found in the review); (2) **correctness** — asynchronous results (workflow fired, background command finished, scheduled job done) currently have no principled place to land, so they either interrupt a turn or get lost; (3) **UX** — one queue instead of two competing ones.
- **How.** `ai/src/main/java/me/rerere/ai/ui/UIMessagePart.kt` (+`Notice`), `ai/.../agent/Notices.kt` (expansion), `service/ConversationInbox.kt`, and replace/extend `service/MessageQueue.kt`; producers to migrate: `WorkspaceBackgroundProcesses`, workflow completion, `CronJobWorker`, sub-agent run completion, `TelegramBotClient`. The existing `MessageQueuePanel` becomes the inbox panel.
- **Effort.** **M–L.**
- **Risks / mitigations.** Touching the message model ripples into persistence, serializers and the UI renderer. Mitigate: `@Serializable` subclass, exhaustive `when` on parts forces the compiler to enumerate renderers; feature-flag the inbox behind an “agent event inbox” setting for one release. Export/backup and Telegram rendering must tolerate the new part type (old app versions importing a new backup should skip unknown parts, not fail).
- **Acceptance.** Byte-identical request prefix across two consecutive turns when a notice is added (golden test on the serialized request), plus a measurable `cachedTokens` ratio change via R27.
- **Depends on.** R1/R2 (same loop work), R4.
- **Port type.** Selective adaptation (AGPL source).

### R15. Ephemeral secret results (narrow scope)

- **What.** For a small set of tools (`keystore_decrypt`, SSH password/key material, MCP credential read), return a one-use token; persist only `[SECRET_REVEALED]`; materialise the real value into exactly one provider request bound to the same session and egress target; 2-minute TTL; zero the buffers. (Rev 2: “vault reads” removed from scope — the baseline has no Secret Vault; see the Secret Vault row under *Explicitly do not add*.)
- **Why.** Today a decrypted secret lands in the transcript, in Room, in cloud backup and in every later request. This is the cleanest fix for the fork’s weakest secret-handling seam, and it is not something users can do for themselves.
- **How.** New `security/EphemeralToolResultStore.kt` + `RuntimeSecretRedactor`; hook at provider-request assembly (the same seam as `expandNotices`, so one pass); UI renders the placeholder with an explicit badge. Keep scope deliberately narrow: do **not** retrofit all tools.
- **Effort.** **M.**
- **Risks / mitigations.** If materialisation runs twice (retry, sub-agent, compaction) the token is already consumed — by design, but it must produce a clear `SECRET_EPHEMERAL_EXPIRED` error rather than a crash. Must not break tool-output UI which expects text.
- **Depends on.** R14’s assembly seam.
- **Port type.** Inspiration + reimplementation.

### R16. Upstream `WorkspaceBackend` abstraction + SSH-as-workspace (strategic)

- **What.** Introduce `WorkspaceBackend` (`LocalWorkspaceBackend`, `SshWorkspaceBackend`) and move shell/file/background-command operations behind it, so SSH hosts become workspaces rather than a parallel tool family.
- **Why.** The fork currently has `SshTool` / `SshHostsTool` / `SshSftpTool` in `app` *and* a workspace module, with duplicated lifecycle, duplicated background-task handling and duplicated output limiting. Unifying them means one code path for background tasks, one for process identity (R13), one for emergency stop (R5), one for output caps (R7) — a large maintenance reduction.
- **How.** Port `workspace/` additions (`WorkspaceBackend`, `LocalWorkspaceBackend`, `SshWorkspaceBackend`, `SshConnection`, `SshConnectionPool`, `SshShell`, `SshConfig`, `WorkspaceBackgroundCommand`, `ProotTermination`); keep the existing tool names as thin adapters so no prompts or skills break.
- **Effort.** **XL.**
- **Risks / mitigations.** Highest refactor risk in the list. Do it *only* as part of a planned upstream rebase (R17), not standalone; keep the old tools working until the new path is proven.
- **Depends on.** R17.
- **Port type.** Selective adaptation (AGPL source).

### R17. Rebase onto upstream 3.3.1 with the agent loop in `:ai` (strategic)

- **What.** Bring the fork’s `GenerationLoop.kt` (1,456 lines) down to the upstream shape: `ai/agent/{Agent,AgentLoop,Notices,Retry}` + app-side `AgentHooks`, then re-apply the fork’s differentiators (approval state machine, HARDLINE, sub-agents, workflows, Doctor, browser, Telegram) as hooks.
- **Why.** The single highest-leverage structural change available. It (a) shrinks the most dangerous file in the codebase by ~60%, (b) inherits upstream’s reliability fixes for free, (c) makes every future upstream rebase a hook-level merge instead of a 1,456-line three-way conflict, and (d) is a precondition for R14/R15/R16 landing cheaply. Note: baseline’s retry *classification* and image elision must be preserved as hooks — upstream’s `RetryPolicy` is weaker.
- **How.** Land R1/R2/R4 first (same seams), then port `AgentLoop` behind a `useUpstreamAgentLoop` flag; run baseline’s 328 tests plus new hook-level tests against both paths; only then delete the old loop.
- **Effort.** **XL.** (2–4 engineer-weeks of focused work, scheduled inside a ~5-week Phase 4 window to leave room for dual-path soak and rollback; earlier wording of “quarter” referred to the calendar window, not effort.) R29’s recurring cherry-picks shrink the delta beforehand.
- **Risks / mitigations.** Any behavioural regression touches every agent surface. Mitigate with a dual-path flag for one release, parity tests (approval pause/resume, stop mid-tool, sub-agent nesting, compaction), and a rollback plan.
- **Depends on.** R1, R2, R4.
- **Port type.** Selective adaptation (AGPL source).

---

## Tier 3 — Nice-to-have or experimental

| # | What | Why / value | How | Effort | Risks | Port type |
|---|---|---|---|---|---|---|
| **R18** | **Tool experience / shortcut learning** (`ToolExperienceRecorder`, `ToolShortcutRepository`) — record tool→arg patterns, offer them as shortcuts | Cuts tokens on repetitive routines (“check server disk”) | New `toolcatalog/` DAO + recorder; surface as *suggestions* in the approval prompt and as skill templates — never auto-execute | M | Learned behaviour can drift or encode stale assumptions; must never bypass approval. Keep suggestions-only | Inspiration only |
| **R19** | **Upstream’s extra device tools** — `Calendar` (18.8 KB), `ScreenTime`, `ChartDisplay` | Calendar is a real gap for a personal agent; charts reduce “here is a table of numbers” token cost | Port the three files into `data/ai/tools/local/`, add `LocalToolOption` entries and `ToolApprovalDefaults` classification (calendar create = ask) | S–M | New permissions (READ/WRITE_CALENDAR); must stay opt-in per assistant | Full port (AGPL-compatible) |
| **R20** | **Plan/todo step card** (repo #3’s `PlannerCard.kt`) | Legibility for 20+ step runs; users see intent vs. done | Reintroduce as a `ToolUI` renderer for a small `update_plan` tool, off by default | S | One more tool in the menu; keep it out of `LocalToolOption` defaults | Inspiration only |
| **R21** | **Android context broker with OCR/vision snapshot** (ProMax `context/`) | Lets a workflow answer “what’s on my screen” without a full screen-agent loop | New `context/` with `ContextBroker`, `ContextRequest`/`Snapshot`, omission reasons, per-run freeze, timeouts | L | Screenshots to a model = cost + privacy; OCR adds latency. Per-workflow opt-in with a redaction step | Inspiration only |
| **R22** | **Tool FastLane schema bundles** (ProMax) | Marginally faster tool selection for known intents | Static bundles matched on user text | S | Brittle keyword matching, weak i18n, duplicates dynamic exposure logic — **skip unless** dynamic exposure is built first | Not recommended |
| **R23** | **Deep research coordinator** (ProMax `research/`) | Multi-source synthesis as one tool | `ResearchCoordinator` + `ResearchTools` wrapping search + fetch + sub-agents | L | Duplicates sub-agents + search + compaction; token-heavy. Express as a **skill**, not code | Skill instead |
| **R24** | **System AI key / voice-interaction entry point** (ProMax `:assistant-proxy`) | Reach the assistant from the OS surface | Separate APK module with `BIND_VOICE_INTERACTION` | L | OEM-fragile, extra APK to install, extra exported services, duplicates Agent Keyboard. Keep behind an explicit “install companion” flow or skip | Not recommended now |
| **R25** | **Semantic memory upgrade for R9** (embeddings) | Better recall than FTS | Add an embedding index beside FTS | XL | Vector index = APK size + battery + model dependency. FTS + top-K gets ~80% of the value at ~5% of the cost | Skip |

**Tier 3 dependencies (rev 2).** R18 → R12 (suggestions must respect origin policy) · R19 → none · R20 → none · R21 → R12, R15, R28 (screen content is untrusted and may contain secrets) · R22 → R26 · R23 → none (skill) · R24 → R12 (`SystemAssistant` origin) · R25 → R9, R10.

---

## Additions from plan review (R26–R31)

These items were identified when reviewing this plan. Each carries its own tier.

### R26. Dynamic tool exposure / tool-schema budget — *Tier 2*

- **What.** Expose only the tool groups relevant to the current turn instead of all enabled schemas: always-on core set + groups selected by assistant config, recent use in the conversation, and an explicit `request_tools(group)` meta-tool the model can call to load a group on demand.
- **Why.** With ~80 tools across ~49 groups, tool schemas are plausibly the single largest *fixed* per-request token cost — paid on every step of every run, and they also dilute tool-selection accuracy. This is the prerequisite R22 named but the plan never recommended.
- **How.** New `data/ai/tools/ToolExposurePlanner.kt` called from `ChatToolFactory`; exposure decisions recorded in the R27 breakdown. Keep the exposed set **stable within a conversation segment** (only grow, never reshuffle per step) so the prompt-cache prefix is not invalidated — this interacts directly with R4/R14.
- **Effort.** **M–L.**
- **Risks / mitigations.** A hidden tool the model needed → dead turn. Mitigate with the meta-tool, a “expose all” per-assistant escape hatch, and grow-only semantics. Exposure must never *add* a tool the user has not enabled (restriction-only, like R12).
- **Acceptance.** R27 shows tool-schema tokens per request reduced by a measured percentage on a fixed benchmark conversation set with no increase in failed/dead turns.
- **Depends on.** R27 (to measure), R4 (stable prefix).
- **Port type.** Inspiration + reimplementation (ProMax `ToolExposurePlan`).

### R27. Per-request token breakdown diagnostics — *Tier 1*

- **What.** For each provider request, record approximate token/char counts per segment — system prompt, tool schemas, memory block, history, tool outputs, attachments — alongside provider-reported `Usage` (input, output, `cachedTokens`). Show per-conversation aggregates in Doctor / debug surfaces and include them in `BugReportBuilder`.
- **Why.** Several recommendations (R4, R10, R11, R14, R26) are justified on token cost and cache hits, but none of those claims are currently measurable. `Usage.cachedTokens` already exists in `ai/core/Usage.kt`; it is simply not aggregated or broken down.
- **How.** New `data/ai/diagnostics/RequestBreakdown.kt` computed at request assembly in `GenerationLoop`; store a rolling window (last N requests per conversation) in memory or a small table; no network, no background work.
- **Effort.** **S–M.**
- **Risks / mitigations.** Must never log message *content* — counts only. Keep it off the hot path (compute lazily when diagnostics are open, or sample).
- **Acceptance.** Doctor shows cache-hit ratio and per-segment breakdown for the last run; Phase −1 baseline numbers are captured with it (or a minimal precursor).
- **Depends on.** Nothing. **Should land first** — it is the measuring stick for the rest of the plan.
- **Port type.** Inspiration + reimplementation (ProMax `RequestBreakdownDiagnostics`).

### R28. Untrusted-content taint for indirect prompt injection — *Tier 2*

- **What.** Mark a turn as *tainted* once a tool returns content from an untrusted source (SMS/notification read, web fetch/browser text, email, clipboard, files from Downloads, MCP results, Telegram-forwarded content). While tainted, sensitive/egress tools (send SMS, place call, HTTP POST, SSH exec, install APK, keystore ops, Telegram send to a non-owner chat) require explicit approval **even if** an allow-list entry or YOLO would otherwise auto-approve.
- **Why.** R12 handles *who sent the instruction*; it does not handle *instructions hidden in data the agent read*. For an agent that reads notifications and SMS and can send them, “read a malicious SMS → forward contacts” is the canonical exploit. Taint is a cheap, restriction-only control that composes with the existing three layers.
- **How.** Add a `trustLevel` to tool results (declared per tool in `ToolApprovalDefaults`), propagate taint on `ToolInvocationContext` for the remainder of the run/segment, and check it in the approval path after HARDLINE / origin policy. UI shows a “contains untrusted content” badge on the approval prompt explaining why it is asking.
- **Effort.** **M.**
- **Risks / mitigations.** Approval fatigue in browsing-heavy workflows — scope taint to *egress* tools only, let trusted workflows opt specific tools out explicitly (user-configured, never model-configured).
- **Acceptance.** Test: after a tainted read, an allow-listed `send_sms` call under YOLO produces an approval request rather than execution.
- **Depends on.** R12 (shares the policy seam).
- **Port type.** New design.

### R29. Upstream cherry-pick track (recurring) — *Tier 1*

- **What.** Before the R17 rebase, regularly pull upstream fixes that are low-conflict: provider API changes, streaming/parsing fixes, crash fixes, security fixes, dependency bumps.
- **Why.** Upstream is two months / two majors ahead. Waiting for R17 (Phase 4) means users miss provider breakages and security fixes for a quarter, and the eventual rebase delta keeps growing.
- **How.** (1) Add upstream as a git remote; compute the merge-base (or document that histories are unrelated and diff by path); (2) produce a changed-file inventory bucketed by subsystem with a conflict-risk rating against the fork’s modified files; (3) each upstream release, cherry-pick the “low-conflict + fix” bucket into a dedicated branch, run the test suite, merge. Track picked/skipped commits in `docs/upstream-sync.md`.
- **Effort.** **S** to set up, then **S per upstream release**.
- **Risks / mitigations.** Cherry-picks that touch `GenerationLoop` are not low-conflict — defer those to R17. Never pick upstream’s `RetryPolicy` (see *Explicitly do not add*).
- **Depends on.** Phase −1 green build.
- **Port type.** Full port (AGPL source).

### R30. Phone Use goal-level tool — decision spike — *Tier 3*

- **What.** Time-boxed evaluation of upstream’s `PhoneUseTool` + `PhoneController` (single tool, internal vision/accessibility loop) against the fork’s discrete `tap` / `swipe` / `find_node` / `global_action` / `window_tree` tools.
- **Why.** The plan’s comparison table lists it but neither recommends nor rejects it. A goal-level tool could cut outer-loop turns (tokens) substantially for screen tasks, but it also runs many actions per approval, which conflicts with per-call approval.
- **How.** Spike: run 3–5 fixed screen tasks both ways, record turns, tokens (R27) and success rate; decide adopt / adapt (e.g. per-action approval inside the loop) / reject, and record the outcome as an ADR.
- **Effort.** **S** (spike) — adoption would be a separate **M–L** item.
- **Risks / mitigations.** Must not become a way around per-call approval or HARDLINE; any adoption routes each internal action through the normal gates.
- **Depends on.** R27, R12.
- **Port type.** Decision only.

### R31. Sub-agent concurrency audit — *Tier 1*

- **What.** Check the baseline `subagent/` package for the races ProMax fixed: non-atomic pending-run reservation (double spawn), ledger ids assigned before the child actually starts, and missing cancellation finalisation (runs stuck `RUNNING` after parent cancel). Fix what is found.
- **Why.** Sub-agents feed the `AgentRun` ledger and boot recovery; a stuck or duplicated run is exactly the kind of unattended-reliability bug this fork advertises against.
- **How.** Read `SubAgentEngine` / `SubAgentRegistry`; add focused concurrency tests (parallel spawn, cancel-during-start, cancel-during-tool); fix with atomic compare-and-set reservation and `finally`-based finalisation, written independently.
- **Effort.** **S** (audit) + **S–M** (fixes, if needed).
- **Depends on.** Nothing; pairs naturally with R5 (Emergency Stop must finalise sub-agent runs too).
- **Port type.** Inspiration + reimplementation.

---

## Explicitly do not add (and why)

| Item | Source | Reason to reject |
|---|---|---|
| **Plugin runtime** (`plugin/`: manifest, package installer, `PluginRuntimeService`, `PluginHostRpcGateway`, audit store) | ProMax | Adds an arbitrary-code execution surface, a package installer, an RPC gateway and an audit obligation — the single largest new attack surface in the set. Conflicts with “opt-in, no bloat” and needs its own security review. Skills (Markdown + JS, sandboxed, user-visible) already cover the use case. |
| **Dreaming-X / relationship profiling** (`memory/dream/`, ~79 files, ~1 MB) | ProMax | Builds persistent user/assistant/relationship profiles from private conversations — a privacy hazard with real harm potential if the device is shared or backed up. Also LLM-synthesis-heavy (cost + battery) and enormous to maintain. R9 + R10 give the useful part (durable facts) without the profiling layer. |
| **Owner Assistant + Authority/Epoch + 167-action control plane** (`owner/`, 30 files) | ProMax | Creates a super-principal that can rewrite assistants, providers, safety settings, secrets and its own configuration. Architecturally opposed to “per-assistant toggles + per-call approval”, and turns a prompt injection into a full-app takeover. |
| **`unrestricted` / second-user autonomy toggle** | ProMax | An “approve everything” switch is precisely what the three-layer model exists to prevent. Origin scoping (R12) achieves the ergonomic goal without a global bypass. **Correction (rev 2):** the baseline *already* ships one — the global “YOLO” auto-approve toggle (`ToolApprovalPreferences.global_auto_approve_yolo`, labelled “I AM STUPID”). HARDLINE is already immune to it. The plan therefore does not remove YOLO, but contains it: R5, R6, R12 and R28 each state how they override it, and R12 limits YOLO to `LocalChat` / `TrustedWorkflow` origins by default. Do not add a second, broader bypass. |
| **Secret Vault** (Keystore + AES-GCM + strong biometric) | ProMax | *Deferred, not rejected.* Valuable but adds a biometric-gated storage surface and an alpha dependency (`androidx.biometric:1.2.0-alpha05`). Revisit after R15 lands; if adopted, vault reads would join R15’s ephemeral scope. |
| **Desktop pet / QuickCapture overlays / display automation as default** (`pet/`, `quickcapture/`, `display/`) | ProMax | Large UI surface, overlay permissions, persistent foreground presence and battery cost for a feature the project’s identity does not need. |
| **Copying ProMax source wholesale** | ProMax | Its `LICENSE` is a **custom segmented dual licence** (commercial licence required above 10 users / any commercial use), not the project’s AGPL-3.0. Mine the *ideas*, write independent code, never copy files. |
| **Repo #2 in any form** | master snapshot | Byte-identical to the baseline; there is nothing to merge. |
| **Downgrading to the 2.1.16 dev tree** | dev | Strictly older; would regress 178 files of capability. Only `PlannerCard`’s idea is worth keeping. |
| **Dropping `:local-llm` / `:llama-cpp` / `:videogen` / `:oauth` to match upstream** | upstream | Upstream is leaner because it has not built these; the fork’s users depend on them. Rebase modules additively only. |
| **Adopting upstream’s `:ui` / `:terminal` module split opportunistically** | upstream | Good idea, but as part of a *planned* rebase (R17), not a side quest — a half-migrated module split is worse than none. |
| **Upstream’s `RetryPolicy` as-is** | upstream | Baseline’s classification (non-retryable 4xx, `RESOURCE_EXHAUSTED`, context-limit, cancellation markers) is strictly better. Take upstream’s *structure* (R2), not its *policy*. |

---

## Cross-cutting engineering requirements

These apply to every R-item and were missing from the first draft.

### Phase −1 — Verify the baseline before changing it

The review was read-only; nothing has been built or tested. Before R1:

1. **Green build.** `./gradlew assembleDebug` with a local `google-services.json` placeholder; record toolchain versions (JDK, AGP, Kotlin, NDK for `:llama-cpp` / `:local-llm`).
2. **Test baseline.** Run `./gradlew testDebugUnitTest` (and the `:ai` stream-trace tests); record pass/fail/skip counts. The “328 tests” figure in this document is a *file* count — replace it with executed numbers. Any pre-existing failures are listed, not fixed silently.
3. **CI.** A minimal workflow that runs unit tests + lint on every PR so each R-item lands against a known baseline.
4. **Cost baseline.** On a fixed set of 3–5 benchmark conversations (short chat, 20-step tool run, workflow run, sub-agent run), record input/output tokens, `Usage.cachedTokens` ratio and step counts. This is the before-number for R4, R10, R11, R14 and R26 (via R27 once it lands; a temporary log-based capture is fine).
5. **Upstream inventory.** Kick off R29’s merge-base / changed-file analysis.

### Database migration plan

`AppDatabase` is at **version 31**, with schemas exported to `app/schemas` (`room.schemaLocation`). Four items add schema:

| Order | Item | Change | Target version (tentative) |
|---|---|---|---|
| 1 | R4 | `config` column on conversations (nullable / defaulted) | 32 |
| 2 | R10 | FTS5 virtual table + sync triggers + backfill over memories | 33 |
| 3 | R13 | `managed_executions` ledger table | 34 |
| 4 | R9 | memory-consolidation state table; old memory table kept read-only one release | 35 |

Rules: additive migrations only; one version per item even if items ship together; a `MigrationTestHelper` test per step plus a 31→latest chained test; commit the exported schema JSON with each migration; verify backup export/import across the versions (old backup → new app must work).

### Feature-flag mechanism

At least eight items say “off by default” or “behind a flag” (R8, R9, R11 strict mode, R14 inbox, R17 dual path, R26, R28 opt-outs, R30). Use **one** typed registry (e.g. `data/preferences/ExperimentalFlags.kt` in DataStore) rather than ad-hoc booleans, with: a single “Experimental” settings screen, flag values included in `BugReportBuilder`, and a recorded removal milestone per flag so dual paths do not linger.

### Acceptance criteria

Every R-item must state a testable acceptance line before work starts (several now do: R1, R3, R4, R5, R12, R14, R26–R28). Items still lacking one — R2, R6, R7, R8, R9, R10, R11, R13, R15, R16, R17 — get it written in the issue/PR, not deferred to review. Suggested defaults: R10 “memory block ≤ 6,000 chars with 500 rows, CJK fixture retrieves expected row”; R11 “no partial tool exchange removed; persisted messages byte-identical”; R17 “all baseline tests + parity suite pass on both loop paths”.

### Localisation and documentation

- **Strings.** New UI (Emergency Stop, origin-policy view, taint badge, experimental flags, memory pages, Doctor additions) needs entries in the default locale plus all **6 translations** (`values`, `-zh`, `-zh-rTW`, `-ja`, `-ko-rKR`, `-ru`, `-ar`). Use the repo’s `locale-tui-localization` workflow; no hardcoded strings.
- **Threat model.** Update the documented HARDLINE threat model for R5, R6, R12, R15 and R28, including the YOLO interaction table (origin × gate × YOLO).
- **ADRs.** Write ADRs for R11 (context-gate invariants), R12 (origin model), R17 (loop architecture / rebase), R26 (exposure policy) and R30 (Phone Use decision).
- **README / changelog.** User-facing items (R5, R9, R10, R12, R28) need user docs explaining what changed and how to opt out.

### Permissions, store policy and manifest review

- R19 adds `READ_CALENDAR` / `WRITE_CALENDAR`; R21/R30 may rely on accessibility or screen capture; R9 adds a foreground-service type. Each must be declared with the correct `foregroundServiceType`, requested at point of use, and documented.
- If the app is distributed through Google Play, check the Accessibility API and foreground-service policies before shipping R21/R30 and R9.
- New exported components (none are planned; R24 is not recommended) require an explicit security review.

### Licence hygiene in practice

For items marked *inspiration + reimplementation* from repos #3/#4: the implementer writes from this plan’s description and ProMax’s ADR/README prose, not from its source files open side-by-side; PRs note “clean-room from description” in the body. Upstream-derived files keep their AGPL headers and attribution.

---

## Top 5 highest-leverage next actions

**Prerequisite (rev 2): Phase −1 + R27.** Get a green build and test baseline, capture cost numbers, and land the token breakdown first (~3–5 days). Without them nothing below can be verified as an improvement.

1. **Land the three tiny loop-hygiene fixes (R1, R2, R3).** ~2–3 days total, no architectural risk, and they eliminate the three failure modes most likely to burn a long unattended run: re-executed empty tools, resurrected stops, and PII/credentials entering memory. This also builds the test scaffolding that R17 later depends on.
2. **Port `ConversationConfig` (R4).** ~3 days. The cheapest structural win available: it stabilises prompt prefixes (direct cost reduction), protects long runs from settings drift, and is a hard prerequisite for the context gate (R11) and the agent-loop rebase (R17).
3. **Ship Emergency Stop + self-preservation (R5, R6), and contain YOLO.** ~1 week. Until this exists, the fork’s ~ten autonomous surfaces have no single “stop everything” control, the agent can disable its own floor, and the global YOLO toggle applies to every entry point including Telegram. This is the highest-value *safety* work in the review and it reinforces HARDLINE rather than diluting it. Fold in the R31 sub-agent audit so stopped runs finalise correctly.
4. **Replace wholesale memory injection with FTS5 top-K under a budget (R10), then decide on Memory v2 (R9).** Bounded context today; curated memory next. R10 is ~1 week and a proven additive migration; R9 is the differentiator but should only start after R3/R4/R10 are in place.
5. **Commit to the upstream 3.3.1 rebase plan with the loop in `:ai` (R17), scheduled after 1–2, and start R29 cherry-picks now.** Treat the rebase as the quarter’s structural goal: dual-path flag, parity tests, `WorkspaceBackend` + SSH consolidation (R16) folded in, and the fork’s differentiators re-expressed as `AgentHooks`. Meanwhile, recurring low-conflict cherry-picks keep provider and security fixes flowing and shrink the eventual delta. Every subsequent port becomes a hook-level change instead of a 1,456-line merge.

---

## Suggested sequencing

| Phase | Items | Outcome | Est. effort |
|---|---|---|---|
| Phase −1 (days 1–4) | Baseline build/tests/CI, cost baseline, R27, R29 set-up, flag registry, migration plan | Known-green baseline; measuring stick in place; upstream delta inventoried | ~1 wk |
| Phase 0 (weeks 1–2) | R1, R2, R3, R4 (DB v32) | Loop hygiene + stable conversation config; test scaffolding for the rebase | ~1.5–2 wk |
| Phase 1 (weeks 3–4) | R5, R6, R31, R7, R8 | Unattended safety (kill switch, self-preservation, YOLO containment) + sub-agent finalisation + output/format hardening | ~2 wk |
| Phase 2 (weeks 5–8) | R10 (DB v33), R12, R28, R26, R13 (DB v34) | Bounded memory retrieval, origin scoping + taint, tool-schema budget, process identity (against an `ExecutionSupervisor` interface — see R13) | ~3.5–4 wk |
| Phase 3 (weeks 9–12) | R9 (DB v35), R11, R14, R15 | Memory v2, context gate, notice inbox, ephemeral secrets | ~4 wk |
| Phase 4 (weeks 13–17) | R17, R16 | Rebase onto upstream 3.3.1 with hooks; workspace backend unification | ~4–5 wk (XL, gated) |
| Ongoing | R29 each upstream release | Provider/security fixes without waiting for R17 | S per release |
| Backlog | R18–R25, R30 spike | Revisit only if a concrete user need appears (R30 spike can run any time after R27) | — |
| **Total** | | | **~16–19 engineer-weeks** for Phases −1 to 4 (single developer; R9/R11/R17 carry the most variance) |

> Rev 2 note: the original Phase 0 packed R1–R4 into one week, which under-counted R4 (M). Phases were widened accordingly; ordering is unchanged except R27 moved first, and R26/R28/R31 added.

---

## Gaps and limitations of this review

- **`C:\Users\jjgor\rikkahub` is a clean upstream clone** (`git status` clean, commits authored by `re-ovo`), so it reflects upstream 3.3.1 exactly and does **not** contain jjgordon89’s own modifications, if any exist elsewhere. Its `:terminal` module is a real directory (Termux Java + `termux_pty.cpp`), not an unchecked-out submodule as an early `-Include *.kt` probe suggested.
- **Repos #2, #3 and #4 have no `.git`.** History, authorship, dates and uncommitted work could not be inspected, and licensing provenance cannot be established beyond the `LICENSE` files. Repo #4’s docs reference external worktrees (`H:\gbao_codex\...`) and patch exports **not present locally**, so some ProMax changes’ provenance and test evidence cannot be independently verified.
- **No builds or tests were run** (the review was read-only, and a Gradle build needs the Android SDK plus `google-services.json`). Test counts are file counts, not executed results. ProMax’s claimed “1,574-test JVM regression” and “35 focused / 221 cross-regression” numbers come from its own docs.
- **Not exhaustively read.** Sampling rather than full reading of 686 baseline files, 628 ProMax files and ~11.9 MB of ProMax Kotlin. Reviewed in depth: tool registry, approval defaults/allow-list, `HardlineCommandGuard`, path/URI guards, `GenerationLoop` retry and tool sections, memory stack, workflows, sub-agents, compaction, `AgentRun` ledger, Doctor, browser, Telegram, the `assistant-proxy` manifest, and ProMax’s `ToolExecutionGate` / `HardDenyPolicy` / `ToolExposurePlan` / `EphemeralToolResult` / `EmergencyStopCoordinator` / `DsmlToolCallRecovery` / `ToolFastLane` / `DefaultContextBroker`, plus upstream’s `AgentLoop` / `Retry` / `Notices` / `MemoryConsolidator` / `MemoryConsolidationScheduler` / `MemoryContentGuard` / `ConversationConfig` / `BackgroundShellManager` / `ConversationInbox` / `SafeModeActivity` / workspace and terminal modules.
- **Seen only by inventory, not by code:** ProMax’s `dream/` internals (judged on the 79-file surface, `DreamBudgetGate`, `DreamPrivacyScrubber` names and the README/ADR statements), ProMax’s `owner/` handlers (judged on `OwnerActionRegistry`, `OwnerSelfPreservationGuard` and the audit doc), and `plugin/` internals (judged on module surface + host RPC gateway naming).
- **Licence caution.** Because repos #3/#4 carry a custom segmented dual licence, every recommendation derived from them is marked *inspiration + reimplementation*. Copying their files verbatim needs a licence review first — the recommendation is not to.
- **Rev 2 verification scope.** The plan-review pass spot-checked baseline code for: YOLO auto-approve (`ToolApprovalPreferences`, `ChatService`), `SafeModeActivity` / `CrashHandler`, `Usage.cachedTokens`, `AppDatabase` version 31 and `room.schemaLocation`, `ToolRuntimeLimits.maxToolSteps`, absence of `EMPTY_TOOL_OUTPUT`, and the locale set. Other baseline claims remain as stated in the first draft and were not re-verified.

---

*End of plan.*

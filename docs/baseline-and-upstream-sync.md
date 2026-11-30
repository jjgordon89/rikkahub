# Phase −1 — Baseline Verification, Migration Ledger & Upstream Sync Inventory

> **Branch:** `plan/phase-minus-1-baseline`
> **Baseline commit:** `a88f5854b` (`2.5.1` / `versionCode 187`)
> **Date:** 2026-11-29

---

## 1. Executed Build & Unit Test Baseline

### Toolchain
- **JDK:** Temurin 21.0.13.1 (`JAVA_HOME` user-level)
- **Android SDK:** `compileSdk = 37`, `targetSdk = 37`, `minSdk = 26`, `build-tools;37.0.0`, `cmake;3.22.1`, `ndk;28.2.13676358`
- **Gradle:** 9.5.0 (`--no-daemon` recommended on Windows CLI invocations)
- **Web UI:** Node 22 + `bun` / `pnpm` (`web/build.gradle.kts` updated to invoke `cmd /c bun install --frozen-lockfile` on Windows)

### Per-Module Unit Test Results (`testDebugUnitTest`)

| Module | Total | Passed | Failed | Errors | Skipped | Notes |
|---|---:|---:|---:|---:|---:|---|
| `:ai` | 303 | 303 | 0 | 0 | 0 | Clean pass |
| `:llama-cpp` | 70 | 70 | 0 | 0 | 0 | Clean pass |
| `:search` | 48 | 48 | 0 | 0 | 0 | Clean pass |
| `:speech` | 40 | 40 | 0 | 0 | 0 | Clean pass |
| `:common` | 7 | 7 | 0 | 0 | 0 | Clean pass |
| `:document` | 5 | 5 | 0 | 0 | 0 | Clean pass |
| `:videogen` | 3 | 3 | 0 | 0 | 0 | Clean pass |
| `:oauth` | 2 | 2 | 0 | 0 | 0 | Clean pass |
| `:material3` | 1 | 1 | 0 | 0 | 0 | Clean pass |
| `:local-llm` | 124 | 123 | 1 | 0 | 0 | Windows-only failure: `File("/data/data/...")` resolves to `C:\data\data\...` |
| `:workspace` | 41 | 35 | 6 | 0 | 0 | Windows-only failure: `Cannot run program "/bin/sh"` (`ExampleUnitTest`, `WorkspaceBackgroundProcessesTest`) |
| `:highlight` | 57 | 27 | 30 | 0 | 0 | Windows-only failure: CRLF checkout vs `\n` expected in `LanguageFixtureTest` |
| `:app` | 1718 | 1641 | 77 | 0 | 0 | Windows host, 2026-11-29. Failures are path/process tests, not R4: `FileManagerToolTest` 34, `FileBatchToolsTest` 12, `ArchiveToolsTest` 10, `PathSafetyGuardTest` 9, `ShizukuCommandRunnerTest` 8, `TranscribeAudioToolValidationTest` 4. `ConversationConfigTest` 3/3, `CostBaselineTest` 1/1, `MemoryContentGuardTest` and `EmptyToolOutputTest` passed. |

> Note: Linux CI (`.github/workflows/ci.yml`, `ubuntu-latest`) provides native `/bin/sh`, LF line endings, and Unix root paths, avoiding the Windows-host-only failures above.

### Debug APK Build (`assembleDebug`)
- **Status:** not re-run in this pass (toolchain recorded above; CI workflow covers Linux unit tests)

---

## 1b. Landed in this pass (Phase −1 measuring stick + Phase 0 hygiene)

- **R27** `RequestBreakdown` + in-memory `RequestBreakdownLog`, recorded at request assembly in `GenerationLoop`. Counts only.
- **R1** empty tool output is normalised to `(no output)` before write-back, so a silent tool is not treated as unexecuted.
- **R2** `ensureActive()` before a retry decision; chunk-merge failures are not replayed; a retried stream restarts from the step's starting messages.
- **R3** `MemoryContentGuard` on `MemoryRepository.addMemory` / `updateContent`.

R4 pins `Conversation.config` at first generation (`bindConfig`). Chat-page model changes on a pinned conversation stay on that conversation. Provider token counts append to `filesDir/diagnostics/token-capture.jsonl` when a generation reports `TokenUsage`. Estimated (not provider) benchmark shapes live in `phaseZeroBenchmarkEstimates()`.

Not in this pass: R5/R6 emergency stop. A live provider token capture still needs a device run with an API key; the file sink is in place.

### Phase 2 additions (2026-11-30)

- **R10** memory retrieval ranks by `memory_fts` first, then term overlap, under the 12-row / 6,000-char budget. Scope is exact (`__global__` vs assistant id).
- **R13** workspace background commands carry PID + start ticks. Kills signal the whole tree found via `/proc` parent links (TERM, 1.5 s grace, then KILL), never the app's own PID and never a PGID (children share the app's process group). Emergency stop kills every workspace tree. Termux, SSH and Shizuku are not covered yet.
- **R26** `request_tools(group)` is exposed once a conversation narrows; the tool list is re-filtered every loop step, so it takes effect on the next step. `all` turns narrowing off for that conversation.

### Phase 3 start (2026-11-30)

- **Flags.** `ExperimentalFlags` (SharedPreferences) is the single registry for off-by-default behaviour. The DSML switch now persists across restarts, which it did not before. Flag values and the emergency-stop state are written to bug reports.
- **R11** provider context gate, behind `context_gate`. See `docs/adr/2026-11-30-provider-context-gate.md`.
- **Doctor** gained three Diagnostics rows: workspace process ledger (R13), context gate activity (R11), request cost with provider cache-hit ratio (R27).
- **R14** notices, behind `event_inbox`. `UIMessagePart.Notice` (serial name `notice`) + `expandNotices()` in `:ai`, applied after input transformers in `generateInternal`. `MessageQueue` holds keyed notices; the loop delivers them between steps after an executed tool batch; an idle conversation starts a notice-only turn (not while emergency stop is set); a queued user message carries waiting notices ahead of its text. Producers: background sub-agent completion (replaces the wait-then-`sendMessage` path when the flag is on) and `workspace_run_background` exits. Not yet: workflow, cron and Telegram producers. Old app versions cannot read a backup containing a `notice` part.
- **R15** one-use secrets (`EphemeralSecrets`, `keystore_decrypt`) and credential-argument redaction (`SecretInputRedactor`). See `docs/security-model.md`.
- **R12 fix found during R15:** web-server turns ran as `LocalChat` (YOLO + privileged tools), and origin was read per tool call. Origin now travels with each queued message and is fixed per turn; web, Telegram and in-app sends, regenerates and approvals each pin their own origin.
- **R9** automatic memory, approach A (decided 2026-11-30): consolidate into the existing memory rows rather than port upstream's file-based dream, which needs upstream's agent loop (Phase 4). Per-assistant `autoMemory`, off by default. One non-streaming call to the compress model per assistant per run returns JSON add/update/delete edits; validation keeps scope, caps (5 each, 500 chars), dedup and `MemoryContentGuard`. Reads only user/assistant text from the last 7 days (no tool output, no notices, no sub-agent or headless chats), at most 8 conversations and 60,000 chars per run, 200k tokens per month across all assistants. `MemoryConsolidationWorker`: every 6 h while charging on unmetered network, battery not low, not in battery saver, app not on screen, not under emergency stop; cancels itself when nobody opted in. "Run now" on the memory page. DB v33.
- **Full-suite check after R9:** `:app` 1758 run, the same 77 Windows-host failures.
- **Full-suite check after R15:** `:app` 1752 run, the same 77 Windows-host failures.
- **Full-suite check after R14:** `:ai` 307/307. `:app` 1742 run, the same 77 Windows-host failures in the same six classes as the Phase 0 baseline.

## 2. Cost Baseline Harness Specification (Pre-R27 / R4 / R10 / R11 / R14 / R26)

Capture before enabling cost-optimisation recommendations:
1. **Short chat (3 turns):** plain assistant, no tools, no memory.
2. **Long tool run (20 steps):** workspace/shell or file inspection run.
3. **Workflow / scheduled run:** unattended trigger executing a multi-step prompt.
4. **Sub-agent dispatch:** parent delegating to 1–2 child runs.

Metrics to record per run (via R27 `RequestBreakdown` + provider `TokenUsage`):
- `promptTokens`, `completionTokens`, `cachedTokens`, `cachedTokens / promptTokens` ratio
- Per-segment char/estimated-token share: `systemStable`, `systemVolatile`, `toolSchemas`, `memoryBlock`, `history`, `toolOutputs`, `attachments`
- Step count and total wall-clock duration

---

## 3. Room Schema & Backup Reconciliation Ledger (`AppDatabase` v31 → v35)

`AppDatabase` is at **version 31** (`app/schemas/me.rerere.rikkahub.data.db.AppDatabase/31.json`).
Any schema bump **must** update all four places together:
1. `AppDatabase.kt` (`version`, `entities`, `autoMigrations` or manual `Migration_X_Y`).
2. `AppDatabaseFactory.kt` (`.addMigrations(...)` for manual migrations).
3. Exported JSON schema under `app/schemas/me.rerere.rikkahub.data.db.AppDatabase/<N>.json` + `MigrationTestHelper` test (and 31→latest chained test).
4. `ImportedDatabaseReconciler.kt` (`EXPECTED_VERSION`, `EXPECTED_IDENTITY_HASH`, and `BACKFILL_*` DDL so backup restores keep working).

| Version | Item | Planned Change | Migration Type |
|---|---|---|---|
| 31 | *(baseline)* | `workspaces.shell_compatibility_mode` | `Migration_30_31` |
| 32 | R4 | `ConversationEntity.config` (`TEXT NOT NULL DEFAULT ''`) | AutoMigration(31, 32) + `ImportedDatabaseReconciler` backfill. Identity hash `7b779625ebabd9d88b94fbbb734ae3ea`. |
| ~~33~~ | R10 | **Not a Room migration.** `memory_fts` (FTS5, `simple` tokenizer) + insert/update/delete triggers + full rebuild are created best-effort in `AppDatabaseFactory.onOpen`, exactly like `message_fts`. A device without FTS5 falls back to the term-overlap scorer instead of crash-looping in a migration. Schema stays at v32. | `setUpMemoryFts` in `data/db/fts/MemoryFtsIndex.kt` |
| ~~34~~ | R13 | **Not a Room table.** Running workspace executions are recorded in `filesDir/workspace_executions.tsv` (id, launch session, PID, `/proc` start ticks). The next launch reaps trees from earlier sessions only. | `ExecutionLedger` in `:workspace` |
| **33** | R9 | `memory_consolidation` (conversation_id PK, consolidated_until, updated_at). Memories stay in `MemoryEntity`; nothing is made read-only, because approach A edits the existing rows instead of moving to files. | AutoMigration(32, 33) + `FORK_ONLY_DDL`. Identity hash `274ba10f919a3e83f15d6cc6d129e830`. |

---

## 4. R29 Upstream Sync Inventory (`2689e753a..c08d7200`)

- **Merge-base:** `2689e753afc97c69fc5044bcd9fc963ecbb175db` (`feat: 支持读取AGENTS.md`)
- **Divergence:** Fork is **639 commits ahead**, **344 commits behind** upstream `3.3.1` (`c08d7200`)
- **File surface:** Upstream touched **1,327** files; fork touched **981** files; **276** overlapping files (`app`: 148, `.agents`: 68, `ai`: 21, `search`: 11, `workspace`: 4, others: 24)

### Priority Low-Conflict Candidate Fixes (Cherry-Pick Track)

Applied 2026-11-30 on branch `phase-4/upstream-sync` with `git cherry-pick -x`: 13 picked, 1 not needed, 2 deferred, 1 not picked by owner decision (MCP SDK). Verified after the sync: `:ai` 360/360 (includes R17 port + parity tests); `:app` 1764 run with the same 77 Windows-host failures; `:workspace` the same 6 `/bin/sh` failures.

| Commit | Area | Summary | Conflict Risk | Status |
|---|---|---|---|---|
| `1575d179d` | `:ai` (OpenAI) | Handle empty `role` from relay endpoints without crashing | Low | Picked (`2c2bdf2e9`) |
| `240deb5fe` | `:ai` (OpenAI) | Handle `null` lines / elements in SSE stream decoding | Low | Picked (`3984e575f`) |
| `5ac149b9b` | `:ai` (Responses) | Fallback to `call_id`/`output_index` when `item_id` is missing | Low | Picked (`27b20af24`) |
| `a6dbb8cd2` | `:ai` (Responses) | Explicitly disable `strict` on function tools so optional fields pass | Low | Picked (`0f20c2572`) |
| `675e59f0d` | `:ai` (Responses) | Attach server `function_call_output` to avoid duplicate client execution | Low–Med | Picked (`4b236deab`) |
| `e1667163c` | `:ai` (Claude) | Fix thinking-block signature verification on multi-turn replay | Low | Picked (`3d0d2d5fd`); its test needed `kotlinx-coroutines-test` (`28a1a4068`) |
| `d3ef8174b` | `:ai` (Mistral) | Fix 422 on multi-turn reasoning conversations | Low | **Deferred to R17**: 11 conflict hunks in the fork's reworked `ChatCompletionsAPI` |
| `2898c3dea` | `:ai` (Google) | Support standalone `thoughtSignature` parts from Gemini | Low | Picked with resolution (`73175d565`): kept fork logging on unknown parts; dropped upstream's Notice-in-thinking-block branch (fork renders notices as cards); fork test updated to keep the signature (`fa83f2b67`) |
| `fbfb9926f` | `:ai` (Google) | Fallback to `modelId` when `displayName` is missing | Low | Picked (`ae0f0adcd`) |
| `4391d5a5e` | `:ai` (Google) | Filter incompatible `propertyNames` from tool parameter schemas | Low | **Not needed**: fork's allowlist sanitizer already drops `propertyNames`; pinned by a test (`fa83f2b67`) |
| `9dcb4fa44` | `:ai` | Don't confuse model param counts (`8b`, `32k`) with version numbers | Low | Picked (`8129d6733`) |
| `ae599e8d7` | `:ai` | Cache compressed historical images across steps | Low | Picked with import-only resolution (`77f6d2074`) |
| `942e09453` | `:app` (R8) | Keep `java.beans` classes referenced by SnakeYAML for release builds | Low | Picked (`246af351e`) |
| `c907608bc` | `:app` (MCP) | Bump MCP SDK to `0.15.0-rikka.4` for non-standard schemas | Low–Med | **Not picked (owner decision 2026-11-30)**: keep the official MCP SDK `0.15.0`. Upstream's fix swaps to its JitPack build `com.github.rikkahub.mcp-kotlin-sdk`. Revisit during R17, pinning that build by commit if taken |
| `cf79246bf` | `:app` (MCP) | Inline `$ref` / `$defs` in tool `inputSchema` to avoid HTTP 400 | Low | Picked (`616bfef89`) |
| `27ef05ede` | `:workspace` | Reap orphan shell child processes on timeout or cancellation | Medium | **Deferred to R16**: written against upstream's reworked background-shell layer. Background tree-kill is covered by R13; foreground timeout orphans are not |
| `bf8ff5a27` | `:workspace` | Bump `proot` to `5.1.107.96` for Ubuntu 26.04 `rust-coreutils` | Low | Picked (`f50024b4a`) |
| `e10e10433`, `9c5331d4a` | `:ai` / `:app` | Agent loop extraction (`AgentLoop`, `ChatRequestFactory`) | High | **In progress (R17)**: `:ai` port committed (`897bba07d`); app-side adapter + flag committed (`f7f245053`); parity tests committed (`d349ecaa0`). Legacy loop remains default behind `ExperimentalFlags.Flag.UpstreamAgentLoop`. Deferred to R17: Mistral fix `d3ef8174b` (11 conflict hunks against fork's reworked `ChatCompletionsAPI`). |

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
| `:app` | _pending_ | _pending_ | _pending_ | _pending_ | _pending_ | Filled on completion of baseline run |

> Note: Linux CI (`.github/workflows/ci.yml`, `ubuntu-latest`) provides native `/bin/sh`, LF line endings, and Unix root paths, avoiding the Windows-host-only failures above.

### Debug APK Build (`assembleDebug`)
- **Status:** _pending verification_

---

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
| 32 | R4 | `ConversationEntity.config` (`TEXT NOT NULL DEFAULT ''`) | AutoMigration(31, 32) + `ImportedDatabaseReconciler` backfill |
| 33 | R10 | FTS5 virtual table + sync triggers + backfill over `MemoryEntity` | Manual `Migration_32_33` |
| 34 | R13 | `managed_executions` ledger table | AutoMigration(33, 34) + `FORK_ONLY_DDL` update |
| 35 | R9 | Memory consolidation state table (keep `MemoryEntity` read-only 1 release) | AutoMigration(34, 35) + `FORK_ONLY_DDL` update |

---

## 4. R29 Upstream Sync Inventory (`2689e753a..c08d7200`)

- **Merge-base:** `2689e753afc97c69fc5044bcd9fc963ecbb175db` (`feat: 支持读取AGENTS.md`)
- **Divergence:** Fork is **639 commits ahead**, **344 commits behind** upstream `3.3.1` (`c08d7200`)
- **File surface:** Upstream touched **1,327** files; fork touched **981** files; **276** overlapping files (`app`: 148, `.agents`: 68, `ai`: 21, `search`: 11, `workspace`: 4, others: 24)

### Priority Low-Conflict Candidate Fixes (Cherry-Pick Track)

| Commit | Area | Summary | Conflict Risk | Status |
|---|---|---|---|---|
| `1575d179d` | `:ai` (OpenAI) | Handle empty `role` from relay endpoints without crashing | Low | Candidate |
| `240deb5fe` | `:ai` (OpenAI) | Handle `null` lines / elements in SSE stream decoding | Low | Candidate |
| `5ac149b9b` | `:ai` (Responses) | Fallback to `call_id`/`output_index` when `item_id` is missing | Low | Candidate |
| `a6dbb8cd2` | `:ai` (Responses) | Explicitly disable `strict` on function tools so optional fields pass | Low | Candidate |
| `675e59f0d` | `:ai` (Responses) | Attach server `function_call_output` to avoid duplicate client execution | Low–Med | Candidate |
| `e1667163c` | `:ai` (Claude) | Fix thinking-block signature verification on multi-turn replay | Low | Candidate |
| `d3ef8174b` | `:ai` (Mistral) | Fix 422 on multi-turn reasoning conversations | Low | Candidate |
| `2898c3dea` | `:ai` (Google) | Support standalone `thoughtSignature` parts from Gemini | Low | Candidate |
| `fbfb9926f` | `:ai` (Google) | Fallback to `modelId` when `displayName` is missing | Low | Candidate |
| `4391d5a5e` | `:ai` (Google) | Filter incompatible `propertyNames` from tool parameter schemas | Low | Candidate |
| `9dcb4fa44` | `:ai` | Don't confuse model param counts (`8b`, `32k`) with version numbers | Low | Candidate |
| `ae599e8d7` | `:ai` | Cache compressed historical images across steps | Low | Candidate |
| `942e09453` | `:app` (R8) | Keep `java.beans` classes referenced by SnakeYAML for release builds | Low | Candidate |
| `c907608bc` | `:app` (MCP) | Bump MCP SDK to `0.15.0-rikka.4` for non-standard schemas | Low–Med | Candidate |
| `cf79246bf` | `:app` (MCP) | Inline `$ref` / `$defs` in tool `inputSchema` to avoid HTTP 400 | Low | Candidate |
| `27ef05ede` | `:workspace` | Reap orphan shell child processes on timeout or cancellation | Medium | Candidate |
| `bf8ff5a27` | `:workspace` | Bump `proot` to `5.1.107.96` for Ubuntu 26.04 `rust-coreutils` | Low | Candidate |
| `e10e10433`, `9c5331d4a` | `:ai` / `:app` | Agent loop extraction (`AgentLoop`, `ChatRequestFactory`) | High | **Deferred to R17** |

# app — Android application (RikkaHub Agent)

Kotlin + Jetpack Compose. Package `me.rerere.rikkahub`, app ID `excp.rikkahub`, minSdk 26, targetSdk 37.
Entry points: `RikkaHubApp.kt`, `RouteActivity.kt`.

## Key Files (under `src/main/java/me/rerere/rikkahub/`)
- `service/ChatService.kt` — chat orchestration; `service/ConversationSession.kt` — per-session state
- `data/ai/GenerationLoop.kt` — default (legacy) generation loop
- `data/ai/UpstreamAgentRunner.kt` — adapter to `:ai` `runAgent`, behind a flag in `data/preferences/ExperimentalFlags.kt`
- `data/ai/UpstreamAgentDriver.kt` — Android-free orchestration of the upstream loop (tested)
- `data/ai/UpstreamRunSupport.kt` — testable loop-guard, redaction, output and error helpers for the runner
- `data/ai/tools/` — tool registry (`LocalTools.kt`); `data/ai/transformers/` — message pipeline
- `data/db/AppDatabase.kt` — Room database; migrations in `data/db/migrations/`
- `di/` — dependency injection modules
- `service/TelegramBotService.kt`, `service/WebServerService.kt` — remote surfaces
- Tests: `app/src/test/`, `app/src/androidTest/`

## Architecture Notes
- Two generation paths coexist: see `docs/adr/2026-11-30-agent-loop.md`.
- Tool safety checks and their order: `docs/security-model.md`. Layers only remove rights.
- Provider context gate (off by default): `docs/adr/2026-11-30-provider-context-gate.md`.
- `docs/references/chat-generation-pipeline.md` describes the pipeline (Chinese); check its file names against the code.

## Build
- `./gradlew :app:installDebug` (needs bun and pnpm on PATH for the web UI)
- `./gradlew :app:testDebugUnitTest`
- Version: `versionName` / `versionCode` in `build.gradle.kts`.

Domain logic: `.salvor/DOMAIN_REF.md`. Infra/ops: `.salvor/INFRA.md`.

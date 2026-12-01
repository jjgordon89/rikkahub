# ai — LLM provider abstraction and agent loop

Kotlin Android library, namespace `me.rerere.ai`. Depends on `:common`; OkHttp/SSE, kotlinx serialization and
coroutines, ML Kit GenAI (AICore).

## Key Files (under `src/main/java/me/rerere/ai/`)
- `provider/Provider.kt`, `ProviderManager.kt`, `ProviderSetting.kt` — provider contract and configuration
- `provider/providers/` — `openai/`, `claude/`, `google/`, `AICoreProvider.kt`; `provider/stream/` — streaming
- `agent/Agent.kt`, `AgentLoop.kt`, `Retry.kt` — generic loop ported from upstream
- `core/` — roles, tools, reasoning, usage; `ui/` — message and stream-chunk model
- `registry/` — model registry; `util/` — SSE, JSON, key rotation, errors
- Tests: `ai/src/test/` (JVM); stream traces in `ai/src/test/resources/stream-traces/`

## Architecture Notes
- The generic loop carries no fork-specific policy; `:app` injects it through `AgentHooks`
  (`docs/adr/2026-11-30-agent-loop.md`).
- Unit tests return default values for Android framework calls (see `build.gradle.kts`).

## Build
- `./gradlew :ai:testDebugUnitTest`

Domain logic: `.salvor/DOMAIN_REF.md`. Infra/ops: `.salvor/INFRA.md`.

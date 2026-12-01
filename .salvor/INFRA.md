# RikkaHub Agent Infrastructure

## Local
- Toolchain (per `docs/baseline-and-upstream-sync.md`): JDK 21, Android SDK 37, NDK, CMake; bun, pnpm, Node 22.
- Submodules: `material3/material-color-utilities`, `llama-cpp/native/llama.cpp`.
- `./gradlew :app:installDebug`; unit tests `./gradlew testDebugUnitTest`.
- Some unit tests fail only on Windows hosts; see the baseline doc.

## Deployment
- CI (`.github/workflows/ci.yml`): `testDebugUnitTest assembleDebug` on pushes to `master` and `plan/**`, and on PRs.
- Release signing reads `local.properties` (never commit it or the keystore). Without it, release builds are unsigned.

## Env vars / build config
- No required env vars recorded. [Unverified — fill in as found.]

## External APIs
- LLM providers, search engines, Telegram Bot API. [Rate limits and identifier conventions: unfilled.]

## Observability
- [unfilled]

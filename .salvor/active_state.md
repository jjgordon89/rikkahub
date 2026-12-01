# RikkaHub Agent Active State — (2026-11-30)
## Architecture: Android app (Compose) + Gradle library modules; web-ui (React) served by embedded Ktor server (dev proxy :8080)
## Pipeline: ChatService → transformers → provider (:ai) → tool loop (GenerationLoop; UpstreamAgentRunner behind flag)
## DEPLOYED: APK via GitHub Releases (upstream fork); local builds otherwise
## Current Delta to Published Logic: [none recorded yet]
## LEARNED FAILURES: [none recorded yet]
## Open: docs/ adoption deferred by operator; deferred:safety-hook-order-doc-mismatch (M), deferred:ci-skips-phase-branch-pushes (L)
## Last Brain Audit: 2026-11-30 (interval 3d — RULES §10.3)

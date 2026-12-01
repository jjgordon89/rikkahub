# RikkaHub Agent Active State — (2026-11-30)
## Architecture: Android app (Compose) + Gradle library modules; web-ui (React) served by embedded Ktor server (dev proxy :8080)
## Pipeline: ChatService → transformers → provider (:ai) → tool loop (GenerationLoop; UpstreamAgentRunner behind flag)
## DEPLOYED: APK via GitHub Releases (upstream fork); local builds otherwise
## Current Delta to Published Logic: UpstreamAgentRunner (flag off) now redacts inputs, counts in-run loops, honors auto-approval, caps turns
## LEARNED FAILURES: LF:partial-message-chunk — emit full list in GenerationChunk.Messages (index merge)
## Invariant: DEC:redact-at-loop-exits (upstream loop path)
## Open: docs/ adoption deferred by operator; device test of UpstreamAgentLoop flag; R17 Task 6 close-out; phase branch not on origin
## Last Brain Audit: 2026-11-30 (interval 3d — RULES §10.3)

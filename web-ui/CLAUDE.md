# web-ui — browser client served by the app's web server

React 19, React Router 7, Vite, TypeScript, Tailwind. Talks to the app's Ktor server under `/api`.

## Key Files
- `app/root.tsx`, `app/routes.ts`, `app/routes/` — shell and routes
- `app/services/api.ts`, `events.ts` — API client and server events
- `app/stores/`, `app/components/`, `app/locales/` (with `app/i18n.ts`)
- `copy.ts` — copies `build/client` into `../web/src/main/resources/static` (target is wiped first)
- `vite.config.ts` — dev proxy `/api` → `http://localhost:8080`

## Architecture Notes
- The `:web` Gradle module builds this package in `preBuild` and ships the output; do not hand-edit `static/`.
- The tracked lockfile is `pnpm-lock.yaml`; `bun.lock` is generated from it.

## Build
- `bun install --frozen-lockfile`, then `pnpm run build`
- `pnpm run dev`, `pnpm run typecheck`, `pnpm run lint`, `pnpm run fmt:check`

Domain logic: `.salvor/DOMAIN_REF.md`. Infra/ops: `.salvor/INFRA.md`.

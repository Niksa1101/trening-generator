# Trening generator (web)

Next.js (App Router) + shadcn/ui. Specifikacija: `../PRD.md`, `../TECH.md`, `../DB.md`.

## Lokalno

```bash
docker compose up -d     # Postgres :5433 (trening, trening_test), Redis HTTP :8079
cp .env.example .env.local   # i popuni vrednosti
pnpm install
pnpm dev
```

Provere: `pnpm typecheck`, `pnpm lint`, `pnpm test`, `pnpm build`.

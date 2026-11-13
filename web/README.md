# Trening generator (web)

Next.js (App Router) + shadcn/ui. Specifikacija: `../PRD.md`, `../TECH.md`, `../DB.md`.
Pokretanje, testovi, deploy, backup i vraćanje: [`../README.md`](../README.md).

## Lokalno

```bash
docker compose up -d     # Postgres :5433 (trening, trening_test, trening_e2e), Redis HTTP :8079
cp .env.example .env.local   # i popuni vrednosti
pnpm install
pnpm db:migrate && pnpm db:seed
pnpm dev
```

Provere: `pnpm typecheck`, `pnpm lint`, `pnpm test`, `pnpm build`, `pnpm test:e2e`.

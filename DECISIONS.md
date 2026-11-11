# Odluke (DECISIONS)

Format: `## Dxx-<oblast>: naslov`, kontekst, odluka, razlog, fajlovi.

## D01-infra: projektni pnpm store umesto globalnog

- **Kontekst:** globalni pnpm store na razvojnoj mašini (`%LOCALAPPDATA%\pnpm\store\v11\index.db`) je oštećen (`ERR_PNPM_ERR_SQLITE_ERROR: database disk image is malformed`), pa `pnpm dlx` i `pnpm install` padaju. `pnpm dlx shadcn` sa svežim storeom pada i na `@modelcontextprotocol/server` (global virtual store).
- **Odluka:** `web/pnpm-workspace.yaml` postavlja `storeDir: ../.pnpm-store` (koren repoa, u `.gitignore`). shadcn init je pokrenut preko `npx shadcn@latest` sa `npm_config_user_agent=pnpm/...`, tako da projekat i dalje koristi pnpm i `pnpm-lock.yaml`.
- **Razlog:** ne dira globalno stanje korisnika, a svi agenti i CI dobijaju isti, ispravan store. Relativna putanja radi i na Vercelu. Kad se globalni store popravi, red `storeDir` se može obrisati (uz `pnpm install`).
- **Fajlovi:** `web/pnpm-workspace.yaml`, `.gitignore`.

## D02-ui: rezultat preseta `b7PaZO816h`

- **Kontekst:** TECH §1 navodi `lucide-react`; preset je dao drugačiji skup.
- **Odluka:** prihvata se ono što preset daje: stil `base-vega` (Base UI, `@base-ui/react`), ikone **Phosphor** (`@phosphor-icons/react`), base color `neutral`, primary zelena (oklch), fontovi IBM Plex Sans (`--font-sans`), Source Sans 3 (`--font-heading`), Geist Mono (`--font-mono`), helper `cn` iz paketa `cn`. Fontovima je dodat `latin-ext` subset (č, ć, š, ž, đ). `lucide-react` se ne dodaje.
- **Razlog:** preset je izvor istine za UI (TECH §1/§2); dve biblioteke ikona bez potrebe povećavaju bundle.
- **Fajlovi:** `web/components.json`, `web/src/app/layout.tsx`, `web/src/app/globals.css`.

## D03-struktura: `src/` direktorijum i tema

- **Kontekst:** shadcn `--template next` pravi `app/`, `components/`, `lib/` u korenu projekta; TECH §3 traži `src/`.
- **Odluka:** sve je premešteno u `web/src/`, alias `@/*` → `./src/*` (tsconfig, Vitest), `components.json` i `.prettierrc` pokazuju na `src/app/globals.css`. Prazni folderi iz TECH §3 imaju `.gitkeep`. Tema: `defaultTheme="dark"`, `enableSystem={false}`, klasa `dark` na `<html>`; uklonjena je prečica "d" za promenu teme iz šablona (slučajno okidanje tokom treninga).
- **Razlog:** TECH §3; PRD/CLAUDE.md (tamna tema podrazumevano).
- **Fajlovi:** `web/tsconfig.json`, `web/components.json`, `web/src/components/theme-provider.tsx`, `web/src/app/layout.tsx`.

## D04-db: dualni Drizzle driver (neon-serverless u produkciji, node-postgres lokalno)

- **Kontekst:** produkcija je Neon (TECH §1), a lokalni dev i testovi koriste Postgres iz Dockera, na koji Neon WebSocket driver ne može direktno. DB §5.2 traži interaktivnu transakciju, što `neon-http` ne podržava.
- **Odluka:** `src/lib/db/index.ts` bira driver po hostu iz URL-a: `localhost`/`127.0.0.1`/`::1` → `drizzle-orm/node-postgres` (`pg` Pool), sve ostalo → `drizzle-orm/neon-serverless` (`Pool`, WebSocket). Oba sa `casing: "snake_case"` i istom šemom. Izvozi `db` (lenji Proxy, env se čita pri prvoj upotrebi, jedan pool po procesu i kroz HMR), `createDb(url)` (npr. za `DATABASE_URL_TEST`, vraća `{ db, close }`), i tipove `Db = PgDatabase<PgQueryResultHKT, Schema>` i `Tx = PgTransaction<...>`; servisi primaju `Db`, a `Tx` je njegov podtip, pa ista funkcija radi i u transakciji. Paket `ws` se ne koristi: Node ≥ 22 (lokalno i na Vercelu) ima globalni `WebSocket` (`engines.node >= 22`).
- **Razlog:** isti kod servisa i transakcije u oba okruženja, bez Neon lokalnog proxyja.
- **Fajlovi:** `web/src/lib/db/index.ts`, `web/src/lib/db/schema/index.ts`, `web/package.json`.

## D05-infra: lokalni Docker, env i konfiguracije alata

- **Kontekst:** CLAUDE.md (lokalna infrastruktura), TECH §6.10.
- **Odluka:**
  - `web/docker-compose.yml` (projekat `trening`): `postgres:17` na hostu `5433` (user/lozinka/db `trening`, druga baza `trening_test` kroz `docker/postgres/01-create-test-db.sql`), `redis:7` (samo interna mreža), `hiett/serverless-redis-http` na hostu `8079` sa fiksnim lokalnim tokenom (samo za dev, nije tajna produkcije).
  - `.env.example` ima imena iz TECH §6.10 + `DATABASE_URL_TEST`. `web/.gitignore` ignoriše `.env*` osim `.env.example`.
  - Upstash klijent je lenji `getRedis()` (ne `redis` konstanta), da build/import bez env-a ne puca.
  - `drizzle.config.ts` učitava `.env.local` preko `dotenv` (nema `@next/env` kao direktne zavisnosti).
  - `@types/node` podignut na 24 (peer zahtev Vitest 5; Node 24 lokalno).
  - Playwright: jedan projekat `Pixel 7` (mobile-first), browseri nisu instalirani (`pnpm exec playwright install chromium` kad zatreba).
  - `scripts/seed.ts` i `scripts/reset-2fa.ts` su stubovi (ispisuju TODO, exit 1).
- **Fajlovi:** `web/docker-compose.yml`, `web/docker/postgres/`, `web/.env.example`, `web/.gitignore`, `web/src/lib/ratelimit/redis.ts`, `web/drizzle.config.ts`, `web/vitest.config.ts`, `web/playwright.config.ts`, `web/scripts/`.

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

## D06-auth: Better Auth konfiguracija, CLI i sesije u bazi

- **Kontekst:** TECH §6.1, DB §3.1. `@better-auth/cli` je zamrznut na 1.4.x; CLI za 1.7 je paket `auth`. Sa `secondaryStorage` Better Auth podrazumevano ne pravi tabele `session` i `verification`, a DB §3.1 ih navodi. Better Auth 1.7 `SecondaryStorage` traži i `getAndDelete` i `increment`.
- **Odluka:**
  - Šema je generisana sa `npx auth@1.7.19 generate --config src/lib/auth/auth.ts` i ručno prilagođena: kolone bez eksplicitnih imena (`casing: "snake_case"`), svi trenuci `timestamptz`, snake_case imena indeksa. Nullability i default-i su ostali kako ih generiše CLI (npr. `two_factor_enabled` default false, nullable).
  - `session.storeSessionInDatabase: true` i `verification.storeInDatabase: true`: Redis je brzi sloj, a baza ostaje izvor za listu/opoziv sesija (F11) i preživljava pražnjenje Redisa.
  - `createAuth({ allowSignUp })` fabrika; aplikacija koristi `auth = createAuth()` (signUp isključen), seed pravi zasebnu instancu sa `allowSignUp: true`. `autoSignIn: false` (signUp ne pravi sesiju). `maxPasswordLength: 128`.
  - `advanced.useSecureCookies` samo kad je `NODE_ENV=production` (lokalno http); `cookiePrefix: "tg"`, `SameSite=Lax`, `HttpOnly`. `trustedOrigins` = origin iz `BETTER_AUTH_URL`. Telemetrija isključena.
  - `secondaryStorage` adapter (`src/lib/auth/secondary-storage.ts`): ključevi sa prefiksom `ba:` (odvojeno od limitera §6.3), `getdel` za `getAndDelete`, Lua `INCR` + `EXPIRE` samo pri kreiranju za `increment`. Upstash klijent automatski parsira JSON, pa `get` vraća vrednost nazad u string.
  - Argon2id preko `@node-rs/argon2` (m=19456, t=2, p=1); `verify` vraća false za neispravan hash umesto izuzetka.
  - Lockout hookovi (`lockoutCheck`, `lockoutRecord`) su uvezani u `hooks.before/after`, ali su prazni (TODO za sledeći zadatak).
  - Klijent nema `onTwoFactorRedirect` sa `window.location` (ESLint pravilo Next-a); login stranica reaguje na `twoFactorRedirect`.
- **Fajlovi:** `web/src/lib/auth/*`, `web/src/lib/security/lockout.ts`, `web/src/app/api/auth/[...all]/route.ts`, `web/src/lib/db/schema/auth.ts`.

## D07-db: detalji šeme koje DB.md ne precizira

- **Kontekst:** DB §3 ne navodi sva ON DELETE pravila, tipove u TS-u ni dodatne opsege.
- **Odluka:**
  - Sve što DB.md traži (parcijalni unique indeksi, check-ovi) ide kroz Drizzle (`uniqueIndex().where()`, `check()`); **ručna SQL migracija nije bila potrebna**. Jedna migracija: `drizzle/0000_init.sql`.
  - `date` kolone su `mode: "string"` (`YYYY-MM-DD`, Europe/Belgrade dan), `numeric(4,2)` je `mode: "number"` (JS broj, 1.05 staje).
  - ON DELETE: `cycle.previous_cycle_id`, `test_result.plan_day_id`, `plan_version.phase_decision_id` → `SET NULL`; `plan_day.plan_version_id`, `pain_log.plan_day_id` → `CASCADE` (brisanje ide samo kaskadno od `user`/`cycle`).
  - Dodatni check-ovi (nenegativnost/sanity): `cycle.training_weeks > 0`, `end_date >= start_date`, `test_result.effective_value >= 0`, `plan_day.week_index >= 0`, `plan_version.version >= 1`, `plan_block.sets >= 1` i odmori ≥ 0 (EMOM > 0), `plan_item` pct/reps/trajanje ≥ 0, `set_log.set_index >= 0`, `phase_decision` ne može biti i potvrđen i odbačen, `audit_log.user_agent` ≤ 512 (check umesto varchar). Otvoren predlog faze: indeks `phase_decision_one_open`.
  - `from_phase/to_phase` ostaju `text` (kao u DB.md) sa check-om po `phase_kind`.
  - Indeksi van DB.md: `cycle(user_id, created_at)` (istorija), `plan_day(plan_version_id)`.
  - `enums.ts` izvozi za svaki enum niz vrednosti (`GOALS`…), `pgEnum` i TS union (`Goal`…); tu su i `SCHEDULE_DAYS`, `ScheduleSlot`, `Schedule` i `DEFAULT_SCHEDULE` (jsonb raspored, ne Postgres enum). Relacije su u `schema/relations.ts`.
  - `phase_decision.evidence` je tipizovan kao `{ painLogIds: string[], ... }`.
- **Fajlovi:** `web/src/lib/db/schema/*`, `web/drizzle/`.

## D08-test: test baza i integracioni testovi

- **Kontekst:** TECH §9.2; integracioni testovi dele jednu bazu `trening_test`.
- **Odluka:** `tests/helpers/db.ts` (`connectTestDb`, `migrateTestDb`, `truncateAll`, `expectConstraintViolation`) odbija ne-lokalni `DATABASE_URL_TEST` (zaštita od TRUNCATE na pravoj bazi). Integracioni testovi su u `tests/integration/`, preskaču se ako `DATABASE_URL_TEST` nije postavljen, i sami primenjuju migracije u `beforeAll`. Dodat `pnpm db:migrate:test`. Kad bude više integracionih fajlova, treba ih izdvojiti u Vitest projekat bez paralelizma fajlova (`fileParallelism: false`), jer dele bazu.
- **Fajlovi:** `web/tests/helpers/db.ts`, `web/tests/integration/`, `web/scripts/migrate-test.ts`, `web/package.json`.

## D09-auth: seed i reset-2fa

- **Kontekst:** TECH §6.1, DB §6.
- **Odluka:** skripte učitavaju `.env.local` i rade nad `DATABASE_URL_UNPOOLED` (postavlja se kao `DATABASE_URL` pre importa `db`). Username se normalizuje (trim + lowercase, kao username plugin), `name`/`displayUsername` su originalni oblik, email `<username>@local.invalid`. Seed je idempotentan: postojeći nalog se ne dira, a `user_settings` se dopunjava sa `ON CONFLICT DO NOTHING` (ako je falio). `reset-2fa` bez `--yes` samo opisuje šta bi uradio (exit 2); sa `--yes` u transakciji briše `two_factor` redove i postavlja `two_factor_enabled = false`. Sesije se ne opozivaju i ne piše se audit (nema odgovarajućeg `audit_event`).
- **Fajlovi:** `web/scripts/seed.ts`, `web/scripts/reset-2fa.ts`, `web/scripts/_env.ts`.

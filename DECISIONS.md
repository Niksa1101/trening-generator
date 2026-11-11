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

## D10-engine: izlaz stavki sa šemom i formule po seriji

- **Kontekst:** `plan_item` ima jednu bazu i jedan procenat (DB §3.5), a top + back-off, myo i talas imaju različit % (i bazu) po seriji. `plan_item` nema `meta`.
- **Odluka:**
  - `top_backoff` je **jedna stavka** sa `repsScheme` (npr. `46/36/32/30`); `baseCode`/`pct` su od top serije, a formula svake serije je u `plan_block.meta.setFormulas["<position stavke>"]` (`{ base, baseValue, pct, plannedPct }[]`). Isto za `myo` i stavke talasa.
  - `myo`: `repsScheme` = glavni delovi (`17/15/13/11`), rep `+3+2` je u `meta.myoTail` i u `note`.
  - `talas`: šema je raširena po seriji (5-4-3-2-1 → 15 serija), fiksna stavka (AZ 1) ima `reps`; `meta.groups`, `meta.groupRestSec` (= 5s × ponavljanja prve procentne stavke + dodatak), `restKind = po_ponavljanju`.
  - Piramide/lestvice/JR: sve stavke bloka dele šemu i nose bazu/procenat vrha; fiksni vrh → baza i % su `null`. `meta.peak` opisuje kako je vrh dobijen.
  - Silazne: `pct` = donji procenat (od njega se gradi, Sistem 1.3), `meta.descending`.
  - Opseg pauze ("120–150s"): `restSec` = donja granica, `meta.restMaxSec` = gornja.
  - "× MAX": `reps` = trenutni max baze, `pct` = 1, `note = "MAX"`. Lestvica do otkaza: šema `1…MAX`, `note = "do otkaza"`.
  - `tekst` blok nema stavki (DB check traži broj ili vreme); kod vežbe je u `meta.exerciseCode`.
- **Razlog:** 1:1 mapiranje na postojeće kolone, a formula (F4.4) ostaje proverljiva za svaku seriju.
- **Fajlovi:** `web/src/lib/engine/types.ts`, `web/src/lib/engine/blocks.ts`.

## D11-engine: proširenja šablonskih tipova (TECH §4.3)

- **Kontekst:** skica iz TECH §4.3 ne pokriva sve slučajeve iz Sistema 7.
- **Odluka:** imena tipova su zadržana, dodato je:
  - `ItemSpec`: `max` (× MAX), `schemeFactor` (Beast D43: šir. N = pola skleka), `note`. Doziranje je tačno jedno od `pct`/`max`/`fixedReps`/`durationSec` (osim u šemama, gde dolazi iz vrha).
  - `PeakSpec`: `{ pct }` (vrh = ⌈p × MAX⌉), `{ volumeX }` (zbir ≈ x × MAX), `{ sumPct }` (JR/ladder: zbir ≤ ⌈p × MAX⌉, PRD 3.2), `{ fixed }`; uz `base`, `plus` (+1 na vrhu, u stepenicima) i `repeatPeak` (vrh 2×). Lestvica prima `PeakSpec | { toFailure: true }`.
  - `silazne`: `stepPct` (podrazumevano 0.05) i `sets`. Broj serija je podrazumevano `(from − to)/step + 1`; Zimski D13 "Z 50→25% (8…4)" je u podacima 5 serija, pa šablon tu zadaje `sets: 5`.
  - `talas.rest.extraSec` može biti niz po grupi (Beast D43: +30/30/60/60/60s); `myo.rest`, `kruzni.rest` opcioni; `active_rest.exercise`; blokovi `abs`/`hiit` (fiksne stavke, `level`, `workSec`, `restSec`) i `tekst`; `RestSpec` ima `maxSec` i `{ kind: "auto" }` (Sistem 5); `BlockSpec.label` i `meta`.
  - `TemplateDay` ima `day` i `title` (za `plan_day.template_day` i `title`).
- **Razlog:** šabloni ostaju čisti podaci, a sva računica je u `blocks.ts`.
- **Fajlovi:** `web/src/lib/engine/types.ts`, `web/src/lib/engine/blocks.ts`.

## D12-engine: zaokruživanja i modifikatori u `expandBlock`

- **Kontekst:** Sistem i PRD ne preciziraju nekoliko graničnih slučajeva.
- **Odluka:**
  - Svaki ceil ide posle zaokruživanja na 1e-9 (`0.55 × 100 = 55.00000000000001 → 55`, `⌈1.1 × 50⌉ = 55`).
  - Vrh po volumenu: najbliži zbir; kod jednake udaljenosti manji vrh (opreznije).
  - JR/ladder: cilj je `⌈p × MAX⌉` ("zaokruživanje je i ovde ceil", PRD 3.2).
  - Lestvica sa korakom 2 i vrhom po procentu: vrh se poravnava nagore na paran broj.
  - Faktor pauze: sekunde × faktor, nagore na 5s (30 → 45, 45 × 1.25 → 60); "s po ponavljanju" nagore na 1s; EMOM interval istim pravilom.
  - Hook-ovi (`BlockModifiers`: `capPct` korak 6, `sets`/`peak` korak 7, `restFactor` korak 9, `substitute` korak 10) su sada identitet. Plafon se primenjuje na `pct` (a `plannedPct` ostaje iz šablona); MAX ispod plafona postaje `⌈plafon × MAX⌉`. Zamena dobija stavku pre ceil-a i sme da promeni vežbu, bazu, % i `schemeFactor` (npr. P0: uski incline od S × 0.8).
- **Razlog:** determinizam i redosled TECH §4.4.
- **Fajlovi:** `web/src/lib/engine/formula.ts`, `web/src/lib/engine/rest.ts`, `web/src/lib/engine/blocks.ts`.

## D13-engine: efektivni maxevi (`resolveMaxes`)

- **Kontekst:** PRD F2.4–F2.6 i Sistem 13.3/13.6.
- **Odluka:**
  - Lakat režim: AZ, Zs, Ns, Ps, beep Z i beep P se ignorišu ako su uneti (lista `ignored`); Zs i Ps se izvode iz korigovanih Z i P. P se **ne testira** u lakat test nedelji (`testedCodes`), ali ako je unet (P4, Sistem 13.6: "P testiraš sa 2 u rezervi"), dobija +2 kao Z, N, A. Bez P → `noDipsMax` (P0 od S).
  - Ako vuča (Z, N, A) u lakat režimu nije uneta, a postoje stari maxevi, koristi se `⌈0.8 × stari⌉` (Sistem 13.3), izvor `izvedeno`.
  - Preneti maxevi (`carried`) se ne koriguju (već su efektivni).
  - Guma: provera minimuma (Sistem 2.4) se radi na efektivnoj vrednosti (u lakat režimu rezultat + 2) i samo za testirane baze bez upisane gume. Izvedene baze nasleđuju gumu izvora.
  - Nedostajuće obavezne baze (Z, A, P, S, B; P ne u lakat režimu) se vraćaju u `missing`, ne bacaju grešku. BUR bez testa: blok daje fiksno 5 (`note`), za bilo koji šablon.
- **Fajlovi:** `web/src/lib/engine/bases.ts`.

## D14-engine: katalog vežbi

- **Kontekst:** Sistem 3, 7, 9, 12.1, 13.5–13.6 i PRD F8 ne daju kodove ni sve atribute.
- **Odluka:** kodovi su ascii snake_case (`types.ts` `EXERCISE_CODES`). Burpi, ABS i HIIT imaju obrazac `core` (12.1 ih ne svrstava u vuču/potisak/noge); rehab, prehab i mobilnost imaju obrazac `null`. "Široki neutralni zgib" ima hvat `siroki` (jedini široki hvat u podacima, meta zamene 13.5). Jednonožni GB/HL i skok iskorak su podrazumevano "/n" (šablon može da prepiše, npr. Beast "ukupno"). Pred-vežbe P faza su porodica `p_prevezba` (ne zamenjuju se ponovo); `propadanje_guma` ima bazu `P_GUMA`. Dodat je `polu_burpi_bez_skleka` (PRD F8.4) i ABS vežbe bez visa (`podizanje_nogu_lezeci`, `bocni_plank`) za zamenu pre L3.
- **Fajlovi:** `web/src/lib/engine/exercises.ts`, `web/src/lib/engine/types.ts`.

## D15-engine: SHA-256 u čistom TypeScript-u

- **Kontekst:** `inputsHash` (TECH §4.1) treba i na edge-u; WebCrypto je asinhron.
- **Odluka:** `hash.ts` ima sopstveni sinhroni SHA-256 (FIPS 180-4, `TextEncoder` za UTF-8), bez `node:crypto`; testovi ga porede sa `node:crypto`. Kanonski JSON: ključevi sortirani, bez razmaka, `undefined` polja izostavljena (u nizu `null`), `-0 → 0`, ne-konačni brojevi i ne-obični objekti (npr. `Date`) bacaju grešku.
- **Fajlovi:** `web/src/lib/engine/hash.ts`.

## D16-engine: podrazumevane pauze (`defaultRest`, Sistem 5)

- **Kontekst:** tabela iz Sistema 5 ima preklapanja i praznine.
- **Odluka:** važi samo kad šablon zada `{ kind: "auto" }` (šabloni inače prepisuju pauzu iz Sistema 7). Redosled pravila: tip bloka (EMOM, talas 5s/pon., silazna piramida Do 60s, lestvica Do 90s / AZ do otkaza Do 150s, puna piramida/silazne/kružni/ABS/HIIT min, JR/ladder/active rest, myo 180s, tempo 120–180s) → noge 60s (GB 45s) → superset/kompleks (sa AZ 150–180s; 2 vežbe 180s, ≥ 45% 180–240s; 3+ vežbe 120–180s, ≥ 9 serija 60–120s) → AZ (MAX 150s / Beast 240s; 120–150s; ≥ 90% 150–180s) → Zimski ravne 40–75% 120s (3 serije 180s), Zimski top 180s → Beast ≥ 8 serija ≤ 40% 90s → ≥ 60%: 300s (zgib ≥ 90% 360s) → lake pomoćne: sklek varijante 60s, ostalo 90s (Beast D8).
- **Fajlovi:** `web/src/lib/engine/rest.ts`.

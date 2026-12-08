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

## D17-engine: format ABS/HIIT placeholdera u šablonima

- **Kontekst:** PRD F8 (ABS/HIIT) računa `abs-hiit.ts` (korak 12, TECH §4.4), a šabloni moraju da označe gde blok ide (F8.2).
- **Odluka:** placeholder je `BlockSpec` vrste `abs` ili `hiit` **bez stavki**, `rounds: 0`, `level` = nivo iz podataka ("Video ABS n"), `meta: { placeholder: true, sourceLevel, template, templateWeek, intensity? }`. Pravi ga `absPlaceholder(level, meta)` / `hiitPlaceholder(level, meta)` iz `templates/common.ts`, prepoznaje `isPlaceholder`. `expandBlock` placeholder pretvara u prazan blok (label "ABS n"/"HIIT n", `meta.level`); konačan nivo i stavke bira biblioteka (F8.3). Zimski "ABS-HIIT" je `hiit` placeholder sa `meta.combo: true`, a od ned. 4 i `meta.circuits: 2`, `circuitRestSec: 120`, `circuitRestMaxSec: 180` (2 kruga, pauza 2–3 min). Nivoi: Beast ABS `min(6, nedelja − 1)` (kao Letnji), Zimski `⌈(nedelja − 1)/2⌉` (podaci 1, 1, 2, 2; Intenzitet 3).
- **Razlog:** šablon ostaje čist podatak; jedan format za sve šablone i deload.
- **Fajlovi:** `web/src/lib/engine/templates/common.ts`, `web/src/lib/engine/blocks.ts`, `templates/letnji.ts`, `templates/deload.ts`, `templates/beast.ts`, `templates/zimski.ts`.

## D18-engine: test blok (test nedelja i retest)

- **Kontekst:** DB `plan_item` traži tačno jedno od `reps`/`reps_scheme`/`duration_sec`, a test (1 × MAX, MAX za 60s, beep) nema unapred poznat broj; rezultat ide u `test_result` (sa `plan_day_id`), ne u `set_log`.
- **Odluka:** test je `plan_block` vrste `test` **bez stavki** (isto kao `tekst`, D10), jedan blok po testu. `BlockSpec` `{ kind: "test", test, exercise, protocol: "max" | "max_60s" | "beep", intervalSec?, paused?, perLeg?, rir?, text }`. Izlaz: `label` "Test: <vežba>", `text` = uputstvo (PRD F2.1), `sets` 1 (beep: null), `restKind` "nema" (beep: "emom" + `emomIntervalSec` za tajmer F2.3/F6.3), `meta`: `testCode`, `exerciseCode`, `protocol`, `perLeg`, `paused?`, `rir?`, `beepIntervalSec?`, `previous` (efektivni max iz prosleđenih maxeva, za retest prikaz, inače null), `band`. `reps = 0` i lažno trajanje su odbačeni (krše F3 PK "⌈p × MAX⌉ se poklapa" i mešaju doziranje sa rezultatom). Definicije testova i uputstva su u `templates/test-week.ts` (`TEST_DEFS`, `testInstructions`).
- **Razlog:** 1:1 sa DB bez izmene šeme; UI i tajmer imaju sve iz `meta`.
- **Fajlovi:** `web/src/lib/engine/types.ts`, `web/src/lib/engine/blocks.ts`, `web/src/lib/engine/templates/test-week.ts`.

## D19-engine: Letnji šablon i golden anomalije

- **Kontekst:** Sistem 7.1/11; golden test poredi svih 36 trening dana (D8–D48, 1744 broja uključujući stepenike piramida) sa originalnim planom.
- **Odluka:**
  - Ručno postavljene vrednosti iz Sistema 11 **nisu** apsolutni `fixed` brojevi (ne bi se skalirale za druge maxeve, npr. A 20 bi dobio vrh 14 = 70%), već pravila koja tačno daju podatke: aus. zgib + incline vrh = 30% A sa `plus: -1` ("aus. chin-up vrh − 1", D11 14, D18 15); propadanje na šipci D36 "~17% P" = **0.16** (⌈9.6⌉ = 10; 0.17 bi dalo 11, a DB `numeric(4,2)` ne čuva 1/6); zgib u kompleksu D36 10% **Z** (5), D43 10% **Zs** (6, Sistem 11). Svi procenti imaju 2 decimale, pa F3 PK važi i iz baze.
  - AZ serije u procentima (70/60/50/50 …) su `top_backoff` sa natpisom "Apsolutni zgib" (šema 8/7/6/6). EMOM ned. 2–3: svaka vežba je zaseban EMOM blok (svaki red plana ima svojih 12/14 serija); od ned. 4 parovi u jednom bloku. Incline/bench u EMOM-u: 25% u ned. 4, 20% od ned. 5 (podaci 22 → 17).
  - Vrhovi punih piramida: 40% N / 40% N / 30% A, `plus` 0/1/1/2 (prve dve) i 0/1/1/1 (treća), ned. 6 `repeatPeak` za prve dve (15 2×).
  - Izuzeci (±1, klasično zaokruživanje, engine uvek ceil): 11 iz Sistema 11 (D24, D27, D31, D34 ×3, D36 ×2, D38 ×2, D43) i **7 novih istog uzroka** koje Sistem 11 ne navodi: D41 sklek/incline/bench 17, D45 sklek 17, D48 sklek/incline/bench 17 (20% × 86 = 17.2). Sve u `tests/engine/fixtures/letnji.ts`; test proverava i da nijedan izuzetak nije zastareo.
  - Prioritet upper dana: D1 = 1, D3 = 2, D6 = 3, D4 = 4 (PRD F3.4), noge D2 = 1, D5 = 2; `heavyGrip` samo D1. ABS posle D1, D3, D6 (nivo = nedelja − 1), HIIT posle D2 i D5 (1, 1, 2, 2, 3, 3), bez ABS-a posle piramida (Sistem 4I, podaci).
- **Fajlovi:** `web/src/lib/engine/templates/letnji.ts`, `web/tests/engine/fixtures/letnji.ts`, `web/tests/engine/golden-letnji.test.ts`.

## D20-engine: deload (Sistem 9.2–9.4)

- **Kontekst:** deload je dizajniran (nije iz podataka); 9.4 je mestimično dvosmislen.
- **Odluka:** `getDeload(templateId)` vraća 2 `TemplateWeek` (index 1 i 2, po 4 dana: `day` 1, 2, 4, 6 i 1, 2, 4, 5 = D8, D9, D11, D12); dani odmora nisu šablonski dani (raspored ih daje). Računa se istim `expandBlocks` sa maxevima ciklusa. EMOM "2 kruga" (D6) je jedan EMOM blok sa 4 stavke, `rounds: 2` i `meta.rotate: true` (svaki interval sledeća vežba, ukupno 8 min). "Proba beep ritma" (D11) i "mobilnost" (D12) su `tekst` blokovi (`meta.beepIntervalSec: 60`, `levels: 5`). ABS lagano (nivo 1) na D2, ½ HIIT na D9 kao placeholderi (D17). Beast: D1 Z i P 2 serije (AZ je već 2), D6 1 krug, a "burpi se vraća u D2" je tumačen kao deload **nedelja** 2 (9.1: "bez burpija u D1" = nedelja 1): EMOM 60s, 1 krug, 20% BUR na danu nogu D9 (bez BUR testa: fiksno 5). Zimski: D8 Z i P 4×60% (umesto 3); guma se prenosi kroz `band` maxeva. "AZ ako AZ ≥ 5" se ne rešava u šablonu: plan bez AZ (PRD F2.5) je zajednički korak pipeline-a (`withoutAZ` iz `helpers.ts`).
- **Fajlovi:** `web/src/lib/engine/templates/deload.ts`.

## D21-engine: test nedelja, retest i lakat raspodela

- **Kontekst:** Sistem 2.2/9.5 ne kaže gde ide burpi; PRD F2.6 traži testove samo na upper slotovima bez dva dana vuče zaredom, ali ne daje raspodelu.
- **Odluka:** `getTestWeek({ kind: "test" | "retest", goal?, nextGoal?, elbowMode?, schedule? })` → 7 `TestDaySpec` (dan 7 odmor sa tekstom "zaključaj maxeve"). Burpi (BUR, MAX za 60s) samo ako je cilj (test) odnosno sledeći cilj (retest) izdržljivost, na danu 3 (uz bugarski; dan bez maksimalne vuče/potiska). B se upisuje kao slabija noga. Lakat: testiraju se Z, A, N (sa 2 u rezervi, `rir: 2`, uputstvo kaže da aplikacija dodaje 2, kao `resolveMaxes`), S, B, beep S (+ BUR). Svi idu na upper slotove (doslovno PRD, i B), ostali dani su odmor; vuča redom Z, A, N po slotovima (Z na slot 1, posle odmora), S na slot 1, B i BUR na slot 2, beep S na poslednji slot. Dani su vezani za `weekday` (pon = 1 … ned = 7). Ako bi dva dana sa testom vuče bila zaredom (uključujući ned → pon), baca se `EngineError("invalid_schedule")` (raspored u lakat režimu to već zabranjuje). Raspored je engine tip `Schedule` (`types.ts`, isti oblik kao u `lib/db`).
- **Fajlovi:** `web/src/lib/engine/templates/test-week.ts`, `web/src/lib/engine/types.ts`.

## D22-engine: registar šablona

- **Odluka:** `templates/index.ts`: `TEMPLATE_BY_GOAL` (max → zimski, izdrzljivost → beast, izgled → letnji), `TRAINING_WEEKS` (zimski 6, beast 7, letnji 6), `getTemplate(id)` vraća kopiju niza nedelja (indeks = nedelja ciklusa po Sistemu, prva je 2), nepoznat id → `EngineError("unknown_template")`. Engine `index.ts` izvozi i šablone (`export * from "./templates"`). Varijante bez AZ (npr. `BEAST_WEEKS_BEZ_AZ`) nisu u registru; bira ih pipeline.
- **Fajlovi:** `web/src/lib/engine/templates/index.ts`, `web/src/lib/engine/index.ts`.

## D23-engine: Beast šablon, varijanta bez AZ i golden anomalije

- **Kontekst:** Sistem 7.2/11, PRD F3.4, F2.5; golden test poredi svih 40 trening dana (D8–D55) sa originalnim planom.
- **Odluka:**
  - Baze: neutralni i široki N od **Z** (nema N testa, Sistem 3); izuzeci iz Sistema 11 su rešeni bazom u šablonu, ne tolerancijom: propadanje 70% **Ps** (D24/31/38/45/52 = 53), N 30% **Zs** u kompleksu D27/34/41 (14), D48/55 P 45% Ps, Z 30% Zs, N 35% Zs. Lestvice ned. 2–3 po volumenu (3.5 → 4 × MAX; propadanje korak 2), ned. 7–8 sklek 2, 4… do 40% S sa širokim N = `schemeFactor 0.5`, a "prethodna nedelja +1" (D50, D53) je `plus: 1`. Talas ned. 7–8: `extraSec` 30/30/60/60/60 (Do 90…240s). "180–240+s" je `180–240` + `meta.restNote`.
  - Dani: `day` = dan u nedelji (D8 → 1, D12 → 5; ned. 2–3 nema dana 4 i 7). Upper prioriteti po F3.4: ned. 2–3 D8 = 1, D10 = 2, D12 = 3; ned. 4+ Dan 1 = 1, Dan 3 = 2, Dan 4 = 3, Dan 6 = 4. Noge po redu 1, 2. ABS placeholder posle upper prioriteta 1 i 2 (F8.2), nivo `min(6, ned. − 1)`.
  - `heavyGrip` se **izvodi** iz blokova (`templateDay`, `isHeavyGripBlock`: bilo koji AZ, MAX, lestvica do otkaza, ≥ 80% Zs/Ps, myo). Zato je u Beast-u heavyGrip i D12-tip (AZ ×MAX, slot 3) i Dan 6 (AZ 40% kompleks, slot 3 naizmenično), iako ih F3.4 tabela stavlja van slota 1. Šablon samo označava; razrešenje (plafon pred-teškog slota ili premeštanje) je posao `schedule.ts`.
  - Bez AZ (`BEAST_WEEKS_BEZ_AZ`, `withoutAZ` u `templates/helpers.ts`, generičko za sve šablone): blok samo sa AZ otpada (AZ lestvica do otkaza, AZ ×MAX), superset/kompleks gubi AZ, a sa jednom preostalom vežbom postaje `ravne` (isti broj serija i pauza: AZ + P → P 6×40%), talas/EMOM/piramide gube AZ stavku (pauza talasa ostaje 5s/pon. propadanja). heavyGrip se ponovo izvodi (u Beast-u bez AZ nijedan dan).
  - Izuzeci: **1 nova anomalija**, D54 zakorak 14/n (D47 i Sistem 7.2: 50% B = 15; 14 = 45%, verovatno greška na sajtu); šablon ostaje 50%. Sistem 11 izuzeci za Beast nisu potrebni (rešeni bazama i `plus`).
- **Fajlovi:** `web/src/lib/engine/templates/beast.ts`, `web/src/lib/engine/templates/helpers.ts`, `web/tests/engine/fixtures/beast-golden.ts`, `web/tests/engine/golden-beast.test.ts`.

## D24-engine: Zimski šablon, faza Intenzitet i golden izuzeci

- **Kontekst:** Sistem 7.3/11, PRD §3.2 (Intenzitet, dizajnirano), F3.4, F8.2; golden poredi svih 24 trening dana (D8–D34), Intenzitet ima strukturne testove.
- **Odluka:**
  - Dani 1–6 po nedelji; upper prioriteti Dan 1 = 1, Dan 4 = 2, Dan 6 = 3, Dan 3 = 4 (F3.4, i u Adaptation fazi gde su to D8, D11, D13, D10). `heavyGrip` (izveden, D23): od ned. 4 Dan 1 (top ≥ 80% Zs) i Dan 4 (myo); Dan 4 je slot 2, pa i ovde razrešenje ostaje `schedule.ts`.
  - JR/ladder (`sumPct`, vrh = najveći n sa n(n+1)/2 ≤ ⌈p × MAX⌉): JR propadanje **60%** P (PRD "~60%"), ladder propadanje **70%**, JR i ladder sklek **65%** S; to su najmanji koraci od 5% koji daju podatke (P 40: 1–6, 1–7; S 58: 1–8, 1–8) uz JR ≤ ladder. Intenzitet ned. 6: isti procenti, serije 4/3/4/3; ned. 7 `plus: 1`.
  - (Z + Incline) silazno: vrh **40% Z** sa `plus` 0/1/2/3 (ned. 4–7) umesto fiksnih 7/8/9/10 (Sistem 6: +1 na vrhu nedeljno; za Z 16 daje tačno 7…1, 8…1, 9…1, 10…1).
  - EMOM kružni je `emom` blok sa svim vežbama, `meta.circuit: true` (svaka vežba na svoj minut, za razliku od Beast parova) i `meta.circuitRestText` ("1–2 min posle kruga po potrebi"), natpis "EMOM kružni ×n". Intenzitet: Z "40–45%" = **40%** (Endurance 35% + 5, kao ostale vežbe), ned. 7 sve +5%.
  - Intenzitet pauze: tempo 180s, top serije Z i A 240s (≥ 90%), EMOM 60s; dan nogu 60–90 / 60–90 / 30 / 60s (kao Endurance). Tempo 20X0 u ned. 3–7, 30X0 u ned. 2.
  - Active rest: ravne serije imaju `rest: active_rest`, a vežba i šema su zaseban `active_rest` blok na kraju dana (kao u podacima; `windowSec` 120/180 ili "dovoljno").
  - ABS-HIIT: 2 kruga od **ned. 4** (PRD F8.2), iako podaci imaju 2 kruga već u ned. 3 (D16, D19), a ne u D23/D26; važi PRD.
  - Izuzeci (16): 15 brojeva ±1 iz Sistema 11 (ENDURANCE klasično zaokruživanje: D22/D29 S i Incline EMOM, A top; D25 A 15; D27 **i D34** S, Incline, A, Bench) + **1 nova anomalija** pauze: D33 jednonožni HL 60–90s (D26 i Sistem 7.3: 60s), šablon ostaje 60s.
- **Fajlovi:** `web/src/lib/engine/templates/zimski.ts`, `web/tests/engine/fixtures/zimski-golden.ts`, `web/tests/engine/golden-zimski.test.ts`.

## D25-auth: lockout, rate limit i audit u Better Auth hookovima

- **Kontekst:** TECH §6.2, §6.3, §6.8; PRD F1.6. Better Auth 1.7 izvršava korisničke `hooks.before/after` **pre** hookova pluginova (`dispatch.mjs`, `getHooks`), a `before` i `after` istog zahteva dele isti `ctx.context` objekat.
- **Odluka:**
  - Logika je u `src/lib/auth/hooks.ts` (`authBeforeHook`, `authAfterHook`); `src/lib/security/lockout.ts` je samo rad sa bazom (atomični upsert sa `CASE`, `now` kao parametar zbog testova). Identitet iz `before` se čuva u `WeakMap` po `ctx.context` za `after`.
  - Čuvane putanje: `/sign-in/username` (ključ = `body.username`, trim + lowercase, najviše 64 znaka), `/two-factor/verify-totp` i `/two-factor/verify-backup-code` (ključ = username korisnika iz sesije, inače iz privremenog 2FA cookie-ja: `getSignedCookie(createAuthCookie("two_factor").name)` → `internalAdapter.findVerificationValue(id).value` = user id → `findUserById`), i putanje sa sesijom koje proveravaju lozinku (`/two-factor/enable`, `/two-factor/generate-backup-codes`, `/change-password`): tu se broji samo greška `INVALID_PASSWORD`.
  - Redosled u `before`: lockout (zaključan → `login_zakljucan` + 429 bez provere lozinke), pa limiteri (`login_ip` + `login_user` za lozinku, `twofa` za ostalo, ključ = heš IP-a i 2FA cookie-ja ili sesije). Odgovor je uvek 429 "Previše pokušaja, pokušaj kasnije" sa `Retry-After`, isto za postojeći i nepostojeći nalog.
  - Pravilo: 5 neuspeha → `locked_until = now + 15 min × 2^lockouts` (najviše 24 h), `lockouts++`, `failed_count = 0`. Neuspesi lozinke i koda dele brojač istog username-a.
  - **Tačna lozinka uz uključen 2FA ne resetuje brojač**; reset (`failed_count = 0`, `lockouts = 0`, `locked_until = null`) radi tek potpuna prijava (sesija nastala posle koda) ili uspešna provera koda uz sesiju. Inače bi napadač koji zna lozinku naizmenično resetovao brojač i neograničeno pogađao TOTP. Vraćanje `lockouts` na 0 pri uspehu nije opasno (zahteva i lozinku i kod), a korisniku sledeći put vraća 15 min.
  - `trustDevice` se u `before` prepisuje u `false` (F1.3: kod pri svakoj prijavi).
  - Audit: `login_uspeh` (sesija bez 2FA ili posle koda), `login_neuspeh` (lozinka; `metadata.reason` = `rate_limit` ili `reauth`), `login_zakljucan` (trenutak zaključavanja i svaki odbijen pokušaj dok traje), `2fa_neuspeh`, `2fa_ukljucen` (prvi ispravan kod posle `enable`), `backup_kodovi_novi`, `lozinka_promenjena`, `sesija_opozvana`, `odjava_sve`. Pokušaji odbijeni limiterom se takođe upisuju (F1 PK: svaki pokušaj). Zahtevi koje odbije ugrađeni Better Auth limit (pre hookova) se ne upisuju. Odjava nema događaj u enum-u, pa se ne upisuje.
  - `audit()` ne baca (greška se loguje), da prijava ne padne zbog audita; `auditOrThrow()` je za testove. Metadata prolazi kroz `sanitizeMetadata` (ključevi tipa password/token/code/secret se odbacuju). IP je prvi iz `x-forwarded-for` (validan `inet` ili `null`), UA skraćen na 512.
  - Dummy hash: username plugin za nepostojećeg korisnika sam poziva `ctx.context.password.hash(password)` (Argon2id), pa vreme odgovora ne otkriva nalog; dodatni kod nije potreban.
- **Fajlovi:** `web/src/lib/auth/hooks.ts`, `web/src/lib/security/lockout.ts`, `web/src/lib/security/audit.ts`, `web/src/lib/security/request-meta.ts`.

## D26-auth: isključene HTTP putanje i server akcije za F1.5

- **Kontekst:** `emailAndPassword` je uključen (username plugin ga koristi), pa Better Auth izlaže i putanje koje aplikacija ne koristi. Email je `<username>@local.invalid` (D09), pa bi `/sign-in/email` zaobišao lockout po username-u. F1.5 traži TOTP za promenu lozinke, a Better Auth `/change-password` traži samo staru lozinku. `/list-sessions` vraća klijentu tokene svih sesija.
- **Odluka:** `disabledPaths` (važi samo za HTTP router, ne za `auth.api.*`) isključuje: sign-in/email i social, sign-up, verify-password, change-password, change-email, update-user, delete-user, reset lozinke, verifikaciju emaila, list-sessions, naloge/tokene, update-session, `two-factor/disable` (2FA je obavezan, gasi se samo skriptom), `two-factor/get-totp-uri`, `two-factor/generate-backup-codes`, OTP. Promena lozinke i nova grupa backup kodova su server akcije (`src/server/actions/account.ts`) koje traže TOTP (`auth.api.verifyTOTP` uz sesiju) **i** lozinku; promena lozinke opoziva ostale sesije. Lista sesija se pravi na serveru, klijent dobija samo id, opis uređaja (`userAgentFromString`), IP i poslednju aktivnost (`session.updatedAt`, osvežava se najviše jednom dnevno, `updateAge`); opoziv jedne sesije traži token po id-u na serveru. Tekuća sesija se ne opoziva sa liste (za to je Odjava).
- **Fajlovi:** `web/src/lib/auth/auth.ts`, `web/src/server/actions/account.ts`, `web/src/app/(app)/podesavanja/**`.

## D27-security: proxy, CSP, headeri i provera pristupa

- **Kontekst:** TECH §6.4–6.6; Next 16 koristi `src/proxy.ts` (Node runtime; `middleware.ts` je zastareo).
- **Odluka:**
  - `src/proxy.ts`: bez `tg.session_token` (i `__Secure-` varijante, `getSessionCookie`) sve osim `/login` i `/login/2fa` ide na `/login`; pravi nonce (16 B) i CSP (`buildCsp`) u request i response headeru. Matcher preskače `api`, `_next/static|image`, fajlove sa ekstenzijom i prefetch zahteve (Next preporuka). Proxy ne preusmerava prijavljenog sa `/login` (zastareo cookie bi napravio petlju); to radi stranica posle prave provere sesije.
  - CSP je tačno po TECH §6.5, plus `font-src 'self'`; u `next dev` dodatno `'unsafe-eval'` (script-src) i `ws:` (connect-src, HMR). Root layout čita `x-nonce` i prosleđuje ga `next-themes` (inline skripta), zato su sve stranice dinamičke (ƒ).
  - Ostali headeri iz §6.5 idu kroz `next.config` `headers()`; HSTS samo u produkciji (lokalno je http). `poweredByHeader: false`.
  - `requireUser()` (stranice, layout, server akcije): nema sesije → `/login`, 2FA isključen → `/podesavanja/2fa` (`allowPendingTwoFactor` samo za tu stranicu). **Svaka stranica u `(app)` sama zove `requireUser()`**: layout se pri klijentskoj navigaciji ne renderuje ponovo, pa nije dovoljna zaštita. Dok 2FA nije uključen, layout ne prikazuje navigaciju.
  - Route handleri: `requireApiUser(request)` (401 bez sesije, 403 bez 2FA) i `assertSameOrigin(request)` (Origin obavezan; mora biti origin iz `BETTER_AUTH_URL` ili `x-forwarded-host`/`host` zahteva; `Sec-Fetch-Site` ne sme biti cross-site). Oba bacaju `HttpError`, a `httpErrorResponse(error)` pravi JSON odgovor.
  - Placeholder stranice `plan`, `lakat`, `istorija` (pored `danas`) postoje da navigacija ne vodi na 404; sadržaj dolazi u M3–M6.
- **Fajlovi:** `web/src/proxy.ts`, `web/src/lib/security/csp.ts`, `web/src/lib/security/same-origin.ts`, `web/src/lib/security/http-error.ts`, `web/src/lib/auth/require-user.ts`, `web/next.config.ts`, `web/src/app/layout.tsx`, `web/src/app/(app)/**`, `web/src/app/(auth)/**`.

## D28-ratelimit: limiteri, fail-open i lokalni Redis

- **Kontekst:** TECH §6.3. `@upstash/ratelimit` 2.2 piše Lua skripte sa `#!lua flags=allow-key-locking`, što razume samo Upstash; lokalni Redis 7 (i 8) ih odbija ("Unexpected flag in script shebang"), pa je limiter lokalno tiho propuštao sve.
- **Odluka:** `src/lib/ratelimit/index.ts` ima svih šest limitera (sliding window, prefiks `rl:<ime>`; Better Auth koristi `ba:`), `checkRateLimit`, `enforceRateLimit(name, key)` (baca `RateLimitError` = `HttpError` 429 + `Retry-After`) i `hashKey` (ključ bez sirove vrednosti cookie-ja). Greška ili timeout Redisa (3 s) → zahtev prolazi uz log (fail-open): lockout u bazi ostaje zaštita, a bez Redisa ionako ne rade sesije. Za lokalni Redis (`localhost`) `getRatelimitRedis()` uklanja shebang u `eval` (evalsha sa originalnim hešom vraća NOSCRIPT, limiter tada zove `eval`); Upstash u produkciji dobija neizmenjen klijent. `actions`, `sync`, `export` su spremni za server akcije i route handlere.
- **Fajlovi:** `web/src/lib/ratelimit/index.ts`, `web/src/lib/ratelimit/redis.ts`.

## D29-test: Vitest projekti, auth helperi i uživo provera

- **Kontekst:** D08 (integracioni fajlovi dele bazu); M1 "gotovo kada" traži živ tok.
- **Odluka:**
  - `vitest.config.ts` ima projekte `unit` i `integration` (`tests/integration/**`, `fileParallelism: false`).
  - `tests/helpers/totp.ts` je sopstvena RFC 6238 implementacija (bez nove zavisnosti, proverena RFC test vektorima). `tests/helpers/auth-flow.ts` (`AuthHttpClient`, `loginWithTwoFactor`) radi programsku prijavu nad pokrenutom aplikacijom (cookie jar, `Origin`, opciono `x-forwarded-for`), uključuje 2FA ako nije uključen i vraća TOTP tajnu.
  - `pnpm auth:verify-flow` (`scripts/verify-auth-flow.ts`) prolazi ceo M1 tok i brute-force i na kraju vraća čisto seed stanje (2FA isključen, bez sesija, lockout redova i `ba:*`/`rl:*` ključeva; audit redovi ostaju). Između prijava čeka 4 s zbog ugrađenog Better Auth limita (3 zahteva / 10 s na `/sign-in/*` i `/two-factor/*`), a pre brute-force dela briše `rl:*`, jer bi `login_user` (5 / 15 min) inače presekao pre lockout-a.
  - shadcn komponente dodate CLI-jem (`npx shadcn@latest add`, D01): input, label, card, field, input-otp, alert, separator, badge, sonner (zavisnosti `input-otp`, `sonner`).
- **Fajlovi:** `web/vitest.config.ts`, `web/tests/helpers/*`, `web/tests/integration/{lockout,audit,ratelimit}.test.ts`, `web/tests/security/*`, `web/scripts/verify-auth-flow.ts`, `web/package.json`, `web/src/components/ui/*`.

## D30-engine: mapiranje rasporeda i rešeni konflikti najtežeg hvata

- **Kontekst:** PRD F3.4 / Sistem 13.7 ne definišu tačno koji je dan "slot 1", šta je "dan pre slota 1" kad je slot 1 uvek posle odmora, šta kad je više od 2 dana za poslednji slot, ni šta sa najtežim hvatom na ne-pred-teškim slotovima. Šabloni (D23, D24) prijavljuju konflikte: Beast ned. 2–3 D12 (AZ ×MAX) i Dan 6 (AZ 40% kompleks) na slotu 3, Zimski Dan 4 (myo) na slotu 2.
- **Odluka:**
  - `slotOrder`: slot 1 = prvi upper dan (skeniranje od prvog dana kalendarske nedelje ciklusa) kome je prethodni dan `odmor`; rezervno prvi upper kome prethodni nije upper, pa prvi upper. Ostali upper slotovi i slotovi nogu idu ciklično od slota 1. Podrazumevani raspored: pon = slot 1, čet = 2, sub = 3; noge uto, pet.
  - **Pred-teški slot** = poslednji upper slot pre slota 1 ako je najviše 2 dana pre njega (`PRE_HEAVY_MAX_GAP`): doslovno "dan pre" je nemoguć kad je slot 1 posle odmora, a Sistem 13.7 subotu (uz nedelju odmora) naziva "samo 1 dan pre ponedeljka". Tamo važi plafon vuče 75% (korak 6, `capPct`; `plannedPct` ostaje iz šablona).
  - Prioritet: slotovi 1…k−1 fiksno, poslednji slot deli preostale dane **round robin** po `weekIndex` (2 dana = neparna/parna nedelja; 3 dana kod 2 upper slota = svaki treći put, nijedan dan ne nestaje trajno). Isto pravilo važi i za noge kad je slotova manje od dana (Letnji D2/D5 na 1 slot). Višak slotova (upper ili noge) = odmor (`restReason: "visak_slotova"`). `weekIndex` je kalendarski indeks (`plan_day.week_index`), pa lakat deload i ista nedelja šablona posle njega dobijaju različit naizmenični dan.
  - Izostavljeni dan: u `GeneratedWeek.omitted` (`{ templateDay, title, role, slot, weekday, reason: "izostavljeno zbog rasporeda" }`) i u `plan_day.notes` dana koji je dobio slot. Ne prebacuje se.
  - **Najteži hvat samo na slotu 1** (svi upper slotovi ≠ 1, ne samo pred-teški): AZ ×MAX (i svaki "× MAX") → 2 × 70%, lestvica do otkaza → 2 × 70% (superset ako ima više vežbi), myo → `top_backoff` 70/60/50% iste baze (natpis "Ravne serije 70/60/50% (umesto myo)", pauza myo bloka); top ≥ 80% Zs/Ps i AZ > 75% → 75% kroz `capPct`. Submaksimalni AZ (talas AZ 1, Beast Dan 6 AZ 40%) ostaje: F3.4 i sam ostavlja 2 × 70% AZ na pred-teškom slotu, pa "najteži hvat" za ovo pravilo znači blizu otkaza ili ≥ 80% (`isNearFailureBlock`), a ne svaki AZ (D23 `heavyGrip` ostaje oznaka šablona). Rezultat: Beast D12 na suboti = AZ 2 × 70% + plafon vuče 75%; Beast Dan 6 nepromenjen (AZ 40%); Zimski Dan 4 na četvrtku = Zs 70/60/50% bez plafona vuče (četvrtak nije pred-teški).
  - Lakat `elbowSlot3EmomOnly` (mehanizam, uključuje politika): ako je slot 3 naizmenični, bira se kandidat sa EMOM blokom (Letnji D6, Beast Dan 4, Zimski Dan 6); dan zadržava EMOM, ABS/HIIT i tekst, a ravne/superset/kompleks postaju EMOM 60s (runde = serije); bez ijednog EMOM-a slot je odmor (`restReason: "lakat_slot3"`, dan izostavljen). Interval ≥ 60s se proverava **posle** faktora pauze (`enforceMinEmom`).
  - Deload nedelje (3 upper + 1 noge) se mapiraju istim pravilima; "2 dana odmora pre testa" (Sistem 9.1) se ne nameće, odlučuje raspored.
  - `validateSchedule`: 2–4 upper, 1–2 noge; lakat: bez dva upper dana zaredom (korak 8, F).
- **Fajlovi:** `web/src/lib/engine/schedule.ts`, `web/tests/engine/schedule.test.ts`.

## D31-engine: ABS/HIIT biblioteka

- **Kontekst:** PRD F8 je dizajniran; podaci imaju samo "Video ABS n".
- **Odluka:**
  - ABS 1–6 (`ABS_LEVELS`): 4/5/5/5/6/6 vežbi, 2/2/2/3/3/3 kruga, 60s između krugova, fiksni brojevi; vežbe u visu (podizanje nogu u visu od nivoa 4, toes-to-bar u 6) uvek imaju zamenu bez visa. HIIT 1–3 (`HIIT_LEVELS`): 30/30 × 6, 40/20 × 8, 45/15 × 10 rundi; runda = jedan interval, vežbe se smenjuju (`meta.rotate`); burpi od nivoa 2.
  - Nivo (F8.3): `start + ⌊redni broj nedelje šablona / 2⌋`, start 1 u prvom ciklusu (`cycleOrdinal = 1`), 2 u svakom sledećem; ABS ≤ 6, HIIT ≤ 3. Nivo iz podataka (`meta.sourceLevel`) se ne koristi (PRD ima prednost nad Letnjim "nedeljno"). Lakat deload nedelja ima nivo iste nedelje šablona.
  - Deload: "lagano" = ABS 1, "pola" = HIIT 1 sa pola rundi (⌈6/2⌉ = 3).
  - Zimski ABS-HIIT (`combo`): HIIT nivo, posle svake HIIT vežbe jedna ABS vežba bez visa na isti interval; `circuits` i pauza ostaju u `meta`, opis u `text`.
  - Beast: ABS se vezuje za **slot** 1 i 2 (F8.2), ne za šablonski dan: kad slot 2 rotira, ABS ide i na Dan 4/6; na slotu 3+ se uklanja.
  - Lakat (F8.4) preko `elbowPhase`: L0–L2 bez visa (zamena iz biblioteke, `substitutedFrom` + napomena), L0–L1 burpi / burpi sa sklekom / polu-burpi → polu-burpi bez skleka. Važi samo za ABS/HIIT; burpi u šablonima (Beast EMOM) menja lakat politika kroz `substitute`.
  - Izlaz: `kind` abs/hiit, `sets` = krugovi/runde, stavke `reps` ili `durationSec` (baza null), `text` = opis nivoa, `meta.filled`, `meta.level`.
- **Fajlovi:** `web/src/lib/engine/abs-hiit.ts`, `web/tests/engine/abs-hiit.test.ts`.

## D32-engine: `generateCycle`, kalendar, `recomputeFrom` i lakat ulazna tačka

- **Kontekst:** TECH §4.4–4.5, DB §5.2–5.3, PRD F3, F7.10.
- **Odluka:**
  - Ulaz `CycleInput` (čist podatak): `goal`, `template?`, `elbowMode`, `startDate` (prvi dan test nedelje), `schedule`, `tests` (+ `previousMaxes?`; korak 1 `resolveMaxes` je u engine-u), `settings?` (rehab/prehab, podrazumevano DB default), `tolerated?`, `startPhases?`, `nextGoal?`, `cycleOrdinal`. Nedostajuće obavezne baze → `EngineError("missing_max")`.
  - Kalendar (`buildCalendar`, `cycleCalendar`): `weekIndex` 0 = test, pa uzastopne nedelje od `startDate` (početak ne mora biti ponedeljak; dani se mapiraju po danu u nedelji). Lakat deload ide pre nedelje šablona i kad je i > 0 i i % 3 = 0 (posle svake 3 trening nedelje, nikad posle poslednje): Letnji/Zimski +1, Beast +2 nedelje. Datumi: `calendar.ts` (čista aritmetika nad brojem dana, bez `Date` i vremenske zone).
  - `templateWeek`: nedelja šablona za trening i lakat deload, **1 / 2 za deload** (indeks deload šablona), null za test/retest; `templateDay` za test/retest = dan testa (1–7).
  - Bez AZ (`resolved.bezAZ`): `withoutAZ` i na trening i na deload nedelje; retest uvek testira AZ.
  - Retest: `nextGoal ?? goal` (PRD F3.3: "podrazumevano isti cilj"), burpi samo za izdržljivost; blokovi nose `meta.previous` (maxevi ciklusa).
  - Fiksne stavke (F3.5): `tekst` blok na kraju dana; rehab (`meta.fixed: "rehab"`, `when: "uvece"`, natpis "Uveče") na upper slotu 1 i 2, prehab (`meta.fixed: "prehab"`) na danima nogu sa treningom; samo trening, lakat deload i deload nedelje (ne test/retest).
  - `generateTestWeek(TestWeekInput)` vraća 7 dana test nedelje (normalna: dan i = i-ti dan od `startDate`; lakat: po danu u nedelji, faze `startPhases` ili L0/P0). `generateCycle` vraća dane od prvog dana posle test nedelje do kraja retesta.
  - `GeneratedPlan` je proširen: `endDate`, `trainingWeeks` (šablon, bez lakat deloada), `weeks: GeneratedWeek[]` (vrsta, datumi, izostavljeni dani).
  - `inputsHash` = SHA-256 kanonskog `{ kind: "cycle", engineVersion, input: { ...input, template } }`; preračun hešira i `fromDate` i `history` (nova `plan_version`); test nedelja `{ kind: "test_week", … }`.
  - `recomputeFrom(input, fromDate, history)` računa ceo ciklus sa istorijom faza i vraća dane `>= fromDate` (i nedelje koje se završavaju `>= fromDate`). Kalendar ne zavisi od faza, pa se indeks nedelje šablona nastavlja; bez istorije dani su identični `generateCycle`.
  - **Lakat ulazna tačka** (`elbow-policy.ts`): `ElbowPolicy { enabled, phasesFor(week, date), scheduleOptions(week, phases), transformDay(day, ctx), modifiers(ctx), minEmomIntervalSec(ctx) }`; fabrika `ElbowPolicyFactory(input, history)` kroz `GenerateOptions.elbowPolicyFactory` (nije deo heša), podrazumevano `defaultElbowPolicyFactory = basicElbowPolicy`: van lakta `NO_ELBOW_POLICY` (identitet); u laktu faze = početne + potvrđena istorija (`phasesAt`, **bez projekcije**), lakat deload = `min(faza, L1)` (F7.10, nikad teže od trenutne), ostalo identitet. Modifikatori politike se spajaju sa plafonom slota (`composeModifiers`: manji plafon, ulančani hook-ovi). U lakat režimu svi dani (i odmor, test, retest) nose `elbowPhase`/`dipsPhase`.
- **Fajlovi:** `web/src/lib/engine/generate.ts`, `web/src/lib/engine/elbow-policy.ts`, `web/src/lib/engine/calendar.ts`, `web/src/lib/engine/types.ts`, `web/src/lib/engine/index.ts`, `web/tests/engine/generate.test.ts`, `web/tests/engine/calendar.test.ts`, `web/tests/engine/fixtures/cycle.ts`.

## D33-infra: ESLint ignoriše `coverage/`

- **Odluka:** `coverage/**` je u `globalIgnores` (generisan HTML izveštaj Vitest-a davao je upozorenja).
- **Fajlovi:** `web/eslint.config.mjs`.

## D34-server: servisi ciklusa, upis plana i kontekst

- **Kontekst:** TECH §5, DB §5.1–5.4; servisi moraju raditi i nad test bazom, a "Danas" ne sme da računa.
- **Odluka:**
  - Servisi (`src/server/services/*`) su funkcije `(userId, …, ctx?: ServiceContext)`; `ctx` daje `db` (podrazumevano aplikaciona baza), `now`, `today` (Europe/Belgrade, `src/lib/format/date.ts` sa `@date-fns/tz`) i `meta` (IP/UA za audit). Greške za korisnika su `ServiceError` (`not_found`, `conflict`, `invalid`, `locked`, `engine`) sa porukom na srpskom; `EngineError` se prevodi (`runEngine`).
  - Mapiranje (`plan-mapper.ts`): UUID-ovi se prave u aplikaciji, pa se dani, blokovi i stavke upisuju sa po jednim višerednim INSERT-om (komadi od 1000 redova). Čitanje je jedan JOIN upit (DB §5.1) → `PlanDayView` (engine oblik + `id`, `status`, `completedAt`, `logs` po stavci); `toGeneratedDay` vraća čist engine oblik. Izmereno: generisanje + upis Letnjeg ciklusa ≈ 140 ms lokalno.
  - `cycle.inputs` = `{ cycleOrdinal, settings (rehab/prehab u trenutku kreiranja), startPhases?, tolerated?, previousMaxes?, nextGoal? }`; `buildCycleInput(cycle, test_result)` pravi isti `CycleInput` za zaključavanje, promenu sledećeg cilja i budući preračun. Testovi idu redom `TEST_CODES` (stabilan heš); izvedeni redovi se ne šalju, preneti idu kao `carried`.
  - `cycleOrdinal` = broj `zavrsen` ciklusa + 1 (prekinut ciklus ne podiže ABS/HIIT nivo). `previous_cycle_id` = poslednji zatvoren ciklus; lakat početne faze su njegove trenutne faze ako je bio lakat ciklus (F7.2), inače L0/P0. U lakat režimu u `inputs.previousMaxes` idu efektivni maxevi prethodnog ciklusa (Sistem 13.3). Tolerisani volumen iz čarobnjaka se upisuje i u `tolerated_volume`.
  - Datum početka ne sme biti pre danas. Raspored se proverava Zod-om (`scheduleSchemaFor`) i u servisu.
  - `lockMaxes` radi sve u jednoj transakciji sa `SELECT … FOR UPDATE` na ciklusu (i čitanje testova i generisanje), pa ne može da se preklopi sa izmenom rezultata. Zaključavanje odbija nedostajuće obavezne baze i rezultate ispod minimuma bez gume (F2.4), sa spiskom baza. Izvedeni maxevi (i lakat ⌈0.8 × stari⌉) se upisuju kao `izvedeno`, `raw_value = null`.
  - Rezultati: `pocetni` dok `maxes_locked_at` nije postavljen (status `testiranje`), `retest` samo dok je ciklus (posle lenjog prelaza) u statusu `retest`. `plan_day_id`/`tested_on` = test dan na kom je taj test u planu. U lakat režimu test koji se ne radi (AZ, Zs, …) se odbija.
- **Fajlovi:** `web/src/server/services/*`, `web/src/lib/format/date.ts`.

## D35-server: retest, sledeći cilj i lenji statusi

- **Kontekst:** PRD §3.1 ("retest je test nedelja sledećeg"), F3.3, DB §5.4; `plan_version_reason` nema vrednost za promenu cilja.
- **Odluka:**
  - `completeRetest`: novi ciklus ima `start_date` = prvi trening dan − 7 (virtuelna test nedelja = retest starog, bez upisanih dana), prvi trening dan je dan posle retesta ili danas ako je kasnije (ili zadat `startDate`). Preneti (`prenet`) su efektivni retest maxevi (ne izvedeni); baze koje retest nema ostaju iz starog ciklusa. Raspored je iz podešavanja (F11: važi za sledeći ciklus). Izvedeni retest maxevi se upisuju u stari ciklus (`retest`, `izvedeno`) radi istorije. Stari `zavrsen` i novi (`trening`, odmah generisan, `maxes_locked_at` postavljen) u jednoj transakciji; audit `maxevi_zakljucani` (stari) i `ciklus_kreiran` (novi). Traži bar jedan uneti retest rezultat.
  - `setNextGoal`: upisuje `inputs.nextGoal`; ako je plan već upisan, retest dani se računaju kroz `recomputeFrom(ulaz, prvi dan retesta, istorija faza)`, stari retest dani dobijaju `superseded_at`, a novi idu u **poslednju postojeću** `plan_version` (bez nove verzije, jer se menja samo retest, a enum razloga je samo za promenu faze). Posle početka retesta nije dozvoljeno.
  - Lenji prelazi (`syncCycleStatus`) se izvode pri svakom čitanju (`getToday`, `getWeek`, `getDay`, `getCycleOverview`, test pregled) iz prvog datuma `deload`/`retest` dana važeće verzije, uslovnim UPDATE-om i samo unapred. Lakat deload ne menja status.
  - `abandonCycle` → `prekinut` + `completed_at` (nema audit događaja u enum-u).
- **Fajlovi:** `web/src/server/services/cycle.ts`, `web/src/server/services/cycle-status.ts`.

## D36-server: server akcije, `/api/today` i validacija

- **Kontekst:** TECH §5, §6.6–6.7.
- **Odluka:**
  - Akcije (`src/server/actions/cycle.ts`, `tests.ts`) vraćaju `ActionResult` (`src/server/action-result.ts`: `{ ok: true, data }` ili `{ ok: false, error, fieldErrors? }`); `ServiceError` i `RateLimitError` postaju poruka, ostalo se baca. Posle izmene `revalidatePath("/", "layout")` (plan se vidi na više stranica), za rezultate testova `/test-nedelja` i `/danas`. `account.ts` je ostao nepromenjen.
  - Zod (`src/lib/validation/cycle.ts`): maxevi 0–500, oznaka gume ≤ 60 znakova (kratak tekst, ispod opšteg limita 2000), tolerisano 1–200 / 1–2000 i najviše 50 vežbi bez ponavljanja, datum `YYYY-MM-DD` koji postoji, lakat raspored bez upper dana zaredom. Katalog vežbi se uvozi iz `@/lib/engine/types` (bez celog engine-a u klijentskom bundle-u).
  - `GET /api/today`: `Origin` je obavezan samo za POST (TECH §6.6); GET odbija `Sec-Fetch-Site: cross-site` i strani `Origin` ako postoji. `requireApiUser`, limiter `actions` po korisniku, `Cache-Control: private, no-store`. Odgovor: `{ version: 1, generatedAt, timezone, today, tomorrow, cycle, days: { today, tomorrow }, nextTraining }` (dani su `PlanDayView` sa id-jevima i serijama, svi trenuci ISO stringovi).
  - Integracioni test obmotava sve funkcije `@/lib/engine` u `vi.fn` (prava implementacija) i proverava da `getToday` ne pozove nijednu; zato "Danas" (`today.ts`, `plan-mapper.ts`, `cycle-status.ts`) ne poziva nijednu engine funkciju.
- **Fajlovi:** `web/src/server/actions/{cycle,tests}.ts`, `web/src/server/action-result.ts`, `web/src/app/api/today/route.ts`, `web/src/lib/validation/cycle.ts`, `web/tests/integration/plan-services.test.ts`.

## D37-engine: lakat režim — tabele faza, projekcija, zabrane i zamene

- **Kontekst:** Sistem 13.2–13.7, PRD F7 (D5, D6), TECH §4.4; tabele imaju opsege ("65–70%", "20–30s", "85% → 100%"), ne kažu kako se P zamena uklapa u šeme i šta kad nema maxa P.
- **Odluka:**
  - `elbow/phases.ts`: L0–L4 tačno po 13.2 (V vuča/sklek/noge, plafon vuče i skleka, F vuča, faktor pauze, zabrane), P0–P4 po 13.6. **Opsezi rastu po nedelji u fazi** (prva vrednost u 1. nedelji, sledeća u 2., poslednja ostaje): L2 plafon vuče 65/70%, L3 70/75%, L4 85/90/95/100% (+5%/ned.; PRD F7.11: posle toga plafoni 100%), P0 zadržaj 20/30s, P1 10/20s, P2 negativi 3/4/5, P4 plafon propadanja 60/70/80%, pa plafon skleka po L pravilima. AZ zabranjen u L0–L3 i u L4 dok faza ne prođe (≥ 2 nedelje u L4); u lakat režimu AZ ionako nema maxa (D13). Zamene 13.5 važe u L0–L2; burpi → polu-burpi bez skleka u L0–L1 (F8.4) i u šablonima, ne samo u ABS/HIIT.
  - **Projekcija** (`elbow/projection.ts`): sidra = početne faze (pre svake potvrđene promene) + potvrđena istorija od `effectiveFrom`; svaka faza traje 2 **trening** nedelje (lakat deload, deload i retest se ne broje i zamrzavaju projekciju; nedelja koja je počela pre sidra se ne broji); bez skokova; posle L4/P4 faza ostaje, a broj nedelja u fazi raste. Lakat deload nedelja = `min(projekcija, L1)` (F7.10, nikad teže od trenutne), P faza se ne menja. Politika dobija `maxes`, `trainingStart` i `calendar` kroz nova **opciona** polja `ElbowPolicyInput`; potpisi `generateCycle` / `recomputeFrom` / `generateTestWeek` su nepromenjeni (`generate.ts` samo pravi kalendar pre politike).
  - **Zabrane** (`transformDay`): AZ otpada (`withoutAZBlock`); MAX i lestvica do otkaza → 2 × 70% (`deHeavyBlock`, L0–L3); myo → ravne 70/60/50% (L0–L2; u L3 myo ostaje jer ga 13.2 ne zabranjuje, plafon ga spušta); **top serija** (L0–L2 sve, L3 ≥ 90%) → prva serija postaje prvi back-off (isti broj serija, baza back-offa, `meta.elbowNoTop`); L0–L1 minimalna pauza u bloku sa vučom → "Do 60s" (pa × 1.5); EMOM < 60s u L0–L1 kroz `minEmomIntervalSec` (posle faktora pauze); L0–L2 slot 3 samo EMOM (`scheduleOptions`). F (≤ 3 dana vuče, nikad 2 zaredom) je već garantovan `validateSchedule` u lakat režimu (u 7 dana bez susednih upper dana stanu najviše 3), pa `transformDay` tu ništa ne menja; test to proverava kroz ceo ciklus.
  - **Zamene** (`elbow/substitutions.ts`) rade nad šablonskim danom, pre proširenja, jer vrh piramide/lestvice/JR i silazne serije moraju da se računaju od baze zamene (P0 bez maxa P). `ItemSpec` je proširen sa `substitutedFrom` (→ `GeneratedItem.substitutedFrom`) i `pctFactor` (množi % iz šablona, % grupe talasa, back-off serije i vrh silaznih; rezultat se zaokružuje na 2 decimale, `roundPct`, jer DB čuva `numeric(4,2)`, npr. 16% × 0.8 = 12.8% → 13%). Hook `substitute` (korak 10) ostaje, ali ga lakat politika ne koristi.
    - chin-up → neutralni, široki neutralni → neutralni (13.5 dozvoljava i australijski; neutralni čuva bazu i %), australijski chin-up → australijski zgib; zgib (porodica zgib) kad je Z < 8 bez upisane gume → napomena "sa gumom" (vežba i šema ostaju).
    - Skullcrusher u L0–L2 → incline sklek od S × 0.8 (13.5); u L3+ ide tok P, vraća se u P4.
    - Porodica propadanja u **samostalnim serijama** (ravne, tempo, top + back-off, silazne, myo čija je jedina stavka iz porodice): P0–P2 postaju ravne serije pred-vežbe faze (P0 zadržaj gore, P1 zadržaj na pola puta, P2 negativi), **isti broj serija**, pauza iz tabele 13.6 (60–90 / 90 / 120s). Ostale pred-vežbe faze (ekstenzija tricepsa sa gumom u P0, zadržaj gore u P1) su u napomeni stavke, ne novi blok (struktura dana ostaje).
    - Porodica propadanja **u kombinacijama i šemama** (superset, kompleks, EMOM, talas, piramide, lestvice, JR/ladder): P0 uski incline sklek, P1–P2 uski sklek, "isti % iz plana od S × 0.8" (negativi P2 nemaju formulu za šeme, zato P2 nastavlja uski sklek iz P1); P3 propadanje sa gumom od P_guma, plafon 50%, pauza samostalnog bloka × 1.25; P4 propadanje (plafon 60 → 70 → 80%), a bench dips i propadanje na šipci → propadanje dok P4 nije stabilan 2 nedelje. Vrh koji se računa od prve stavke prati njenu zamenu (baza S, % × 0.8).
    - **Bez maxa** (P u P4, P_guma u P3, P u P0–P2): zamena od S × 0.8 sa napomenom "nema maxa …", nikad `missing_max` (PRD F2.6).
    - Napomena stavke: "umesto propadanja: P1 zadržaj na pola puta (propadanje)" (genitiv za porodicu propadanja i zamene 13.5).
  - `defaultElbowPolicyFactory` je sada `elbowPolicyFactory` iz `elbow/policy.ts` (D32 je imao `basicElbowPolicy`). `basicElbowPolicy` ostaje; stari testovi koji proveravaju osnovnu politiku je koriste eksplicitno.
- **Razlog:** verno tabelama 13.2/13.6 i PRD F7; zamena pre proširenja čuva F3 PK (⌈p × MAX⌉ i 2 decimale) i za šeme.
- **Fajlovi:** `web/src/lib/engine/elbow/{phases,projection,substitutions,policy,index}.ts`, `web/src/lib/engine/elbow-policy.ts`, `web/src/lib/engine/generate.ts`, `web/src/lib/engine/blocks.ts`, `web/src/lib/engine/types.ts`, `web/src/lib/engine/formula.ts`, `web/src/lib/engine/index.ts`, `web/tests/engine/elbow.test.ts`, `web/tests/engine/generate.test.ts`.

## D38-engine: primena V/I/pauza, tolerisano i rast ≤ 15% nedeljno

- **Kontekst:** Sistem 13.3, PRD F7.3–F7.4; V je po obrascu, a blok može da meša obrasce; "rast ≤ 15%" traži stanje između nedelja, a preračun mora da ostavi ranije dane identičnim.
- **Odluka:**
  - Serije `min(s, max(2, round(s × V)))` (nikad više od plana: 1 serija ostaje 1); vrh × √V; EMOM runde × V, interval × faktor pauze. **V bloka = najmanji V njegovih stavki** (vuča, sklek varijante, noge); porodica propadanja, pred-vežbe i njihove zamene (`substitutedFrom` iz porodice) ne ulaze (tok P: "struktura ostaje"); core/ABS/HIIT, active rest, tekst i test nemaju V.
  - Plafon: vuča → plafon vuče faze; ostali potisak → plafon skleka; porodica propadanja → P4 rampa (min sa plafonom skleka); propadanje sa gumom → 50%. Faktor pauze L faze važi za blokove sa vučom ili potiskom (13.2 "pauze", 14 "po obrascu"; noge i core 1); blok samo iz P toka ima faktor P faze (P3 × 1.25).
  - **Tolerisano po seriji** (F7.4) ide kroz plafon (korak 6): ako plafon spusti seriju ispod `min(tolerisano, plan)`, procenat se vraća na najmanji sa 2 decimale koji to daje (`floorPct`), nikad iznad plana. Samo za blokove sa serijama (ravne, tempo, superset, kompleks, EMOM, top, talas, kružni), ne za stepenike piramida. Plafon pred-teškog slota (75%) i dalje pobeđuje.
  - **Tolerisano ukupno po treningu:** V blokova sa tom vežbom se podiže dok ukupno ne dostigne `min(tolerisano, ukupno u punom planu dana)`; najviše do V = 1 (ne prelazi normalan plan, plafon se ne dira).
  - **Rast ≤ 15%:** po vežbi (vuča i sklek varijante van P toka), u odnosu na **isti slot (uloga + redni broj) poslednje trening nedelje**; važi za trening i lakat deload nedelje, a referencu postavljaju samo trening nedelje. Prekoračenje spušta V blokova sa tom vežbom (najniže `MIN_VOLUME_FACTOR` = 0.25; ispod toga se ne seče, min. 2 serije ionako ostaju). Vežba koje nije bilo u istom slotu nema referencu. Tolerisano pobeđuje ograničenje rasta (13.2: polazni volumen nikad manji od bezbolnog, odatle +10–15%).
  - **Stanje i determinizam:** politika (nova za svako generisanje) pamti volumen po slotu. `ElbowPolicy` ima novi opcioni `expandDay(ctx, specs, expand)`, a `generate.ts` daje `DayExpander` (proširenje dana sa modifikatorima po bloku, plafonom slota, ABS/HIIT i min EMOM-om). `generateCycle` već računa dane hronološki, pa je stanje uzročno: dan zavisi samo od ranijih dana, i `recomputeFrom` daje identične dane pre `effectiveFrom` (i kad je promena usred nedelje). Mera volumena je zbir ponavljanja (JR/ladder × serije; vremenske stavke 0). Blok nosi `meta.elbowVolume = { factor, nominal, limitedBy? }` (`rast` / `tolerisano`).
- **Razlog:** "isti dan prošle nedelje" je prirodno poređenje za korisnika; u L0–L2 su slotovi stabilni (slot 3 je uvek EMOM dan), pa je to i nedeljni zbir. Dnevno i uzročno računanje čuva determinizam i preračun bez gledanja unapred.
- **Fajlovi:** `web/src/lib/engine/elbow/modifiers.ts`, `web/src/lib/engine/elbow/policy.ts`, `web/src/lib/engine/elbow-policy.ts`, `web/src/lib/engine/generate.ts`.

## D39-engine: pravilo bola (`proposePhase`)

- **Kontekst:** Sistem 13.4 / 13.6, PRD F7.7–F7.8, TECH §4.6; `pain_log` ima samo moment `tokom`/`sutradan` i skor 0–10, bez "pre treninga" i bez "do podne / ceo dan".
- **Odluka:**
  - Ulaz: `PainLogEntry { id, planDayId, date (dan treninga), moment, arm, side, score, exerciseCode? }`, istorija potvrđenih faza, `today`, `{ startDate, startPhases? }`. Izlaz `PhaseProposal { kind, from, to, decision, evidence: id[], worst, windowStart, trainings, reason }`; `proposePhase` vraća 0–2 predloga (L i P nezavisno), `proposePhaseFor(kind, …)` jedan ili null.
  - Prozor: od poslednje potvrđene promene te vrste sa `effectiveFrom ≤ today` (inače `startDate`) do `today`; `from` je potvrđena faza (ne projektovana).
  - Po treningu: T = max skor `tokom`, S = max skor `sutradan` preko obe ruke i obe strane (gori lakat, gora strana).
  - **Modelovanje:** "isto ili bolje nego pre" = S ≤ T; "malo gore, prođe do podne" = S − T ∈ {1, 2}; "gore ceo dan" = S − T ≥ 3. Trening je **nazad** ako je T > 5, S > 5 ili S ≥ T + 3; **ponovi** ako je T ili S 4–5 ili S > T; inače **napred**. Bez `tokom` odlučuje S.
  - Odluka po najgorem treningu (težina odluke, pa najveći skor, pa kasniji datum). Napred i ponovi tek posle ≥ 14 dana i unosa za ≥ 3 treninga. **Odstupanje:** nazad se predlaže odmah, bez minimalnog trajanja (Sistem 13.4 vezuje min. trajanje samo za "napred", 13.6: "ako bol skoči preko 5/10, vraćaš se"; bezbednost ima prednost nad čekanjem 2 nedelje).
  - Cilj: napred = sledeća faza (iz L4/P4 nema predloga; F7.11 plan ionako ide na 100%); ponovi = ista faza (potvrda resetuje prozor i projekciju); nazad: L jednu nazad, najniže L0 ("ili L0" = donja granica); P jednu nazad (P1 → P0 je dozvoljeno, iz P2–P4 nikad direktno na P0). Iz L0/P0 nazad = ostaje, predlog se ipak vraća sa obrazloženjem.
  - Unos sa vežbom iz porodice propadanja ili pred-vežbe važi samo za P, sa drugom vežbom samo za L, bez vežbe za obe.
  - Dokaz: za napred svi unosi u prozoru, za ponovi/nazad unosi treninga sa tom odlukom (sortirani id-jevi). Obrazloženje na srpskom, npr. "L faza, nazad: L2 → L1. Najgori trening 30. 11. 2026.: tokom 7/10, sutradan 7/10 (bol preko 5/10). Prozor od …".
- **Fajlovi:** `web/src/lib/engine/elbow/pain-rule.ts`, `web/tests/engine/elbow.test.ts`.

## D40-ui: notacija plana i formula (F4.4, F4.5)

- **Kontekst:** PRD F4.5 daje primere, ali ne i pravila za sve oblike šema i pauza; formula (F4.4) mora da se vidi bez ponovnog računanja.
- **Odluka:**
  - `src/lib/format/notation.ts` samo formatira sačuvane brojeve (bez generatora): uvozi iz engine-a jedino podatke (`EXERCISES`, `TEST_DEFS`, `DERIVATIONS`). Nazivi za UI (cilj, vrsta nedelje, dani rasporeda…) su u `labels.ts` (samo tipovi engine-a), da klijentske komponente ne vuku engine u bundle.
  - Šema: do 5 brojeva ili nepravilna → `46 / 36 / 32 / 30`; aritmetička od 6+ → `1…17`, `15…1`, `2…34 (po 2)`; puna piramida → `1…14…1` (`(vrh 2×)` za ponovljen vrh); sve iste → `3 × 31`; talas (ponavljanja grupa) → `5 × 12 · 4 × 18 · …`. JR/ladder (broj serija ≠ dužina šeme) → `4 × (1…6)`; myo dobija rep iz `meta.myoTail` (`+3+2`).
  - Doziranje: ravne/tempo/top `5 × 27`, po nozi `/n`, vreme `4 × 60s`, MAX `2 × MAX (11)`. Za superset, kompleks, kružni, EMOM, ABS/HIIT i talas broj krugova je u zaglavlju bloka (natpis + bedž "6 krugova"), stavka nosi samo ponavljanja.
  - Pauza: `300s`, opseg `120–150s` (`meta.restMaxSec`), `meta.restNote` ima prednost, `Do 90s`, `min`, `EMOM 40s × 15` / `EMOM 60s, 2 kruga` (rotacija), `5s po pon.` + "Posle talasa: …" iz `groupRestSec`, HIIT `30s rad / 30s odmor`.
  - Formula: `⌈60% × Z 45⌉ = 27`; po seriji iz `meta.setFormulas` (uzastopne iste spojene: "Serije 1–5: …"); vrh piramide `⌈40% × N 35⌉ + 1 = 15`; JR `Zbir 1…6 ≤ ⌈60% × P 40⌉ = 24`; po volumenu "ukupno ≈ …"; silazne "Odozdo: … svaka serija +2"; plafon "Plan 80%, plafon 75%"; fiksne stavke "Fiksno (ne računa se iz maxa)". Rezultat je uvek broj iz plana (ništa se ne preračunava).
  - Zamena: engine piše napomenu `<kod> umesto …`; UI uklanja kod i prikazuje "Umesto propadanja: P1 …". Napomene dana (`plan_day.notes`) se dele po rečenicama ("Izostavljeno zbog rasporeda: …").
  - Datumi: `formatIsoDate` (`sr-Latn`, ISO dan se formatira u UTC, jer je već dan u Europe/Belgrade).
- **Fajlovi:** `web/src/lib/format/{notation,labels,date}.ts`, `web/tests/format/notation.test.ts`.

## D41-ui: komponente plana i podaci za prikaz

- **Kontekst:** TECH §3 (`DayView`, `BlockCard`, `ItemRow`, `FormulaPopover`), F4 PK ("bez računanja"), M4 dodaje čekiranje serija.
- **Odluka:**
  - `DayView` → `BlockCard` → `ItemRow` su serverske komponente bez I/O (mogu i u klijentskom stablu za offline M6); jedino je `FormulaPopover` klijentska (Base UI popover). Ceo red stavke je dugme (≥ 44px) koje otvara formulu; linije formule se prave na serveru.
  - Mesto za M4: `renderSetControls(item, block)` (DayView/BlockCard) i `renderSetControls(item)` (ItemRow) se renderuje ispod reda; `showTimer` daje neaktivno dugme "Tajmer (pauza)" po bloku.
  - Izvedeni maxevi u formuli: `getCycleMaxes` čita `test_result` (posle zaključavanja izvedeni imaju red `izvedeno`), pa popover piše npr. "Zs = 51 · izveden: ⌈110% × Z⌉", a red dobija bedž "Zs izveden". Engine se ne poziva.
  - `CycleSummary.nextGoal` (iz `cycle.inputs`, direktno, bez `parseCycleInputs`/engine-a) za izbor sledećeg cilja na Danas; dodatno polje u `/api/today` je kompatibilno.
  - `view.ts`: `getCycleMaxes`, `getWizardDefaults` (raspored iz podešavanja ili default, sačuvani tolerisani volumen, aktivan ciklus, početne faze F7.2 kao u `createCycle`), `getActiveCycleSummary`.
  - Oznake: status dana (planiran/delimično/završen/preskočen), vrsta nedelje, L/P faza, natpisi iz `meta` (lakat volumen, podignut EMOM interval, bez top serije, najteži hvat spušten). Tekst blokovi (rehab "Uveče", prehab, mobilnost) su posebne kartice; test blok prikazuje uputstvo i prethodni max.
  - shadcn: dodati `popover`, `alert-dialog`, `progress` (CLI, D01).
- **Fajlovi:** `web/src/components/plan/*`, `web/src/server/services/{view,today,index}.ts`, `web/src/components/ui/{popover,alert-dialog,progress}.tsx`.

## D42-ui: čarobnjak, test nedelja, Danas i plan

- **Kontekst:** PRD §5, F2, F3.3, F4.1–F4.3, F7.1–F7.4.
- **Odluka:**
  - Čarobnjak (`/novi-ciklus`) je jedna klijentska komponenta sa koracima cilj → lakat → (tolerisano) → raspored → datum; izbor je nativnim radio dugmićima (pristupačno, bez dodatne zavisnosti). Raspored se proverava odmah istom Zod šemom (`scheduleSchemaFor`), a server proverava ponovo. Tolerisani volumen: sačuvane vrednosti + predlog zgib, australijski, sklek; prazni redovi se ne šalju; lista vežbi = vuča i sklek varijante u ponavljanjima (bez pred-vežbi). Medicinska napomena (`components/elbow/medical-note.tsx`) se prikazuje pri uključivanju lakta (i u formi za sledeći ciklus). Aktivan ciklus → poruka i link (test nedelja ili Danas).
  - Test nedelja (`/test-nedelja`) i retest dele `TestWeekPanel` (dani iz sačuvanog plana, unos po testu, guma, pregled efektivnih maxeva iz `getTestOverview` sa oznakom izvedenih). Dugme "Zaključaj maxeve" je neaktivno dok fale obavezne baze ili guma (server i dalje proverava). Posle zaključavanja stranica prikazuje maxeve ciklusa samo za čitanje. Beep: samo ručni unos + napomena (tajmer M4).
  - Retest: unos i "Zaključaj nove maxeve" (izbor cilja i lakat režima) su i na Danas i na `/test-nedelja`. Izbor sledećeg cilja (`setNextGoalAction`) je kartica na Danas dok je status `deload` ("kraj deloada" = ceo deload, jer se posle početka retesta ne može menjati).
  - Danas: nema ciklusa → CTA; `testiranje` → CTA na test nedelju (+ današnji test dan); dan odmora → "Odmor" + sledeći trening; pre početka ciklusa → datum početka + sledeći trening; sutrašnji trening kao link.
  - Plan: URL nedelje je **1-based** (`/plan/1` = test nedelja, kao numeracija Sistema), u bazi `week_index` od 0. Pregled ciklusa prikazuje i nedelje pre generisanja (iz kalendara) bez linka, napredak iz statusa dana i broj izostavljenih dana. Nedelja prikazuje 7 dana sa statusom, L/P fazom, sadržajem (vežbe redom) i napomenama; dan ima navigaciju prethodni/sledeći unutar ciklusa.
- **Fajlovi:** `web/src/app/(app)/{novi-ciklus,test-nedelja,danas,plan}/**`, `web/src/components/{tests,cycle,elbow}/*`.

## D43-ui: uživo provera M3 preko HTTP-a

- **Kontekst:** provera u ugrađenom pretraživaču traži sesiju u pretraživaču, a prenos sesije (cookie) iz programske prijave je blokiran kao rukovanje kredencijalima; lozinka se ne kuca u UI (CLAUDE.md).
- **Odluka:** tok je proveren skriptom nad `pnpm dev`: programska prijava (`tests/helpers/auth-flow.ts`), pravi server action pozivi (id iz klijentskih chunk-ova, `Next-Action` header, isti put kao UI: `requireUser` → Zod → limiter → servis) i provera HTML-a svih stranica. Vizuelna provera na 375px i konzola (CSP) u pretraživaču nisu urađene; ostaju za proveru sa korisnikovom sesijom (ili Playwright smoke u M6).
- **Fajlovi:** nema (privremene skripte su obrisane).

## D44-server: broj serija po stavci i automatski status dana (F5.2–F5.3)

- **Kontekst:** `set_log` je po `(plan_item, set_index)`, a F5.3 traži da se stepenici piramida/lestvica i krugovi EMOM-a čekiraju kao serije; PRD ne kaže šta je "serija" za JR/ladder, HIIT, ABS, tekst i test blokove.
- **Odluka:** jedna čista funkcija za server i UI (`src/lib/plan/set-count.ts`: `itemSetCount`, `setTarget`, `blockSetCount`, `daySetCount`, `autoDayStatus`):
  - stavka sa šemom (`reps_scheme`: piramide, lestvice, silazne, top + back-off, myo, talas, active rest) → dužina šeme, `set_index` = stepenik; cilj = `šema[set_index]`;
  - JR/ladder → `plan_block.sets × dužina šeme` (`set_index` = lestvica × dužina + stepenik, cilj `šema[i mod dužina]`);
  - HIIT (`meta.rotate`) → `sets` su intervali koji se smenjuju po vežbama (× `meta.circuits`), stavka i dobija intervale i, i + n…; zbir po bloku = broj intervala;
  - sve ostalo (ravne, tempo, superset, kompleks, kružni, EMOM, ABS, fiksna stavka talasa) → `plan_block.sets` po stavci (EMOM ukupno runde × stavke; EMOM sa rotacijom u deloadu ima `sets` = krugovi, isto pravilo);
  - `tekst` (rehab/prehab, mobilnost) i `test` nemaju stavki i ne ulaze u status (rezultat testa je u `test_result`); dan bez serija (odmor, test, samo tekst) ne menja status automatski.
  - Status: 0 čekiranih → `planiran`, deo → `delimicno`, sve → `zavrsen` (+ `completed_at`, briše se kad dan izađe iz `zavrsen`). Broje se samo `done = true` serije u opsegu plana. `preskocen` (ručno, `setDaySkipped`) ostaje dok nema čekirane serije; čekirana serija na preskočenom danu ga vraća u automatski status (trening se ipak desio); `skipped = false` vraća automatski status. Dan odmora se ne preskače. Serije ostaju i kad je dan preskočen.
- **Razlog:** jedno pravilo za broj kvadratića u UI-ju, `target_reps`, status, napredak i istoriju; ništa se ne računa iz maxeva (TECH §6.7).
- **Fajlovi:** `web/src/lib/plan/set-count.ts`, `web/src/server/services/sets.ts`, `web/tests/plan/set-count.test.ts`.

## D45-server: upsert serija i bola (LWW, idempotencija, vlasništvo)

- **Kontekst:** DB §3.6/§3.7 i TECH §7 daju upsert po prirodnom ključu, ali ne kažu šta sa ponovljenim ili zloupotrebljenim `client_id`, satom uređaja i zatvorenim ciklusom.
- **Odluka:**
  - Upis: `INSERT … ON CONFLICT (prirodni ključ) DO UPDATE SET …, client_id = excluded.client_id WHERE excluded.client_updated_at > <tabela>.client_updated_at RETURNING *`. Prazan `RETURNING` → `zastarelo` (vraća se noviji red sa servera). Red uvek nosi `client_id` poslednjeg pobedničkog upisa.
  - Isti `client_id` za isti prirodni ključ → `prihvaceno` bez upisa (idempotentno: isti zahtev, isti odgovor); isti `client_id` za drugu seriju/unos → `conflict` (u sync-u `odbijeno`), i kad ga uhvati unique indeks u trci. Stari `client_id` poslat posle novijeg unosa → `zastarelo`.
  - `client_updated_at` iz budućnosti (pogrešan sat) se svodi na `now` servera, da jedan uređaj ne bi zauvek pobeđivao.
  - Vlasništvo: jedan upit `plan_item → plan_block → plan_day → cycle.user_id` (bol: `plan_day → cycle`) uz `superseded_at IS NULL` i `SELECT … FOR UPDATE OF plan_day` (serijalizuje status dana i preklapanje sa `confirmPhase`, koji zaključava iste dane; posle potvrde upis na zamenjen dan dobija `not_found`). Tuđ id = `not_found` (ne otkriva postojanje). Zatvoren ciklus (`zavrsen`/`prekinut`) = `locked` (F10: samo za čitanje).
  - Serije: `target_reps` iz plana (`setTarget`), `set_index` van opsega plana = `not_found`; vremenska stavka prima samo `actual_duration_sec`, ostale samo `actual_reps` (`null` = cilj).
  - Bol: samo lakat ciklus, ne dan odmora; `tokom` od dana treninga, `sutradan` od narednog dana (budući trening se odbija); `logged_at` = trenutak prvog unosa (izmena ga ne menja); `exercise_code` iz kataloga. Posle bol unosa akcija i sync osvežavaju predloge faza.
- **Fajlovi:** `web/src/server/services/{sets,pain}.ts`, `web/src/lib/validation/{sets,pain}.ts`.

## D46-server: predlozi faza, potvrda i preračun (F7.8–F7.9, DB §5.2)

- **Kontekst:** `proposePhase` vraća predloge bez stanja; DB dozvoljava jedan otvoren predlog po vrsti; DB §5.2 korak 2 ne pokriva trening unapred ni dan sa bolom bez serija; F7.4 kaže da se tolerisani volumen primenjuje na sledeće preračunavanje.
- **Odluka:**
  - `refreshPhaseProposals` (transakcija, `FOR UPDATE` na ciklusu): ulaz su svi `pain_log` ciklusa sa datumom `plan_day` (i zamenjenih dana), istorija potvrđenih faza, `start_date` ciklusa i početne faze. Otvoren predlog se ažurira kad se odluka/faze/dokaz promene (isti red), a **briše** kad pravilo više ništa ne predlaže (nije bio odluka). Predlog identičan (odluka, faze, isti id-jevi dokaza) poslednjem odbačenom ili potvrđenom iste vrste se ne pravi ponovo; nov unos bola menja dokaz i vraća predlog. `evidence` = `{ painLogIds, worst, windowStart, trainings, reason }`.
  - `ponovi` (i "nazad" iz L0/P0, `to = from`) **se upisuje** kao predlog: potvrda pravi novo sidro iste faze od `effective_from`, što resetuje projekciju (inače bi plan posle 2 trening nedelje sam prešao u sledeću fazu).
  - `getElbowState` za aktivan ciklus prvo osvežava predloge (predlog zavisi i od datuma: ≥ 14 dana), pa `/lakat` i baner na "Danas" samo čitaju. Vraća trenutne faze (DB §3.7), projektovane faze danas (`projectPhases`), otvorene predloge, `projectionTable` po nedeljama kalendara i istoriju odluka.
  - `confirmPhase`: sve u jednoj transakciji, `FOR UPDATE` na ciklusu, odluci i važećim danima `>= danas`. `$from` (`recomputeFromDate`) = najraniji važeći dan `>= danas` sa `status = 'planiran'`, bez `set_log` **i bez `pain_log`**, i **posle poslednjeg već započetog dana** `>= danas` (ako je korisnik trenirao unapred ili preskočio dan, ti dani se ne zamenjuju; ništa sa serijama ili bolom nikad ne dobija `superseded_at`). Nema takvog dana → `invalid`. Potvrda traži zaključane maxeve (plan postoji).
  - Ulaz preračuna: `buildCycleInput` + trenutni tolerisani volumen iz `tolerated_volume`, koji se upisuje i u `cycle.inputs.tolerated` (F7.4/F11: "primenjuje se na sledeće preračunavanje"). Engine računa ceo ciklus sa novim tolerisanim, ali se upisuju samo dani `>= $from`; raniji dani ostaju iz stare verzije.
  - Nova `plan_version` = max + 1 (`promena_faze`, `phase_decision_id`, `from_date = $from`), `cycle.end_date` iz rezultata, audit `faza_potvrdjena` preko `auditOrThrow(tx)` (deo transakcije). Odbacivanje: `dismissed_at`, plan ostaje.
- **Fajlovi:** `web/src/server/services/elbow.ts`, `web/tests/integration/elbow-services.test.ts`.

## D47-server: napredak, podsetnik za bol, istorija i podešavanja

- **Kontekst:** PRD F5.4, F7.7, F10, F11 ne definišu meru volumena, prozor podsetnika ni da li "završeni ciklusi" uključuju prekinute.
- **Odluka:**
  - Napredak (`getProgress`): volumen = ponavljanja po obrascu iz kataloga (vuča/potisak/noge; core, ABS/HIIT i burpi se ne prikazuju), po `week_index`; plan = zbir ciljeva svih serija važećeg plana (i preskočenih dana), stvarno = čekirane serije (`actual_reps`, inače `target_reps`). Vremenske stavke nemaju ponavljanja (ulaze samo u broj serija). "/n" se broji kako je zapisano.
  - Podsetnik (`getPainReminders`): aktivan lakat ciklus, važeći dani danas i 2 dana unazad, odrađeni (`delimicno`/`zavrsen`), bez unosa `tokom` ili (od sledećeg dana) `sutradan` (bilo koja ruka/strana). Neodrađeni i preskočeni dani se ne traže.
  - Istorija (`listCycleHistory`): zatvoreni ciklusi (`zavrsen` **i** `prekinut`, status je u sažetku), najnoviji prvi; maxevi pre (`pocetni`) / posle (`retest`) efektivni, razlika i % (1 decimala, null bez obe vrednosti ili kad je pre 0); procenat odrađenih serija po D44. Ciklus samo za čitanje: `getHistoryCycle` + postojeći `getCycleOverview`/`getWeek`/`getDay` sa `cycleId`; upis u zatvoren ciklus servisi odbijaju. Verzije plana: `listPlanVersions` (odluka, broj važećih dana, zamenjeni dani) i `getPlanVersionDays` (svi dani verzije sa blokovima, i zamenjeni).
  - Podešavanja: `getSettings` pravi red sa podrazumevanim vrednostima ako ne postoji; `updateSettings` je delimičan (samo poslata polja); raspored se proverava osnovnom šemom (2–4 upper, 1–2 noge), a lakat pravilo tek pri kreiranju lakat ciklusa (režim sledećeg ciklusa nije poznat). Rehab/prehab tekst 1–200 znakova (natpis, ne beleška). Tolerisani volumen: upsert po `(user_id, exercise_code)`, kod iz kataloga, bar jedno polje, beleška ≤ 2000; brisanje po vežbi.
- **Fajlovi:** `web/src/server/services/{sets,pain,history,settings}.ts`, `web/src/lib/validation/{settings,history}.ts`.

## D48-server: `/api/sync`, `/api/export`, retencija i server akcije

- **Kontekst:** TECH §5–§7, DB §7; nisu dati oblik zahteva/odgovora sync-a, ograničenja ni zaštita cron rute.
- **Odluka:**
  - `POST /api/sync`: `assertSameOrigin` → `requireApiUser` → limiter `sync` → telo najviše 512 KB (po `Content-Length` i tokom čitanja, 413), `Content-Type: application/json` (415), omotač `{ items: [...] }` sa najviše 200 stavki (400). Stavka `{ type: "set_log" | "pain_log", clientId, clientUpdatedAt (ISO sa zonom), payload }`; `payload` je isti kao ulaz akcije bez `clientId`/`clientUpdatedAt`. Svaka stavka se validira i upisuje posebno (svoja transakcija). Odgovor `{ version: 1, results: [{ clientId, type, status: "prihvaceno" | "zastarelo" | "odbijeno", error?, setLog?, day?, painLog? }] }` istim redom; `clientId` se vraća kako je poslat (i neispravan), da ga klijent nađe u outboxu. Klijent u sva tri slučaja briše stavku; neočekivana greška (baza) je 500 za ceo zahtev i klijent ponavlja (idempotentno). Posle prihvaćenih bol unosa osvežavaju se predlozi (greška tu ne obara sync).
  - `GET /api/export`: `assertNotCrossSite` (izdvojen u `same-origin.ts`; `/api/today` zadržava svoju lokalnu kopiju), `requireApiUser`, limiter `export`, audit `izvoz`, `Content-Disposition: attachment; filename="trening-izvoz-<dan>.json"`, `no-store`. Sadržaj: korisnik (id, username, ime, 2FA uključen, datum; bez placeholder email-a), podešavanja, tolerisani volumen, ciklusi sa testovima, verzijama, odlukama, bol logom i svim danima (i zamenjenim) → blokovi → stavke → serije, i audit log korisnika. Ne čitaju se `account`, `two_factor`, `session`, `verification`, `login_lockout`.
  - Retencija (`runRetention`): `audit_log.created_at < now − 12 meseci`; `login_lockout` gde je `coalesce(last_failed_at, updated_at) < now − 30 dana` i nema aktivnog zaključavanja. `GET /api/cron/retention` traži `Authorization: Bearer <CRON_SECRET>` (poređenje SHA-256 heševa u konstantnom vremenu, `src/lib/security/cron.ts`); bez tajne ili sa kraćom od 16 znakova ruta vraća 503. `web/vercel.json` zakazuje rutu mesečno (1. u mesecu u 03:00 UTC). `CRON_SECRET` je u `.env.example` (ime) i `.env.local` (lokalna nasumična vrednost).
  - Akcije (`src/server/actions/{sets,pain,elbow,settings,history}.ts`): `requireUser` → Zod → `enforceRateLimit("actions")` → servis → `revalidatePath` (izmena plana/statusa i preračun: ceo layout; bol i predlozi: `/danas`, `/lakat`; podešavanja: `/podesavanja`, `/novi-ciklus`, `/lakat`). `upsertPainLogAction` vraća i otvorene predloge. Čitanja za klijentske komponente: `getProgressAction`, `getHistoryCycleAction`, `getPlanVersionDaysAction` (bez revalidacije). Rute su uživo proverene bez sesije (403 bez `Origin`, 401 bez sesije, cron 401/200); autentifikovan sync/izvoz je pokriven integracionim testovima servisa.
- **Fajlovi:** `web/src/app/api/{sync,export,cron/retention}/route.ts`, `web/src/server/services/{sync,export,retention}.ts`, `web/src/server/actions/*`, `web/src/lib/security/{body,cron,same-origin}.ts`, `web/src/lib/validation/sync.ts`, `web/vercel.json`, `web/.env.example`, `web/tests/integration/execution-services.test.ts`.

## D49-ui: klijentski sloj za upis (`recordSet`, `recordPain`)

- **Kontekst:** TECH §7 traži outbox (M6), a M4 UI već mora da upisuje; komponente ne smeju da zavise od toga da li upis ide direktno ili kroz IndexedDB.
- **Odluka:** `src/lib/offline/record.ts` je jedini ulaz UI-ja za izvršenje. `recordSet({ planItemId, setIndex, actualReps?, actualDurationSec?, done }, targetReps?)` i `recordPain({ planDayId, moment, arm, side, score, exerciseCode?, note? })` prave `clientId` (`crypto.randomUUID`) i `clientUpdatedAt` (monotono: dva upisa u istoj ms dobijaju +1 ms, da LWW ne bi izjednačio brze dodire) i vraćaju `{ optimistic, result }`: `optimistic` je red za trenutni prikaz, `result` je `Promise<{ state: "saved", data } | { state: "queued" } | { state: "error", error }>`. M4 zove `upsertSetLogAction` / `upsertPainLogAction`; mrežna greška je `error` sa porukom (M6 je pretvara u `queued` i outbox). `setDaySkippedAction` nije deo outboxa (TECH §7 navodi samo `set_log` i `pain_log`) i ide direktno.
- **Razlog:** M6 menja samo telo ove dve funkcije.
- **Fajlovi:** `web/src/lib/offline/record.ts`.

## D50-ui: čekiranje serija i status dana

- **Kontekst:** PRD F5.1–F5.3, D41 (`renderSetControls`), D44 (broj serija). Plan je serverska komponenta, a čekiranje traži zajedničko klijentsko stanje (status dana, krug superseta, pauza).
- **Odluka:**
  - `DayTracker` (klijent) drži serije dana (optimistički) i status; `trackerDay(day, editable)` na serveru pravi mali opis dana (nazivi, pauza u notaciji, `count` iz `itemSetCount`, serije), da klijent ne vuče katalog vežbi iz engine-a. `TrackedDayView` = `DayTracker` + `DayView` sa `SetControls` ispod svake stavke + `DayProgress` (X / Y serija, "Preskoči dan" / "Vrati dan"). Koriste ga `/danas` i `/plan/dan/[datum]` (aktivan ciklus, `editable`); `/istorija` i dalje koristi čist `DayView` (samo čitanje), a `editable = false` prikazuje stanje bez izmene.
  - Kvadratić (44 × 44 px) po seriji/stepeniku/krugu prikazuje cilj; dodir čekira sa ciljem (`actual = null`), ponovni dodir poništava. Dugi pritisak (450 ms), desni klik ili režim "Izmeni" (olovka) otvara stepper (±1, vremenske ±5s) sa "Sačuvaj" (čekira sa stvarnim brojem; jednak cilju → `null`), "Poništi čekiranje" i "Zatvori". Izmenjen broj ima žuti prsten i piše se umesto cilja.
  - Status dana (`DayStatusBadge` kroz `LiveDayStatus`) dolazi iz odgovora servera (poslednji poslat zahtev pobeđuje); broj serija se računa lokalno. Odgovor serije se primenjuje samo ako nije stariji od lokalnog stanja; greška vraća prethodno stanje i prikazuje toast. Posle akcije Next osvežava RSC, a nove serije sa servera se spajaju po `clientUpdatedAt` (LWW kao server).
  - `DayStatusBadge` je izdvojen u `status-badge.tsx` (bez uvoza notacije), da ga koriste i klijentske komponente.
- **Fajlovi:** `web/src/components/plan/{day-tracker,set-controls,day-progress,tracked-day-view,tracker-data,status-badge,block-timer-button}.tsx|ts`, `web/src/components/plan/{day-view,block-card,badges,index}.ts(x)`, `web/src/app/(app)/danas/page.tsx`, `web/src/app/(app)/plan/dan/[datum]/page.tsx`.

## D51-ui: tajmeri (pauza, EMOM, beep test)

- **Kontekst:** PRD F6, TECH §8; PRD ne kaže kada pauza počinje kod superseta, šta EMOM čekira, ni gde tajmer živi.
- **Odluka:**
  - Čista logika u `components/timer/clock.ts` (`clockState(config, now)`: preostalo, prekoračenje, isteklo, krug, odloženi start; pauza/nastavak/+15s; `upcomingCues` za 3-2-1 i kraj) i `rest.ts` (`restPlan`, `emomIntervals`, beep nivoi). `useIntervalClock` samo osvežava `now` (250 ms + `visibilitychange`), pa je stanje tačno posle pozadine. Zvuk je Web Audio oscilator **zakazan unapred** (horizont 65 s, `CueScheduler` otkazuje promenjene signale), jer pregledač u pozadini usporava JS tajmere; vibracija samo kad otkucaj uhvati signal (prvi plan). Screen Wake Lock dok tajmer radi (ponovo se traži pri povratku). `sound_enabled`/`vibration_enabled` iz podešavanja.
  - Jedan aktivan tajmer (pauza ili EMOM) u `sessionStorage` (`trening.timer.v1`, `useSyncExternalStore`), a `TimerProvider` je u `(app)/layout.tsx` (podešavanja zvuka/vibracije čita layout), pa tajmer preživi reload i prelazak između stranica. Plutajući panel je iznad donje navigacije, uz prazan prostor na dnu sadržaja. Istekla pauza starija od 10 min se ne vraća posle reload-a.
  - Pauza (F6.1) kreće sama posle čekiranja (ne posle poništavanja ni ako je dan time završen): `fiksna` i `do` odbrojavaju (opseg "120–150s" odbrojava donju granicu uz napomenu "Do 150s ako treba"; "Do X" = "najviše X"), `minimalna` je štoperica, `po_ponavljanju` = urađena ponavljanja (stvarni broj ili cilj) × `rest_per_rep_sec` + dodatak grupe talasa (`meta.groups`, `restExtraSec`); referentna stavka talasa je prva sa šemom (AZ 1 je fiksna), bez broja važi `meta.groupRestSec`. Kod superseta, kompleksa, kružnog, talasa i ABS-a pauza kreće tek kad je krug (isti `set_index` svih stavki) gotov. `emom`, `active_rest` i `nema` nemaju auto start; dugme bloka ručno pokreće pauzu (i `active_rest`). Posle isteka panel piše "Kreni!" i meri prekoračenje dok se ne zatvori.
  - EMOM (F6.2): dugme bloka pokreće tajmer od prvog nečekiranog intervala, sa 10 s pripreme (3-2-1 pre prvog intervala). Bez rotacije interval je ceo par/kompleks (`set_index` = interval), sa `meta.rotate` vežbe se smenjuju (D44). Završen interval se **sam čekira** kroz `recordSet` (već čekirane serije se ne diraju; poništava se u kvadratićima); "Prekini" ne čekira tekući interval. Broj čekiranih intervala je u stanju tajmera, pa se posle pozadine/reload-a čekiraju i propušteni. Pauza tokom EMOM-a se ne pokreće.
  - Beep test (F6.3) je u kartici testa na test nedelji: interval iz `meta.beepIntervalSec` (inače Z 60, S 30, P 45), 5 s pripreme, prikaz nivoa (n = n ponavljanja) i odbrojavanja; "Nisam stigao" = broj završenih intervala (nivo u toku nije završen), upisuje se u polje i odmah čuva (`saveTestResultAction`), ručna izmena ostaje. "Prekini" završava bez upisa. Stanje je u `sessionStorage` po ciklusu i testu. "Proba beep ritma" u deloadu ostaje tekst (bez tajmera).
- **Razlog:** jedan izvor istine za vreme (zidni sat), bez zavisnosti; EMOM i beep test dele hook (TECH §8).
- **Fajlovi:** `web/src/components/timer/*`, `web/src/components/tests/test-entry.tsx`, `web/src/app/(app)/layout.tsx`, `web/tests/timer/*`.

## D52-ui: napredak na `/plan` i navigacija ciklusa iz retesta

- **Kontekst:** PRD F5.4; M3 nedostatak: ciklus iz retesta (D35) nema dane test nedelje, a "prethodni dan" prvog trening dana je vodio na 404.
- **Odluka:**
  - Napredak je sekcija "Napredak" na dnu `/plan` (posle zaključavanja maxeva), ne posebna ruta: mali višestruki prikazi po obrascu (vuča, potisak, noge), u svakom nedelje kao tabela sa CSS trakama (plan = prigušena traka, urađeno = zelena preko nje, ista skala unutar obrasca), brojevi "urađeno / plan" i legenda; nedelje bez volumena (test, retest) se ne crtaju. Podaci iz `getProgress` (D47), bez nove biblioteke. Tabela (caption, `th scope`) je i pristupačan prikaz.
  - `getCycleDayBounds(userId, cycleId)` (min/max datum važećih dana) određuje susedne dane na `/plan/dan/[datum]` i link na prethodnu nedelju na `/plan/[nedelja]`; za ciklus iz retesta se link ne prikazuje. Pregled ciklusa za takav ciklus piše da je nedelja 1 retest prethodnog ciklusa (link na istoriju).
- **Fajlovi:** `web/src/components/plan/progress-chart.tsx`, `web/src/app/(app)/plan/page.tsx`, `web/src/app/(app)/plan/[nedelja]/page.tsx`, `web/src/app/(app)/plan/dan/[datum]/page.tsx`, `web/src/server/services/plan.ts`.

## D53-ui: `/lakat` i forma bola (F7, §1.4)

- **Kontekst:** PRD F7.7–F7.9 i TECH §4.6 traže faze, predlog sa obrazloženjem, potvrdu i bol log, ali ne kažu koju fazu prikazati kao "trenutnu", odakle forma bira trening ni kako se 4 skora upisuju.
- **Odluka:**
  - Stranica redom: medicinska napomena → trenutne faze → otvoreni predlozi → bol log → projekcija po nedeljama → istorija odluka (+ link na verzije plana u istoriji). Van lakat ciklusa (ili bez ciklusa) objašnjenje da se režim bira u čarobnjaku (F7.1) i link na novi ciklus.
  - "Trenutna faza" je **projektovana faza na danas** (ona po kojoj plan ide, `ElbowState.projected`) sa nedeljom u fazi; poslednja potvrđena (DB §3.7) se ispisuje uz nju kad se razlikuje. Opis faze (V, plafon za tu nedelju u fazi, F, pauze, zabrane, zamene; P: pred-vežba, zamena u šemama, plafon) se čita iz izvezenih tabela engine-a (`ELBOW_PHASE_TABLE`, `DIPS_PHASE_TABLE`) u `lib/format/elbow-phases.ts` (samo serverske komponente).
  - Predlog: odluka, `from → to` ("P0 (ponovo)" za istu fazu), `reason`, prozor i broj treninga, i rasklopiv spisak unosa iz `evidence.painLogIds` (po treningu i momentu, najgori trening označen). Potvrda ide kroz AlertDialog sa datumom preračuna; datum se računa na stranici postojećom `recomputeFromDate(ctx.db, …)` (isto pravilo kao `confirmPhase`, bez nove serverske funkcije), a bez budućih nezapočetih dana dugme je neaktivno.
  - Forma bola (`components/elbow/pain-log-form.tsx`): izbor treninga (dani aktivnog lakat ciklusa od danas do `PAIN_REMINDER_DAYS` unazad koji nisu odmor, isti prozor kao podsetnik; `missing` iz `getPainReminders` se prikazuje uz trening), moment segmentom (sutradan tek od dana posle treninga), **4 klizača** (nativni `range`, visina 44px, plus dugmad −/+ 44×44 i `aria-valuetext`), uživo "odluka se donosi po gorem laktu", opciona vežba (vežbe tog dana bez ABS/HIIT/teksta/testa) i beleška. Početno stanje = postojeći unosi tog treninga i momenta (nedostajuće ćelije 0), pa ponovno čuvanje menja unos (LWW).
  - Čuvanje šalje **4 unosa** (`painFormToPayloads`) redom kroz `recordPain` (D49-ui), svaki sa svojim `clientId`; vežba i beleška idu uz svaki od 4 reda (DB nema zaseban red za trening). Prva greška prekida i prikazuje se.
  - Baner na Danas vodi na `/lakat?dan=<planDayId>&moment=<…>#bol-log`; stranica iz toga bira trening i moment.
- **Fajlovi:** `web/src/app/(app)/lakat/page.tsx`, `web/src/components/elbow/{pain-log-form,elbow-state,phase-proposal-actions,load-pain-options}.tsx|ts`, `web/src/lib/format/{elbow,elbow-phases}.ts`.

## D54-ui: baneri na "Danas" (F7.7–F7.8)

- **Odluka:** `ElbowBanners` (serverska komponenta) se dodaje ispod naslova "Danas" (u svim granama, i retest) samo kad je aktivan ciklus u lakat režimu. Čita `getPainReminders` i `getElbowState` (koji osvežava predloge, D46); predlog faze → link na `/lakat#predlozi`, podsetnik po treningu → `/lakat?dan=…&moment=…` (sutradan ima prednost kad nedostaje). Bez predloga i podsetnika ne renderuje ništa. Izmena `danas/page.tsx` je samo import i blok u `heading`.
- **Razlog:** forma ostaje na jednom mestu (`/lakat`), a "Danas" se minimalno menja (drugi agent je vlasnik stranice).
- **Fajlovi:** `web/src/components/elbow/elbow-banners.tsx`, `web/src/app/(app)/danas/page.tsx`.

## D55-ui: podešavanja (F9, F11, F10 izvoz)

- **Odluka:** `/podesavanja` ima sekcije Raspored → Rehab i prehab → Zvuk i vibracija → Tolerisani volumen → Izvoz podataka → (postojeće) Nalog i bezbednost.
  - Raspored: segmentni izbor po danu, provera **osnovnom** `scheduleSchema` (kao server, D47); ako raspored ima dva upper dana zaredom, prikazuje se upozorenje da ga lakat čarobnjak neće prihvatiti (ne blokira čuvanje). Napomena: važi za sledeći ciklus, aktivni ima svoj.
  - Rehab/prehab: prekidač + tekst (1–200 znakova), jedno dugme za čuvanje; zvuk i vibracija se čuvaju odmah pri promeni (optimistički, vraćaju se na grešku). Prekidač je nativni checkbox sa `role="switch"`, ceo red ≥ 44px.
  - Tolerisani volumen: lista sa izmenom (vežba zaključana) i brisanjem (AlertDialog), dodavanje vežbe iz istog skupa kao čarobnjak (vuča i potisak u ponavljanjima, bez pred-vežbi; `toleratedExerciseOptions` se računa na serveru). Napomena da se u lakat ciklusu primenjuje na sledeće preračunavanje.
  - Izvoz: običan `<a href="/api/export" download>` (GET, isti origin, cookie sesije).
- **Fajlovi:** `web/src/app/(app)/podesavanja/page.tsx`, `web/src/components/settings/*`, `web/src/lib/format/settings.ts`.

## D56-ui: istorija i ciklus samo za čitanje (F10)

- **Odluka:**
  - `/istorija`: kartica po zatvorenom ciklusu (cilj, šablon, status završen/prekinut, lakat, datumi; za prekinut ciklus kraj = dan prekida), tabela maxeva pre → posle sa razlikom i % (strelica + tekst, decimalni zarez, pravi minus) i traka odrađenih serija.
  - Detalj je **zaseban skup ruta** `/istorija/[cycleId]`, `/[nedelja]` (1-based kao `/plan`), `/dan/[datum]` i `/verzija/[versionId]`, preko postojećih `getHistoryCycle`, `getCycleOverview`/`getWeek`/`getDay` sa `cycleId` i `getPlanVersionDays`. `components/plan` se koristi bez izmena: `DayView` bez `renderSetControls` i `showTimer` je već samo za čitanje, pa prop `readOnly` nije potreban. Verzija plana prikazuje sve dane sa treningom (rasklopivo, oznaka "Zamenjen <datum>" / "Važeći").
  - Neispravan UUID ili tuđ/nepostojeći ciklus → 404 (`parseCycleId`, `orNotFound`), bez otkrivanja postojanja. Detalj radi i za aktivan ciklus (link iz `/lakat` na verzije plana), uz napomenu da se plan menja na `/plan`.
- **Fajlovi:** `web/src/app/(app)/istorija/**`, `web/src/components/history/*`, `web/src/lib/format/history.ts`.

## D57-ui: uživo provera M5 UI-ja

- **Kontekst:** isto ograničenje kao D43 (bez sesije u ugrađenom pretraživaču). U Next 16 dev-u id-jevi server akcija nisu u klijentskim chunk-ovima u obliku koji je D43 koristio.
- **Odluka:** privremena skripta (obrisana) nad `pnpm dev`: programska prijava, id-jevi akcija iz `.next/dev/server/app/(app)/<ruta>/page/server-reference-manifest.json` (`exportedName`), POST sa `Next-Action` na stranicu, rezultat iz RSC reda `1:{…}`. Tok: lakat ciklus (Izgled, pon/uto/čet/pet/sub) → testovi → `lockMaxesAction` → ciklus pomeren SQL-om 28 dana unazad (lokalna baza) → bol za 3 treninga → predlozi L0→L1 i P0→P1 (napred) → baneri na Danas → bol za današnji trening → potvrda L (preračun od sutra, v2, prošli dani netaknuti, budući dani L1) i odbacivanje P → `/lakat` istorija → podešavanja (raspored, neispravan raspored odbijen, zvuk, rehab tekst, tolerisano dodaj/izmeni/obriši) → izvoz (200, prilog, bez ključeva lozinke/tajni/tokena) → `abandonCycle` (servis, jer akcija nema UI) → istorija, verzije, nedelja, dan, 404. Sve provere su prošle; dev log bez grešaka. Napomena: posle 429 od `login_user` limitera brisanje `rl:*` nije dovoljno dok dev server radi (Upstash `ephemeralCache` u procesu), pa je server restartovan. Vizuelna provera na 375px nije urađena.
- **Fajlovi:** nema (privremene skripte obrisane).

## D58-pwa: Serwist sa Turbopack-om, manifest i ikone

- **Kontekst:** TECH §7 traži Serwist; `@serwist/next` (`withSerwistInit`) je webpack plugin i ne radi sa Next 16 Turbopack build-om. Serwist za Turbopack preporučuje `@serwist/turbopack`.
- **Odluka:**
  - `@serwist/turbopack` (zavisnost) + `esbuild` (dev): route handler `src/app/serwist/[path]/route.ts` (`createSerwistRoute`, `force-static`) gradi `src/app/sw.ts` esbuild-om pri `next build` i služi `/serwist/sw.js` sa `Service-Worker-Allowed: /` (opseg `/`). Format `iife` (klasičan worker, radi i bez podrške za module SW), bez source mape. `next.config.ts` koristi `withSerwist` (samo dodaje esbuild u `serverExternalPackages`) i za `/serwist/:path*` dodaje `Cache-Control: no-cache, no-store` i sopstveni CSP bez nonce-a. `@serwist/next` je uklonjen; build skripta `@swc/core` je odbijena (`allowBuilds`), nije potrebna.
  - `sw.ts` se ne proverava glavnim `tsconfig.json` (DOM i WebWorker lib se sudaraju), već `tsconfig.sw.json`; `pnpm typecheck` pokreće oba.
  - Precache: `.next/static/**/*.{js,css,woff2,png,svg,ico,webp}` (i fontovi, da offline prikaz ima isti izgled), `public/**/*.{png,svg,ico,webp}` i `/offline` (revizija = nov UUID po build-u). Oko 66 stavki / 2 MB.
  - Registracija: `ServiceWorkerRegistration` u root layout-u, `register("/serwist/sw.js", { scope: "/", updateViaCache: "none" })` iz bundlovanog JS-a (bez inline skripte, nonce nije potreban; `worker-src 'self'` i `manifest-src 'self'` iz TECH §6.5 dozvoljavaju SW i manifest). U dev modu nema registracije, a postojeći SW (iz lokalnog `next start`) se odjavljuje. `SerwistProvider` se ne koristi (keširao bi svaku navigaciju kroz `CACHE_URLS`, suprotno NetworkOnly pravilu).
  - Manifest `src/app/manifest.ts`: "Trening generator" / "Trening", `start_url` i `id` `/danas`, `display: standalone`, `lang: sr-Latn`, `theme_color`/`background_color` `#0a0a0a` (tamna pozadina preseta; hex u `lib/offline/theme.ts`, jer manifest ne prima oklch). Ikone (figura na šipci, zelena preseta `#16a34a`): 192, 512, maskable 512 (figura u sigurnoj zoni 70%), apple-touch 180, generisane skriptom `pnpm icons` (`scripts/generate-icons.ts`, `sharp` iz Next-ovih zavisnosti) i u gitu. Root `metadata` dobija `appleWebApp`, `icons` i `applicationName`.
- **Razlog:** zvaničan Serwist put za Turbopack; ne traži `--webpack` ni poseban build korak, radi isto na Vercelu.
- **Fajlovi:** `web/src/app/{sw.ts,manifest.ts,layout.tsx}`, `web/src/app/serwist/[path]/route.ts`, `web/next.config.ts`, `web/tsconfig.json`, `web/tsconfig.sw.json`, `web/package.json`, `web/pnpm-workspace.yaml`, `web/scripts/generate-icons.ts`, `web/public/icons/*`, `web/src/components/offline/sw-register.tsx`, `web/src/lib/offline/{constants,theme}.ts`.

## D59-pwa: strategije keša i outbox

- **Kontekst:** TECH §7, PRD F12; D49 je ostavio `recordSet`/`recordPain` sa istim potpisom za M6.
- **Odluka:**
  - SW: `GET /api/today` → `NetworkFirst` (3 s, keš `trening-today-api`, samo 200); navigacija na `/danas` → `NetworkFirst` (3 s, keš `trening-pages`, samo 200, pa se redirect na `/login` ne kešira); ostali `/api/*` i ostale navigacije → `NetworkOnly`, a navigacija bez mreže i bez keša dobija precache-ovan `/offline`. POST (server akcije, `/api/sync`) SW ne presreće; `/api/auth/*`, `/api/sync`, `/api/export` se nikad ne keširaju. Odgovor `/api/today` iz keša dobija header `x-sw-cache: 1`, da klijent zna da server nije odgovorio. RSC zahtevi idu na mrežu; bez mreže Next prelazi na punu navigaciju, koju SW obrađuje kao gore.
  - Outbox (`lib/offline/outbox.ts`, IndexedDB `trening-offline`, store `outbox`, ključ `clientId`, indeks `naturalKey`): stavka nosi `type`, `clientUpdatedAt`, `payload` (isti kao `/api/sync`) i `userId`. Upis kompaktira u istoj transakciji: za isti prirodni ključ (`planItemId+setIndex` / `planDayId+moment+arm+side`) ostaje samo najnoviji `clientUpdatedAt` (isto vreme → veći `clientId`); starija izmena se ne upisuje preko novije. Čista logika je u `outbox-core.ts`.
  - `recordSet`/`recordPain` (potpis isti): uvek prvo outbox, pa **server akcija** (kao M4: `revalidatePath`, predlozi faza za bol). Bez mreže (`navigator.onLine`) → odmah `queued`; bačena greška (mreža, 500) → `queued`; bez odgovora 8 s → `queued`, a kasni odgovor se i dalje primenjuje (događaj). `ok` (prihvaćeno ili zastarelo) i `ok: false` (odbijeno) brišu stavku; greška se prikazuje kao do sada. Ako IndexedDB nije dostupan, ponašanje je kao u M4 (greška bez outboxa). Forma bola za `queued` piše "sačuvan na uređaju" i ne osvežava stranicu.
  - Sync klijent (`lib/offline/sync.ts`, jedan po kartici u `sync-client.ts`): `POST /api/sync` u serijama ≤ 200, starije izmene prve; jedan sync istovremeno (drugi poziv deli isti krug i traži još jedan za nove stavke); okidači: start (`OfflineProvider`), `online`, `visibilitychange` (visible), posle svake akcije (300 ms debounce) i ručno. `prihvaceno`/`zastarelo`/`odbijeno` brišu stavku; mreža, 5xx, 429 i ostali ne-2xx → backoff 2 s × 2ⁿ (najviše 5 min), `online` ga preskače; 401 → faza `auth`, bez ponavljanja do ručnog sync-a ili nove prijave, indikator "Prijavi se". Odgovor bez ijedne naše stavke → greška + backoff (bez petlje).
  - Indikator `SyncStatus` u headeru (app layout i `/offline`): "Nije sinhronizovano (N)" (na uskom ekranu samo "(N)") kao dugme za ručni sync (≥ 44px), "Offline" bez mreže, "Prijavi se" posle 401; poslednja sinhronizacija u `title`. Odbijene stavke iz sync-a → toast.
  - `DayTracker`: na mount-u spaja `set_log` stavke iz outboxa sa podacima servera po `clientUpdatedAt` (preživljava reload), za `queued` računa status dana lokalno (D44: preskočen ostaje bez čekiranih), a događaje sync-a (stanje servera, status dana) primenjuje LWW; odbijena stavka se uklanja iz prikaza.
- **Razlog:** server akcija za prvi pokušaj čuva M4 ponašanje (revalidacija, predlozi faza), a outbox i `/api/sync` (idempotentno po `clientId`, D45) pokrivaju gubitak mreže; duplo slanje iste stavke je bezopasno.
- **Fajlovi:** `web/src/lib/offline/{outbox-core,outbox,db,events,sync,sync-client,record}.ts`, `web/src/components/offline/{offline-provider,sync-status,use-sync}.tsx|ts`, `web/src/components/plan/day-tracker.tsx`, `web/src/components/elbow/pain-log-form.tsx`, `web/src/app/(app)/layout.tsx`.

## D60-pwa: offline "Danas" i `/offline`

- **Kontekst:** PRD F12 (današnji i sutrašnji dan bez mreže), TECH §7; keširan HTML `/danas` može biti od ranije (ili od juče), jer klijentske navigacije ne osvežavaju HTML keš.
- **Odluka:**
  - Snimak `/api/today` u IndexedDB-u (`kv`, ključ `today`, sa `userId` i `savedAt`), pored SW keša. Potvrđene serije (akcija ili sync) ažuriraju snimak (serija LWW, status dana), pa offline prikaz ne gubi ono što je već poslato.
  - `/danas` je omotan u `TodayShell` (klijent; server daje `today` i `renderedAt`). Na mount-u zove `/api/today`: sveže → čuva snimak; HTML stariji od 2 min ili od drugog dana → jedan `router.refresh()`. Server ne odgovara (mreža ili `x-sw-cache`) → prikaz iz snimka (`OfflineToday`) ako je snimak noviji od HTML-a ili je HTML od drugog dana; inače ostaje serverski HTML (isti dan, noviji). `online` vraća serverski prikaz i osvežava ga. 401 → `clearCachedPlan()` i poruka za prijavu.
  - `OfflineToday`: obaveštenje "Bez veze sa serverom… (poslednja sinhronizacija)", današnji dan kroz `TrackedDayView` (čekiranje radi kroz outbox; formula bez tabele maxeva, jer snimak nema maxeve), sutrašnji u rasklopivom `DayView` (samo čitanje). Snimak od juče: njegov "sutra" je danas, a sutra se ne prikazuje; stariji snimak → poruka. `DayView`/`TrackedDayView` se koriste bez izmena (D41).
  - `/offline` (javna ruta, u `PUBLIC_PATHS` proxy-ja, bez podataka u HTML-u) je SW fallback za navigaciju bez mreže: isti `OfflineToday` iz snimka, header sa indikatorom i "Pokušaj ponovo"; na `online` se stranica ponovo učitava. Vlasnik novih outbox stavki tu je `userId` iz snimka.
- **Fajlovi:** `web/src/lib/offline/today-cache.ts`, `web/src/components/offline/{today-shell,offline-today,offline-page}.tsx`, `web/src/app/offline/page.tsx`, `web/src/app/(app)/danas/page.tsx`, `web/src/proxy.ts`.

## D61-pwa: sigurnost keša, odjava i 401

- **Kontekst:** TECH §7 ("pri odjavi i na 401 iz `/api/today` SW briše keš i IndexedDB"), PRD F12; brisanje outboxa na 401 bi tiho izgubilo treninge urađene offline kad sesija istekne.
- **Odluka:**
  - Keševi se brišu iz klijenta (`caches.delete` za sve keševe sa prefiksom `trening-`), ne porukom SW-u; precache app shell-a (bez podataka korisnika) ostaje, da offline stranica i dalje radi.
  - **Odjava:** ako outbox nije prazan, prvo ručni sync; ako ostanu stavke, AlertDialog "N nesinhronizovanih unosa biće izgubljeno ako se sada odjaviš" sa "Otkaži" i "Odjavi se i obriši". Posle `signOut` se brišu SW keševi, outbox i ceo `kv` (snimak, vreme sinhronizacije), i kad server nije dostupan (toast da odjava sa servera nije uspela).
  - **401 iz `/api/today`:** brišu se SW keševi i snimak današnjeg dana (plan se više ne prikazuje); **outbox ostaje** (odstupanje od TECH §7) do sledeće prijave: stavke nose `userId`, pri prijavi (`OfflineProvider`) se brišu stavke drugog korisnika, a sync šalje samo svoje. Server ionako odbija tuđe stavke (vlasništvo, D45).
- **Razlog:** istekla sesija nije namerna odjava; korisnik ne sme da izgubi unose, a vidljivi podaci plana se brišu odmah. Na deljenom uređaju drugi nalog nikad ne vidi ni ne šalje tuđe stavke.
- **Fajlovi:** `web/src/lib/offline/clear.ts`, `web/src/components/auth/sign-out-button.tsx`, `web/src/components/offline/{today-shell,offline-provider}.tsx`, `web/src/lib/offline/outbox.ts`.

## D62-pwa: provera u produkcionom režimu i testovi

- **Kontekst:** SW radi samo u produkciji (`pnpm build && pnpm start`); lokalno je http.
- **Odluka:**
  - Lokalni `next start` radi bez izmena: `useSecureCookies` daje `__Secure-tg.session_token` sa `Secure`, što Chromium prihvata na `http://localhost` (localhost je sigurni kontekst, isto važi za SW); HSTS preko http-a pregledači ignorišu. Provereno: manifest (`application/manifest+json`), `/serwist/sw.js` (`application/javascript`, `Service-Worker-Allowed: /`, `no-store`, CSP), `/offline` (CSP sa nonce-om na svim skriptama, `<link rel="manifest">`, apple-touch), `/danas` bez sesije 307 → `/login`, `/api/today` 401 bez sesije i 200 (`private, no-store`, `version: 1`) sa sesijom, `/api/sync` 200.
  - Pun tok u Chromium-u (Playwright skripta, obrisana; seed nalog sa privremenim 2FA i privremenim ciklusom, posle vraćeno): SW preuzima kontrolu posle reload-a, precache + `trening-pages` (`/danas`) + `trening-today-api`; `setOffline(true)` → čekiranje serije → indikator "(1)" → reload offline prikazuje snimak sa čekiranom serijom (outbox) → `setOffline(false)` → sync, indikator nestaje, `set_log` u bazi; offline `/plan` → `/offline`; odjava briše `trening-*` keševe i IndexedDB. Konzola bez CSP grešaka.
  - Ugrađeni pregledač Claude aplikacije (Electron) ne registruje SW ("unknown error when fetching the script"), iako se skripta učitava; provera ide kroz Playwright Chromium.
  - Testovi: `tests/offline/outbox-core.test.ts` (ključ, kompaktiranje, redosled, serije, rezultati, backoff), `outbox-db.test.ts` (`fake-indexeddb`, dev zavisnost: upis/kompaktiranje, uklanjanje, tuđe stavke, odjava, snimak i LWW patch), `sync-client.test.ts` (mock `fetch`: brisanje po statusu, serije, idempotentno ponovno slanje istog `clientId`, backoff, 500, 401 i ručni sync, offline/online, lock).
- **Fajlovi:** `web/tests/offline/*`, `web/package.json`.

## D63-test-m6: Playwright e2e smoke protiv `next start` nad posebnom bazom

- **Kontekst:** TECH §9.3; SW radi samo u produkciji (D62); e2e ne sme da dira razvojnu bazu `trening` ni `trening_test` (integracioni testovi je prazne TRUNCATE-om), a testovi dele jedini seed nalog.
- **Odluka:**
  - `pnpm test:e2e` = `tsx scripts/e2e.ts`: pravi bazu `trening_e2e` (ako ne postoji; i u `docker/postgres/01-create-test-db.sql` za nove volumene), migracije, seed (izlaz skripte se ne prikazuje), čisto stanje, `pnpm build` (`--skip-build` preskače), pa `playwright test` (ostali argumenti se prosleđuju). URL e2e baze: `DATABASE_URL_E2E` ili `DATABASE_URL_TEST` sa imenom `trening_e2e`; samo lokalni host.
  - Playwright `webServer` pokreće `next start -p 3100` sa env-om `DATABASE_URL`/`DATABASE_URL_UNPOOLED` → `trening_e2e` i `BETTER_AUTH_URL=http://localhost:3100` (env procesa ima prednost nad `.env.local`; Next ga ne prepisuje). Dev server na :3000 i baza `trening` ostaju netaknuti. Redis je zajednički: pre i posle testova se brišu `rl:*` i `ba:*` (i dev sesije, prihvatljivo lokalno).
  - Testovi idu redom (1 worker, `mode: serial`). Glavni tok kreće od seed stanja (2FA isključen) i prolazi ceo F1 kroz UI; lakat test sam vraća auth stanje i zatvara prethodni ciklus (`prekinut`, kao `abandonCycle`, jer nema UI akciju), pa se on vidi u Istoriji. `globalTeardown` vraća `trening_e2e` u čisto seed stanje.
  - Svaki test ima svoj `x-forwarded-for` (Next ga prosleđuje kad ga nema), pa ugrađeni Better Auth limit (3 / 10 s po IP-u) i `login_ip` ne mešaju testove; brute-force menja IP po pokušaju (lockout je po username-u, ne po IP-u) i koristi nepostojeći, ali ispravan username (`e2e_nepostojeci_nalog`; crtica daje 422 iz username plugina), da se seed nalog ne zaključa.
  - Danas: početak ciklusa ne sme biti u prošlosti, pa se posle zaključavanja SQL-om (samo u e2e bazi) svi datumi ciklusa pomeraju unazad tako da je danas prvi upper trening dan sa serijama (datum se računa pri pokretanju; prednost ima pomak za umnožak 7, koji čuva dan u nedelji, inače najbliži upper dan) (`plan_day.date`, `cycle.start/end_date`, `plan_version.from_date`, `test_result.tested_on`; `plan_day` u dva koraka zbog parcijalnog unique indeksa).
  - Kredencijali: iz `.env.local` (`SEED_*`), upis kroz `fillSecret` (nativni setter + `input` događaj u `evaluate`), pa se vrednost ne pojavljuje u nazivima koraka; trace, video i automatski screenshotovi su isključeni. TOTP tajna se čita iz ručnog ključa na stranici, kod iz `tests/helpers/totp.ts`; za prijavu posle podešavanja čeka se kod različit od upotrebljenog.
  - Pregledač: Playwright 1.65 traži `chromium-headless-shell-1254`, instaliran zvaničnim `pnpm exec playwright install chromium`. Projekat `mobile-chrome` = Pixel 7 sa viewport-om 375 × 812.
  - Provere u toku: 2FA kapija (stranice 307 → `/podesavanja/2fa`, API 403), `set_log` u bazi posle čekiranja, tajmer ne preklapa donju navigaciju, SW kontroliše stranicu i keševi `trening-pages`/`trening-today-api` su puni pre `setOffline(true)`, indikator "(1)", reload offline prikazuje snimak sa čekiranom serijom, posle povratka mreže indikator nestaje i red je u bazi; greške iz konzole (CSP i ostale) obaraju test. Poseban test proverava headere §6.5 nad `next start`.
- **Fajlovi:** `web/playwright.config.ts`, `web/scripts/e2e.ts`, `web/tests/e2e/**`, `web/docker/postgres/01-create-test-db.sql`, `web/package.json`.

## D64-test-m6: vizuelna provera iz e2e toka

- **Kontekst:** D43/D57 nisu uradili proveru na 375px; Playwright `fullPage` crta fiksnu donju navigaciju usred slike.
- **Odluka:** `shot()` pravi screenshot cele strane kroz privremeno visok viewport (fiksni elementi ostaju na dnu), a za strane duže od 2 ekrana i delove po visini ekrana u `screenshots/parts/` (čitljivo pri pregledu). Pre svakog snimka beleže se horizontalni scroll i dodirne mete < 44px (bez inline linkova u rečenici i sr-only elemenata) u `test-results/screenshots/layout-report.json`. QR, ručni ključ, backup kodovi i "Prijavljen kao …" su maskirani. Snimci (23 + delovi): prijava, 2FA podešavanje i backup kodovi, 2FA prijava, svi koraci čarobnjaka (normalan i lakat sa tolerisanim volumenom), test nedelja, Danas sa tajmerom, Danas cela strana, offline Danas, Plan, nedelja, dan sa formulom, Podešavanja, Istorija, test nedelja u lakat režimu, Lakat, zaključan login.
- **Fajlovi:** `web/tests/e2e/support/ui.ts`.

## D65-ui-m6: popravke posle vizuelnog pregleda

- **Odluka:**
  - "Nazad na prijavu" na `/login/2fa` je bio 20px visok → `min-h-11` (44px).
  - Indikator "(N)" bez mreže je neaktivno dugme sa 50% prozirnosti (amber na tamnom, slabo čitljivo) → `disabled:opacity-100`.
  - Plutajući tajmer (pauza i EMOM) je imao `bg-card/95` + blur, pa se sadržaj ispod nazirao kroz karticu → neproziran `bg-card`.
  - Nedeljni pregled: "· ABS 1" se lomio tako da "1" ostane sam u redu → nivo ABS/HIIT natpisa se vezuje NBSP-om (`daySummary`).
  - Istorija: opseg je mešao oblike ("5. nov – četvrtak, 12. novembar 2026.") → "5. nov – 12. nov 2026." (`formatIsoRange` + godina).
  - Bez nalaza: horizontalni scroll, preklapanje tajmera i navigacije, tekst van kartica, greške u konzoli (CSP). Nativni `date` input prikazuje datum po jeziku pregledača (headless: `11/12/2026`), nije menjano.
- **Fajlovi:** `web/src/app/(auth)/login/2fa/two-factor-form.tsx`, `web/src/components/offline/sync-status.tsx`, `web/src/components/timer/{rest-timer,emom-timer}.tsx`, `web/src/lib/format/notation.ts`, `web/src/components/history/history-parts.tsx`, `web/tests/format/notation.test.ts`.

## D66-ci-m6: CI i noćni backup (GitHub Actions)

- **Kontekst:** TECH §6.9; repo je privatan GitHub repo; secret možda još ne postoji.
- **Odluka:**
  - `.github/workflows/ci.yml` (push na `main`, PR): pnpm 11.20.0, Node 24, keš `.pnpm-store` (D01), `pnpm install --frozen-lockfile`, `typecheck`, `lint`, `test` sa Postgres 17 service kontejnerom (`DATABASE_URL_TEST`, integracioni testovi rade; ratelimit test se preskače bez lokalnog Redisa). CI env su samo CI vrednosti (nisu tajne). Provereno lokalno simulacijom bez `.env.local`: 38 fajlova prolazi, 1 preskočen. E2E nije u CI-ju (build + Redis + seed; lokalno `pnpm test:e2e`).
  - `.github/workflows/backup.yml`: cron `17 2 * * *` + `workflow_dispatch`. Bez `DATABASE_URL_UNPOOLED` ili `BACKUP_AGE_PUBLIC_KEY` (secret ili repo variable) posao ispisuje `::notice` i završava zeleno. `postgresql-client-17` iz PGDG repozitorijuma (pg_dump ≥ verzije Neon servera), `age` iz Ubuntu-a; `pg_dump --format=custom --no-owner --no-privileges | age --recipients-file` (nešifrovan dump ne ide na disk, `set -o pipefail`), provera veličine, `.sha256`, artifact `trening-<UTC vreme>` sa `retention-days: 90`. `permissions: contents: read`, bez paralelnih pokretanja.
- **Fajlovi:** `.github/workflows/ci.yml`, `.github/workflows/backup.yml`.

## D67-security-m6: nalazi pregleda i popravke

- **Odluka:** `getSettings` čita bez upisa (red lenjo samo kad fali); `zod` override 4.6.7 (Serwist pinuje ranjivu 4.6.5); `shadcn` u `devDependencies`; `errorSummary()` za logove (bez Drizzle `params`); `/api/today` koristi zajednički `assertNotCrossSite`; novi integracioni IDOR test po grupi akcija. Preostali `pnpm audit` nalazi (esbuild kroz drizzle-kit, glob/minimatch kroz `@serwist/build`) su samo build/dev alati; override bi bio skok glavne verzije, pa su prihvaćeni i zapisani u `SECURITY_REVIEW.md`.
- **Fajlovi:** `web/src/server/services/settings.ts`, `web/pnpm-workspace.yaml`, `web/package.json`, `web/pnpm-lock.yaml`, `web/src/lib/security/log.ts`, `web/src/lib/security/audit.ts`, `web/src/server/services/sync.ts`, `web/src/app/api/today/route.ts`, `web/tests/integration/idor.test.ts`, `SECURITY_REVIEW.md`.

## D68-docs-m6: README u korenu

- **Odluka:** `README.md` (srpski) pokriva projekat, strukturu, lokalno pokretanje, testove (i kako e2e bira bazu i port), deploy na Vercel (TECH §10: Root Directory `web`, Neon/Upstash integracije, ručni env, migracije pre deploya, seed jednom, `CRON_SECRET` i `vercel.json`), backup (generisanje `age` ključa, secrets) i postupak vraćanja (Neon PITR; `age --decrypt` + `pg_restore` ili `psql`), hitni reset 2FA i poznata ograničenja. `web/README.md` upućuje na njega.
- **Fajlovi:** `README.md`, `web/README.md`.

## D69-engine: Zimski MAXXING faza iz podataka umesto dizajnirane faze Intenzitet

- **Kontekst:** `Podaci/Zimski trening.md` sada ima MAXXING fazu (D36–D49), stvarne podatke za ned. 6–7 Zimskog. Do sada su ned. 6–7 bile dizajnirana faza Intenzitet (PRD §3.2, D24-engine). Sekcije 1–4 podataka su proverene i odgovaraju postojećem golden fixture-u (bez izmena). MAXXING uvodi konstrukcije koje engine nije imao: zgib sa izdržajima između delova (TH/BH), penalty serije iznad maxa, piramidu 1-N-N-1 u više serija, kružni EMOM sa opadajućim brojem ponavljanja po krugu. Podaci (kao ENDURANCE) koriste klasično zaokruživanje, a PRD D4 traži ceil.
- **Odluka (analiza i šablon, `templates/zimski.ts`):**
  - Faza Intenzitet je uklonjena; ned. 6–7 su `phase: "maxxing"`, broj trening nedelja ostaje 6. Recepti, baze i procenti su u Sistemu 7.3 (MAXXING) i 11.
  - Gde postoji pravilo koje sa ceil daje podatke tačno, ono se koristi umesto klasičnog čitanja: penalty serije i TH/BH delovi imaju konstantan korak, pa se grade odozdo (Sistem 1.3): penalty dno 70% (ned. 7: 80%) **Zs**, korak 15% Zs (27/23/19/15, 29/25/21/17; klasično bi bilo 130/110/90/70% Zs); TH/BH delovi dno 10% **Z**, korak 5% Z (4/3/2; klasično 25/20/15%). D43 top = **105%** Zs (klasično 110%). Delovi TH/BH nisu fiksni nego iz % (za Z = 5 nema 9 ponavljanja iznad maxa: 3/2/1).
  - Kružni EMOM: pravilo **−5% po krugu** od kruga 1 (Z, P, N, S 55%; A 50%; šir. N, incline, bench 45%), D48 ponavlja krug 3 (`roundOffsets` [0, −5, −10, −10, −15, −20%]). N i šir. N od **N** (Sistem 3) jer to sa ceil tačno daje podatke. Linearno pravilo se zadržava i za zgib (krugovi 45% i 40% Z daju 8/7 umesto 7/6), umesto nepravilnih procenata.
  - Piramida 1-N-N-1: vrh po zbiru kao JR/ladder, N(N+1) ≤ ⌈**75%** × MAX⌉ (P 40 → 5, S 58 → 6; vrh po % ne pogađa P). JR propadanje 60% P i JR sklek 65% S kao u Endurance. Šir. N + incline silazno: vrh 50% N (8…1 u obe nedelje, bez +1).
  - Noge: kompleksi 3–4 vežbe (wall sit 60s kao stavka sa vremenom), pauze 60–90 / 30–60 / 45–60s, ned. 7 +1 serija.
  - ABS-HIIT 3 posle dana nogu: ned. 6 **1 krug** (D37/D40), ned. 7 2 kruga sa pauzom 2–3 min (D44/D47), po podacima i zadatku. Ned. 4–5 ostaju 2 kruga po PRD F8.2 (D24). **Odstupanje:** PRD F8.2 kaže "od nedelje 4 su 2 kruga", što bi važilo i za ned. 6; PRD nije menjan (izvan obima zadatka), pa ovo treba uskladiti u PRD F8.2 ako se zadrži.
  - Kružni EMOM MAXXING nema `circuitRestText` (podaci ne navode pauzu posle kruga, za razliku od D27/D34).
  - Izuzeci (golden): **45** brojeva +1, svi klasično zaokruživanje: D36/D43 S EMOM 23 i incline 26 (4), penalty sklek 23 (2), D41 17, D48 22. Nema novih anomalija pauza. Golden pokriva svih 36 dana (12 MAXXING) i navodi izdržaj (`hold: "TH 5"`).
- **Odluka (izlaz, `types.ts`, `blocks.ts`):**
  - Nove `BlockKind` vrednosti **`th_bh`** i **`penalty`** (i u DB enum `block_kind`, migracija `drizzle/0001_maxxing_block_kinds.sql`, primenjena na `trening`, `trening_test`, `trening_e2e`). Dodate na kraj liste (isti redosled u engine-u i u bazi).
  - `th_bh`: jedna stavka, `repsScheme` = **delovi jedne serije** (4/3/2), `plan_block.sets` = broj serija (3), `pct` = dno (kao `silazne`), `meta.descending`, `meta.holds = { code: "TH" | "BH", sec: 5, position: "gore" | "dole" }`, `note` = "4 + 5s TH + 3 + 5s TH + 2", `text` objašnjava izdržaj. Izdržaj nije posebna stavka (DB check: tačno jedno od reps/šema/vreme; izdržaj je fiksan i deo serije). V menja broj serija, ne broj delova.
  - `penalty`: stavka 0 = glavna vežba sa silaznom šemom (odozdo, `meta.descending`), stavka 1 = kaznena serija (`reps`, ⌈p × MAX⌉), `meta.penalty = { position: 1, trigger: "secenje" }`, `text` sa pravilom. Kaznena serija nije planirana serija (broj zavisi od sečenja): u volumenu lakta (`itemVolume`) vredi 0.
  - EMOM `roundOffsets` (opciono): stavka sa procentom dobija `repsScheme` po krugu i `meta.setFormulas[pozicija]` po krugu; `meta.roundOffsets`. Dužina šeme = broj krugova (`sets`), pa postojeći `set-count` (šema → dužina) već radi. V skraćuje krugove s kraja (otpadaju poslednji, najlakši krugovi).
  - JR/ladder `shape: "piramida"` (izlaz `kind: "ladder"`, `meta.peak.shape: "puna"`, `repeatPeak`, natpis "Piramida 3×(1–5–5–1)", `meta.hold` "4s gore"); `peakBySumPct` (formula.ts) uopštava `ladderPeakByPercent` na bilo koji oblik. Nova `BlockKind` nije potrebna (broj serija = `sets × dužina šeme` kao JR/ladder).
  - Silazne odozdo (`descendingItem`, deli ga `silazne`, `th_bh`, `penalty`): kad plafon (korak 6) spusti gornji procenat, svaka serija je najviše ⌈plafon × MAX⌉ (`meta.descending.capReps`). Ranije se seklo samo dno; za postojeće šablone nema razlike (plafon nikad nije bio ispod vrha silaznih), proveren identičan izlaz Letnji/Beast/Zimski 2–5.
  - Podrazumevane pauze (Sistem 5): `th_bh` 180s, `penalty` 120s.
  - Katalog: sve MAXXING vežbe već postoje (bench dips u porodici propadanja, jednonožni GB/HL, zakorak, iskorak, wall sit); nema novih kodova.
- **Odluka (raspored, `schedule.ts`, `helpers.ts`):** prioriteti ostaju Dan 1 = 1 (top Zs + TH/BH), Dan 4 = 2 (penalty, analogno myo danu), Dan 6 = 3 / Dan 3 = 4 naizmenično. `heavyGrip` (izveden): Dan 1 (top ≥ 80% Zs) i Dan 4 (`penalty` je uvek najteži hvat). Van slota 1 (D30) penalty → **ravne 70% iste baze (Zs), isti broj serija i pauza, bez kaznene serije** (`deHeavy: "penalty"`, natpis "Ravne serije 70% (umesto penalty serija)"); pred-teški plafon 75% ide preko `capPct`. TH/BH nije najteži hvat (delovi 10–20% Z, nije blizu otkaza), pa ostaje i van slota 1; plafon pred-teškog slota ga ne menja. Posledica: u podrazumevanom rasporedu (pon/čet/sub) penalty dan je uvek na četvrtku i uvek spušten (isto kao myo u Endurance, D30).
- **Odluka (lakat, `elbow/*`):**
  - Penalty serije i rad iznad maxa: zabranjeni kao MAX (`forbidden.max`, L0–L3; Sistem 13.2 zabranjuje MAX i u L3) → isto spuštanje kao van slota 1 (ravne 70%, pa plafon faze). U L4 penalty ostaje, a plafon vuče (85 → 100%) seče svaku seriju (`capReps`), pa rada iznad maxa nema dok traje lakat režim. Top serija 105% Zs ide postojećim pravilom za top (L0–L2 bez top serije, L3 bez ≥ 90%, L4 plafon).
  - TH/BH: TH (izometrija u pregibu, Sistem 13.5 "zadrži i pojačaj zadržaje") je dozvoljen uvek. BH (vis sa opruženim laktom pod celom težinom + stisak) je novo `forbidden.bottomHold` u **L0–L1** i postaje TH (`meta.elbowHoldFrom: "BH"`); od L2 BH ostaje.
  - Bench dips (porodica propadanja) i piramide propadanja idu postojećim tokom P (kombinacije/šeme: P0 uski incline od S × 0.8, P1–P2 uski sklek…); zamena važi po krugu EMOM-a (`pctFactor` na procenat kruga) i za vrh piramide (`followPeak`). Kružni EMOM je 60s, faktor pauze L0–L2 ga produžava (90s / 75s), pa je ≥ 60s; slot 3 u L0–L2 je EMOM dan (Dan 6).
  - PK F7 testovi za Zimski prolaze; dodat test sa L0/P0 u MAXXING nedeljama (preko istorije faza): bez penalty serija, bez BH, bez propadanja, vuča ≤ 60%, EMOM ≥ 60s.
- **`ENGINE_VERSION` → `1.1.0`.** Postojeći planovi u bazi su snapshot (`plan_version.engine_version`) i ne menjaju se; novi i preračunati planovi koriste 1.1.0.
- **Razlog:** verno podacima, uz ceil (PRD D4) i postojeća pravila Sistema (1.3, 3, 4D, 13.5) gde ona tačno objašnjavaju brojeve; nove konstrukcije se mapiraju na postojeće kolone (`reps`/`repsScheme`, `sets`, `meta`) bez izmene šeme osim enum-a.
- **Fajlovi:** `web/src/lib/engine/{types,blocks,formula,rest,schedule,version}.ts`, `web/src/lib/engine/templates/{zimski,helpers}.ts`, `web/src/lib/engine/elbow/{phases,policy,substitutions,modifiers}.ts`, `web/src/lib/db/schema/enums.ts`, `web/drizzle/0001_maxxing_block_kinds.sql`, `web/drizzle/meta/*`, `web/tests/engine/{golden-zimski,generate,elbow,schedule,blocks,hash}.test.ts`, `web/tests/engine/fixtures/{zimski-golden,golden}.ts`, `web/tests/engine/__snapshots__/generate.test.ts.snap`, `web/tests/integration/plan-services.test.ts`, `Sistem treninga - high reps kalistenika.md` (0, 4D/E/G/H, 5, 6, 7.3, 8, 11, 13.5), `PRD.md` (§3, §3.2, D2, F3.4, §9), `TECH.md` (§4.2).

## D70-ui: MAXXING konstrukcije u UI-ju (TH/BH, penalty, EMOM po krugovima, piramida 1-N-N-1)

- **Kontekst:** D69-engine uvodi `th_bh`, `penalty`, EMOM sa `repsScheme` po krugu i piramidu 1-N-N-1 (`ladder`, `peak.shape: "puna"`). UI, broj serija, tajmeri i status dana ih nisu poznavali; PRD F5 ne kaže kako se prate kaznene serije.
- **Odluka (broj serija, `set-count.ts`):**
  - `th_bh` je u `LADDER_KINDS`: serije = `sets × broj delova`, cilj = deo (`set_index` = serija × delovi + deo). Kvadratići JR/ladder/TH/BH se crtaju u grupama po seriji (`setGroups`), natpis "Serija 2, deo 1" / "Serija 2, stepenik 4" (`setSquareLabel`).
  - Penalty stavka (`meta.penalty.position === item.position`, `isOptionalItem`) je **opciona**: `itemSetCount` joj daje `block.sets` mesta (upis prolazi proveru `setIndex < count`), a `statusSetCount` 0, pa se ne broji u `blockSetCount`/`daySetCount`, `countDaySets` (status dana), istoriji (`cycleSetTotals`) ni u broju serija napretka. Dan je `zavrsen` kad su sve obavezne serije čekirane.
- **Odluka (praćenje kaznenih serija, PRD F5 duh):** `set_log` kaznene stavke, `set_index` = serija glavne vežbe (0…sets−1), **`actual_reps` = broj kaznenih serija posle te serije**, `done` = bar jedna (0 → `done = false`, `actual_reps = null`). `target_reps` ostaje cilj iz plana (ponavljanja jedne kaznene serije, `setTarget`), pa server i outbox ne menjaju pravilo. UI (`PenaltyControls`) ima brojač −/+ po seriji glavne vežbe (2 kolone, mete 44px), "cilj: što manje" i "Ukupno N"; ide kroz postojeći `recordSet` (outbox, LWW), radi offline. U napretku (F5.4) urađen volumen kaznene stavke = `actual_reps × reps` (planirano 0, kao `itemVolume` u engine-u).
- **Odluka (notacija, `notation.ts`):** `th_bh` → "3 × (4 + 5s TH + 3 + 5s TH + 2)", napomena stavke se tada ne ponavlja; formula "Odozdo: ⌈10% × Z 16⌉ = 2, svaki deo +1" + izdržaj. `penalty`: glavna vežba silazno ("27 / 23 / 19 / 15"), kaznena stavka kao red "Penalty set: Sklek 24" sa "posle svakog sečenja" (`penaltyLine` za ceo tekst), pravilo iz `plan_block.text` ispod naslova (kao ABS/HIIT); formula kaznene serije dobija "Jedna kaznena serija posle svakog sečenja; cilj: što manje". EMOM po krugovima → "Krug 1–5: 9 / 8 / 8 / 7 / 6", formula po krugu ("Krug 1: …", uzastopni isti "Krugovi 1–2: …"), bedž "Ponavljanja opadaju po krugu". Piramida puna u JR/ladder → "3 × (1…5…1, vrh 2×)", formula "Zbir ≤ ⌈75% × P 40⌉ = 30" + "Vrh 5 (2×)". JR/ladder/TH/BH se uvek pišu kao ponavljanje šeme (ranije je `sets` = dužina šeme davalo "1 / 2 / 3 / 4"). `capReps` → formula "Plafon: najviše N po seriji" i bedž "Plafon: ≤ N po seriji". Bedževi: `deHeavy: "penalty"` → "Penalty → ravne serije (raspored)" (umesto opšteg "Najteži hvat spušten"), `elbowHoldFrom: "BH"` → "BH → TH, lakat" (žuto, kao ostale lakat oznake). Kružni EMOM (`meta.circuit`) i rotacija pišu pauzu "EMOM 60s, 5 krugova".
- **Odluka (tajmeri, čista logika u `timer/rest.ts`):** `afterSet(block, item, setIndex)` odlučuje šta posle čekiranja: kaznena serija → ništa (radi se odmah, bez tajmera); `th_bh` deo koji nije poslednji → odbrojavanje izdržaja `meta.holds.sec` (panel "Izdržaj", napomena "Izdržaj TH 5s (gore) · Sledeći deo: 3", bez +15s), poslednji deo → pauza bloka (180s); `penalty` glavna serija → pauza 120s; ostalo kao do sada. **Kružni EMOM** (`meta.circuit`, "svaka vežba na svoj minut") ide kao rotacija: interval = jedna vežba, `sets × vežbe` intervala, `set_index` = krug, pa krug r uzima `repsScheme[r]` (natpis "Zgib 9"); napredak "Krug 2 / 5 · vežba 3 / 8" (`emomProgressLabel`). Ovo menja i raniji kružni EMOM Zimskog (ned. 4–5), koji je pogrešno ceo krug od 8 vežbi stavljao u jedan minut. `active_rest` bez trajanja na dugme bloka pokreće štopericu (JR, piramide), a tajmer pauze nosi napomenu izdržaja iz `meta.hold` ("Zadržaj: 4s gore") ili `meta.holds`.
- **Napomena (engine, nije menjano):** u svakom važećem rasporedu Dan 1 ima prioritet 1, pa je penalty Dan 4 uvek na slotu ≥ 2 i engine ga uvek spušta na ravne 70% (D69). Penalty blok se zato u generisanom planu ne pojavljuje; UI ga podržava za slučaj da se pravilo slota promeni. E2E (`tests/e2e/zimski-maxxing.spec.ts`) menja spušteni blok dana ned. 6/Dan 4 SQL-om (samo `trening_e2e`) pravim izlazom engine-a za slot 1 (`expandBlock` istog spec-a, maxevi ciklusa).
- **Odluka (dokumenti):** PRD F8.2 Zimski: ned. 4–5 i 7 su 2 kruga ABS-HIIT sa pauzom 2–3 min, ned. 6 jedan krug (podaci D37/D40, tako engine radi; zatvara odstupanje iz D69). DB §2 `block_kind` + `th_bh`, `penalty`; TECH §11 M2 "(+MAXXING)"; README i čarobnjak više ne opisuju ned. 6–7 kao dizajniranu fazu Intenzitet ("Intenzitet" kao L4 iz Sistema 13 ostaje).
- **Popravke posle vizuelnog pregleda (375px):** doziranje duže od 18 znakova (TH/BH delovi, EMOM po krugovima) je `text-sm`, pa staje u jedan red umesto da "2)" ili "15" padne sam u novi red; kodovi faza Zimskog (`adaptation`, `endurance`, `maxxing`) se na stranici dana prikazuju kao "Adaptation", "Endurance", "MAXXING" (`phaseLabel`), ranije sirovo malim slovima. Bez horizontalnog scroll-a i malih dodirnih meta (layout-report).
- **Provera:** unit (`tests/plan/set-count.test.ts`, `tests/timer/rest.test.ts`, `tests/format/maxxing-notation.test.ts` nad pravim izlazom engine-a), integracioni (`execution-services`: penalty ne menja status, `set_index` ≥ sets odbijen, dan `zavrsen` bez kaznenih serija, volumen u napretku), e2e sa screenshotovima 30–35 na 375px.
- **Fajlovi:** `web/src/lib/plan/set-count.ts`, `web/src/server/services/{sets,history,plan}.ts`, `web/src/lib/format/notation.ts`, `web/src/components/plan/{set-controls,day-tracker,tracker-data,item-row,block-card,block-timer-button}.tsx|ts`, `web/src/components/timer/{rest,timer-store,timer-context,timer-provider,rest-timer,emom-timer}.ts|tsx`, `web/src/app/(app)/novi-ciklus/new-cycle-wizard.tsx`, `web/tests/{plan/set-count,timer/rest,format/maxxing-notation,integration/execution-services}.test.ts`, `web/tests/e2e/{zimski-maxxing.spec.ts,support/state.ts}`, `PRD.md`, `DB.md`, `TECH.md`, `README.md`.

## D71-arch: prelazak na nativnu Android aplikaciju, samo lokalno

- **Kontekst:** korisnik (2026-11-14) uvodi PRD v2 dodatak (adaptivna periodizacija) i menja platformu: aplikacija radi samo na njegovom telefonu, bez javne instalacije.
- **Odluka:** nativna Android aplikacija u **Kotlinu** sa **Jetpack Compose** UI-jem. **Bez servera**: nema Vercela, Neona, Upstash Redisa, Better Auth-a, TOTP-a ni rate limita. Svi podaci su u lokalnoj bazi telefona. PRD v2 §F22.1 (offline/sync) se svodi na "app je uvek offline", pa sync, outbox i idempotentni server upsert otpadaju; idempotency key ostaje samo za lokalne state tranzicije (dupli tap, proces ubijen usred transakcije).
- **Razlog:** jedan korisnik, jedan uređaj; server dodaje troškove, napadnu površinu i sync konflikte bez koristi. Kotlin je preporučen jezik za Android, Compose radi samo sa Kotlinom (Java ne donosi prednost).
- **Fajlovi:** `PRD.md`, `TECH.md`, `DB.md`, `CLAUDE.md`.

## D72-engine: engine se portuje u čist Kotlin modul

- **Odluka:** TS engine (`web/src/lib/engine`, ~8.500 linija) se portuje u Gradle modul `:engine` (čist Kotlin/JVM, bez Android zavisnosti, bez I/O, bez `System.currentTimeMillis()`/`Clock` i slučajnosti; datum procene je eksplicitan ulaz). Golden testovi se prenose kao JUnit 5 testovi. Paritet se dokazuje i JSON fixture-ima koje generiše zamrznuti TS engine (isti ulaz → isti izlaz u oba jezika) za legacy šablone.
- **Razlog:** jedan jezik, nema JS runtime-a ni mostova, determinizam i testabilnost ostaju (PRD v2 F21.3).

## D73-db: Room + SQLCipher, ključ u Android Keystore-u

- **Odluka:** lokalna baza je SQLite preko **Room**-a, šifrovana **SQLCipher**-om (`net.zetetic:sqlcipher-android`). Ključ baze je nasumičnih 32 bajta, čuva se umotan (wrapped) AES ključem iz Android Keystore-a; otvara se tek posle biometrijske potvrde (D74). Postgres-specifično (RLS, `timestamptz`, `jsonb`, enum tipovi) se prevodi u SQLite ekvivalente (TEXT/INTEGER, JSON kao TEXT, enum kao TEXT + CHECK / Kotlin enum konverteri).
- **Razlog:** zdravstveni podaci (bol, simptomi, Hashimoto kontekst) ostaju nečitljivi i ako se fajl baze izvuče sa uređaja.

## D74-security: zaključavanje biometrijom / PIN-om telefona

- **Odluka:** `BiometricPrompt` sa `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` pri pokretanju i posle povratka iz pozadine duže od podesivog vremena (podrazumevano 5 min). Nema lozinke, TOTP-a, sesija, lockout-a ni rate limita (v1 F1 otpada). `android:allowBackup="false"` (backup ide samo kroz D75), `FLAG_SECURE` na ekranima sa zdravstvenim podacima, bez mrežne dozvole osim ako je zatraži neka buduća funkcija.
- **Razlog:** korisnik je izabrao biometriju telefona; brzo i bez dodatne lozinke.

## D75-backup: šifrovani izvoz na Google Drive kroz sistemski picker

- **Odluka:** backup je jedan šifrovan fajl (JSON svih tabela + verzija šeme), šifrovan **backup lozinkom** (Argon2id → AES-256-GCM), nezavisno od Keystore-a, pa se otvara i na novom telefonu. Lozinka se unosi jednom pri podešavanju; za automatski izvoz se čuva umotana Keystore ključem. Odredište bira korisnik kroz Storage Access Framework (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT_TREE`), npr. folder na svom Google Drive-u; app čuva persistable URI. Automatski nedeljni izvoz preko WorkManager-a + ručno dugme; restore uz unos lozinke i pregled verzije. Bez Google Drive API-ja, OAuth-a i Google Cloud projekta.
- **Razlog:** izbor korisnika; Drive provider u SAF-u radi upload sam, a app nema mrežnu logiku.

## D76-platform: minSdk 34, notifikacije i foreground servis

- **Odluka:** telefon je Android 14+, pa `minSdk = 34`, `targetSdk`/`compileSdk` = najnoviji instalirani stabilni (36). Tajmeri pauza/EMOM/beep rade kao foreground servis (tip `specialUse` ili `shortService` prema trajanju, vidi TECH) sa zvukom i vibracijom i pri zaključanom ekranu; lokalni podsetnici (check-in, jutarnji bol log) preko `AlarmManager`/WorkManager-a i `POST_NOTIFICATIONS` dozvole.

## D77-distribution: potpisan release APK, instalacija preko USB/adb

- **Odluka:** release APK potpisan lokalnim keystore-om koji je van gita (putanja i lozinke u `android/keystore.properties`, u `.gitignore`); instalacija `adb install -r` ili prebacivanjem fajla. Bez Google Play-a. Keystore pravi korisnik sam (komanda u TECH-u), jer lozinku bira on.

## D78-checkin: ručni unos sna, puls opcioni i skriven

- **Kontekst:** korisnik nema pametni sat.
- **Odluka:** check-in (PRD v2 F16.1) ima ručni unos sati sna i subjektivnog kvaliteta. Jutarnji puls je opciono polje skriveno iza "Više" (može se izmeriti ručno, 60 s na zglobu), koristi se tek kad postoji dovoljno ličnih merenja. Bez Health Connect integracije u MVP; model podataka ima `source` polje (`manual` / kasnije `health_connect`) da integracija kasnije ne traži migraciju značenja.

## D79-data: Android app počinje od nule

- **Odluka:** nema migracije iz web verzije. Jedini test iz lokalne web baze se ne prenosi (korisnik: "pravimo nešto sasvim novo"). PRD v2 §22 zahtev o uvezivanju legacy ciklusa i `macrocycle_id = null` za stare planove se u Android verziji ne primenjuje; legacy šabloni i golden testovi ostaju kao verzionisana pravila engine-a, ne kao podaci.

## D80-ui: intuitivnost i shadcn/ui kao stilski vodič

- **Odluka:** UI ostaje maksimalno intuitivan (PRD v2 F13.1 "jedan sledeći korak", F22). Izgled prati **shadcn/ui** kao style guide: isti tokeni kao web preset (D02: neutral osnova, zelena primarna, radius, IBM Plex Sans / Source Sans 3 / Geist Mono sa `latin-ext`), prevedeni u Compose `MaterialTheme` (ColorScheme, Typography, Shapes) i set sopstvenih komponenti u duhu shadcn-a (Card, Button varijante, Badge, Sheet, Dialog, Tabs, Progress). Tamna tema, mete ≥ 48dp (Android standard, ≥ 44px iz v1), srpska latinica.

## D81-docs: jedan PRD, ovaj run samo dokumenti i okruženje

- **Odluka:** PRD v2 dodatak se spaja u `PRD.md` (§11–27), a v1 delovi koje v2 menja (§23 tabela) i web/PWA/server zahtevi se prepisuju na mestu za lokalnu Android aplikaciju. `TECH.md` i `DB.md` se prepisuju za Kotlin/Room. U ovom run-u nema koda aplikacije: samo dokumenti i priprema razvojnog okruženja (SDK, alati). `web/` ostaje zamrznut kao referenca (izvor golden fixture-a), Android projekat ide u `android/`.

## D82-infra: Android razvojno okruženje

- **Zatečeno:** JDK 21 (Temurin, `JAVA_HOME` postavljen), Android Studio (2025.3 / build 253), SDK u `%LOCALAPPDATA%\Android\Sdk` (platforme 35 i 36.1, build-tools 34/36.1/37, emulator, AVD `Pixel_9_Pro_XL` sa slikom API 37). Nedostajali su `cmdline-tools`, platforma 36 i promenljive okruženja.
- **Urađeno (2026-11-14):** `cmdline-tools;latest` (16111833, SHA-1 proveren prema Google repo XML-u) u `Sdk\cmdline-tools\latest`; preko novog Android CLI-ja (`android sdk install`, zamena za zastareli `sdkmanager`) instalirani `platforms/android-36` i `platform-tools` 37.0.1. Korisničke promenljive: `ANDROID_HOME` = SDK, `Path` + `Sdk\platform-tools` i `Sdk\cmdline-tools\latest\bin`. Licence su ranije prihvaćene kroz Android Studio; nijedna nova nije tražena.
- **Odluka:** `compileSdk`/`targetSdk` = **36** iako je API 37 dostupan: AGP, Compose i biblioteke imaju najširu podršku za 36; prelazak na 37 je jedna izmena u version catalog-u kad AGP to zvanično podrži. Gradle se ne instalira globalno, projekat koristi Gradle wrapper (pravi se pri inicijalizaciji `android/`).
- **Ostaje korisniku:** uključiti Developer options + USB debugging na telefonu i jednom potvrditi RSA ključ računara (`adb devices`); napraviti release keystore komandom iz TECH-a (lozinku bira sam).

## D83-prd: spajanje PRD v2 i usklađivanje v1 delova

- **Kontekst:** PRD v2 dodatak je pisan pre D69 i za web/server; D71–D81 menjaju platformu.
- **Odluka:**
  - **MAXXING je jedina Zimska verzija.** Dizajnirana faza Intenzitet (`zimski_design_v1`) se ne portuje i ostaje samo u git istoriji i zamrznutom `web/` (D79: nema podataka koji je koriste). AT24/AT25 su prepisani na TS↔Kotlin paritet i MAXXING golden.
  - **PRD §4 D11–D13:**
    - D11: tolerisana doza je `tolerated_reference`, ne donja granica; plafon pobeđuje, doza sme biti 0. `max(2, round(s × V))` ostaje samo legacy pravilo.
    - D12: lakat test upisuje `observed` + RIR, `estimated = observed + RIR`, a training max je podrazumevano `observed`, bez "+2" iz Sistema 13.3.
    - D13: penalty serije se spuštaju na ravne 70% u svim L fazama dok je lakat režim aktivan. Menja L4 iz D69; praktično bez efekta jer je penalty uvek van slota 1 (D70).
  - **Raspored i slotovi:** pravilo bez uzastopnih upper dana važi i NED→PON. Teški stimulus van slota 1 se spušta na istom danu ili izostavlja, ne premešta se.
  - **Retest:** burpi test se dodaje ako je sledeći planirani ciklus Izdržljivost.
  - **Lokalni rad:** ceo engine radi lokalno (otpada v2 F22.1 ograničenje offline generisanja); safety subset važi odmah. Vremenska zona je zona telefona, podrazumevano `Europe/Belgrade`.
  - **Performanse:** "Danas" < 1 s posle otključavanja, generisanje < 2 s, preračun < 1 s.
  - **Wizard:** korak 6 je podešavanje backupa (folder + lozinka, "Kasnije" dozvoljeno).
  - **Telefon bez zaključanog ekrana:** app ne otvara podatke i prikazuje uputstvo. Timeout: odmah, 1, 5 ili 15 min.
  - **Nešifrovani JSON izvoz ostaje** uz potvrdu i upozorenje.
  - **Novi prihvatni testovi AT29–AT34:** backup/restore na drugom telefonu, pogrešna lozinka, auto-lock, nevažeći Keystore ključ, tajmer pri zaključanom ekranu, upozorenje posle 14 dana bez backupa.
  - **Sprint 0:** sada obuhvata Android osnovu i paritet engine-a; migracija legacy ciklusa i sync su izbačeni.
- **Otvoreno:** Sistem (10: max→Letnji, 13.2/14: tolerisano = donja granica, 13.3: +2) nije menjan. PRD važi (§23), a Sistem treba uskladiti posebnim zadatkom.
- **Fajlovi:** `PRD.md`.

## D84-arch: moduli, DI i alati (TECH)

- **Moduli:** `:engine` (čist JVM, uključuje state machine-e, "Danas" resolver i broj serija), `:data` (Room/SQLCipher, kripto, backup), `:core:designsystem`, `:app`; bez feature modula. Paketi `dev.trening.*`, applicationId `dev.trening` (debug `dev.trening.debug`).
- **Ručni DI:** `AppContainer` (proces) + `SessionContainer` (od otključavanja do zaključavanja), bez Hilt-a. Razlog: baza postoji samo dok je app otključana, a to Hilt opsezi ne pokrivaju bez custom komponenti.
- **Alati:**
  - ktlint (sa Compose pravilima) + Android Lint `warningsAsErrors` za bezbednosne provere, bez detekt-a (1.x kasni za K2).
  - `java.time` umesto kotlinx-datetime (minSdk 34, bez desugaring-a).
  - Kotest property testovi kroz JUnit 5 sa fiksnim seed-om.
  - Kover ≥ 90% za `:engine`.
- **Verzije:** polazne verzije (Kotlin 2.2.x, AGP 8.13, Compose BOM 2025.09…) se pinuju u `libs.versions.toml` pri A0. Novije stabilne iz Android Studio template-a se prihvataju uz zapis u DECISIONS.
- **Build:**
  - versionCode = major×10000 + minor×100 + patch.
  - Debug ima `.debug` sufiks, pa debug i release mogu uporedo.
  - A2 prvo prenosi v1 tok ciklusa, a S1 ga uokviruje makrociklusom.
- **Fajlovi:** `TECH.md`, `.gitignore` (Android unosi iz TECH §2.3).

## D85-engine: pravila Kotlin porta i determinizam

- **Verzije:** `ENGINE_VERSION = "2.0.0"`, `LEGACY_RULES_VERSION = "1.1.0"`. Portuju se `letnji_v1`, `beast_v1`, `zimski_maxxing_v2`.
- **Paritet:**
  - `jsRound = floor(x + 0.5)`; `kotlin.math.round` je zabranjen.
  - Isti redosled float operacija, stabilan sort, bez `HashMap` iteracije.
  - `@SerialName` = TS kodovi.
  - Fixture-i se generišu jednom iz zamrznutog `web/` (`web/scripts/export-parity-fixtures.ts`) i commituju; izuzeci idu u `parity-exceptions.json`.
- **Heš:** kanonski JSON po RFC 8785 (JCS, ECMAScript format brojeva) + SHA-256, isti `inputsHash` kao TS (D15). v2 heš obuhvata `{input, ruleConfigId, overrides, on}`.
- **Zaokruživanje u v2:**
  - Legacy `ceil` važi samo u koraku šablona; smanjenja i plafoni idu preko `floor`.
  - Doza 0 se izostavlja (`ZERO_DOSE_OMITTED`).
  - Validator radi fiksnu tačku, najviše 3 prolaza; ako ne konvergira, `assessment_required`.
- **Provenance:** svaka `Modification` ima `stage`, `reason`, `source`, `target`, `before`, `after`, `scope`, `requiresConfirmation`. Engine vraća zatvoren enum reason kodova, srpski tekst pravi `:app`.
- **Konfiguracija:** nepromenljivi `RuleConfig` registar po id-u (`rules-2026.11-v1`). Korisnički pragovi su `RuleOverrides` u granicama; hard stop nema override.
- **Stanja:** `TransitionRunner` radi u jednoj Room transakciji: proveru idempotency key-a (UUID kad se akcija prikaže), guard, `UPDATE … WHERE version = ?`, efekte i audit.
- **Fajlovi:** `TECH.md` §4–5.

## D86-security: ključevi, zaključavanje i oporavak

- **Ključ baze:** AES-GCM Keystore alias `trening.db.kek.v1`. Traži potvrdu pri svakoj upotrebi (`setUserAuthenticationParameters(0, BIOMETRIC_STRONG|DEVICE_CREDENTIAL)`, `CryptoObject`, `setUnlockedDeviceRequired`, StrongBox ako postoji). SQLCipher dobija raw ključ, a kopija u memoriji se briše posle otvaranja.
- **Novi otisak ne poništava ključ:** `setInvalidatedByBiometricEnrollment(false)` na oba ključa (PRD §9). PIN telefona je ionako dozvoljen, pa invalidacija ne bi dodala zaštitu.
- **Oporavak:**
  - Escrow `db_key_escrow.bin = AES-GCM(Argon2id(backup lozinka), dbKey)` u `noBackupFilesDir/keys/`.
  - Ekran `KljucNevazi` se otvara kad god baza ne može da se otvori, sa tri izbora: otključaj lozinkom, vrati iz backupa, ili počni od nule (potvrda kucanjem "OBRIŠI").
  - Stari fajl baze se čuva dok korisnik ne izabere.
- **Zaključavanje:**
  - Tokom treninga, dok radi tajmer servis, auto-lock se odlaže do kraja sesije, najviše 3 h.
  - `FLAG_SECURE` je na celom prozoru i `setRecentsScreenshotEnabled(false)`; debug build sme da ih isključi.
- **Mreža:** `INTERNET` dozvola se uklanja `tools:node="remove"`, a Gradle zadatak `:app:checkNoInternet` proverava spojeni manifest.
- **Fajlovi:** `TECH.md` §6.

## D87-backup: format, ključ i odredište

- **Format `.tgbak`:**
  - Magic "TGBK", verzija i JSON header kao AAD (kdf, so, nonce, šema, verzije).
  - AES-256-GCM nad gzip JSON-om svih tabela; `room_master_table` je izostavljena.
  - Argon2id preko Bouncy Castle (m = 64 MiB, t = 3, p = 1, parametri u header-u). Čist Java, testabilno na JVM-u.
- **Lozinka:** najmanje 12 znakova, unosi se dvaput, bez oporavka. Umotana je aliasom `trening.backup.kek.v1`.
- **Kad se izvozi:**
  - Nedeljni WorkManager izvozi samo dok je sesija otvorena (auto-lock prozor ili trening sa tajmer servisom). Inače upisuje `backupDue`, a izvoz kreće odmah posle sledećeg otključavanja (expedited).
  - Razlog: Keystore ključ bez potvrde bi omogućio dešifrovanje bez korisnika. Odbačena alternativa je zapisana u TECH §7.4.
- **Odredište:**
  - Svaki backup je novi fajl `trening-backup-YYYYMMDD-HHmm.tgbak`; ništa se ne prepisuje i app nikad ne briše stare fajlove.
  - Podrazumevano se bira folder (`ACTION_OPEN_DOCUMENT_TREE`).
  - Ako Drive provajder ne nudi izbor foldera, dospeo backup daje karticu na Danas i notifikaciju; jedan tap otvara `ACTION_CREATE_DOCUMENT` sa datiranim imenom.
  - Treba proveriti na telefonu u A0/A2.
- **Restore:** u jednoj transakciji u privremenu bazu u šemi backupa, zatim Room migracije, `foreign_key_check`/`integrity_check` i atomska zamena fajla. Noviji format ili šema se odbijaju.
- **Rollback:** kopija pre migracije `trening.db.pre-v<n>`; `fallbackToDestructiveMigration` je zabranjen.
- **Upozorenje:** posle 14 dana bez uspešnog backupa, na Danas i kao notifikacija.
- **Fajlovi:** `TECH.md` §7.

## D88-platform: tajmeri, podsetnici i design system

- **FGS tip `specialUse`** (subtype `workout_interval_timer`): `shortService` je ograničen na ~3 min, `mediaPlayback` je semantički pogrešan, a `health` traži nepotrebnu dozvolu.
- **Tajmer:**
  - Monotoni sat (`elapsedRealtime`), stanje u DataStore-u, hronometar u notifikaciji.
  - `PARTIAL_WAKE_LOCK` samo dok odbrojavanje traje.
  - Rezervni alarm `setExactAndAllowWhileIdle` uz `USE_EXACT_ALARM`.
  - Zvuk preko SoundPool + `USAGE_ALARM`, pa se čuje i u nečujnom režimu.
- **Podsetnici:** pri zaključavanju se plan za 7 dana (samo vrsta i vreme) upiše u DataStore, jer je baza u pozadini zaključana. Zakazuju se `AlarmManager.setWindow`, uz ponovno zakazivanje na boot i promenu vremena.
- **UI:**
  - shadcn tokeni preseta (D02) su prevedeni u hex za Compose.
  - Fontovi su u paketu, a Phosphor ikone su vector drawable-i.
  - Za zeleni tekst na tamnoj pozadini koristi se `primaryEmphasis` #00C950 (kontrast ≥ 4.5:1), jer `primary` #016630 ga nema.
  - Komponente imaju prefiks `Tg*`.
- **Fajlovi:** `TECH.md` §8–9.

## D89-db: ključevi, vreme i jedinice

- **Ključevi:** svi PK su `INTEGER PRIMARY KEY AUTOINCREMENT`. `app_meta`, `training_profile` i `wizard_draft` su singletoni (`id = 1`), nema `user_id`. UUID ostaje samo za idempotency key i `installation_id`.
- **Vreme:** trenuci su INTEGER epoch ms UTC. Dani su TEXT `YYYY-MM-DD` u zoni telefona i nikad se ne preračunavaju.
- **Jedinice:** procenti u basis points (`*_bp`), masa u gramima (`*_g`), visina u cm; REAL se ne koristi.
- **Razlog:** restore čuva id-jeve, a AUTOINCREMENT ne vraća stare id-jeve na koje audit pokazuje. Golden poređenje radi bez float greške.

## D90-db: CHECK preko triggera, marker kolone, bez soft delete-a

- **CHECK:** Room ga ne podržava u anotacijama.
  - Prva linija su enum konverteri, koji bacaju izuzetak na nepoznat kod.
  - Druga linija su `chk_*`/`imm_*` triggeri (`RAISE(ABORT)`), generisani iz `DbConstraints.kt` i ponovo instalirani u `onCreate` i posle svake migracije.
- **"Jedan aktivan":** marker kolone (`active_marker`/`current_marker`/`open_marker`/`plan_marker`, vrednost NULL ili 1) sa običnim unique indeksom, umesto parcijalnih indeksa koje Room ne deklariše.
- **Brisanje:**
  - Istorija se čuva statusima i revizijama, bez soft delete-a.
  - CASCADE samo za kompoziciju plana, nacrte i neodrađene snapshot-e; RESTRICT za sve što pokazuje na izvršenje.
  - `foreign_keys = ON`, `secure_delete = ON`.

## D91-db: plan u tri nivoa, sesija i `effective_from`

- **Tri nivoa:**
  - Baseline je `plan_version` 1 (`kind`, `revision_no`).
  - Važeći dan je `plan_day` (`layer = 'plan'`, `current_marker = 1`).
  - Snapshot sesije je kopija dana sa `layer = 'session'` u istim tabelama. `set_log` pokazuje samo na `session` sloj, a započet snapshot je nepromenljiv osim bezbednosnog prekida.
- **Sesija:** tabela `session` (unique `local_date`) nosi status, readiness, RPE, trajanje i razlog preskakanja; zamenjuje v1 `plan_day.status`.
- **Revizija važi od** prvog dana `>= danas` bez započete ili završene sesije, za sve vrste revizija (proširuje D46).

## D92-db: idempotentnost, audit i konkurentnost

- Deterministički idempotency ključevi (npr. `confirm:plan_version:{id}:v{version}`); dnevni logovi su upsert po prirodnom ključu.
- `state_transition` je jedan red po komandi (unique `idempotency_key`). `audit_log` je jedan red po promeni entiteta, sa FK na `state_transition`. Obe tabele su append-only i trajne.
- Optimistic concurrency preko `version` i `based_on_version`.

## D93-db: testovi, training max i povreda

- **Testovi:**
  - `test_battery` + `test_observation` (nepromenljiv posle zaključavanja, sa `conditions_hash` i `comparability`).
  - Retest ciklusa N je ista baterija kao početni test ciklusa N+1 (`cycle.initial_battery_id`), bez kopije (AT14).
- **Training max:** `training_max_revision` je globalna vremenska linija po bazi. `plan_version_training_max` beleži koje revizije je plan koristio (AT21).
- **Povreda:**
  - `injury_state` je jedan red po epizodi (jedna aktivna po regiji), sa kešom L/P faze.
  - `phase_decision` je vezan za epizodu.
  - `pain_log` ima momente `pre_treninga`/`tokom`/`posle`/`sutradan`, regiju, ROM i funkciju.
  - `safety_event` beleži hard stop.
  - v1 `cycle.elbow_mode` i `start_*_phase` su uklonjeni.
- **Statusi ciklusa:** pored PRD F21.2 tu su i `calibrating`, `taper` (iz dijagrama F21.2), `aborted` (ručno prekinut) i `discarded` (okvirni ciklus zamenjen revizijom makrociklusa).

## D94-db: katalog u engine-u, `rule_config` po sadržaju

- **Katalog:** vežbe, protokoli i šabloni nemaju tabele ni kopiju u bazi; baza čuva kodove i verzije (`engine_version`, `template_version`). Jedini seed je `app_meta`. Agregacija po mišićima se računa u Kotlinu.
- **Konfiguracija:** korisnički pragovi su u `training_profile.rule_overrides_json`. Efektivna konfiguracija se čuva jednom u `rule_config` (unique hash), a odluke pokazuju na nju. `inputs_json` se čuva sirov, uz SHA-256.

## D95-db: kodovi vežbi i imena enum vrednosti

- **Nove vežbe:** PRD v2 `decline_pushup` = postojeći `decline_sklek` (Letnji), a `db_lateral_raise` = novi `odrucenje_bucicama`. PRD ID-jevi su opisni (napomena u PRD F20.1).
- **Enum vrednosti:**
  - v1 enum-i zadržavaju srpske vrednosti, a prošireni dobijaju nove srpske (`pre_treninga`, `taper`, `reaktivni_deload`, `bridge`, `pauza`…).
  - Novi v2 enum-i su na engleskom (statusi iz F21.2, `readiness`, `muscle_group`, `spec_priority`).
  - `reason_code` je otvoren TEXT sa registrom u engine-u.
  - Uklonjeni v1 enum-i su mapirani u DB §2.1.
- **Razlog:** kontinuitet sa golden fixture-ima.

## D96-db: baza ili DataStore, restore i retencija

- **Baza:** domenski podaci (raspored, `equipment_item`, prioriteti, Hashimoto kontekst, rehab tekst, pragovi).
- **DataStore:** stanje uređaja (SAF URI, `backupDue` i poslednji izvoz, tajmer, podsetnici, zaključavanje, zvuk). Ne-tajni ključevi DataStore-a idu u backup kao `preferences`; SAF dozvola se ne vraća, jer ne važi na drugom telefonu.
- **Izvoz:** tabele u topološkom redu, sirove vrednosti, očuvani id-jevi. Restore koristi `defer_foreign_keys`, a ostalo je kao D87.
- **Retencija:** sve se čuva trajno, osim redova plana iz odbijenih ili zastarelih revizija, koji se brišu posle 30 dana (zaglavlje sa ulazima ostaje). Rast baze je oko 15–18 MB godišnje.

## D97-db: zahtevi PRD v2 koji nisu direktno u modelu

- **Ne postoji u Android verziji:**
  - §22 legacy migracija (`cycle.macrocycle_id` je NOT NULL, D79).
  - F22.1 server sync.
- **Računa ih engine, ne čuvaju se:** budžet mišića (F15.2), maintenance doza (F14.4), "pouzdanost merenja" (F14.3) i procenjene indirektne serije (F20.4); čuva se samo provenance po stavci. Ako istorija budžeta zatreba, dodaje se u `diff_summary_json`.
- **Otvoreno:**
  - F16.3 "uporedive sesije" nemaju jedinstven ključ uporedivosti. Kolona se dodaje kad engine definiše pravilo.
  - Fotografije i telesne mere (Faza 2) nisu modelovane; za sada postoji samo `body_metric` (masa).
  - Rehab doza je tekst i opcioni `rehab_log`, bez strukture u budžetu.
- **Fajlovi:** `DB.md`.

## D98-process: tiketi za agente i paralelni rad

- **Kontekst:** Implementacija A0–S3 se deli na tikete koje agenti rade paralelno. Korisnik je 2026-11-15 odlučio: tiketi na engleskom, folder `Tickets/` sa podfolderom po fazi, git worktree po tiketu, agenti smeju da commituju i merguju u lokalni `main`, a provere na telefonu su posebni ručni tiketi.
- **Odluka:**
  - Tiketi su `Tickets/Phase-NN-<slug>/TNNN-<slug>.md` sa globalnim ID-jevima T001–T089. `Tickets/Phases.md` daje faze i redosled, `Tickets/README.md` protokol rada, a `Tickets/status.sh` stanje i frontier (tiketi čiji su svi blokeri gotovi).
  - "Blocked by" znači da je blokirajući tiket `done` i mergovan u `main`. Faze služe za orijentaciju; početak određuje frontier.
  - `Run: ALONE` ima samo T088. Ostali tiketi su paralelni jer prefactor tiketi (T001, T004, T006, T009, T016) unapred prave zajednička mesta (D105).
  - Tok rada: claim na `main` (commit samo svog tiket fajla) → worktree na grani `ticket/TNNN-<slug>` → rad → `Status: done` i completion notes → rebase na `main` i `preCommit` → `git merge --ff-only` u lokalni `main`. Push radi samo glavni agent ili korisnik (CLAUDE.md).
  - Odluke tiket upisuje kao `D143`; pravi broj (sledeći slobodan) dodeljuje se pri merge-u, posle rebase-a.
  - Emulator koristi jedan agent u isto vreme (lock fajl). Istovremeno radi najviše 4 tiketa, zbog memorije Gradle daemon-a.
  - Ručni tiketi (`Owner: user`) ne blokiraju agentske tikete.
- **Razlog:** Paralelan rad bez konflikata i bez dve različite odluke o istom pitanju.
- **Fajlovi:** `Tickets/**`.

## D99-backup: format backup fajla (TECH §7.1 i DB §7.2)

- **Kontekst:** TECH §7.1 opisuje binarni kontejner (header sa `schemaVersion: 3`, plaintext `{schemaVersion, exportedAt, tables}`). DB §7.2 opisuje JSON sa `format: "trening-backup"`, `schema_version: 1`, `preferences` i drugačijim spiskom isključenih tabela.
- **Odluka:**
  - **Spoljni fajl je po TECH §7.1:** `"TGBK"` | `u8 format = 1` | `u16 BE headerLen` | header (UTF-8 JSON, autentifikovan kao AAD) | ciphertext | GCM tag 16 B. Header ima `format`, `createdAt` (ISO-8601 UTC), `appVersion`, `schemaVersion`, `engineVersion`, `kdf` i `cipher`, bez zdravstvenih podataka.
  - **Plaintext je gzip JSON-a po DB §7.2:** `format: "trening-backup"`, `format_version: 1`, `schema_version`, `app_version` (`"<versionName> (<versionCode>)"`), `engine_version`, `created_at` (epoch ms), `source_installation_id`, `preferences` (ne-tajni DataStore ključevi) i `tables` (redosled i sirove vrednosti po DB §7.2).
  - `schemaVersion` u header-u, `schema_version` u payload-u i Room verzija baze su ista vrednost, trenutno **1** ("3" u TECH-u je bio primer). Neslaganje znači oštećen fajl.
  - Isključeno je ono što navodi DB §7.2: `room_master_table`, `sqlite_sequence`, `app_meta`, ključevi, SAF URI, stanje tajmera i ostala uređajska stanja.
  - Restore pravi privremenu bazu sa **novim** `dbKey` (TECH §7.6), zatim novo umotavanje ključa i nov escrow.
- **Razlog:** TECH daje kripto kontejner, a DB precizan sadržaj; zajedno su potpuni.
- **Fajlovi:** T008, T053, T061.

## D100-engine: reason kodovi i mesto enum-a

- **Kontekst:** TECH §4.7 traži zatvoren enum (`SLOT_PRE_HEAVY_CAP`…) koji se upisuje kao TEXT. DB §2.3 traži TEXT malim slovima (`initial_plan`…, GLOB `[a-z0-9_]`), delimično sa drugim imenima. Nigde nije rečeno gde žive enum-i iz DB §2.
- **Odluka:**
  - Postoji jedan zatvoren `enum class ReasonCode(val code: String)` u `:engine` `model/`. Konstante su SCREAMING_SNAKE, a `code` je lowercase snake_case (prolazi GLOB iz DB §2.3). Isti `code` ide u bazu i u `provenance_json`.
  - Katalog je unija DB §2.3 i TECH §4.7. Kad oba dokumenta imenuju isti pojam, važi ime iz DB-a: `SLOT_PRE_HEAVY_CAP → slot_heavy_cap`, `INJURY_HARD_STOP → safety_stop`, `DELOAD_PLANNED → planned_deload`, `DELOAD_REACTIVE → reactive_deload`, `DELOAD_INJURY → injury_deload`, `DELOAD_MERGED → deload_merge`, `TAPER → taper`, `READINESS_YELLOW_HOLD → readiness_yellow_single`, `READINESS_YELLOW_REDUCE → readiness_yellow_multi`, `READINESS_RED_STOP → readiness_red`, `READINESS_MISSING_NO_INCREASE → missing_check_in`, `TM_FROM_OBSERVED → tm_initial`, `BUDGET_FAMILY_LIMIT → budget_cap`, `PROGRESSION_WEEKLY_CAP → weekly_growth_cap`, `ROUNDING_CAP_RECHECK → rounding_cap`, `ZERO_DOSE_OMITTED → dose_zero_omitted`, `SPEC_INCLINE_REDUCED → incline_reduced`.
  - Ostali TECH kodovi ostaju, malim slovima (`slot_deheavy`, `injury_phase_cap`, `validator_no_safe_solution`…). Grupa iz TECH-a (`SLOT_*`, `INJURY_*`…) je polje `stage` u `Modification`.
  - Novi kod dodaje tiket kome treba: enum vrednost + srpski tekst u `:app` `format/`, uz napomenu u completion notes.
  - **Svi enum-i iz DB §2** žive u `:engine` `model/` (v1 iz porta `types.ts`, v2 iz T009), sa `code` jednakim stringu iz DB-a. `:data` ih samo konvertuje.
- **Razlog:** Jedna zatvorena lista po enum-u; baza i engine ne mogu da se raziđu.
- **Fajlovi:** T004, T009, T036.

## D101-ui: redosled pravila "Danas"

- **Kontekst:** TECH §5.6 (10 pravila) i DB §5.1 (9 pravila) imaju različit redosled. DB nema unos posle treninga, a TECH stavlja predlog ispred treninga koji je u toku.
- **Odluka:** `resolveNextAction` pobeđuje prvim pravilom koje važi:
  1. nerazrešen `safety_event` → bezbednosno uputstvo / "Potrebna procena" (bez override-a);
  2. `assessment_required` (povreda ili ciklus) → "Potrebna procena";
  3. nema aktivnog makrociklusa ili postoji `wizard_draft` → "Nastavi podešavanje" (korak iz nacrta);
  4. sesija danas `in_progress` → "Nastavi trening";
  5. otvoren predlog (prioritet iz DB §5.1, prikazuje se jedan) → "Potvrdi promenu";
  6. lakat režim, trening juče ili prekjuče bez `sutradan` bol loga → "Jutarnji unos bola";
  7. dan treninga ili testa bez check-in-a → "Kratka provera spremnosti";
  8. dan testa ili kalibracije → "Test" (lista iz `resolveTests`);
  9. dan treninga, check-in urađen, sesija nije počela → "Počni trening";
  10. sesija danas završena ili delimična bez unosa posle treninga → "Kratak unos posle treninga";
  11. kraj ciklusa: retest spremnost, završen ciklus bez potvrđenog sledećeg ili makrociklus u `review` → "Retest" / "Evaluacija";
  12. dan odmora → "Odmor" i sledeći trening.
  - Baneri (backup, lakat upozorenja, izmena dana) se prikazuju iznad i nikad ne menjaju glavnu akciju.
- **Razlog:** Započet trening se ne prekida predlogom (DB). Unos posle treninga ostaje (TECH, PRD F16.1). Check-in ide i pre testa (PRD F18.2).
- **Fajlovi:** T024, T060.

## D102-data: idempotency ključevi

- **Kontekst:** TECH §5.3 kaže da ViewModel pravi UUID v4 kad se akcija prikaže. DB §1.9 traži determinističke ključeve gde god može.
- **Odluka:** Komanda sa prirodnim ključem koristi deterministički ključ iz DB §1.9 (`confirm:plan_version:{id}:v{version}`, `lock:test_battery:{id}:v{version}`, `auto:…:{date}`…). Ostale komande koriste UUID v4 koji ViewModel pravi kad se akcija prikaže (ne pri tapu) i čuva u `SavedStateHandle`, pa ključ preživljava ubijanje procesa. Dnevni logovi su upsert po prirodnom ključu.
- **Razlog:** Deterministički ključ hvata i ponovljen posao WorkManager-a; UUID pokriva ostalo.
- **Fajlovi:** T051, T059.

## D103-ui: koraci wizarda

- **Kontekst:** PRD §5 ima korake za tolerisanu dozu i za backup. DB `wizard_step` nema `tolerated` ni `backup`, a ima `confirm`.
- **Odluka:**
  - `wizard_step` = `goals`, `priorities`, `state`, `tolerated` (samo uz lakat režim), `equipment`, `muscles`, `schedule`, `horizon`, `proposal`, `backup`. Vrednost `confirm` se ne koristi.
  - Potvrda na koraku `proposal` u jednoj transakciji (`completion_key`) pravi profil, makrociklus (`active`) sa revizijom, prvi ciklus (`testing`/`calibrating`) i početnu test bateriju; nacrt zatim prelazi na `backup`.
  - Posle "Sačuvaj" ili "Kasnije" na koraku `backup` nacrt se briše. Dok nacrt postoji, "Danas" vodi na njegov korak (D101, pravilo 3). `POST_NOTIFICATIONS` se traži na kraju koraka `backup`.
- **Razlog:** Redosled iz PRD-a (backup posle predloga), bez gubitka stanja.
- **Fajlovi:** T030 (CHECK za `wizard_step`), T057, T064, T075.

## D104-security: opcije auto-lock-a

- **Kontekst:** PRD F11 i D83 navode odmah, 1, 5 i 15 min; TECH §6.2 navodi 1, 5, 15 i 30 min.
- **Odluka:** Opcije su **odmah, 1, 5 i 15 min**, podrazumevano 5 (PRD važi).
- **Fajlovi:** T006, T034, T056.

## D105-arch: redosled implementacije i tačke proširenja

- **Kontekst:** TECH §12 je sekvencijalan (A0 → A1 → A2 → S0 → S1…), a A2 pravi privremeni v1 tok "novi ciklus" koji S1 kasnije zamenjuje.
- **Odluka:**
  - Rad ide po tiketima (D98) i po zavisnostima, ne strogo po fazama TECH §12. Mapiranje je u `Tickets/Phases.md`.
  - Nema zasebnog v1 toka "novi ciklus": wizard je jedini ulaz u prvi ciklus (ciklus zahteva makrociklus, D97).
  - App uvek pravi plan kroz `buildWeek` (v2 pipeline sa validatorom). Legacy generator je korak 3 tog pipeline-a i osnova za golden i paritet. Sigurnosna pravila iz S0 se ugrađuju odmah, ne kao naknadni "hotfix".
  - Prefactor tačke proširenja:
    - T001: sve zavisnosti u version catalog-u i build fajlovima modula;
    - T004: registar šablona sa placeholder objektima i zajednički tipovi blokova (`BlockModifiers`, `PctQuery`, `ExpandContext`);
    - T006: svi entiteti, konverteri i fajlovi provera po oblasti, DAO-i po oblasti i svi DataStore ključevi;
    - T009: v2 ugovori, svi enum-i i `Engine.kt` fasada koja delegira na funkcije po paketima (stub-ovi);
    - T016: sve rute sa placeholder ekranima, `strings_<feature>.xml`, kanali notifikacija i fabrike zavisnosti po feature-u.
  - Kasniji tiketi menjaju samo svoje fajlove. Dodaci u zajedničke fajlove (DAO-i, `RuleConfig`, `ReasonCode`, `SessionContainer`, `strings_common.xml`, DECISIONS) su append-only; pri konfliktu se zadržavaju obe strane.
- **Razlog:** Paralelan rad bez bacanja koda.
- **Fajlovi:** `Tickets/**`.

## D106-data: šema v1 do prvog pravog release-a

- **Kontekst:** DB §6.1 kaže da je verzija 1 cela šema. Tokom razvoja tiket može otkriti da kolona fali.
- **Odluka:**
  - Do T088 (prvi release sa stvarnim podacima) Room verzija ostaje **1**.
  - Tiketi oblasti (T030–T033) ne commituju `android/data/schemas/`; T043 commituje `1.json`.
  - Kasnija izmena entiteta pre T088 regeneriše `1.json` u istom tiketu (posle rebase-a se fajl ponovo generiše, ne spaja se ručno) i navodi se u completion notes.
  - Instalacije pre T088 su testne i smeju se obrisati (`adb uninstall`).
  - Posle T088 svaka izmena šeme znači novu verziju, migraciju i test (DB §6.1).
- **Razlog:** Nema migracija za podatke koji još ne postoje; od prvog stvarnog unosa važi DB §6.1.
- **Fajlovi:** T030–T033, T043, T088.

## D107-engine: dodatni parity fixture-i po modulu

- **Kontekst:** TECH §10.3 izvozi cikluse, jedinice, kanonski JSON i golden. Bez dodatnih podataka port pojedinačnih modula (katalog, šabloni, blokovi, raspored, lakat) može da se proveri tek kad je ceo generator gotov.
- **Odluka:** Skripta za izvoz fixture-a dodatno izvozi:
  - katalog vežbi;
  - šablone (serijalizovane specifikacije);
  - vektore `expandBlock` po vrsti bloka;
  - vektore mapiranja rasporeda;
  - baze;
  - ABS/HIIT biblioteku;
  - lakat tabele (L0–L4, P0–P4, zamene, modifikatori, projekcija, `proposePhase`).

  Sve ide u `android/engine/src/test/resources/parity/` i u `manifest.json`. `web/` se inače ne menja (CLAUDE.md).
- **Razlog:** Svaki tiket porta je proverljiv sam za sebe.
- **Fajlovi:** T002 i tiketi porta engine-a.

## D108-docs: Sistem usklađen sa PRD-om (zatvara otvoreno iz D83)

- **Kontekst:** D83 je ostavilo otvoreno da Sistem (10: max→Letnji, 13.2/14: tolerisano = donja granica, 13.3: "+2") nije usklađen sa PRD §4 D1, D11–D13. Agenti koji čitaju Sistem dobijali su pravila koja se razlikuju od PRD-a (CLAUDE.md: PRD važi).
- **Odluka:** Tiket T003 menja samo sledeća mesta u `Sistem treninga - high reps kalistenika.md`, svako sa kratkom oznakom "(PRD Dxx)":
  - **10 (korak 2):** izgled → Letnji; max → Zimski (D1).
  - **13.2:** polazni volumen je referentna doza, ne donja granica; plafon faze pobeđuje, doza sme biti 0 (D11). U koloni "Zabranjeno" za L4 dodate penalty serije i jurenje ponavljanja (D13).
  - **13.3:** formula `max(2, round(serije × V))` ostaje kao legacy pravilo, uz napomenu da plafon pobeđuje i da je 0 dozvoljeno (D11). Lakat test vuče upisuje `observed` + RIR, `estimated = observed + RIR`, training max je konzervativan (podrazumevano `observed`), bez "+2" (D12).
  - **13.5:** penalty serije se u lakat režimu zamenjuju ravnim 70% Zs u svakoj L fazi, uključujući L4 (D13).
  - **14:** `tolerisano` je referentna doza (ulaz i redosled primene) (D11).
  - **8 (napomena uz MAXXING):** dodata rečenica da je MAXXING iz podataka jedina Zimska verzija (D2, D83). U Sistemu nije bilo teksta koji dizajniranu fazu Intenzitet prikazuje kao aktuelnu, pa je to samo pojašnjenje.
  - Nijedan broj, procenat ni recept koji koriste golden testovi (Sistem 1.1, 1.3, 7, primeri u 10, 11) nije menjan.
- **Dopuna (T090):** zatvoren je i follow-up iz T003: 13.2 više ne kaže "kreni od L1" nego da generator kreće od L0/P0 kad nema pouzdane prethodne faze, a poslednja potvrđena faza se prenosi samo kad je bezbedno (PRD D5, F7.2). Brojevi i tabele nisu menjani.
- **Razlog:** Jedan izvor pravila za agente; PRD je ostao nepromenjen jer je već bio u pravu.
- **Fajlovi:** `Sistem treninga - high reps kalistenika.md`, T003.

## D109-engine: oblik parity i golden fixture-a (T002)

- **Kontekst:** TECH §10.3 i D107 opisuju šta se izvozi iz zamrznutog TS engine-a 1.1.0, ali ne i oblik fajlova, imena ni šta se radi sa kombinacijama koje engine odbija. Tiketi porta moraju moći da čitaju fixture-e bez dogovora.
- **Odluka:** `web/scripts/export-parity-fixtures.ts` (pokretanje: `pnpm tsx scripts/export-parity-fixtures.ts --out ../android/engine/src/test/resources`) piše u `android/engine/src/test/resources/`:
  - **Oblik:** ključevi sortirani (UTF-16), brojevi kako ih piše `JSON.stringify`, LF i novi red na kraju; bez vremenskih oznaka. Veliki fajlovi (ciklusi, blokovi, lakat, raspored, ABS/HIIT, jedinice) su kompaktni, mali su uvučeni. Drugi pokretanje daje iste bajtove.
  - **Ciklusi:** `parity/cycle-<šablon>-<normal|elbow-<L><P>>-<raspored>-<golden|small|large>.json` = `{ name, input, inputsHash, inputsHashPreimage, output }`; `inputsHashPreimage` je kanonski JSON koji se hešira (za lakše traženje razlike u JCS-u). Raspored: `default`, `two_upper`, `four_upper`, `omitted_day` (3 upper + 1 noge). Maxevi: golden iz fixture-a, `small` (0–5), `large`. Normalni režim nema startne faze (jedna kombinacija), lakat ima L0/P0, L2/P1, L4/P4. Lakat × `four_upper` se ne generiše (4 upper dana u nedelji uvek imaju dva zaredom, `validateSchedule` ga odbija); 27 preskočenih fajlova je u `manifest.json` → `skipped`, svaki sa razlogom. Uz matricu (117 fajlova) ide 21 `cycle-extra-*` slučaj (redni broj ciklusa, eksplicitan šablon, `nextGoal`, bez BUR, podešavanja rehab/prehab, gume, preneti maxevi, `previousMaxes`, tolerisano, start usred nedelje, prestupna godina) i `recompute-*`, `testweek-*`.
  - **Greške su deo parity-ja:** slučaj koji engine odbija ima `output: null` i `error: { type, code?, message }` (npr. `missing_max`, `invalid_schedule`, `invalid_date`); port poredi `type` i `code`, ne tekst poruke. Sve takve datoteke su i u `manifest.json` → `engineErrors`. U vektorima jedinica izuzeci su isto `error`, uz `RangeError` kao tip.
  - **Vektori:** svaki odeljak je niz `{ name, input, output | error }`. Funkcije koje primaju modifikatore (`expandBlock`) dobijaju serijalizabilan opis `ModDesc` (`none`, `slot`, `elbow`, `compose`), a baze se zadaju imenom iz `maxSets`.
  - **Golden:** `golden/{letnji,beast,zimski}.json` sa `data` (broj iz plana), `expected` (engine) i `exceptions`; skripta proverava da je `expected` = `data` + izuzeci (Letnji 36, Beast 40, Zimski 36 dana, od toga 12 MAXXING), pa ne može da izveze fixture koji engine ne ispunjava.
  - **Manifest:** `tsEngineCommit` je poslednji commit koji je menjao `web/src/lib/engine` ili `web/tests/engine/fixtures` (a ne `HEAD`), da commit samih fixture-a ne menja manifest. `manifest.json` ne navodi sopstveni SHA-256.
  - **Pokretanje u worktree-u:** `pnpm` pokušava `install` kad `node_modules` nije pravi folder, pa se u worktree-u koristi `web/node_modules/.bin/tsx` direktno (isti rezultat).
- **Razlog:** Port se proverava modul po modul i bez dogovora o formatu; determinizam omogućava da se razlika vidi u `git diff`.
- **Fajlovi:** `web/scripts/export-parity-fixtures.ts`, `android/engine/src/test/resources/**` (T002).

## D110-infra: Gradle wrapper i verzije alata (T001)

- **Kontekst:** Gradle nije instaliran globalno (D82), a TECH §1 daje samo polazne verzije.
- **Odluka:**
  - Wrapper je generisan iz zvanične distribucije `gradle-8.14.3-bin.zip` sa `services.gradle.org`. SHA-256 `bd71102213493060956ec229d946beee57158dbd89d0e62b91bca0fa2c5f3531` je upoređen sa objavljenim `.sha256` fajlom i upisan kao `distributionSha256Sum` u `gradle-wrapper.properties`. `gradle-wrapper.jar` je commitovan.
  - Sve verzije iz TECH §1 su se razrešile bez izmene (Kotlin 2.2.20, AGP 8.13.0, KSP 2.2.20-2.0.3, Compose BOM 2025.09.01, Room 2.8.1, SQLCipher 4.10.0, `de.mannodermaus.android-junit5` 1.14.0.0, Kotest 6.0.3, Kover 0.9.2, ktlint plugin 13.1.0 / ktlint 1.7.1 / compose-rules 0.4.27 i ostale).
  - Dodate verzije koje TECH ne navodi: `activity-compose` 1.11.0, `core-ktx` 1.17.0, `androidx.test` runner/core 1.7.0 i `ext:junit` 1.3.0, JUnit BOM 5.13.4 (jupiter, vintage, platform-launcher), JUnit 4.13.2, `sqlite-framework` 2.6.1 (uz `sqlite`, potreban za SQLCipher open helper).
  - **Espresso 3.7.0** se eksplicitno dodaje u `androidTest` svih Android modula: Compose `ui-test` povlači 3.6.x, koji na emulatoru API 37 pada sa `NoSuchMethodException: InputManager.getInstance`.
  - Repozitorijumi su `google()` (sa filterom grupa), `mavenCentral()` i `gradlePluginPortal()` samo za plugin-e; `FAIL_ON_PROJECT_REPOS`.
- **Razlog:** Reproduktivan build bez globalne instalacije; provera checksum-a štiti od izmenjene distribucije.
- **Fajlovi:** `android/gradle/wrapper/*`, `android/gradle/libs.versions.toml`, `android/settings.gradle.kts`.

## D111-build: kapije kvaliteta i izvedeni Gradle zadaci (T001)

- **Kontekst:** TECH §2.4, §6.5 i §11 opisuju ciljeve, ali ne i tačnu realizaciju u Gradle-u.
- **Odluka:**
  - `preCommit` (root) = `ktlintCheck`, `lintDebug`, `test` svih modula, `:engine:koverVerify` i dodatno `:app:checkNoInternet` (jeftino, a štiti D71).
  - `:app:checkNoInternet` čita spojeni release manifest kroz AGP `SingleArtifact.MERGED_MANIFEST` i pada na `INTERNET` ili `ACCESS_NETWORK_STATE`. Manifest uklanja **obe** dozvole sa `tools:node="remove"` (`work-runtime` 2.10.5 dodaje `ACCESS_NETWORK_STATE`; TECH §6.5 pominje samo `INTERNET`). Posledica za T0xx sa WorkManager-om: nedeljni backup worker ne sme koristiti mrežna ograničenja (`NetworkType`).
  - `:engine:checkNoAndroidDeps` razrešava `compile/runtime/testCompile/testRuntime` classpath i pada na grupu `android*`, `androidx*`, `com.android.*`, `com.google.android.*` (direktno ili tranzitivno); `compileKotlin` zavisi od njega, pa pada svaki build koji uključuje `:engine`. `:engine` još koristi `-Xjdk-release=17` (nema JDK API-ja novijih od 17) i `allWarningsAsErrors`.
  - Kover pravilo `minBound(90)` samo na `:engine`.
  - Unit testovi Android modula rade samo za `debug` (`enableUnitTest = false` za `release`): Compose `ui-test-manifest` je debug-only, pa bi release varijanta pala bez koristi.
  - Android Lint: bezbednosne provere (`AllowBackup`, `ExportedReceiver/Service/ContentProvider`, `HardcodedDebugMode`, `UnsafeIntentLaunch`, `UnspecifiedImmutableFlag`, `SetJavaScriptEnabled`, `WorldReadableFiles`…) su `error`; lista je u root `build.gradle.kts` (`securityLintChecks`).
  - ktlint je primenjen na root i sve module (osim kontejnera `:core`), sa `ktlint_official`, max linija 120 i Compose pravilima.
  - Release bez `android/keystore.properties` se pravi nepotpisan (`app-release-unsigned.apk`) uz `WARNING` na kraju `assembleRelease`; TECH §11.4 navodi `app-release.apk`, što važi tek kad postoji keystore. Build skript ne ispisuje lozinke.
  - `BuildConfig.SECURE_SCREENS`: release uvek `true`; debug `true` osim sa `-Papp.debugSecureScreens=false` (TECH §6.5).
  - `:app` ima privremenu platformsku temu (`Theme.Material.NoActionBar`) bez AppCompat/Material Components zavisnosti i debug ime aplikacije "Trening (debug)".
- **Razlog:** Svi kasniji tiketi samo dodaju kod; kapije su ispitane negativnim testovima (INTERNET u manifestu, androidx u `:engine`).
- **Fajlovi:** `android/build.gradle.kts`, `android/app/build.gradle.kts`, `android/engine/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`, `android/.editorconfig`.

## D112-ui: tokeni design systema, imena i odstupanja od TECH 9.1–9.3 (T007)

- **Kontekst:** TECH 9.1 navodi i `TgTheme.colors` i `Tg.colors`/`Tg.type.dose`; `ring` je "50% alpha"; `chart-1…5` su "`#E5E5E5`… `#404040`"; M3 `ColorScheme` ima uloge (tertiary, errorContainer, surfaceTint) koje shadcn nema.
- **Odluka:**
  - `TgTheme` je i `@Composable` funkcija (tema) i `object` sa `colors`, `spacing`, `type`; `typealias Tg = TgTheme` daje kraći oblik iz TECH-a. `TreningTheme` iz T001 ostaje kao tanak alias dok T016 ne pređe na `TgTheme`.
  - Tri `staticCompositionLocalOf` (`LocalTgColors`, `LocalTgSpacing`, `LocalTgType`) su dozvoljeni u compose-rules kroz `compose_allowed_composition_locals` u `android/.editorconfig` (jedina izmena zajedničkog fajla). Drugi `CompositionLocal` i dalje ne prolazi ktlint.
  - `TgColors.ring` je puna `#737373`, a `ringFocus` isti ton sa 50% alfa (okvir fokusa). `warningContainer` je `#FFB900` sa 10% alfa. `border`/`input` su bela 10% / 15% alfa (`outlineVariant` / `outline`).
  - `chart[0..4]` = `#E5E5E5, #A3A3A3, #737373, #525252, #404040` (neutralna skala sa krajevima iz TECH-a). Tačna konverzija oklch vrednosti sa weba bi dala `#D4D4D4 … #262626`, a poslednja je skoro nevidljiva na `#0A0A0A`.
  - Uloge koje shadcn nema: `errorContainer` = destructive 15% preko pozadine unapred spojeno `#2F1818` (tekst `error` na njemu je ≥ 4.5:1); `tertiary` = `primaryEmphasis` (`onTertiary` `#0A0A0A`), `tertiaryContainer` = secondary; `inversePrimary` = `primaryEmphasis`; `surfaceTint` = prozirno (ravan izgled bez tonalnih senki, ivice kao u shadcn-u). Nijedna uloga ne ostaje M3 podrazumevana (test).
  - Tipografija: naslovi (`headline*`, `title*`) Source Sans 3 600/700; `body*`/`label*` IBM Plex Sans 400/500; `display*` Geist Mono 600 sa `tnum` (veliki brojevi, `displayLarge` 64sp = tajmer). `TgTheme.type` dodaje `timer` (64sp), `dose` (20sp, 500) i `number` (16sp, 500), svi Geist Mono + `tnum`. Ostale vrednosti (headlineLarge 32, headlineSmall 24, titleSmall 16, bodySmall 12, labelMedium 12, labelSmall 11, displayMedium 44, displaySmall 36) nisu u TECH-u pa su izvedene iz M3 skale.
  - Razmaci `TgSpacing` imaju i `gutter` 16, `touchTarget` 48 i `primaryAction` 56 (TECH 9.2, 9.5); radijusi su u `TgRadius` (8, 11, 14, 20, 25).
- **Razlog:** Jedan izvor tokena u kodu koji test poredi sa TECH-om; odstupanja su mala i ne menjaju vizuelni jezik.
- **Fajlovi:** `android/core/designsystem/src/main/kotlin/dev/trening/designsystem/theme/Tg*.kt`, `android/.editorconfig`, T007.

## D113-ui: fontovi, ikone i licence (T007)

- **Kontekst:** TECH 9.3 traži pakovane statičke TTF fontove sa latin-ext i licence u `assets/licenses/`; D02 navodi Phosphor ikone; T007 dozvoljava samo preuzimanje sa zvaničnih upstream izvora.
- **Odluka:**
  - **Fontovi** (nepromenjeni TTF iz zvaničnih repoa, SIL OFL 1.1) u `core/designsystem/src/main/res/font/`: Source Sans 3 `Semibold` 600 i `Bold` 700 (`adobe-fonts/source-sans`, grana `release`, `TTF/`), IBM Plex Sans `Regular` 400, `Medium` 500, `SemiBold` 600 (`IBM/plex`, `packages/plex-sans/fonts/complete/ttf/`), Geist Mono `Regular`, `Medium`, `SemiBold` (`vercel/geist-font`, `fonts/GeistMono/ttf/`). Samo težine iz TECH 9.3, bez kurziva i ostalih težina (APK ostaje manji). Tačni URL-ovi i commit SHA su u `assets/licenses/SOURCES.txt`.
  - **Licence** su u `core/designsystem/src/main/assets/licenses/` (`SourceSans3-OFL.txt`, `IBMPlexSans-OFL.txt`, `GeistMono-OFL.txt`, `Phosphor-MIT.txt`, `SOURCES.txt`). To je Android `assets` biblioteke: spajaju se u APK, pa ekran "O aplikaciji" (T056) čita `context.assets.open("licenses/…")` bez nove zavisnosti.
  - **Phosphor** (`phosphor-icons/core`, MIT): SVG-ovi `regular` za sve ikone iz tiketa i `fill` za aktivne stavke donje navigacije (house, calendar-blank, chart-line-up, gear). Svaki je jedna putanja u viewBox 256, pa je prepisan u vector drawable (`ic_ph_<ime>.xml`, 24dp, isti `pathData`, `fillColor` crna, boja se postavlja tintom). Konstante su u `TgIcons` (`@DrawableRes val`, ne `const`, jer AGP generiše ne-konstantne R ID-jeve), prikaz kroz `TgIcon`. Navigacija: Danas = house, Plan = calendar-blank, Napredak = chart-line-up, Podešavanja = gear.
  - **Provera latin-ext** radi `TgFontsTest` bez Androida: parsira `cmap` (formati 4 i 12) i `OS/2.usWeightClass` iz svakog TTF-a i traži č ć š ž đ Č Ć Š Ž Đ, cifre i znakove notacije (× – − · …); proverava i da se težine u `FontFamily`-jima teme poklapaju sa fajlovima.
- **Razlog:** Ponovljiva provera umesto ručnog pregleda; jedan skup fajlova bez preuzimanja u runtime-u (D88).
- **Fajlovi:** `android/core/designsystem/src/main/res/font/*`, `android/core/designsystem/src/main/res/drawable/ic_ph_*.xml`, `android/core/designsystem/src/main/assets/licenses/*`, `TgTypography.kt`, `TgIcons.kt`, T007.

## D114-backup: kontejner, greške i granice čitanja `.tgbak` (T008)

- **Kontekst:** D99 definiše raspored fajla i polja, ali ne kaže šta je `format` u header-u (TECH §7.1 ima broj `1`, D99 samo "`format`"), kako se razlikuju strukturalna oštećenja od pogrešne lozinke, ni gde je gornja granica KDF parametara koji se čitaju iz neautentifikovanog header-a.
- **Odluka:**
  - Kod je `:data` paket `dev.trening.data.backup` (`BackupContainer`, `BackupHeader`, `BackupPayload`, `BackupException`, `BackupFileName`, `BackupPasswordPolicy`, `KdfParams`, interni `BackupCrypto`); bez Android/Room klasa, testovi su obični JVM. API radi nad `ByteArray`: `BackupContainer.write(payload, password, kdf, random)`, `readHeader(bytes, supportedSchemaVersion)` (pregled pre lozinke) i `read(bytes, password, supportedSchemaVersion)`. SAF, tokovi i čitanje baze su T053 / T061; `supportedSchemaVersion` je Room verzija koju prosleđuje pozivalac.
  - Header `format` je **broj** (kao u TECH §7.1) i mora biti jednak bajtu posle magic-a. Payload `format` je string `"trening-backup"` (DB §7.2). `createdAt` u header-u je `Instant.ofEpochMilli(created_at).toString()` (ISO-8601 UTC), pa paket ne čita sat.
  - Greške (`BackupException`): `WrongPasswordOrCorrupt`, `NewerFormat(found, supported)`, `NewerSchema(found, supported)`, `HeaderMismatch(header, payload)`. **Sva strukturalna oštećenja** (loš magic, skraćen fajl, `format` 0, nevalidan JSON header-a ili payload-a, loš base64, pogrešan alg/dužina soli/nonce-a, gzip greška) su `WrongPasswordOrCorrupt`; ne postoji zasebna greška "nije backup", da se ništa ne otkriva. Redosled: bajt `format` > 1 → `NewerFormat`, pa `schemaVersion` iz header-a > podržane → `NewerSchema` (oba bez KDF-a i bez dešifrovanja), zatim KDF + GCM, gunzip, payload `format`, `format_version` > 1 → `NewerFormat`, header šema ≠ payload šema → `HeaderMismatch`. `schemaVersion` < 1 je oštećenje.
  - Posledica redosleda: izmenjen header koji "kaže" noviju šemu daje `NewerSchema` pre provere autentičnosti (header je u tom trenutku neautentifikovan). To je poruka "ažuriraj aplikaciju", bez štete.
  - Čitanje prihvata samo KDF parametre u opsegu m = 8·p…256 MiB, t = 1…16, p = 1…8 (`KdfParams.isReadable`); van opsega je oštećenje. Razlog: parametri se čitaju pre dešifrovanja, pa bi izmenjen fajl sa m = 2 GiB srušio telefon (OOM). Produkcioni parametri (64 MiB, t = 3, p = 1) ostavljaju prostor za pojačavanje. Raspakovani payload je ograničen na 256 MiB (gzip bomba).
  - Provere u `read` ne porede `appVersion`/`engineVersion` header-a sa payload-om; AAD ih već štiti, a ticket traži samo šemu.
  - `BackupPayload.tables` je `Map<String, List<Map<String, JsonPrimitive>>>`: jedan ključ po tabeli (`plan_day` je jedna lista, iako DB §7.2 spominje dva sloja u redosledu umetanja), vrednosti su `JsonPrimitive`/`JsonNull`, nikad ugnježden JSON. Redosled umetanja određuje T053 / T061.
- **Dopuna (T090):** gornja granica memorije KDF-a je **128 MiB** (`KdfParams.MAX_M_KIB`), ne 256 MiB: produkcija je 64 MiB (rezerva za budući jači KDF ostaje), a 256 MiB je na telefonu preveliko za fajl iz neautentifikovanog header-a. `BackupContainer.read` hvata `OutOfMemoryError` pri izvođenju ključa i vraća `WrongPasswordOrCorrupt` (ključ i lozinka se i dalje brišu u `finally`). `BackupCrypto.decrypt` prima `(input, offset, length)` pa `read` ne pravi kopiju celog tela. Čitanje i pisanje fajla kao stream (a ne ceo fajl više puta u memoriji) je kriterijum T053 i T061.
- **Razlog:** Jedan nerazlučiv ishod za pogrešnu lozinku i oštećenje (T008), odbrana od DoS-a preko header-a, i čist API koji T053 / T061 samo pozivaju.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/backup/*`, `android/data/src/test/kotlin/dev/trening/data/backup/*`, T008.

## D115-backup: lozinka i ime fajla (T008)

- **Kontekst:** PRD F12.6 i TECH §7.1 kažu "najmanje 12 znakova", NFC/UTF-8 i ime `trening-backup-YYYYMMDD-HHmm.tgbak` sa `-2`, `-3`…, ali ne kako se broje znaci, kojim redom se prijavljuju greške ni da li je poređenje imena osetljivo na velika slova.
- **Odluka:**
  - Dužina se računa u Unicode code point-ovima **posle NFC normalizacije** (11 puta "e" + kombinujući akcent je 11 znakova). Poređenje oba unosa je takođe posle NFC. Pravila su samo dužina i jednakost (razmaci se ne skraćuju, nema pravila o klasama znakova). Redosled provere: `TooShort`, pa `Mismatch`; ishod `PasswordCheck` (`Valid`, `TooShort(minLength, length)`, `Mismatch`) ne sadrži tekst lozinke. KDF uvek normalizuje lozinku u NFC UTF-8, pa isti fajl otvara složena i rastavljena varijanta; bajtovi lozinke i ključ se brišu (`fill(0)`) posle upotrebe, a paket ništa ne loguje niti čuva.
  - `BackupFileName.generate(now: Instant, zone: ZoneId, existing: Set<String>)` koristi `Locale.ROOT` (uvek ASCII cifre), a poređenje sa postojećim imenima je **bez obzira na velika i mala slova** (SAF provajderi se razlikuju). Sufiksi su `-2`, `-3`…, uzima se prvi slobodan. Isto lokalno vreme koje se ponovi pri prelasku na zimsko dobija sufiks.
- **Razlog:** Pravila su deterministička i testabilna; nikad se ne vraća ime koje već postoji.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/backup/BackupPasswordPolicy.kt`, `BackupFileName.kt`, T008.

## D116-data: skelet entiteta, vlasništvo fajlova i placeholder konverteri (T006)

- **Kontekst:** T030–T033 rade paralelno na istom modulu `:data`, a DB §3 ima 34 tabele sa FK-ovima koji idu preko oblasti (npr. `session` ↔ `plan_day`, `cycle` ↔ `plan_version`). Room KSP odbija `@TypeConverters` holder bez ijedne `@TypeConverter` metode.
- **Odluka:**
  - Svih 34 entiteta je registrovano u `TreningDatabase` v1 sa strukturnim kolonama: PK, FK kolone sa pravilom brisanja iz DB §1.7 (CASCADE samo za kompoziciju plana, nacrte i snapshot izmene; RESTRICT ka istoriji izvršenja i ka `rule_config`; SET NULL za pomoćne veze), marker kolone sa unique indeksima iz DB §1.6, `version`, `created_at`/`updated_at` i kolone koje ulaze u unique indekse (`sequence_no`, `revision_no`, `local_date`, `date`, `position`, `set_index`, `test_code`, `base_code`, `region`, `moment`, `side`, `location`, `phase_kind`, `muscle_group`, `exercise_code`, `variant_code`, `entity_type`/`entity_id`, `config_hash`, `idempotency_key`). Svaka FK kolona ima indeks (DB §1.8). Ciklične reference (`macrocycle.current_revision_id`, `cycle.current_plan_version_id`, `cycle.initial_battery_id`) su nullable.
  - Enum kolone se u skeletu čuvaju kao `String`; tiket oblasti ih menja u enum iz `:engine` (D100) uz konverter. `rule_config_id` je `NOT NULL` gde to DB kaže, pa testovi prvo upisuju `rule_config` red.
  - Vlasništvo (marker `// T03x` u svakom fajlu): **T030** = `ProfileEntities.kt`, `AuditEntities.kt`, `ProfileConverters.kt`, `ProfileConstraints.kt`, `ProfileDao.kt`, `AuditDao.kt`; **T031** = `MacrocycleEntities.kt`, `CycleEntity.kt`, `TestEntities.kt`, `MacrocycleConverters.kt`, `MacrocycleConstraints.kt`, `MacrocycleDao.kt`, `CycleDao.kt`, `TestDao.kt`; **T032** = `PlanEntities.kt`, `SessionEntities.kt`, `PlanConverters.kt`, `PlanConstraints.kt`, `PlanDao.kt`, `SessionDao.kt`; **T033** = `InjuryEntities.kt`, `RecoveryPhaseEntity.kt`, `SpecializationEntities.kt`, `InjuryConverters.kt`, `InjuryConstraints.kt`, `InjuryDao.kt`; **T043** = `Migrations.kt`; **T053/T061** = `BackupDao.kt`. `TreningDatabase.kt`, `TreningDatabaseCallback.kt`, `converter/CommonConverters.kt`, `converter/EnumCodec.kt`, `constraint/{Constraint,ConstraintSql,DbConstraints}.kt` i `prefs/` su zajednički (samo dodavanje). Ako tiket oblasti mora da doda ili ukloni entitet, menja i listu `entities` u `TreningDatabase.kt` (jedan red).
  - Svaki converter holder nosi placeholder konverter (`<Oblast>ConverterPlaceholder`) da prođe Room validaciju; tiket oblasti ga briše kad doda prvi pravi konverter. Svaki tip se konvertuje u tačno jednom holderu.
  - DAO-i po oblasti (DB §1.1 imena) imaju samo `@Insert` metode po entitetu; tiket oblasti dodaje upite na kraj. `android/data/schemas/` nije u `.gitignore` (D106: T043 ga commituje); tiketi ga ne dodaju, jer koriste `git add <putanje>`.
- **Razlog:** Svaki tiket oblasti menja samo svoje fajlove, a skelet se kompajlira i poštuje FK-ove i brisanje iz DB §1.7 odmah.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/db/**`, `TreningDatabase.kt` (T006).

## D117-data: JSON provere nisu proverljive u Robolectric-u (T006)

- **Kontekst:** DB §1.5 traži `json_valid()` u `chk_*` trigerima za `*_json` kolone. Nativni SQLite u Robolectric-u 4.16 je verzija 3.32.2 bez JSON funkcija: svaki INSERT/UPDATE u tabelu sa takvim trigerom pada sa `no such function: json_valid`.
- **Odluka:**
  - `Constraint.usesJsonFunctions` prepoznaje uslove koji zovu `json_*`; `DbConstraints.withoutJson` je `all` bez njih. `TreningDatabaseCallback` prima listu provera (podrazumevano `DbConstraints.all`), a `TestDatabases.inMemory()` (Robolectric) prosleđuje `withoutJson`.
  - JSON provere se u Robolectric testovima zato ne izvršavaju. Tiketi oblasti proveravaju njihov generisani SQL (`Constraint.createSql()`, kao `ConstraintTest`), a rad na pravom SQLCipher-u pokriva instrumentovani smoke test u T043 (treba da proveri i da SQLCipher build ima JSON). Ako SQLCipher 4.10.0 nema JSON, `ConstraintSql.badJson` se menja u T043 (npr. samo provera `substr` prvog znaka), uz novu odluku.
  - Migracioni testovi (T043, `MigrationTestHelper` pod Robolectric-om) takođe zovu `DbConstraints.reinstall(db, DbConstraints.withoutJson)`.
- **Razlog:** Svi ostali triggeri (enum, opsezi, datumi, markeri, `imm_*`) rade u Robolectric-u, pa tiketi oblasti ostaju proverljivi bez uređaja, a samo JSON ostaje za instrumentovani test.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/db/constraint/Constraint.kt`, `DbConstraints.kt`, `TreningDatabaseCallback.kt`, `android/data/src/test/kotlin/dev/trening/data/db/TestDatabases.kt`.

## D118-data: DataStore ključevi, backup skup i testovi bez fajla (T006)

- **Kontekst:** D96 i DB §1.10 nabrajaju uređajska stanja u Preferences DataStore-u, a D99 isključuje deo njih iz backupa. TECH §7.3 daje režime odredišta (folder, fajl po fajl). DataStore 1.1.7 na Windows JVM-u ne uspeva drugi upis u isti fajl (`File.renameTo` ne prepisuje postojeći fajl).
- **Odluka:**
  - Svi ključevi su u `prefs/PreferenceKeys.kt` (`lock_timeout_min` sa opcijama 0/1/5/15, podrazumevano 5 (D104), `sound_enabled`, `vibration_enabled`, `keep_screen_on` (sve podrazumevano `true`), `reminder_plan_json`, `backup_folder_uri`, `backup_mode` (`folder`/`file_by_file`, podrazumevano `folder`), `backup_due` (`false`), poslednji uspeh (vreme + ime fajla), poslednji pokušaj (vreme, ishod, ime fajla, razlog), `timer_state_json`). Tipizovan pristup je `AppPreferences` (`Flow` čitanja sa podrazumevanim vrednostima, `suspend` upisi). `recordBackupSuccess` upisuje uspeh i pokušaj i skida `backupDue` u jednom upisu; `recordBackupFailure` ne dira poslednji uspeh i `backupDue`. Neispravan sačuvan JSON ili nepoznata vrednost vraća podrazumevanu, nikad ne baca.
  - `PreferenceKeys.BACKED_UP` (ključevi koji idu u backup kao `preferences`, D96/D99): `lock_timeout_min`, `sound_enabled`, `vibration_enabled`, `keep_screen_on`, `reminder_plan_json`. SAF URI, režim odredišta, `backup_due`, status izvoza i stanje tajmera ostaju na uređaju. Ključevi se samo dodaju, ime je deo trajnog formata.
  - `ReminderPlan` i `TimerState` su `@Serializable` modeli sa podrazumevanim vrednostima (T084 i T035/T044 ih smeju proširiti dodavanjem polja sa default-om). `TimerState.kind` je `String` (vrstu definiše port tajmera u T035).
  - JVM testovi koriste `InMemoryPreferencesStore` (implementacija `DataStore<Preferences>`), a ne fajl; `AppPreferences.from(context)` koristi pravi DataStore (`preferencesDataStore`, ime `trening_prefs`).
- **Razlog:** Svi kasniji tiketi (T034, T053, T056, T044, T084) dobijaju gotove ključeve bez izmene zajedničkog fajla; testovi ne zavise od platforme.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/prefs/**`, `android/data/src/test/kotlin/dev/trening/data/prefs/**`.

## D119-engine: model, JSON konfiguracija i registar sablona (T004)

- **Kontekst:** TECH 4.3 daje pravila porta, ali ne i oblik unija bez oznake (`PeakSpec`, `LadderTarget`, `extraSec`), `meta` bloka, `Partial<BlockModifiers>` ni registra sablona. Tiketi porta moraju da se oslone na isti model bez dogovora.
- **Odluka:**
  - **Unije sa `"kind"`:** svaka vrsta bloka je zaseban podtip `BlockSpec` (22 komada, `@SerialName` = TS kod; `superset`/`kompleks`, `piramida_*`, `jr`/`ladder`, `abs`/`hiit` dele oblik ali ne i klasu, jer kotlinx trazi jedan `@SerialName` po klasi). `RestSpec` je isto sealed (`Auto` je deo unije). `PeakSpec`, `LadderTarget` i `RestExtra` nemaju oznaku u TS-u, pa ih bira `JsonContentPolymorphicSerializer` po prisutnom polju. `PhaseHistoryEntry` ima `kind` "L"/"P" (`Elbow`/`Dips`).
  - **JSON:** `EngineJson` = `classDiscriminator "kind"`, `explicitNulls=false`, `encodeDefaults=true`, `ignoreUnknownKeys=false` (fixture koji ima polje van modela pada). Ulazni modeli imaju samo `T? = null` kao podrazumevano, pa `inputsHash` ostaje isti kao u TS-u. `TemplateWeek.rounding` je `"ceil"` po defaultu.
  - **`BlockMeta` je `typealias` za `JsonObject`** (kljucevi zavise od vrste bloka i sablona, a nepoznati se prenose). Tipizovan pristup: `MetaKeys`, `DescendingMeta`, `PeakMeta`, `HoldsMeta`, `PenaltyMeta`, `SetFormula`, `metaOf`, `with`. Novi poznati kljuc dodaje tiket kome treba.
  - **Brojevi:** serije/ponavljanja/sekunde `Int`, procenti `Double`. Vektori `units.json` u kojima TS odbija necelobrojni "ceo broj" (`reps(0.5, 1.5)`, `pyramidScheme` sa vrhom 2.5) nisu izrazivi sa `Int` parametrima: tip ih iskljucuje, a `FormulaUnitsTest` proverava da je ocekivana greska bas ta.
  - **`jsRound`** je tacan JS `Math.round` (`floor(x)`, pa +1 ako je razlomak >= 0.5), a ne doslovno `floor(x + 0.5)`: taj izraz daje pogresan rezultat za `0.49999999999999994` i za |x| >= 2^52. Za sve ostale ulaze je identican. `kotlin.math.round` se nigde ne koristi (`EngineHygieneTest` skenira `src/main`).
  - **Zajednicki ugovori blokova (D105):** `BlockModifiers` (svi hook-ovi popunjeni, identitet), `PartialModifiers` (= TS `Partial<BlockModifiers>`, `null` = hook nije zadat, `resolve()` = `{...IDENTITY, ...partial}`), `IDENTITY_MODIFIERS`, `PctQuery`, `VolumeQuery`, `SubstituteQuery`, `DraftItem`, `ExpandContext`. `composeModifiers` ostaje u `schedule/` (T015). `scaleSets`/`scalePeak` su u `formula/` (TS ih ima u `elbow/modifiers.ts`; T058 ih uvozi).
  - **Registar sablona:** `Templates` nabraja objekte `LetnjiTemplate`, `BeastTemplate`, `ZimskiTemplate` (interfejs `TemplateDefinition`: id, verzija, cilj, broj nedelja, `weeks`), `DeloadTemplate` i `TestWeekTemplate`, svaki u svom fajlu kao placeholder (`TODO("T012"/"T013"/"T014"/"T021")`). `Templates.byVersion` za nepoznatu verziju baca `EngineException("unknown_template")`. `zimski_design_v1` nije u registru (D83).
  - **Ulazi legacy generatora** (`CycleInput`, `TestWeekInput`, `TestWeekPlan`, `TestInput`, `FixedItemSettings`, `ToleratedVolume`, `ElbowPhases`, `PhaseHistoryEntry`) zive u `model/LegacyInputs.kt`; T011/T021/T068 ih uvoze umesto da ih ponovo definisu. `GeneratedPlan` i ostali izlazi su u `model/Generated.kt`.
  - Greske: `EngineException(code, message)` je TS `EngineError`; TS `RangeError` formula je `IllegalArgumentException`.
  - `WeekKind` i `TestProtocol` imaju samo v1 vrednosti; v2 dodatke (D100) dodaje T009.
- **Razlog:** Jedan model koji celo parity (ciklusi, rekompjut, test nedelje, sabloni, blokovi) cita i pise bez gubitka; kasniji tiketi menjaju samo svoje fajlove.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/{model,formula,templates}/**`, testovi u `android/engine/src/test/kotlin/dev/trening/engine/**` (T004).

## D120-engine: kanonski JSON, legacy heš i parity harness (T005)

- **Kontekst:** TECH §4.9 i §10.3 traže JCS + SHA-256 u Kotlinu i zajednički test harness, ali ne kažu šta tačno TS hešira, gde živi harness ni kako se primenjuju izuzeci. T004 radi paralelno u `:engine`, pa harness ne sme da zavisi od njegovih tipova.
- **Odluka:**
  - **`inputsHash` nije heš golog ulaza.** TS hešira ovojnicu: ciklus `{kind:"cycle", engineVersion:"1.1.0", input:{...input, template}}`, preračun doda `fromDate` i `history`, test nedelja `{kind:"test_week", engineVersion, input}` (`generate.ts`). `Canonical.legacyInputsHash(kind, input, extra)` pravi tu ovojnicu sa `LEGACY_RULES_VERSION`; razrešeni `template` stiže od pozivaoca. Test proverava sve 171 `cycle-/recompute-/testweek-` fixture-a (heš, `inputsHashPreimage` i izgradnju ovojnice iz sirovog ulaza). Slučajevi koje engine odbija imaju `inputsHash: null`; za njih se proverava samo preimage i `error`.
  - **Brojevi:** najkraća preciznost 1–17 preko `BigDecimal(d).round(HALF_EVEN)`, provera `toString().toDouble()` (`parseDouble` je ispravno zaokružen i na ART-u), pa raspored ECMAScript `Number::toString` (granice 1e21 i 1e-6). `-0` je `0`, NaN/±Inf bacaju `IllegalArgumentException`. Property test poredi sa JDK-om (zapis nikad nije duži od `Double.toString`; JDK piše bar dve cifre, pa `5e-324` nije identično `4.9E-324`).
  - **Stringovi** kao `JSON.stringify` (kratki escape za `\b \f \n \r \t`, ostale kontrolne `\u00xx`, usamljeni surogati `\udxxx` malim slovima, U+2028/U+007F doslovno). Ključevi se sortiraju `String.compareTo` (UTF-16).
  - **Harness je običan test paket `dev.trening.engine.testing`** u `:engine/src/test` (ne `testFixtures`): svi engine testovi su u istom modulu, pa ne treba izmena `build.gradle.kts` (manji sudar sa T004). Ako ga kasnije treba deliti sa drugim modulom, prebaciti u `testFixtures`.
  - **Komparator:** `null` ≡ izostavljen ključ (samo u objektima), brojevi numerički kao `Double` (`1` = `1.0`, `0` = `-0`), tekst i boolean tačno, različit tip je razlika. Vraća sve razlike u determinističnom redosledu (ključevi sortirani, indeksi rastući), prva nosi JSON putanju (`$.days[1].blocks[0].sets[1]`). Podrazumevano se ignoriše `$.engineVersion`.
  - **Obrazac putanje** (`ignoredPaths` i izuzeci): `$.a.b[2]`, `*` za bilo koji ključ, `[*]` za bilo koji indeks; pokriva čvor i sve ispod njega.
  - **`parity-exceptions.json`** (`src/test/resources/`, opcioni; do prvog izuzetka ga nema): niz ili `{ "exceptions": [...] }` sa `{ case, path, reason, decision }`. Izuzetak potiskuje samo razlike u svom slučaju (`name` fixture-a) na svojoj putanji ili ispod nje, i samo ako `decision` odgovara `D\d{2,}`. `ParityExceptions.parse` odbija neispravne unose glasno, a `suppresses` ih svejedno ignoriše; `unused()` pokazuje zastarele unose.
  - **Tagovi** su meta-anotacije `@Golden`, `@Parity`, `@Property`, `@V2`, `@Slow` (`@Tag` sa imenima iz TECH §10.1).
- **Razlog:** Hash mora da bude bajt-identičan sa TS-om da bi se stari ciklusi prepoznali; harness bez zavisnosti od modela omogućava paralan rad, a glasno odbijanje neispravnih izuzetaka sprečava tiho gutanje razlika.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/canonical/Canonical.kt`, `android/engine/src/test/kotlin/dev/trening/engine/testing/*`, `android/engine/src/test/kotlin/dev/trening/engine/canonical/*` (T005).

## D121-engine: strog i blag JSON engine-a (T090)

- **Kontekst:** `EngineJson` (D119) ima `ignoreUnknownKeys = false` da parity fixture sa poljem van modela padne glasno. Isti objekat bi se koristio i za čitanje snapshot-a iz baze i backupa, pa bi aplikacija posle dodavanja polja u model (ili sa backupom nastalim u drugoj verziji) odbila da otvori sačuvane podatke.
- **Odluka:** `EngineJson` ostaje strog i koristi se za izlaz engine-a i parity/golden testove. Novi `EngineStorageJson = Json(EngineJson) { ignoreUnknownKeys = true }` je za čitanje onoga što je aplikacija sama sačuvala (snapshot-i u bazi, restore backupa). Pisanje je u oba isto (ista konfiguracija osim tog jednog polja). T032 i T061 čitaju preko `EngineStorageJson`; `EngineJsonTest` proverava razliku i da oba pišu isti JSON.
- **Razlog:** Stroža provera tamo gde hvata greške u kodu, blaža tamo gde bi ista strogost rušila korisnikove podatke.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/model/EngineJson.kt`, `android/engine/src/test/kotlin/dev/trening/engine/model/EngineJsonTest.kt`, T032, T061, T090.

## D122-process: otvoreno pre prvog pusha (T090)

- **Kontekst:** Pregled faza 1–2 je našao dve stvari koje se ne rešavaju izmenom koda sada: parity fixture je velik (oko 27 MB u repou), a verzije alata (AGP 8.13.2, Gradle 8.14.x, Compose BOM) nisu najnovije.
- **Odluka:** Ništa se ne menja. Verzije je zaključao TECH §1 (D110), pa podizanje ide kao zaseban tiket sa odlukom. Pre prvog pusha na GitHub treba proceniti da li fixture ostaje u gitu ili ga treba generisati iz `web/`. Istorija commitova T001–T003 (trailer sa drugim imenom modela) se ne prepravlja; pravilo za trailer je u CLAUDE.md.
- **Razlog:** Izmena zaključanih verzija ili istorije bez potrebe nosi veći rizik od koristi; zabeleženo da se ne zaboravi.
- **Fajlovi:** nema (T090).

## D123-engine: port baza (`bases/Bases.kt`) i oblik izlaza (T011)

- **Kontekst:** `bases.ts` (legacy 1.1.0) ima TS `RangeError` za nevalidan unos i `Partial<Record<...>>` ulaze; `TestInput.value` je u modelu (D119) `Int?`, pa vektor sa rezultatom 16.5 ne moze da se zada.
- **Odluka:**
  - Port je 1:1 sa TS-om, u `dev.trening.engine.bases`: `resolveMaxes`, `deriveMax`, `bandRetestRequired`, `testedCodes`, `maxTable` i konstante (`DERIVATIONS`, `MINIMUMS`, `AZ_MIN`, `BUR_FALLBACK_REPS`, `RIR_BONUS`, `RIR_CODES`, `ELBOW_NOT_TESTED`, `ELBOW_FALLBACK_FACTOR`). v2 podela observed/estimated/training-max ostaje za T028 (ne meša se ovde).
  - `ResolveOptions`, `ResolvedMaxes` i `BandRequirement` su `data class` (`ResolvedMaxes`/`BandRequirement` su `@Serializable` radi poredjenja sa fixture-om); `ResolveOptions.previous` je `Map<TestCode, Int>?`.
  - Izvedena baza se prepoznaje po `EffectiveMax.isDerived` (`source == IZVEDENO`; extension u `bases/`), a `derivedFrom` i `factor` ostaju u modelu. UI nikad ne prikazuje izvedenu bazu kao izmerenu (PRD F2.5). Lakat fallback `ceil(0.8 x stari)` je takodje `IZVEDENO` (`derivedFrom` = isti kod).
  - TS `RangeError` (dupli test, vrednost van 0-500) je `IllegalArgumentException` (`require`). Necela vrednost se iskljucuje tipom (`Int`); parity test tretira vektor "razlomljena vrednost" kao ocekivanu gresku (dekoder odbija 16.5), kao i u D119.
  - Prazna guma (`""`) je kao nema gume (JS truthiness), isto kao u TS-u.
  - `testedCodes` prima `elbowMode`/`includeBurpi` kao imenovane parametre sa podrazumevanim `false`.
- **Razlog:** Identicno ponasanje kao TS (68 parity vektora) bez menjanja ugovora iz T004; kasniji tiketi (T015, T021, T028) uvoze isti paket.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/bases/Bases.kt`, testovi `android/engine/src/test/kotlin/dev/trening/engine/bases/{BasesTest,BasesParityTest}.kt` (T011).
## D124-engine: katalog vežbi, kalendar i pauze (T010)

- **Kontekst:** TECH §4.2 mapira `exercises.ts`, `calendar.ts` i `rest.ts` na `catalog/`, `calendar/` i `rest/`, ali ne kaže kako se TS stringovi za datum i `Record` katalog prevode u Kotlin, niti koliko od `rest.ts` ulazi u ovaj tiket. Kasniji tiketi (T011, T015, T020, T022, T026) uvoze ove funkcije.
- **Odluka:**
  - **Katalog:** tip se zove `Exercise` (ne `ExerciseDef`), `@Serializable`, ista imena polja kao TS (zato `parity/catalog.json` → `exercises` poredi bez izuzetaka). `EXERCISES` je `LinkedHashMap` u redosledu TS kataloga (= redosled `ExerciseCode`); inicijalizacija baca `IllegalStateException` ako neka vežba nema definiciju ili je duplirana. `getExercise(ExerciseCode)` je totalna (enum nema nepoznat kod, pa nema TS `RangeError`); string sa granice proverava `isExerciseCode(String)`. `exercisesByFamily`/`exercisesByPattern` vraćaju `List<ExerciseCode>` u redosledu kataloga. v2 polja (T026) se dodaju u `Exercise` sa podrazumevanim vrednostima.
  - **Kalendar:** funkcije imaju dva preklapanja: `LocalDate` (za kod koji već ima datum) i ISO string `YYYY-MM-DD` (granica modela i JSON-a, kao TS). `parseIsoDate` baca `EngineException("invalid_date")` sa istim tekstom kao TS. Broj dana je `Int` (`toEpochDay`, `Math.toIntExact`); nedelja počinje ponedeljkom (`weekdayIndex` pon = 0, `weekdayOf` = `ScheduleDay.entries[i]`). `formatIsoDate` dopunjava godinu nulama na 4 cifre kao TS (ne `LocalDate.toString()`). Nema `now()`.
  - **Pauze:** portovan je ceo `rest.ts`, ne samo `defaultRest`: `resolveRest`, `roundRestSec`, `scaleSec`, `applyRestFactor`, `formatRest` (svi imaju vektore u `units.json`). `RestValue` i `RestQuery` su `@Serializable` sa `null` podrazumevanim vrednostima (`RestValue` se mapira na `plan_block.rest_*`). Faktor je `Double`; `factor <= 0` ili NaN je `IllegalArgumentException` (TS `RangeError`). `defaultRest` je `when` po vrsti bloka (`restForBlockKind`) pa ostatak pravila kao u TS-u; prikaz opsega koristi dugu crticu (`120–150s`) kao TS.
  - **Van obima:** `cycleCalendar` vektori u `units.json` → `calendar` pripadaju `buildCalendar` (T068, legacy generator; ne T011) i ovde se preskaču; T068 ima kriterijum da svih 13 prolazi i da se filter u `CalendarTest` ukloni (T091).
- **Razlog:** Jedan sloj za kod koji radi sa tekstom iz modela i sloj za kod koji računa nad datumima; bit-po-bit paritet se proverava nad svim vektorima, a katalog ne može tiho da izgubi vežbu kad se doda `ExerciseCode`.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/{catalog/Exercises.kt,calendar/Calendar.kt,rest/Rest.kt}`, testovi `android/engine/src/test/kotlin/dev/trening/engine/{catalog,calendar,rest}/*Test.kt` (T010).
## D125-engine: v2 ugovori, enum-i i fasada (T009)

- **Kontekst:** T009 pravi zajednička mesta v2 engine-a (D105) da implementacioni tiketi rade paralelno. TECH §4.4 daje potpise, ali ne i oblik tipova, mesto fajlova ni šta raditi kad se ime iz DB-a sudara sa postojećim tipom ili kad TS funkcija traži više ulaza od TECH potpisa.
- **Odluka:**
  - **Enum-i:** svi DB §2.2 enum-i su u `model/DbCodes.kt` (`Coded`, `@SerialName` = kod, isti stil kao `Codes.kt`), zajedno sa DB §2.1 enum-ima koji nisu imali TS par: `PhaseKind`, `PhaseDecisionKind`, `PainMoment`, `Side`, `PainLocation`. `WeekKind` dobija `taper`, `reaktivni_deload`, `bridge`, `pauza`, `kalibracija`, a `TestProtocol` (DB `test_method`) `submaks_rir`, `kalibracija`, posle TS vrednosti (`CodesTest` proverava TS prefiks i v2 dodatke). DB `day_role` je Kotlin `TrainingDayRole`, jer `DayRole` (upper/noge) već postoji iz TS-a. `WizardStep` sledi D103 (`tolerated`, `backup`, bez `confirm`). `DbCodesTest` poredi sve sa listama prepisanim iz DB-a.
  - **`ReasonCode`** (`model/ReasonCode.kt`): 75 kodova = 53 iz DB §2.3 + 22 TECH §4.7 koda koje D100 ne preimenuje (T091 ispravlja broj). Samo `code` (bez verzije i teksta); tekst je u `:app` (T036). Test ne zabranjuje nove kodove, pa tiket koji doda kod ne mora da menja test.
  - **Poreklo:** `Modification`, `PipelineStage` (kod + `step` iz TECH §4.5; korak 8 ima `readiness`, `budget`, `progression`), `Scope`, `RuleRef`, `ItemRef` (datum + indeksi bloka/stavke), `Dose` (dimenzije odvojeno, procenat kao razlomak) u `model/Provenance.kt`; `EngineStamp` u `model/`, a pravljenje pečata i v2 heš u `provenance/EngineStamps.kt`.
  - **Datumi:** v2 modeli koriste `LocalDate` preko `LocalDateIso` (`@file:UseSerializers`, ISO string, neispravan datum je `EngineException("invalid_date")`). Legacy modeli (T004, `elbow/PainRuleModels.kt`) zadržavaju ISO `String` kao TS.
  - **Nacrt plana:** `DraftDay`, `WeekDraft`, `PlanDraft` u `model/Drafts.kt` (dan sa `GeneratedBlock` listom + izmene); deli ih `week/`, `specialization/`, `readiness/`, `validation/`. `SafetyConstraints` je u `injury/InjuryModels.kt`.
  - **Fasada:** `object Engine` u `Engine.kt` delegira na funkciju paketa (import alias `…Impl`). Svaka funkcija ima svoj fajl i svoj fajl modela (`periodization/{BuildMacrocycle,MacrocycleModels,RecommendNextCycle,NextCycleModels}.kt`, `trainingmax/`, `week/`, `readiness/{EvaluateReadiness,ReadinessModels,EvaluateRetestReadiness,RetestModels}.kt`, `injury/`, `specialization/`, `validation/`, `state/`, `today/`, `elbow/{PainRule,PainRuleModels}.kt`, `legacy/{LegacyGenerator,TestWeekGenerator}.kt`). Stub je `TODO("Tnnn")`; `applySpecialization` je identitet do T049/T050.
  - **Odstupanja od TECH §4.4:** `proposePhase` ima četvrti parametar `options: ProposeOptions` (početak ciklusa), jer ga TS `proposePhase` traži za prozor bez potvrđene promene. `validatePlan` i `applySpecialization` nemaju datum, pa njihov izlaz nema `stamp`; to su unutrašnji koraci, a pečat nosi izlaz `buildWeek` / `evaluateReadiness`. `State`, `Event`, `Effect` su `value class` nad kodom; T023 definiše skupove.
  - Stub modeli imaju polja koja dokumenti jasno traže; implementacioni tiket ih sme proširiti u svom fajlu (novo polje sa podrazumevanom vrednošću). `EngineFacadeTest` ima red po stubu; tiket koji zameni stub briše svoj red.
- **Razlog:** Zajednički tipovi postoje pre implementacije, pa paralelni tiketi ne menjaju iste fajlove.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/{Engine.kt,model/,provenance/,periodization/,trainingmax/,week/,readiness/,injury/,specialization/,validation/,state/,today/,elbow/,legacy/,templates/TemplateMeta.kt}`, testovi `EngineFacadeTest`, `ContractsJsonTest`, `DbCodesTest`, `ReasonCodeTest`, `TemplateMetaTest` (T009).

## D126-engine: `RuleConfig` v1, korisnički pragovi i heš (T009)

- **Kontekst:** TECH §4.8 nabraja heuristike i traži `RuleOverrides` sa opsegom i hešom, ali ne kaže koje vrednosti su pragovi koje korisnik sme da menja, kako engine dobija pragove kad potpisi primaju samo `config: RuleConfig`, ni šta se dešava sa hešom kad kasniji tiket doda polje.
- **Odluka:**
  - `rules/RuleConfig.kt`: grupe `readiness`, `trend`, `trainingMax`, `deload`, `specialization` (`decline`, `lateralRaise` kao `AccessoryRange`), `elbow`, `validator`, `hardStop`, `combinable`, `overrideBounds`. Jedinica je u imenu i KDoc-u (`…Fraction` je razlomak, `…Sec`, `…Weeks`, `…Days`, skale 1–5). `RuleConfigs.V1` (`rules-2026.11-v1`) ima vrednosti iz PRD F7, F16–F20 i TECH §4.6; `conservativeFactor` je 1.0 (bez faktora, F19.2 "kad je prikladno"), `decline.exposuresPerWeek` 1, `lateralRaise` 2.
  - **Hard stop:** svaki `SafetySymptom` ima akcije: lokalni simptomi → `stop_affected` + `seek_assessment`; bol u grudima, nesvestica, gušenje, palpitacije → `stop_session` + `urgent_care`; akutna bolest → `stop_session`. Nema override ključa (AT11).
  - **`combinable`:** `planned_deload` + `readiness_yellow_multi` i `taper` + `readiness_yellow_multi` (nezavisni signali). Reaktivni deload i readiness dele signal, pa se ne kombinuju; ostalo je "najstroži plafon".
  - **Pragovi (`RuleOverrideKey`, zatvorena lista):** san, energija, umor, stres, readiness redukcija min/max, pad performansi, TM faktor, deload redukcija min/max, incline redukcija min/max. Opseg je u `RuleConfig.overrideBounds`. `RuleOverrides.of`/`fromJson` odbijaju nepoznat ključ, vrednost van opsega, neceo broj za celobrojan ključ i min > max posle primene (`EngineException("invalid_override")`). Spoj (`merge`) je po ključu, kasniji pobeđuje, ključevi sortirani. Lakat plafoni, validator i hard stop nemaju ključ.
  - **Engine dobija efektivnu konfiguraciju** (`overrides.applyTo(RuleConfigs.get(id))`, id ostaje isti). `ruleConfigHash` = SHA-256 JCS-a efektivne konfiguracije (= DB `rule_config.config_hash`). Za v2 `inputsHash` (`{input, ruleConfigId, overrides, on}`) pragovi se izvode poređenjem sa registrovanom konfiguracijom istog id-a (`RuleOverrides.between`), pa TECH potpisi ostaju bez dodatnog parametra. Konfiguracija sa id-em van registra (test) ima prazne pragove.
  - **Dopuna (T091):** `SpecializationRules` dobija `progressionExposuresAtTop = 2` (PRD F20.3) i `exposuresPerWeekMax = 3` (PRD F20, DB check 0–3), da ih T050 ne piše kao literale; novi `V1_HASH` je upisan u `RuleConfigTest` (dozvoljeno pre prvog izdanja). `RuleOverrides.of` izbacuje ključeve jednake baznoj vrednosti, pa `between(base, of(p).applyTo(base)) == of(p)` i heš pečata je isti pri čuvanju i čitanju.
  - **Pinovan heš v1** je u `RuleConfigTest`. Do T088 (prvi release sa podacima, D106) tiket koji doda polje u v1 (append-only) ažurira pinovan heš i navodi to u completion notes; posle T088 nova vrednost ili polje znači nov id.
- **Razlog:** Pragovi su reproducibilni i u hešu, bez širenja potpisa; bezbednosna pravila se ne mogu oslabiti podešavanjima.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/rules/*`, `provenance/EngineStamps.kt`, testovi `RuleConfigTest`, `RuleOverridesTest`, `EngineStampsTest` (T009).

## D127-security: `db_key.bin`, test alias i greške otvaranja (T019)

- **Kontekst:** TECH 6.3 kaže da se `{iv, ciphertext}` čuva u `noBackupFilesDir/keys/db_key.bin`, ali ne daje format. TECH 6.4 nabraja slučajeve kad baza ne može da se otvori, a tiket traži tipove `KeyInvalidated`, `KeyFileMissing`, `KeyFileCorrupt`, `WrongKey`, `DatabaseCorrupt`. Emulator bez korisnika ne može da prođe `BiometricPrompt`, a `KeyInfo` nema getter za `setUnlockedDeviceRequired`.
- **Odluka:**
  - `db_key.bin` v1 ima fiksnih 66 B: magic `TGDK`, verzija 1, dužina IV-a 12, IV, AES-GCM(dbKey 32 B) + tag 16 B. GCM AAD je `trening.db.key.v1`. Upis je atomski (privremeni fajl, `fsync`, preimenovanje). Svako odstupanje je `KeyFileCorrupt`; nepostojeći fajl je `KeyFileMissing`.
  - AAD se dodaje u `wrap`/`unwrap`, posle potvrde: kod ključa sa potvrdom pri svakoj upotrebi i `update` poziv traži potvrđenu operaciju.
  - Šesti tip `NotAuthenticated` (`needsRecovery = false`): otkazan ili istekao prompt nije kvar ključa, pa ne vodi na `KljucNevazi`, nego na novi pokušaj (T034). Mapiranje: `KeyPermanentlyInvalidatedException` (i u lancu uzroka), nestao alias i ostale Keystore greške → `KeyInvalidated`; `UserNotAuthenticatedException` i `IllegalBlockSizeException` na `doFinal` → `NotAuthenticated`; `AEADBadTagException` (izmenjen fajl ili zamenjen KEK) → `KeyFileCorrupt`; SQLCipher `SQLiteNotADatabaseException` / "file is not a database" → `WrongKey`; `SQLiteDatabaseCorruptException`, neuspeo `quick_check` i ostale greške pri otvaranju (npr. Room identity hash) → `DatabaseCorrupt`. Oštećena prva stranica se ne razlikuje od pogrešnog ključa (obe su `WrongKey`); obe vode na isti ekran.
  - `KekPolicy` nosi alias i zastavice; `KekPolicy.PRODUCTION` je tačno TECH 6.3. Instrumentovani testovi umotavanja koriste nasumičan alias bez potvrde i bez `unlockedDeviceRequired`. Produkcijske zastavice se proveravaju na `KeyGenParameterSpec` (sve, uključujući `isUnlockedDeviceRequired`) i na `KeyInfo` pravog ključa sa potvrdom (`isUserAuthenticationRequired`, trajanje 0, tip BIOMETRIC_STRONG|DEVICE_CREDENTIAL, `isInvalidatedByBiometricEnrollment == false`). Ključ sa potvrdom može da nastane samo na uređaju sa zaključavanjem ekrana, pa je `KeyInfo` test pod `assumeTrue(isDeviceSecure)`. AVD `Pixel_9_Pro_XL` nema zaključavanje ekrana, pa je taj test tamo preskočen; agent ne menja bezbednosna podešavanja emulatora.
  - StrongBox se traži prvi, a `StrongBoxUnavailableException` vraća na TEE.
  - **Dopuna (T091, review faze 3):** `needsRecovery` ima tri grupe. (1) Oporavak (`needsRecovery = true`, `KljucNevazi`): `KeyInvalidated`, `KeyFileMissing`, `KeyFileCorrupt`, `WrongKey`, `DatabaseCorrupt`. (2) "Pokušaj ponovo" (`false`): `NotAuthenticated`, `KeystoreUnavailable` (svaka Keystore greška osim `KeyPermanentlyInvalidatedException` i `UnrecoverableKeyException`, koje ostaju `KeyInvalidated`; nestao alias je takođe `KeyInvalidated`), `KeyFileWriteFailed` (`IOException` u `KeyManager.wrap`), `KeyFileReadFailed` (`IOException` pri čitanju `db_key.bin` koja nije greška formata). (3) `SchemaMismatch` (`false`): vodi na grešku iz TECH §7.7, nikad na "Počni od nule". Prolazna greška ne sme da ponudi brisanje podataka. `createKek` bez zaključavanja ekrana daje `KeystoreUnavailable`, pa T034 sam proverava `KeyguardManager.isDeviceSecure` pre "Počni od nule". Upis `db_key.bin` posle preimenovanja radi best-effort `fsync` foldera (`FileChannel.force`, `IOException` i `UnsupportedOperationException` se ignorišu, npr. na Windows JVM-u) i briše `.tmp` ako upis ne uspe.
  - **Rotacija ključa (T061):** `rekey` i `wrap` nisu atomski zajedno, pa je redosled: novi ključ u `db_key.bin.new` → zamena baze ili `rekey` → atomsko preimenovanje u `db_key.bin`. Pri startu `.new` + `.pre-restore` znači nedovršen restore: proba se nova baza sa `.new` ključem, inače se vraća `.pre-restore`.
- **Razlog:** Fiksan, verzionisan format se lako proverava i menja (escrow T053 i rotacija T061 dodaju svoje fajlove pored). Prompt koji je korisnik otkazao ne sme da ponudi brisanje podataka.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/security/{DbKeyFile,DbOpenFailure,KeyManager,KeyWipe}.kt`, testovi `android/data/src/test/kotlin/dev/trening/data/security/**`, `android/data/src/androidTest/kotlin/dev/trening/data/security/KeyManagerTest.kt` (T019).

## D128-data: SQLCipher sa jednom konekcijom, PRAGMA preko hook-a i rekey (T019)

- **Kontekst:** TECH 6.3 traži brisanje ključa iz memorije odmah posle otvaranja. SQLCipher (`SupportOpenHelperFactory`) čuva isti niz sa passphrase-om u konfiguraciji i njime ključa svaku novu konekciju (u WAL režimu to su konekcije za čitanje). SQLCipher posle `postKey` postavlja `foreign_keys` po konfiguraciji konekcije (podrazumevano OFF), a Room nema `onConfigure`. Review T090 traži `foreign_keys` i `secure_delete` na svakoj konekciji, ne samo u `onOpen`.
- **Odluka:**
  - `DatabaseOpener.open` otvara bazu sa journal režimom `TRUNCATE` (bez WAL-a, jedna konekcija), a passphrase `x'<64 hex>'` (bez `String`-a) i ulazni `dbKey` briše odmah posle otvaranja. `open` preuzima ključ (briše ga uvek, i pri grešci).
  - `SecurePragmasHook.postKey` postavlja `foreign_keys = ON` i `secure_delete = ON` na svakoj SQLCipher konekciji; `CipherOpenHelperFactory` u `onConfigure` zove `setForeignKeyConstraintsEnabled(true)`, da SQLCipher ne vrati `foreign_keys` na OFF. `TreningDatabaseCallback.onOpen` (T006) ostaje i za Robolectric.
  - `CipherOpenHelperFactory.onCorruption` ne briše fajl (TECH 6.4); SQLCipher-ov `DefaultDatabaseErrorHandler` ga sa kodekom ionako ne briše.
  - Posle otvaranja ide `PRAGMA quick_check`; sve osim `ok` je `DatabaseCorrupt` (baza je mala, provera je brza).
  - `rekey(oldKey, newKey)` radi nad **zatvorenim** fajlom (SQLCipher `changePassword` sa raw passphrase-om); briše `oldKey` i oba passphrase-a, `newKey` ostaje pozivaocu za `KeyManager.wrap` (T061).
  - `System.loadLibrary("sqlcipher")` je u `DatabaseOpener.loadSqlCipher()`.
  - **Dopuna (T091):** Room `IllegalStateException` bez SQL uzroka u lancu (migracija ne postoji ili se identity hash ne poklapa) je `SchemaMismatch`, ne `DatabaseCorrupt`; migracija koja padne na SQL grešci ima SQL uzrok i ostaje `DatabaseCorrupt` (kopiju `trening.db.pre-v<n>` vraća T088). Obrisan ključ ne može da otključa novu konekciju, pa `DataHygieneTest` zabranjuje u `:data` main kodu `setAutoCloseTimeout`, WAL (`WRITE_AHEAD_LOGGING`, `enableWriteAheadLogging`, `journal_mode = WAL`) i `JournalMode.AUTOMATIC` (Room ga rešava u WAL), a `DatabaseOpener` mora da postavlja `TRUNCATE`. KDoc u `TreningDatabase.builder` i `DatabaseOpener` to objašnjava; svaka potreba za novom konekcijom traži novu odluku.
- **Razlog:** Jedna konekcija je jedini način da ključ zaista nestane iz memorije posle otvaranja; za jednog korisnika i malu bazu WAL ne donosi primetnu razliku. Hook pokriva i svaku konekciju koju bi SQLCipher kasnije otvorio.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/security/{DatabaseOpener,CipherOpenHelper,SqlCipherKey}.kt`, `android/data/src/androidTest/kotlin/dev/trening/data/security/DatabaseOpenerTest.kt` (T019).

## D129-ui: rute, grafovi i obrazac feature-a (T016)

- **Kontekst:** TECH §5.5 daje spisak ruta, ali ne i gde žive tipovi ruta, kako se prenose datumi, kako izgledaju "bottom sheet" rute, gde se vidi donja traka ni kako feature dobija zavisnosti bez menjanja zajedničkog grafa. T056 navodi i podekrane `Napredno`, `Podaci` i "Zvuk i vibracija" koje TECH nema.
- **Odluka:**
  - Svaka ruta je `@Serializable` objekat/klasa koja implementira marker `AppRoute`, u paketu svog feature-a (`feature/<x>/<X>Navigation.kt`), zajedno sa `fun NavGraphBuilder.<x>Destinations(context: FeatureContext)`. Paketi: `danas`, `plan`, `napredak`, `podesavanja`, `backup` (Backup, Restore), `wizard`, `checkin` (CheckIn, PostWorkout), `trening`, `test` (TestDan), `lakat` (Lakat, PrijaviProblem), `evaluacija`, `kljuc` (KljucNevazi; TECH §3.2 nema taj paket).
  - Argumenti: id-jevi su Room `Long` (`PlanCycle(id)`, `PlanWeek(cycleId, index)`, `Evaluacija(cycleId)`); datumi su ISO `String` (`PlanDay(date)`, `Trening(dayDate)`, `TestDan(date)`, `PostWorkout(dayDate)`) uz sekundarni konstruktor iz `LocalDate` i `localDate` getter. Bez sopstvenog `NavType`-a, pa `SavedStateHandle.toRoute<T>()` radi bez `typeMap`. `Wizard(step)` je kod iz `wizard_step` (D103), prvi korak `goals`.
  - Graf: tabovi su ugnežđeni grafovi `DanasGraph`, `PlanGraph` (Plan → PlanCycle → PlanWeek → PlanDay), `NapredakGraph`, `PodesavanjaGraph` (svi podekrani + Backup/Restore); donja traka se vidi samo unutar grafa taba. `WizardGraph` je ugnežden graf bez trake. Trening, TestDan, Lakat, PrijaviProblem, Evaluacija i KljucNevazi su preko celog ekrana (bez trake). Ceo graf se gradi jednom (`buildAppGraph` u `nav/AppShell.kt`); feature menja samo svoje `<x>Destinations`.
  - Podešavanja dobijaju unapred i `ZvukIVibracija`, `Napredno` i `Podaci` (T056), da T056 ne menja graf.
  - `CheckIn` i `PostWorkout` su `dialog` destinacije (prozor iznad ekrana; donja traka ekrana ispod ostaje). Feature tiket u njima crta sheet izgled. Compose dijalog nasleđuje `FLAG_SECURE` (`SecureFlagPolicy.Inherit`, podrazumevano), pa to ne sme da se menja.
  - Zavisnosti: `FeatureContext(app, session, navigator)`; svaki feature ima `<X>Dependencies(app, session)` koji se pravi jednom po sesiji u `<x>Destinations` i prosleđuje ekranu. Use case-ovi feature-a se dodaju kao polja te klase, ViewModel ih dobija kroz `viewModel { ... }`. Navigacija van feature-a ide kroz `AppNavigator.navigate(route: AppRoute)` / `back()` / `openTab(tab)`.
  - Donja traka je sopstvena komponenta (`nav/AppBottomBar.kt`), ne M3 `NavigationBar` (fiksna visina 80dp seče tekst na `fontScale` 2.0): ikona + natpis, natpis u jednom redu sa auto-size samo kad ne staje (T091: minimum je veličina natpisa na `fontScale` 1.0, `labelMedium` / `fontScale`, nikad sitniji od normalnog; širina taba je fiksna, pa natpis raste sa fontom do širine taba), semantika `Tab`/`selected`. Test meri stvarni tekst (`@GraphicsMode(NATIVE)`; u podrazumevanom Robolectric režimu je svaki znak 1px pa test ništa ne bi uhvatio).
  - Slotovi `AppContainer`-a za `KeyManager` (T019), `SessionManager` (T034), `TimerController` (T044) i `AlarmScheduler` (T084) su komentari sa imenom polja, ne prazni tipovi: tipove definišu ti tiketi (T019 u `:data`), pa bi stub tip u `:app` napravio dva tipa istog imena. `LockGate(app) { session -> ... }` je kapija iznad NavHost-a; dok T034 ne doda zaključavanje, daje praznu `SessionContainer`.
  - `TreningTheme` alias i njegov test su obrisani (T007 completion notes); `MainActivity` koristi `TgTheme`.
- **Razlog:** Feature tiketi dodaju samo svoje fajlove; navigacija je proverljiva bez uređaja; tekst trake je uvek ceo.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/{nav,feature,ui,lock,di}/**`, `android/app/src/main/res/values/strings_*.xml`, test `nav/AppNavigationTest.kt` (T016).

## D130-security: ojačan manifest, `FLAG_SECURE` i `Logx` (T016)

- **Kontekst:** TECH §6.5 traži da je samo `MainActivity` exported, ali spojeni release manifest ima i bibliotečke komponente: WorkManager `SystemJobService` (`BIND_JOB_SERVICE`), `DiagnosticsReceiver` i `ProfileInstallReceiver` (oba `DUMP`). Platforma nema getter za `setRecentsScreenshotEnabled`, a `checkNoInternet` proverava samo dozvole.
- **Odluka:**
  - `DiagnosticsReceiver` i `ProfileInstallReceiver` su `exported="false"` (`tools:replace` u manifestu app-a; služe samo za adb dijagnostiku i benchmark profile). `SystemJobService` ostaje exported: štiti ga `BIND_JOB_SERVICE` koju ima samo sistem, a WorkManager ga tako deklariše za JobScheduler.
  - Novi Gradle zadatak `:app:checkManifestHardening` čita spojeni release manifest (DOM) i pada ako `allowBackup`/`fullBackupContent` nisu `false`, ako `dataExtractionRules` nije `@xml/data_extraction_rules`, ili ako je exported bilo šta osim `MainActivity` i komponenti zaštićenih sistemskom dozvolom (`BIND_JOB_SERVICE`). Dodat je u `check` i u root `preCommit` (jedna linija u zajedničkom `build.gradle.kts`). Negativno ispitano (allowBackup `true`, exported receiver). Robolectric test (`ManifestHardeningTest`) dodatno proverava `FLAG_ALLOW_BACKUP`, mrežne dozvole i da `data_extraction_rules.xml` isključuje sve domene u `cloud-backup` i `device-transfer` (T091: uz `root`, `file`, `database`, `sharedpref` i `external` i `device_root`, `device_file`, `device_database`, `device_sharedpref`).
  - `MainActivity` (`FragmentActivity`) postavlja `FLAG_SECURE` i `setRecentsScreenshotEnabled(false)` kad je `BuildConfig.SECURE_SCREENS` (release uvek; debug isključuje `-Papp.debugSecureScreens=false`, D111). Override `setRecentsScreenshotEnabled` pamti poslednju vrednost (`recentsScreenshotEnabled`) da bi Robolectric test mogao da je proveri.
  - `Logx` (`log/Logx.kt`): `v/d/i(tag, message)` za razvoj, R8 ih uklanja u release-u (`-assumenosideeffects` i za `Log` i za `Logx`); `w/e(tag, code, error?)` loguju samo kod, a izuzetak u release-u samo imenom klase (poruke, npr. SQL, mogu nositi vrednosti). Zdravstveni podaci i lozinke se ne prosleđuju ni u jednom obliku.
- **Razlog:** "Samo MainActivity exported" se proverava mašinski na release manifestu, bez lomljenja WorkManager-a; logovi ne mogu da iznesu sadržaj ni kroz izuzetak.
- **Fajlovi:** `android/app/src/main/AndroidManifest.xml`, `android/app/build.gradle.kts`, `android/build.gradle.kts`, `android/app/proguard-rules.pro`, `MainActivity.kt`, `log/Logx.kt`, testovi `MainActivitySecurityTest`, `ManifestHardeningTest`, `log/LogxTest` (T016).

## D131-app: `AppClock` i kanali notifikacija (T016)

- **Kontekst:** TECH §5.1 kaže da se koristi `Europe/Belgrade` kad sistem vrati nevažeću zonu ili `UTC` "bez podešavanja", ali ne kaže koji id-jevi su "goli UTC" ni da li se zona kešira. TECH §8.5 daje kanale, ali ne vidljivost i zvuk.
- **Odluka:**
  - `AppClock` (`time/AppClock.kt`): `now()`, `zone()`, `today()`; `SystemAppClock(clock, systemZone)` čita zonu pri **svakom** pozivu (promena zone se vidi odmah). `DateTimeException` ili id iz skupa UTC/GMT sinonima (`UTC`, `Etc/UTC`, `GMT`, `Etc/GMT`, `Z`, `UCT`, `Zulu`, `Universal`, `Greenwich`…) daje `Europe/Belgrade`. Fiksni pomak (`+02:00`) i ostale zone se prihvataju. `FakeAppClock` je u `app/src/test` (`time/`), sa `advance(Duration)` i promenljivom zonom.
  - Kanali (`notification/NotificationChannels.kt`): `timer_ongoing` LOW, `timer_alert` HIGH bez zvuka kanala (zvuk ide kroz SoundPool, TECH §8.4), `reminders` DEFAULT. **Dopuna (T091):** `lockscreenVisibility` kanala je uklonjen (sistem ga ignoriše); vidljivost je stvar svake notifikacije: `NotificationCompat.Builder.privateWithPublicVersion(context, channelId, smallIcon, publicTitle)` (`notification/NotificationVisibility.kt`) postavlja `VISIBILITY_PRIVATE` i javnu verziju samo sa naslovom bez zdravstvenih podataka (TECH §6.6); T044 ("Trening u toku") i T084 ("Podsetnik") ga koriste, a T044 dodaje malu ikonu. Prave se u `TreningApp.onCreate` kroz `createNotificationChannels` (idempotentno; postojeći kanal zadržava korisnikova podešavanja). Imena su u `strings_common.xml`.
- **Razlog:** Ponašanje sata je proverljivo lažnim satom; kanali postoje pre prvog servisa ili podsetnika.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/{time,notification,di}/**`, `TreningApp.kt`, testovi `time/AppClockTest`, `notification/NotificationChannelsTest` (T016).
## D132-engine: port rasporeda (`schedule/Schedule.kt`) (T015)

- **Kontekst:** `schedule.ts` (legacy 1.1.0) mapira šablonsku nedelju na korisnikov raspored (PRD F3.4, D10; Sistem 13.7). Vrednosti rasporeda koje Kotlin tip ne može da izrazi (npr. `"trening"`) i tekstovi sa dijakriticima traže dogovor; kasniji tiketi (T020 blokovi, T021 test nedelja, T029 uloge dana, T058 lakat, T068 legacy generator) uvoze ove funkcije.
- **Odluka:**
  - **Port 1:1 sa TS-om**, paket `dev.trening.engine.schedule`: `validateSchedule(schedule, elbowMode = false)`, `slotOrder(schedule, weekStart = PON)`, `mapWeek(templateWeek, schedule, weekIndex, MapWeekOptions)`, `isNearFailureBlock`, `deHeavyBlock`/`deHeavyDay`, `emomOnlyDay`, `enforceMinEmom(block, min)`, `slotModifiers(SlotCaps)`, `composeModifiers` i konstante (`PRE_HEAVY_PULL_CAP`, `DE_HEAVY_*`, `PRE_HEAVY_MAX_GAP`, `ELBOW_MIN_EMOM_SEC`, `OMITTED_REASON`, `SCHEDULE_RULES`). Poruke grešaka su iste kao u TS-u (parity ih poredi uz kod `invalid_schedule`).
  - **Neispravan raspored:** `Schedule` je `Map<ScheduleDay, ScheduleSlot>`, pa vrednost van `upper/noge/odmor` ne postoji kao tip. Dan koji nedostaje u mapi je "nepoznata vrednost za <dan>" (ista poruka kao TS). Pozivalac sa sirovim JSON-om izostavlja nepoznate unose iz mape (parity test to radi).
  - **Izlazi** `MappedWeek`, `MappedDay`, `SlotOrder`, `SlotCaps` i `RestReason` (`odmor`, `visak_slotova`, `lakat_slot3`) su `@Serializable` radi poređenja sa fixture-om; `MappedDay.caps` je podrazumevano bez plafona, `templateDay`/`role` su `null` za odmor.
  - **Modifikatori:** `slotModifiers` vraća `PartialModifiers.NONE` kad nema plafona (kao TS `{}`), inače samo `capPct`. `composeModifiers(a, b)` uzima manji plafon, ulančava `sets`/`peak`/`substitute` (`a` pa `b`), množi `restFactor`; ako hook ima samo jedna strana, uzima se ta (JS spread).
  - **`isNearFailureBlock`:** back-off serije top + back-off bloka nasleđuju `backoffBase ?: top.base`; AZ se računa tek preko 75% (`> 0.75`), `Zs`/`Ps` od 80%.
  - **`mapWeek`** prima već izabranu `TemplateWeek` (trening, deload ili varijanta bez AZ); izbor nedelje je posao pozivaoca (T068). `weekIndex` manji od 1 radi preko `floorMod` kao u TS-u.
  - **Tekstovi sa dijakriticima** (`Najteži hvat spušten`, `Pred-teški slot: vuča najviše 75%`, `Odmor (višak slotova u rasporedu)`, `Lakat režim`, `2 × 70%`) su u kodu UTF-8 literali, ne `\u` escape-ovi (ispravka T091: kod je to već radio, tekst odluke je bio pogrešan); poruke moraju biti identične TS-u. Tekstovi za UI ostaju posao T036.
  - **Izvoz fixture-a:** vektor `slotOrder bez upper dana` u `parity/schedule.json` upisuje u `input.schedule` raspored sa jednim upper danom (`bad[2]`), a funkciju poziva rasporedom bez upper dana (pon = odmor). Parity test za taj vektor koristi stvarno pozvani raspored. Skriptu `web/scripts/export-parity-fixtures.ts` ne diram (nije u opsegu tiketa); ispravka je follow-up.
  - **Test:** šabloni (T012–T014) i `expandBlock` (T020) još ne postoje, pa `ScheduleTest` čita nedelje iz `parity/templates` i proverava pravila nad specifikacijama blokova i `capPct` hook-om; provera nad proširenim stavkama ide u T020/T068.
- **Razlog:** Identično ponašanje kao TS (639 parity vektora + port `schedule.test.ts`), bez menjanja ugovora iz T004/T009; izlazi se serijalizuju istim `EngineJson` kao ostatak engine-a.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/schedule/Schedule.kt`, testovi `android/engine/src/test/kotlin/dev/trening/engine/schedule/{ScheduleTest,ScheduleParityTest}.kt` (T015).

## D133-engine: Beast sablon kao `lazy` podatak i `weeksWithoutAZ` (T013)

- **Kontekst:** TS `BEAST_WEEKS` i `BEAST_WEEKS_BEZ_AZ` su dve zamrznute konstante; placeholder iz T004 je imao `weeks` kao getter (`TODO`). Tiket T013 traži da `weeks` ne gradi sablon iznova pri svakom pozivu (review T090).
- **Odluka:** `BeastTemplate.weeks` je `by lazy` (gradi se jednom, isti objekat pri svakom čitanju), a varijanta bez apsolutnog zgiba (TS `BEAST_WEEKS_BEZ_AZ`) je `BeastTemplate.weeksWithoutAZ`, takođe `by lazy`, izvedena iz `withoutAZ(weeks)` (T004). Vrednosti su preuzete 1:1 iz `beast.ts`; razlika je samo u izražavanju (`ItemSpec`/`BlockSpec` konstruktori umesto objekt-literala, nedelje 2-3, 4-6 i 7-8 kao tri funkcije sa indeksom `w`). `TemplatesRegistryTest` više ne očekuje `NotImplementedError` za Beast. **Dopuna (T091):** isto važi za `LetnjiTemplate` (`weeks` i `weeksWithoutAZ` su `by lazy`, `LetnjiTemplateTest` poredi sa fixture-om preko `firstDifference` i proverava `assertSame`).
- **Razlog:** Isti oblik treba da prate `LetnjiTemplate` i `ZimskiTemplate`; `lazy` izbegava ponovno građenje, a registar (`Templates.kt`) ostaje nepromenjen (D105).
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/templates/BeastTemplate.kt`, testovi `templates/BeastTemplateTest.kt`, `templates/TemplatesRegistryTest.kt` (T013).

## D134-engine: Zimski MAXXING sablon kao `lazy` podatak i `weeksWithoutAZ` (T014)

- **Kontekst:** TS `ZIMSKI_WEEKS` je zamrznuta konstanta; placeholder iz T004 je imao `weeks` kao getter (`TODO`). Tiket T014 traži da `weeks` ne gradi sablon iznova pri svakom pozivu (review T090). `zimski_design_v1` (Intenzitet) se ne portuje (D83).
- **Odluka:** `ZimskiTemplate.weeks` je `by lazy` (gradi se jednom), a `weeksWithoutAZ` (TS `ZIMSKI_WEEKS_BEZ_AZ`, fixture `weeksWithoutAZ`; u kodu se referencira kao `withoutAZ(ZIMSKI_WEEKS)`, T091) je takođe `by lazy`, izvedena iz `withoutAZ(weeks)` (T004); Zimski nema AZ, pa je jednaka `weeks`. Vrednosti su preuzete 1:1 iz `zimski.ts`; razlika je samo u izražavanju (`ItemSpec`/`BlockSpec` konstruktori, `PhaseParams` data klase za Endurance, `adaptation(w)` / `maxxing(w)` sa indeksom nedelje). `th_bh` i `penalty` ostaju samo specifikacije (širi ih T037). Fixture `zimski.json` je poređen kao JSON (`ModelFixtureSupport.firstDifference`). `TemplatesRegistryTest` više ne očekuje `NotImplementedError` za Zimski.
- **Razlog:** Isti oblik kao Beast; registar (`Templates.kt`) ostaje nepromenjen (D105).
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/templates/ZimskiTemplate.kt`, testovi `templates/ZimskiTemplateTest.kt`, `templates/TemplatesRegistryTest.kt` (T014).
## D135-ui: overlay i trening kontrole design systema (T018)

- **Kontekst:** TECH 9.4–9.5 i PRD F5.1, F5.3, F22.2 traže `TgSheet`, `TgDialog`/`TgConfirmDialog`, `TgNumberStepper`, `TgScaleSelector`, `TgSetSquare` i `TgTimerDisplay`; detalji (granice, kucanje potvrde, raspored skale, živa regija) nisu opisani. T017 paralelno radi ostale `Tg*` komponente, pa ove ne smeju da zavise od njih.
- **Odluka:**
  - **Fajlovi:** svaka komponenta u svom fajlu u `component/`; zajednička interna `TgControlSurface` (dodirna površina sa fokus okvirom `ring`, `selectable` ili `combinedClickable`) koristi stepper, skala i kvadratić. Galerija je poseban fajl `gallery/TgOverlayControlsGallery.kt` sa jednim pozivom na kraju `TgThemeGallery`. Tekstovi komponenti su u `res/values/strings_overlays.xml` (prefiks `tg_`).
  - **`TgSheet`** ne izlaže `SheetState` (eksperimentalni tip bi prisilio `@OptIn` na svim pozivaocima); uvek `skipPartiallyExpanded`, naslov je `heading`, ima dugme "Zatvori" 48dp kao alternativu prevlačenju. `TgDialog` koristi `BasicAlertDialog` sa slotovima dugmadi i skrolovanim telom.
  - **Dopuna (T091):** aktivni kvadratić se označava i oblikom: podebljan broj i traka ispod broja (`TG_SET_ACTIVE_MARKER_TAG`). `TgSetSquareGroup(title, states, ...)` dobija obavezan `states: List<TgSetState>` (isti redosled kao kvadratići) i prikazuje rečenicu iz string resursa, npr. "Urađeno 2 od 5 · sada serija 3" (uz "preskočeno N" kad ima preskočenih), PRD F22.2. `TgTimerDisplay.event` je `TgTimerEvent?(text, sequence)`: kad se `sequence` promeni, red je jedan frame prazan pa dobija tekst, da TalkBack izgovori i isti tekst ponovo. Svi T018 testovi rade na pravom `fontScale` 2.0 (`@Config(qualifiers = CORE_QUALIFIERS)`, `@GraphicsMode(NATIVE)`, `SystemFontScaleRule` koja zove `RuntimeEnvironment.setFontScale`, da font stigne i u prozore dijaloga i sheet-a); `assertCoreNoClipping` radi sa više root-ova. Nalaz: u Robolectric NATIVE režimu tekstualno polje unutar `Dialog` nikad ne postaje idle (i prazan `OutlinedTextField` na `fontScale` 1.0), pa testovi kucanja potvrde (`TgConfirmDialogTypedTest`) rade u legacy režimu i proveravaju samo ponašanje, bez mera teksta.
  - **Kucanje potvrde** (`matchesTypedConfirmation`): tačna reč uz razlikovanje malih i velikih slova; razmaci na početku i kraju se ignorišu (tastature sa predlozima dodaju razmak). Prazna tražena reč nikad ne važi. Tastatura traži velika slova kad je tražena reč bez malih slova; tekst preživljava rotaciju (`rememberSaveable`).
  - **`TgNumberStepper`:** dugmad 56dp, isključuju se na granici, vrednost van opsega se prikazuje ograničena i `onValueChange` nikad ne dobija vrednost van opsega. Broj je `LiveRegion.Polite` jer je to odgovor na dodir korisnika (ne tajmer).
  - **`TgScaleSelector`:** jedan tap = jedan `onSelect`, `selectableGroup` + `RadioButton`; dugme ≥ 48dp × 56dp. Širina ćelije 48dp odlučuje broj kolona, pa se 0–10 na 360dp lomi u dva uravnotežena reda (6 + 5) iste širine, bez horizontalnog skrola. Izabrana vrednost se ispisuje tekstom ispod ("Izabrano: 3 – Srednje").
  - **`TgSetSquare`:** `TgSetState` = `Pending`, `Active`, `Done`, `Skipped`; najmanje 56dp, raste sa fontom. Stanje nije samo boja: kvačica (urađeno), X i precrtan broj (preskočeno), puno polje sa debljom ivicom (aktivno); `stateDescription` je "Serija 2, deo 1, urađeno". Dugi pritisak je izmena stvarnog broja (F5.1). `TgSetSquareGroup` je naslov + `FlowRow`; JR, ladder i TH/BH delovi se razlikuju samo naslovom i brojem dela, bez posebnih tipova.
  - **`TgTimerDisplay`:** vreme (Geist Mono 64sp, `autoSize` do 24sp da stane i na `fontScale` 2.0) nije živa regija; posebni red `event` je uvek u rasporedu (prazan kad nema događaja) i jedini je `LiveRegion.Polite`. Izgovoreno vreme je parametar `timeDescription` (srpska množina pripada pozivaocu).
- **Razlog:** TalkBack ne sme da čita svaku sekundu; kontrole za trening su veće i ne zavise od boje; jedan zajednički osnov smanjuje dupliranje; odvojeni fajlovi izbegavaju sudar sa T017.
- **Fajlovi:** `android/core/designsystem/src/main/kotlin/dev/trening/designsystem/component/Tg{Sheet,Dialog,ConfirmDialog,NumberStepper,ScaleSelector,SetSquare,TimerDisplay,ControlSurface}.kt`, `gallery/TgOverlayControlsGallery.kt`, `gallery/TgThemeGallery.kt` (jedan poziv), `res/values/strings_overlays.xml`, T018.
## D136-ui: osnovne `Tg*` komponente, testovi i galerija (T017)

- **Kontekst:** TECH 9.4–9.5 traže tanke kompozicije nad M3 sa tokenima iz T007, mete ≥ 48dp (glavna akcija 56dp), tekst uz boju/ikonu i rad na `fontScale` 2.0. Nije precizirano kako se to proverava bez uređaja, ni API pojedinih komponenti.
- **Odluka:**
  - **API:** dugme i značka primaju `text: String` (tekst je uvek prisutan) i opcionu dekorativnu ikonu (`contentDescription = null`); varijante su `enum` (`TgButtonVariant`, `TgButtonSize`, `TgBadgeVariant`, `TgAlertVariant`). `TgCard` ima slotove `header`/`footer`/sadržaj (+ `TgCardHeader`) i opcioni `onClick` (tada `Role.Button`). `TgTabs` prima `List<String>` + `selectedIndex` (`Role.Tab`, izbor i ne samo bojom: pozadina, ivica, deblji font). `TgProgress` je traka 0..1 sa obaveznim `contentDescription`, a `TgStepProgress` dodaje tekst "Korak X od Y" (korak nikad nije samo traka). `TgSwitch` je ceo red (`Role.Switch`, ≥ 48dp, kvačica u palcu). `TgTextField` ima obavezan `label`, grešku kao tekst (`errorText`) uz `semantics.error`.
  - **Boje:** zeleni indikator napretka je `primaryEmphasis` (D88); `Warning` značka/baner koriste `warningContainer`/`onWarningContainer` sa ivicom `warning` 40%; `Destructive` koristi `errorContainer`/`onErrorContainer`.
  - **Stringovi:** biblioteka dobija `res/values/strings_core_components.xml` (`tg_alert_dismiss`, `tg_step_progress`); svaka grupa komponenti ima svoj `strings_*.xml` radi izbegavanja konflikata.
  - **Testovi:** Compose testovi komponenti koriste Robolectric `@GraphicsMode(NATIVE)` jer u legacy modu mere teksta nisu stvarne (visine dugmadi i prelom pri `fontScale` 2.0 su pogrešni). (T091: `assertCoreNoClipping` prima više root-ova, a font se menja preko `SystemFontScaleRule`, vidi D135.) Provera "bez odsecanja" (`assertCoreNoClipping`) ne koristi `TextLayoutResult.hasVisualOverflow` (lažno pozitivan za centriran tekst užeg od rasporeda): traži da `didOverflowHeight` bude `false`, da svaki tekst stoji unutar granica svih roditelja i unutar širine ekrana 360dp.
  - **Galerija:** `TgCoreComponentsGallery` je zaseban fajl (`gallery/`), a `TgThemeGallery` ga poziva jednom linijom na kraju (T018 dodaje svoj poziv ispod, na rebase-u se čuvaju obe).
- **Razlog:** Isti obrazac za sve komponente, provera zahteva iz TECH 9.5 bez emulatora, minimalan sudar sa paralelnim T018.
- **Fajlovi:** `android/core/designsystem/src/main/kotlin/dev/trening/designsystem/component/Tg{Button,Card,Badge,Alert,Separator,ListItem,EmptyState,TextField,Switch,Tabs,Progress}.kt`, `gallery/TgCoreComponentsGallery.kt`, `res/values/strings_core_components.xml`, testovi u `src/test/.../component/` i `gallery/`, T017.

## D137-engine: `heavyGrip` kod Letnjeg šablona je ručno upisan dan za slot 1 (T091)

- **Kontekst:** Review faze 3 je primetio da `heavyGrip` u Letnjem šablonu ne prati pravilo F3.4 (najteži hvat samo u slotu 1), nego je ručno upisan u TS izvoru.
- **Odluka:** Kod Letnjeg `heavyGrip` znači "dan za slot 1", upisan ručno kao u TS-u, a ne izvedeno pravilo F3.4. Vrednost se ne menja (parity). `TemplatesRegistryTest` poredi izvedeni `hasHeavyGrip` samo na varijanti bez AZ; komentar u testu upućuje na ovu odluku.
- **Razlog:** Parity sa TS-om je cilj porta; menjanje vrednosti bi razišlo legacy generator.
- **Fajlovi:** `android/engine/src/test/kotlin/dev/trening/engine/templates/TemplatesRegistryTest.kt` (T091).

## D138-engine: v2 atributi stavke, `Modification` ↔ `plan_adjustment`, jedinice i jedan ISO kodek (T091)

- **Kontekst:** Review faze 3: ugovori iz T009 nisu pokrivali sve kolone `plan_item` i `plan_adjustment`, stub tipovi su imali jedinice drukčije od DB-a, a datum je imao dva kodeka.
- **Odluka:**
  - `GeneratedItem` ima nullable v2 atribute sa `= null`: `variantCode`, `role`, `unilateral`, `loadG`, `supportHeightCm`, `tempo`, `targetRir`, `repRangeMin`, `repRangeMax`, `rehabSubstitution`. `null` je legacy podrazumevana vrednost (`std` / `main` / `false`); `explicitNulls = false` čuva parity izlaz.
  - `Modification` ima obavezno `action: AdjustmentAction` i `changeSource: ChangeSource = ENGINE`; `ItemRef.setIndex: Int?`; `Dose` je u gramima (`loadG: Int?`, ne `loadKg`), uz `exercise` i `supportHeightCm`. DB `before_json`/`after_json` ima `supportHeightCm`.
  - Stub tipovi prate DB jedinice: `TestRecord.observedLevel: Int?` (umesto `beepLevel`), `AccessoryProgress.loadG` + `supportHeightCm`.
  - `RuleOverrides.of` izbacuje ključeve jednake baznoj vrednosti, pa `between(base, of(p).applyTo(base)) == of(p)` i heš pečata je isti pri čuvanju i čitanju. Posledica: `merge` radi nad razlikama od baze (kasniji sloj jednak bazi ne poništava raniji override); v1 nema podrazumevane override-ove, pa to ne smeta.
  - Jedan ISO kodek datuma `model/LocalDateIso.kt` (`parse`/`format`, strog kao TS: `+10000-01-01`, `-0001-01-01` i `2026-1-1` daju `invalid_date`, `0999-01-01` se popunjava nulama); `calendar/Calendar.kt`, `Engine.kt` i `EngineStamps.kt` ga koriste, nikad `LocalDate.toString()`.
  - Poruke grešaka kao u TS-u: en crtica u "0–500" (`Bases`), `≥` u porukama `Formula`, broj u `Rest` formatiran kao u JS-u (`canonical/JsNumber.kt`: `jsNumberToString`, `NaN`/`Infinity`/`-Infinity`, inače `Canonical.formatNumber`; zamenjuje privatni `jsNumber` u `Formula.kt`). `BasesParityTest`, `RestTest` i `FormulaUnitsTest` porede `message` sa fixture-om (vektor 16.5 koji odbija dekoder samo po tipu).
  - `EffectiveMax.isMeasured` (`TESTIRANO` ili `PRENET`) uz `isDerived` (`IZVEDENO`); `RIR_KORIGOVANO` nije ni jedno ni drugo.
  - `SpecializationRules.progressionExposuresAtTop` i `exposuresPerWeekMax`, novi `V1_HASH` (D126).
- **Razlog:** Nema dvosmislenosti na granici engine/DB; datum nikad ne zavisi od formata `LocalDate.toString()`.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/{model/Generated.kt,model/Provenance.kt,model/LocalDateIso.kt,calendar/Calendar.kt,canonical/JsNumber.kt,formula/Formula.kt,bases/Bases.kt,rest/Rest.kt,rules/RuleOverrides.kt,rules/RuleConfig.kt,Engine.kt,provenance/EngineStamps.kt,trainingmax/TestResolutionModels.kt,specialization/SpecializationModels.kt}`, testovi uz njih (T091).

## D139-app: nema deep link-ova, `back()` ne izlazi iz grafa (T091)

- **Kontekst:** Review faze 3: Intent sa `NavController.KEY_DEEP_LINK_IDS` mogao bi spolja da otvori bilo koju destinaciju (npr. `KljucNevazi`) mimo `LockGate`; `AppNavigator.back()` je mogao da isprazni back stack.
- **Odluka:** Aplikacija nema deep link-ove. `MainActivity` pre `setContent` (i u `onNewIntent`) zamenjuje Intent kopijom bez extras i bez `data`. Tap na notifikaciju (T084) sme da koristi samo akciju sa bele liste, nikad extras za rutu. `AppNavigator.back()` je `previousBackStackEntry != null && popBackStack()`, pa na Danasu (ili Wizard otvoren sa `popUpTo(inclusive)`) vraća `false`.
- **Razlog:** Ruta se ne sme birati spolja; poslednji ekran se ne sme zatvoriti kroz navigator.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/{MainActivity.kt,nav/AppNavigator.kt,nav/AppShell.kt}`, testovi `MainActivityDeepLinkTest`, `AppNavigationTest` (T091). Test koristi `Robolectric.buildActivity` jer `ActivityScenario.launch` blokira sa tim Intent-om.

## D140-security: nove greške otvaranja i trajnost ključa (T091)

- **Kontekst:** Review faze 3: sve greške otvaranja osim tri su završavale u `DatabaseCorrupt` ili `KeyInvalidated`, tj. na "Počni od nule", čak i kad je uzrok prolazan (Keystore nedostupan, pun disk, stariji APK).
- **Odluka:** Tipovi `SchemaMismatch`, `KeystoreUnavailable`, `KeyFileWriteFailed` i `KeyFileReadFailed` (dodatak van plana, ista greška pri čitanju), svi `needsRecovery = false`; tačna pravila su u dopuni D127. T034 obrađuje svaki tip (kompletan `when` bez `else`), T070 otvara `KljucNevazi` samo za `needsRecovery == true`, T061 ima redosled rotacije ključa otporan na pad. Zaštita od nove konekcije je u dopuni D128.
- **Razlog:** Korisnik ne sme da dobije ponudu brisanja podataka zbog greške koja nije kvar ključa ili baze.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/security/{DbOpenFailure,KeyManager,DbKeyFile,DatabaseOpener}.kt`, `db/TreningDatabase.kt`, testovi `DbOpenFailuresTest`, `DbKeyFileTest`, `DataHygieneTest`, instrumentovani `DatabaseOpenerTest`, `KeyManagerTest` (T091).

## D141-build: Kover i po paketu u `:engine` (T091)

- **Kontekst:** Review faze 3: pokrivenost od 90% je merena samo za ceo `:engine`, pa je paket sa stub-ovima ili malo testova mogao da ostane skoro neprotestiran.
- **Odluka:** `engine/build.gradle.kts` ima drugo `verify` pravilo `groupBy = PACKAGE` sa `minBound(90)` (Kover 0.9.2). Na kraju faze 3 svi paketi su iznad 90% (najniži `state` sa 90.5%), pa se pravilo ne snižava. Provereno da pravilo pada kad se granica podigne. T073 drži pravilo zelenim posle zamene stub-ova.
- **Razlog:** Ukupan procenat skriva paket sa malo testova.
- **Fajlovi:** `android/engine/build.gradle.kts`, `Tickets/Phase-09-week-builder-onboarding/T073-golden-sistem-tests-kover.md` (T091).

## D142-engine: test nedelja: razvijanje test/tekst blokova u `legacy/`, `engineVersion` i keširane normalne nedelje (T021)

- **Kontekst:** `generateTestWeek` u TS-u poziva `expandBlocks`, a dispečer blokova (T020) nije blokator T021 i još nije u `main`. Izlaz test nedelje sadrži samo blokove `test` i `tekst`. Paritet ignoriše `engineVersion`, ali izlaz treba da nosi neku vrednost.
- **Odluka:** (1) `legacy/TestWeekBlocks.kt` ima `internal expandTestWeekBlock(s)` sa tačno dve grane iz TS `expandBlock` (`test`: bez stavki, sve u `meta`, beep traži `intervalSec`; `tekst`), drugi blok je `invalid_spec`. T068 koristi `testWeekDays` iz `legacy/TestWeekGenerator.kt` i može da pređe na dispečer iz T020 bez promene ponašanja. (2) `TestWeekPlan.engineVersion` je `ENGINE_VERSION` (2.0.0, verzija ovog engine-a); `inputsHash` ostaje legacy ovojnica sa `LEGACY_RULES_VERSION` (1.1.0), kao u TS-u. (3) `TestWeekTemplate` gradi četiri normalne nedelje (test/retest x burpi) jednom (`by lazy`), jer ne zavise od rasporeda; lakat nedelja zavisi od rasporeda i gradi se po pozivu. (4) `buildCalendar` / `CalendarWeek` / `ELBOW_DELOAD_EVERY` su u `legacy/LegacyCalendar.kt` da ih T068 koristi (`cycleCalendar` i njegovi vektori ostaju za T068, vidi D124). Zbog (1) su `EngineFacadeTest` (red `generateTestWeek`) i test placeholdera u `TemplatesRegistryTest` zamenjeni stvarnim ponašanjem.
- **Razlog:** T021 mora da bude samostalan od T020, a jedna implementacija po grani izbegava dupliranje semantike; keš poštuje zahtev iz tiketa da šablon ne bude getter koji se gradi pri svakom pozivu.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/{templates/TestWeekTemplate,legacy/TestWeekGenerator,legacy/TestWeekBlocks,legacy/LegacyCalendar}.kt`, testovi `TestWeekParityTest`, `TestWeekGeneratorTest`, `LegacyCalendarTest`, `TestWeekTemplateTest` (T021).

## D143-engine: tabele lakta, projekcija i pravilo bola bez teksta obrazloženja (T022)

- **Kontekst:** TS `elbow/{phases,projection,pain-rule}.ts` i `phasesAt` iz `elbow-policy.ts` se portuju u `:engine` (`elbow/`). TS `PhaseProposal` nosi i `reason` (srpski tekst), a `PainMoment` u Kotlinu ima i v2 vrednosti `pre_treninga` i `posle`, koje TS 1.1.0 ne poznaje. Tiket traži da EMOM interval u L0-L2 bude ≥ 60 s, a TS tabela ima faktor pauze 1.25 u L2.
- **Odluka:**
  - `PhaseProposal` ostaje strukturan (bez `reason`): tekst obrazloženja gradi `:app` (`format/`, T036) iz `kind/from/to/decision/worst/windowStart/trainings`. Parity vektori `proposePhase` preskaču samo putanju `$[*].reason`, sve ostalo se poredi.
  - `ProposeOptions` dobija `startPhases` (TS ga ima, T009 stub ga je izostavio).
  - Pravilo bola (legacy) broji samo `tokom` i `sutradan`. `pre_treninga` i `posle` se preskaču (score se i dalje proverava); v2 pravila (D11, jutarnji log) su u T038/T039. Strana ruke i mesto bola (`Side`, `PainLocation`) se ne razlikuju: gori lakat i gora strana su maksimum svih unosa treninga.
  - Skor je `Int`, pa razlomljen skor iz TS vektora odbija dekoder (kao `resolveMaxes` u T006); skor van 0-10 je `EngineException("invalid_input")` sa istom porukom kao u TS-u.
  - Tabele su `@Serializable` modeli (`ElbowPhaseParams`, `DipsPhaseParams`, `StandaloneDose` sa `kind` oznakom), pa se parity tabela poredi sa `elbow.json` direktno; `top` je enum `TopBan` (`sve`, `od90`).
  - "EMOM interval ≥ 60 s u L0-L2" je ostvaren kao u TS-u: faktor 1.5 u L0-L1 daje 60 s za interval od 40 s i `emomUnder60` je zabrana. U L2 (faktor 1.25) interval od 40 s daje 50 s; slot 3 u L0-L2 je zato EMOM sa donjom granicom `ELBOW_MIN_EMOM_SEC` = 60 iz rasporeda (T015, Sistem 13.7). Faktor L2 se ne menja (paritet).
  - `phasesAt` je u `PhasesAt.kt` (ne u fajlu politike), da T058 slobodno gradi `ElbowPolicy` bez konflikta.
- **Razlog:** Paritet sa TS 1.1.0 uz najmanju promenu modela; tekst je prezentacija, a v2 trenuci bola nemaju značenje u legacy pravilu.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/elbow/{ElbowPhaseTables,PhasesAt,Projection,PainRule,PainRuleModels}.kt`, testovi `elbow/{ElbowVectors,ElbowPhaseTablesTest,ProjectionTest,PainRuleTest}.kt` (T022).


## D144-engine: v2 katalog vežbi: tagovi, tkivo, dozvole faza, accessory (T026)

- **Kontekst:** PRD F17/F20 traže da svaka vežba ima mišićne tagove, opremu, klasifikaciju tkiva i dozvole po L/P fazi, a TECH §4.2 samo kaže "v2 polja". T010 je ostavio `Exercise` sa podrazumevanim vrednostima za ova polja, a `parity/catalog.json` poredi samo legacy polja.
- **Odluka:**
  - **Polja `Exercise`** (sva sa podrazumevanom vrednošću, podaci u `catalog/ExerciseTags.kt`, `tagsFor` je iscrpan `when` nad `ExerciseCode`): `directMuscles`, `indirectMuscles` (`MuscleGroup`), `equipment` (`EquipmentKind`, sve navedeno je potrebno, prazno = bez opreme), `tissues` (`TissueLoad` = `Tissue` + `LoadLevel` low/moderate/high; tkiva: `elbow_outer`, `elbow_inner`, `elbow_posterior`, `shoulder`, `wrist_grip`, `knee`, `hip`, `lower_back`, `ankle_foot`), `allowedElbowPhases`, `allowedDipsPhases`, `entryStableWeeks`, `loadParam`, `hasVariant`, `rehabSubstitute`, `requiresTolerance`. `mobilnost` jedini nema direktne mišiće.
  - **Dozvole faza** su izvedene iz Sistema 13.2, 13.5, 13.6 i PRD F8.4, kao niz "od prve dozvoljene faze": AZ tek L4 (uz 2 stabilne nedelje); skullcrusher, chin-up, široki neutralni zgib i australijski chin-up od L3 (L0–L2 ih tabela zabranjuje ili menja zamenom); burpi, burpi sa sklekom i polu-burpi od L2, vis u ABS od L3 (F8.4); porodica propadanja tek P4 (bench dips i propadanje na šipci uz 2 stabilne nedelje u P4); pred-vežbe od faze u kojoj ih tabela 13.6 uvodi (zadržaj gore i guma P0, zadržaj na pola puta P1, negativ P2, propadanje sa gumom P3). Ostalo je dozvoljeno u svim fazama. Dozvola je grubo pitanje "sme li vežba u fazu"; V, I, pauze i zamene računa lakat politika (T022/T058). `ExerciseCatalogV2Test` poredi dozvole sa zabranjenim vežbama prepisanim iz Sistema (ne iz koda). T022 je u toku, pa katalog ne uvozi njegove tabele; T058 ili T039 mogu da dodaju unakrsnu proveru.
  - **`odrucenje_bucicama`** (PRD `db_lateral_raise`, D95): `ExerciseCode` posle TS kodova, nova porodica `akcesorija` (`ExerciseFamily`, posle TS vrednosti), obrazac `potisak` (gornji deo tela, ne vuča), `defaultBase = null`, `loadParam = external_g` (gramovi po bučici), `requiresTolerance`. `percentBase(code, override)` baca `EngineException("no_max_base")` za ovu vežbu i kad se zada `S` ili bilo koja baza, i za svaku vežbu bez baze; `Exercise.percentOfMax` je `false`.
  - **`decline_sklek`**: `loadParam = support_height_cm`, `hasVariant`, `requiresTolerance`; `defaultBase` ostaje `S` (legacy parity sa Letnjim šablonom), a v2 doza je visina oslonca (T049).
  - **Incline** (`incline_sklek`, `uski_incline_sklek`): `rehabSubstitute = true`.
  - **Parity:** `ExercisesTest` poredi samo legacy ključeve i legacy vežbe iz `catalog.json`; `CodesTest` dozvoljava v2 kod i porodicu posle TS vrednosti (isti obrazac kao `WEEK_KINDS`). `exercisesByPattern(POTISAK)` sada vraća i `odrucenje_bucicama` na kraju.
- **Razlog:** Validator (T039), specijalizacija (T049/T050) i budžet (T041) čitaju isti katalog; v2 podaci ne smeju da promene legacy izlaz, a accessory ne sme tiho da dobije % od maxa.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/{catalog/Exercises.kt,catalog/ExerciseTags.kt,model/ExerciseCodes.kt}`, testovi `catalog/ExerciseCatalogV2Test.kt`, `catalog/ExercisesTest.kt`, `model/CodesTest.kt` (T026).

## D145-engine: `blocks/` raspored fajlova, zajednička osnova za T037 i preskočeni lakat vektori (T020)

- **Kontekst:** Tiket T020 porta prvu polovinu `blocks.ts` (dispečer i jednostavne vrste). Fajlovi po vrsti i `TODO("T037")` stub-ovi za složene vrste nisu postojali (T009 pravi samo fasadu), a `parity/blocks.json` ima i vektore sa lakat modifikatorima (`elbowBlockModifiers` je T058, još nije u `main`).
- **Odluka:**
  - `blocks/Blocks.kt` ima javne `expandBlock` / `expandBlocks` sa iscrpnim `when` nad `BlockSpec`; svaka vrsta ima svoj fajl u `blocks/kinds/` (`internal fun expand<Vrsta>(env, spec)`). Složene vrste (`superset`, `kompleks`, `emom`, `kruzni`, `active_rest`, `th_bh`, `penalty`, `abs`, `hiit`) su stub-ovi sa `TODO("T037")` (baca `NotImplementedError`, pokriveno testom). TS grane koje dele više vrsta su zajednička funkcija: `expandStraightSets` (`Ravne.kt`: ravne, tempo, a T037 je zove za superset/kompleks), `expandPyramid` i `expandLadderToFailure` (`Pyramids.kt`), `expandJrLadder` (`Jr.kt`).
  - Zajednička osnova (sve `internal`, u `blocks/`): `ExpandEnv` (maxevi, modifikatori, vrsta, šablon, pozicija, izmenljiva `meta` koja počinje kao kopija `spec.meta`; `block(natpis)` pravi presek `meta`, pa izmene `meta` moraju da prethode pozivu), `draft`, `substitute`, `finalizeItem`, `emptyItem`, `toFormula`, `rest`, `withRest`, `capPct`, `volumeQuery`, `dosingCount`, `baseOf`, `baseValue`, `maxPlanned`, `assertPositiveInt`, `BLOCK_LABELS` (`ExpandSupport.kt`), `resolvePeak`, `schemeItems`, `descendingItem` (`SchemeSupport.kt`) i pisanje u `meta` (`MetaJson.kt`). Greške su `EngineException` sa istim kodovima kao TS (`invalid_spec`, `invalid_item`, `missing_max`).
  - `MetaKeys.HOLD = "hold"` je dodat u `model/BlockMeta.kt` (JR/ladder `meta.hold`).
  - `BlocksParityTest` poredi sve vektore jednostavnih vrsta sa modifikatorima `none`, `slot` (`slotModifiers`) i `compose` iz fixture-a. Vektori sa `elbow` (i `compose` koji ga sadrži) se preskaču (JUnit `assumeTrue`) dok `ElbowModifiersSupport.elbowModifiers` vraća `null`; T058 ga povezuje sa `elbowBlockModifiers` i vektori se uključuju bez drugih izmena. Skup `PENDING_KINDS` u `BlocksParityTest` prazni T037.
- **Razlog:** Isti tok koraka 5-11 kao TS, jedna implementacija po grani, a T037 menja samo svoje fajlove i koristi zajedničke funkcije bez dupliranja. Lakat paritet ne sme da se lažira, a ne sme ni da blokira T020 jer je `elbowBlockModifiers` posao T058.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/blocks/**`, `model/BlockMeta.kt`, testovi `blocks/BlocksTest`, `BlocksParityTest`, `BlocksDispatcherTest`, `ElbowModifiersSupport` (T020).

## D146-engine: činjenice i izlazi `resolveNextAction` (T024)

- **Kontekst:** D101 daje 12 pravila, a `TodaySnapshot` iz T009 nema polje za lakat upozorenja, a nije jasno šta znači "dan testa ili kalibracije", kad važi check-in i kad se baner za backup prikazuje.
- **Odluka:**
  - Pravila 1-12 tačno po D101. "Aktivan makrociklus" je `active` ili `review`; bez njega ili uz `wizardStep` pobeđuje "Nastavi podešavanje" (korak iz nacrta, bez nacrta `goals`). Procena = `assessmentRequired` ili `cycleStatus = assessment_required`.
  - Dan testa i kalibracije je `todayDayType = test`. Pravila 7-9 važe samo dok sesija nije završena (nema sesije ili `planned`/`ready`/`adjusted`), pa završena, delimična ili preskočena sesija ne traži ponovni check-in. Preskočen dan i dan bez plana padaju na "Odmor" (rezerva).
  - Predlog: bira se najmanji `priority`, pri izjednačenju abecedno po `kind` (determinizam). Jutarnji unos: samo datumi `on-2`..`on-1`, sortirani, bez duplikata.
  - Kraj ciklusa: `retestReady` daje `mode=retest`; `cycleEndPending`, `cycleStatus = completed` ili makrociklus `review` daju `mode=evaluation`.
  - Argumenti su stringovi sa ključevima iz `NextActionArgs` (`step`, `dayType`, `dates`, `proposalKind`, `priority`, `mode`, `nextTrainingDate`); tekst je u `:app` (T036).
  - Baneri (redosled: `backup_failed`, `backup_overdue`, `elbow_warning`, `plan_changed`) ne utiču na akciju. `backup_overdue`: poslednji uspešan backup stariji od `BACKUP_OVERDUE_DAYS` = 14 dana ili ga nikad nije bilo, ali tek kad je onboarding gotov (aktivan makrociklus i nema nacrta wizarda), da korak `backup` ne dobije upozorenje. Novo polje snapshot-a `elbowWarning: Boolean` (default `false`) nosi upozorenje lakta; T060 ga popunjava.
- **Razlog:** Najbliže D101, PRD F13.1/F18.2 i TECH §7.5; činjenice ostaju proste, a odluke su u engine-u.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/today/{ResolveNextAction,TodayModels}.kt`, test `today/ResolveNextActionTest.kt` (T024).

## D147-engine: složeni blokovi dele osnovu, kružni EMOM ostaje EMOM (T037)

- **Kontekst:** T020 je ostavio devet `blocks/kinds/` stubova, a TS `blocks.ts` deli tok za `kruzni`, `abs` i `hiit`. MAXXING kružni EMOM sa opadajućim ponavljanjima je u šablonu `emom` sa `roundOffsets` i `meta.circuit` (D69), ne `kruzni` blok.
- **Odluka:** T037 popunjava stubove bez promene modela ili fasade. `superset` i `kompleks` koriste T020 `expandStraightSets`; TH/BH i penalty koriste `descendingItem`. `kruzni`, `abs` i `hiit` dele internu funkciju `expandCircuit` u `Kruzni.kt`; ABS/HIIT placeholder sa praznim stavkama ostaje hook za T046. EMOM čuva `meta.circuit`, skraćuje `roundOffsets` posle V modifikatora i piše formule za svaki krug. Vektori sa lakat modifikatorima ostaju preskočeni do T058 po D145.
- **Razlog:** Jedna semantika za tri srodne vrste i parity sa TS 1.1.0, bez preuranjene lakat politike.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/blocks/kinds/{Superset,Kompleks,Emom,Kruzni,Abs,Hiit,ActiveRest,ThBh,Penalty}.kt`, testovi `blocks/{BlocksComplexTest,BlocksParityTest,BlocksDispatcherTest}.kt` (T037).

## D148-engine: sigurnosni izlaz i potpuni uslovi za L/P napredovanje (T038)

- **Kontekst:** T009 ostavlja `InjuryInput` bez potvrde izvedene doze, tehnike, funkcije i ROM-a po treningu; `SafetyConstraints` nema tipizovane fazne plafone za T039. Legacy `proposePhase` (T022) vidi samo bol `tokom`/`sutradan` i moze da predlozi napred na osnovu nepotpunog jutarnjeg unosa. PRD F17 trazi hard stop bez override-a i stroze uslove za napredovanje.
- **Odluka:** T038 dodaje `PhaseCheck` po L/P i treningu, `MissingEvidence` za konkretan nedostajuci podatak, `PhaseCaps` po dimenziji, `SafetyConstraints.forbids(exercise, blockKind)` i korisnicka ogranicenja u ulazu. Napredovanje po T022 predlogu ostaje predlog, samo kad za svaki relevantan trening postoje bol tokom i sutradan, bez pogorsanja, zavrsena planirana doza uz tehniku, puna funkcija/ROM i bez nepovoljnog trenda. Poznat los nalaz blokira predlog, ali se ne prijavljuje kao nedostajuci podatak. Nazad po bolu vazi odmah; jak bol `pre_treninga`/`posle` (v2 trenuci koje legacy ignorise) takodje poostrava odmah. L i P se obradjuju nezavisno.
- **Odluka:** Pri novoj aktivaciji bez pouzdane faze vazi L0/P0. Poslednja potvrdjena faza se prenosi samo uz svezu reakciju sutradan (trening pre 1-2 dana), bol stabilan, poznat pun ROM/funkciju i bez sigurnosnog simptoma. `SafetyConstraints` koristi T022 tabele, katalog T026 i ogranicenja korisnika; tolerisana doza se prenosi kao referenca, ne kao minimum. Faktor pauze je maksimum L i P faktora (veca pauza je stroza); tako P3 x1.25 ne nestaje u kombinaciji sa L3/L4 x1.0. Penalty je zabranjen u svakoj L fazi, a T058 radi zamene i detaljnu lakat politiku; T039 primenjuje finalne plafone.
- **Odluka:** Svi `SafetySymptom` kodovi imaju minimalnu neoborivu akciju cak i ako efektivni `RuleConfig.hardStop` ostane prazan; konfiguracija sme samo da doda akciju. Akutni lokalni simptomi i znacajan gubitak funkcije zaustavljaju pogodjene obrasce (noge ostaju dostupne za lakat), a grudni simptomi/nesvestica/ozbiljno gusenje/palpitacije zaustavljaju celu sesiju uz hitnu pomoc. Akcija vazi za preostale serije odmah, bez potvrde. Kod `palpitations` ne postoji zasebno polje za pratece simptome, pa je konzervativno tretiran kao hitan signal.
- **Razlog:** Bezbednosni izlaz mora da bude deterministican i primenljiv u validatoru i u aktivnoj sesiji, a nepotpuni podaci ne smeju da otvore fazu.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/injury/{EvaluateInjury,InjuryPolicy,InjuryConstraints,InjuryModels}.kt`, testovi `injury/EvaluateInjuryTest.kt`, `EngineFacadeTest.kt` (T038).

## D149-engine: tabele prelaza stanja, dogadjaji, efekti i razlozi odbijanja (T023)

- **Kontekst:** `transition(machine, state, event, guards)` je bio stub. DB 5.9 daje graf i guard-ove, ali ne imena dogadjaja; PRD/TECH navode `recovery_phase` medju predlozima `proposed -> confirmed/rejected/expired/obsolete`, a DB 2.2 za njega ima poseban `recovery_status`.
- **Odluka:**
  - (1) Tabele su podaci (`state/TransitionTables.kt`: stanja + pravila `dogadjaj, iz -> u, efekti, guard`), a `transition` samo trazi prvo pravilo. Dogadjaji (`Events`) i efekti (`Effects`) su stabilne konstante u `state/StateEvents.kt`; `TransitionTables.states/events/eventsFrom/targetsFrom` daju uvid UI-ju i `TransitionRunner`-u (T051). `State`/`Event`/`Effect` ostaju `String` value klase.
  - (2) Povratak iz `bridge`/`paused`/`assessment_required` je po jedan dogadjaj po cilju (`resume_testing|calibrating|training|deload|taper|retesting`), pa tabela ostaje staticka; ulaz u pomocnu fazu iz aktivnog stanja nosi efekat `keep_template_index`, povratak `restore_template_index`. `resume_training` trazi i bazu, `resume_retesting` i spremnost za retest.
  - (3) `retest` (`training|deload|taper -> retesting`) prolazi samo uz `retestReadiness` `standard|submaximal|partial`; `defer` i nepoznato daju `retest_deferred`, `bridge` daje `bridge_entry`. Retest je dozvoljen i iz `training` (ciklus bez deloada), a `deload -> training` (`end_deload`) vraca ciklus posle planiranog deloada.
  - (4) `recovery_phase` koristi `recovery_status` iz DB 2.2: isti dogadjaji `confirm/reject/expire/supersede`, uz `confirm -> scheduled`, `expire/supersede -> cancelled`, plus `start`, `complete`, `cancel`, `merge`. Ostalih pet predloga (`plan_version`, `training_max_revision`, `phase_decision`, `macrocycle_revision`, `accessory_progress`) koristi `decision_status`; `confirm` trazi `basedOnCurrent` (`based_on_version`), a svaki izlaz iz `proposed` oslobadja `open_marker`. Potvrdjen predlog je terminalan.
  - (5) Makrociklus: `completed` samo iz `review`, `archived` iz `draft`/`review`/`completed`, oba uz `!cycleInProgress`; dodat `review -> active` (`resume`, `macrocycle_extend`, uz potvrdjenu reviziju). Povreda: `resolved` trazi potvrdu pa kriterijume, `pause` i `confirm_active` (izlaz iz procene) potvrdu, `require_assessment` i `resume` uvek prolaze (pooštravanje). Sesija: `reset` (`ready|adjusted -> planned`) samo pre starta, zatvorena sesija odbija sve dogadjaje sa `guard_session_closed`. Baterija: `edit_observation` je samoprelaz u `planned|in_progress`, posle `locked` `guard_battery_locked`.
  - (6) `GuardContext` dobija polja (sva `false`/`null` po defaultu, pa guard odbija): `batteryExists`, `otherCycleActive`, `macrocycleRevisionConfirmed`, `firstCycleExists`, `basedOnCurrent`, `retestReadiness`. `cycleInProgress` znaci da makrociklus ima ciklus koji nije `completed`/`aborted`/`discarded`.
  - (7) `ReasonCode` dobija 12 kodova odbijanja na kraju: `transition_not_allowed`, `guard_battery_missing`, `guard_baseline_missing`, `guard_active_cycle_exists`, `guard_cycle_in_progress`, `guard_macrocycle_not_ready`, `guard_skip_reason_missing`, `guard_session_closed`, `guard_confirmation_missing`, `guard_criteria_unmet`, `guard_stale_basis`, `guard_battery_locked`. Srpski tekst za njih dodaje T036.
- **Razlog:** staticke tabele su lako proverljive (referentni graf u testu je napisan nezavisno kao stringovi), a odbijanja nose razlog koji UI i `state_transition` mogu da prikazu. DB ima prednost nad opisom iz tiketa kod `recovery_phase`.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/state/{Transition,TransitionTables,StateEvents,StateModels}.kt`, `model/ReasonCode.kt`; testovi `state/TransitionTest`, `state/TransitionPropertyTest`, `EngineFacadeTest` (T023).

## D150-engine: broj serija i status dana u `session/`, prekinute serije i preskakanje (T025)
- **Kontekst:** T025 portuje `set-count.ts` (D44) u `:engine` `session/`. D44 ne pokriva v2 `cancelled_from_set` (DB 3.5, 5.5), a `skipped` traži razlog (DB `session.skip_reason`); PRD/TECH ne kažu šta je dan čije su sve preostale serije prekinute.
- **Odluka:**
  - Ulaz je snapshot model nezavisan od Rooma: `SessionDay` > `SessionBlock` > `SessionItem` (+ `cancelledFromSet`) i `SetMark` (blok, stavka, `setIndex`, `done`); stavka se nalazi po `(block.position, item.position)`. Brojanje je 1:1 sa TS (`itemSetCount`, `statusSetCount`, `isOptionalItem`, `setTarget`, `blockSetCount`, `daySetCount`, `setGroups`, `setSquareLabel`); `LADDER_KINDS` ostaje samo `jr`, `ladder`, `th_bh`; `meta.circuits`/`meta.rotate`/`meta.penalty.position` važe samo kao JSON brojevi/boolean (string se ignoriše, kao `typeof` u TS).
  - `DayProgress(total, done, cancelled)`: `cancelled` su **necekirane** serije sa `setIndex >= cancelledFromSet`; `required = total - cancelled`, `missing = required - done`. Cekirana serija posle granice ostaje cekirana (DB 5.5: "cekirane serije ostaju") i nije prekinuta. Penalty stavka se i dalje ne broji.
  - `autoDayStatus`: 0 cekiranih `planned`, `done >= required` `completed`, inace `partial`; `null` kad dan nema serija. Prekinute serije ne cine dan `partial`.
  - `resolveDayStatus`: `skipRequested` bez `SkipReason` vraca `Rejected(SKIP_REASON_REQUIRED)`; preskocen dan je `skipped` dok nema cekiranih serija, cekirana serija ga vraca u automatski status (D44). Dan kome je sve prekinuto a nista nije uradjeno je `skipped` sa razlogom `safety` (nije neuspeh, nije `planned`).
  - `setSquareLabel` vraca srpski tekst kao TS; `:app` `format/` (T036) moze da ga zameni, engine ga ne koristi.
- **Razlog:** jedno pravilo za UI kvadratice, `set_log` guard (`setIndex < itemSetCount`, `< cancelledFromSet`), status i napredak; odbijanje umesto izuzetka jer je preskakanje bez razloga korisnicka akcija, ne neispravan ulaz.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/session/{SetCount.kt,DayStatus.kt}`, testovi `session/{SetCountTest.kt,DayStatusTest.kt}` (T025).

## D151-engine: prioriteti i `buildMacrocycle`: izbor ciklusa, horizont i upozorenje (T027)

- **Kontekst:** PRD F13.2-F14.2 daje primere trajanja (25 i 28 nedelja) i traži "manje ciklusa ili produženje", ali ne kaže koliko ciklusa je "željeno", kojim redom idu ciljevi pre prvog retesta, šta je ulaz kad su prelazne nedelje 1 ili 2, ni kako se vidi ciljni datum.
- **Odluka:**
  - **Prioriteti** (`periodization/Priorities.kt`): odgovori 0-4 (nedostajući cilj = 0) → celi procenti, largest-remainder u celim brojevima (`odgovor * 100 % zbir`). Jednak ostatak: veći odgovor, zatim `mostImportant`, zatim redosled `Goal`. Svi 0: 34/33/33, 34 ima `mostImportant` (bez njega prvi cilj po `Goal`). `validate` proverava korisničku izmenu (celi 0-100, zbir 100, `invalid_priorities`). `defaultStartDate` = prvi ponedeljak posle `on` (ponedeljak daje sledeći).
  - **Trajanje** (`CycleDurations`): ciklus = razvoj + lakat deload + prelaz + retest; test nedelju daje prethodni retest, pa je ukupno `1 + zbir ciklusa` (3 x 6 + prelaz 1 = 25, prelaz 2 = 28). Lakat deload: `(razvoj - 1) / deloadAfterDevelopmentWeeks` dodatnih nedelja (deload na kraju razvoja se spaja sa prelazom, F18.1). Prelaz je `MacrocycleInput.transitionWeeks` (1-2) ili `config.deload.transitionWeeksDefault` (2); nedelje prelaza su `deload`, pa `taper` ako ih je 2. Plan se vraća i kao vremenska linija `weeks` (`PlannedWeek`, nedelje od 7 dana od `startDate`, bez zahteva da je ponedeljak).
  - **Redosled ciljeva:** deficit iz F14.3 u celim brojevima, `priority * (ukupno planirano + sledeći blok) - 100 * planirano cilja`, gde je "sledeći blok" isti za sve ciljeve (najduži šablon), da duži šablon nije favorizovan. Tie-break: veći prioritet, `mostImportant`, redosled `Goal`. Prvi ciklus je predlog prvog challenga, samo on nije `provisional`; nema brojeva o budućim maxevima.
  - **Horizont:** "željeni" plan je prefiks ove sekvence u kome svaki cilj sa prioritetom > 0 dobija bar jedan ciklus (`requiredWeeks`). Ciklusi se dodaju dok staju u raspoložive nedelje (popunjava se ceo horizont); prvi ciklus se uvek vraća. Ako ne staje željeni plan, `HorizonWarning`: `macrocycle_fewer_cycles` (plan je skraćen na cikluse koji staju) ili `macrocycle_extend` (ni prvi ciklus ne staje), uz `extensionWeeks` i `fittingCycles`. Oporavak i prelaz se nikad ne skraćuju. Horizont je bilo koji broj >= 1 (12/26/52 su ponuda UI-a, produženje je drugi broj).
  - **Ciljni datum** (`targetDate`, opciono): raspoložive nedelje = `min(horizont, cele nedelje do datuma uključivo)`; `limitedByTargetDate` kad on ograničava (AT27).
  - Novi opcioni ulazi `transitionWeeks`, `targetDate`; novi izlazi `priorities`, `weeks`, polja `HorizonWarning` imaju podrazumevane vrednosti. Greške: `invalid_priority_answer`, `invalid_priorities`, `invalid_horizon`, `invalid_transition_weeks`.
- **Razlog:** Deterministički, bez zavisnosti od sata, a poštuje PRD primere i pravilo da se oporavak ne seče; isti redosled ne zavisi od horizonta, pa kraći plan je prefiks dužeg.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/periodization/{Priorities,CycleDurations,BuildMacrocycle,MacrocycleModels}.kt`, testovi `periodization/{PrioritiesTest,CycleDurationsTest,BuildMacrocycleTest}.kt`, `EngineFacadeTest` (obrisan red) (T027).

## D152-engine: `resolveTests`: lista testova, ponovna upotreba, početni training max i izvedene baze (T028)

- **Kontekst:** PRD F19.1–F19.2, F2.4–F2.6 i TECH §4.4 opisuju šta resolver radi, ali ne i tačna pravila: koji testovi za koji cilj, šta je "isti protokol", kad je beep nivo, kako se izvodi TM u lakat režimu i bez njega.
- **Odluka:**
  - *Lista testova:* osnovne baze (AZ, P, A, Z, Ps, Zs, B, S, N, redosled Sistema 2.2; Ns se ne traži, F2.5) za Max i Izdržljivost; beep P/Z/S samo ako je aktivni ili sledeći cilj Izdržljivost; za samo Izgled kalibracija (protokol `kalibracija`) osnovnih baza P, A, Z, B, S. Burpi (`BUR`, 60 s) samo kad je sledeći planirani cilj (`nextGoal`, a bez njega `goal`) Izdržljivost (F3.3). N, Zs, Ps su traženi ali neblokirajući (`derivedFrom`); blokiraju samo Z, A, S, B i P (P ne kad je odložen). Beep, BUR i AZ ne blokiraju.
  - *Lakat:* Z, N, A, P (u P4) su `submaks_rir` sa `targetRir = 2` i izmenom `RETEST_SUBMAX`; AZ, Zs, Ns, Ps, beep Z i beep P su `not_tested` (`INJURY_FORBIDDEN_FAMILY`), isto za `forbiddenTests`. P, Ps i beep P su `deferred` (`TM_DEFERRED`) kad je P faza ≠ P4 (lakat bez faze = P0); isto važi i van lakat režima ako je `dipsPhase` zadat. Odloženi i zabranjeni testovi ignorišu uneti rezultat (`ignored`).
  - *Ponovna upotreba:* poslednji `observed` zapis iz `previous` se ne traži ponovo ako je isti protokol koji bi se sada tražio, isti `conditionsKey` (kad je `intendedConditions[code]` zadat) i nije ispod minimuma bez gume. Prethodni maksimum u lakat režimu je drugi protokol, pa se traži submax test, a dotle važi rezerva ceil(0,8 × stari) kao izvedena vrednost (Sistem 13.3) koja test čini neblokirajućim.
  - *Training max:* beep ostaje nivo (`isLevel`, bez RIR-a i procene). `submaks_rir` i `kalibracija`: TM = observed, estimated = observed + RIR. Lakat: TM = observed (`INJURY_CONSERVATIVE`). Bez povrede maksimum postavlja TM, uz `RuleConfig.trainingMax.conservativeFactor` kao floor (nikad iznad observed; 1.0 = bez faktora, razlog `TM_CONSERVATIVE_FACTOR`). `pr` je uvek `false`. Preuzet rezultat dobija razlog `carried_over`. Izvedene baze (N, Zs iz Z, Ps iz P, Sistem 3) se računaju iz **TM-a** izvorne baze, samo kad baza nema svoju vrednost, i označene su `TM_DERIVED` + `derivedFrom` + `factorBp`.
  - *Uporedivost:* nema prethodnog ili drugi protokol = `new_reference`; isti protokol i ključ = `comparable`; drugi ključ = `not_comparable`; nedostaje ključ = `unknown`.
  - Greška guma (F2.4) se vraća kao `bandRetest` (ista struktura kao u `bases/`), ne kao dodatni test.
- **Razlog:** Najbliže Sistemu i PRD-u (D12 menja "+2"); odlaganje umesto blokiranja drži bezbedan plan mogućim (AT08); modeli dobijaju samo polja sa podrazumevanim vrednostima, pa ugovor iz T009 ostaje kompatibilan.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/trainingmax/{ResolveTests.kt,TestResolutionModels.kt}`, testovi `trainingmax/ResolveTestsTest.kt`, `EngineFacadeTest.kt` (T028).

## D153-engine: Slot Mapper v2: uloge dana, `Modification` zapisi i oporavak pred-teškog slota (T029)

- **Kontekst:** TECH §4.5 korak 4 traži da slot mapper (F3.4) dodaje uloge dana (F15.1) i `SLOT_*` poreklo izmena. T015 je preneo `mapWeek` 1:1 i izričito ostavio ovo za T029. F15.1 uloge su definisane samo za podrazumevani raspored; slot-2 konflikt (D30) već rešava `deHeavyDay`.
- **Odluka:** `week/SlotMapper.kt` (`mapSlots(templateWeek, schedule, weekIndex, config, SlotMapOptions)`) poziva `mapWeek` bez izmene legacy funkcija i vraća `SlotMapResult(week, days, modifications, preHeavyRecovery)`.
  - **Uloge (`dayRoleOf`)**: upper slot 1 `performance`, slot 2 `volume_hypertrophy`, slot 3 `density_technique`, slot 4 `volume_hypertrophy` (drugi submaksimalni dan; najteži hvat je samo na slotu 1). Noge: slot 1 `strength_control`, slot 2 `volume_endurance`. Slot bez treninga (odmor, višak slotova, slot 3 odbačen zbog lakta) je `rest`. Time podrazumevani raspored daje tačno F15.1 tabelu, 2 upper = performance + volume_hypertrophy, 4 upper = P / VH / DT / VH, jedan dan nogu = strength_control. `test` ne dodeljuje mapper (test nedelja nije mapirana na raspored): oznaku stavlja T074 / T021.
  - **`Modification` (stage `slot`, `seq` od 1 lokalno, pozivalac pomera pri spajanju sa drugim koracima)**: `slot_omitted` (SKIP_SESSION, scope week, ceo dan, po izostavljenom sablonskom danu na danu koji je dobio slot; `cause` = `schedule` ili `elbow_slot3` kad lakat pravilo odbaci dodeljeni dan), `slot_deheavy` (REDUCE_PCT, po bloku koji je `deHeavyDay` promenio; `kind` = `max` / `myo` / `penalty` / `do_otkaza`), `slot_emom_only` (SUBSTITUTE za konvertovan blok, REMOVE_BLOCK za odbačen, `after.durationSec` = 60), `slot_heavy_cap` (REDUCE_PCT po stavci kojoj `slotModifiers().capPct` stvarno smanjuje procenat; `kind` = `heavy_grip` ili `pre_heavy`, pri izjednačenju `heavy_grip`). Cap zapis nastaje samo kad plafon vezuje (u fixture-ima skoro nikad jer dan 1 uvek ide na slot 1), pa je cap-slučaj pokriven sintetičkim šablonom.
  - **Redosled (AT26):** dani pon…ned, unutar dana `slot_omitted`, `slot_deheavy`, `slot_emom_only`, `slot_heavy_cap`, unutar vrste rastući blok (original) / stavka. `target.blockIndex` je indeks u konačnom `MappedDay.templateDay` (`null` za odbačen blok; originalni indeks je `args["templateBlock"]`); `itemIndex` za TopBackoff: 0 = top, 1.. = back-off. `ItemRef.date` iz `SlotMapOptions.weekStartDate` (datum koji pada na `weekStart`), inače `null`. Izvor pravila je `RuleRef(config.id, "slot.…")` (ključevi su oznake, ne vrednosti iz `RuleConfig`: konstante F3.4 ostaju u `schedule/`).
  - **Oporavak za ponedeljak:** `PreHeavyRecovery` (dan, uloga, šablonski dan, naredni slot 1, `daysBetween`, broj EMOM i vučnih blokova, plafon) je samo podatak za budžet T041; mapper ne odlučuje o budžetu i ne menja plafon F3.4.
- **Razlog:** Uloge i poreklo su oznake nad postojećim mapiranjem (PRD F15.1: "ne dodatni šabloni"), pa se računaju iz razlike između šablonskog dana i konačnog `MappedDay` bez menjanja T015 koda i bez ponovnog implementiranja pravila.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/week/SlotMapper.kt`, `android/engine/src/test/kotlin/dev/trening/engine/week/SlotMapperTest.kt` (T029).

## D154-data: oblast profila, opreme, wizarda, `rule_config` i audita (T030)

- **Kontekst:** T030 puni DB §3.1 i §3.10 (`app_meta`, `training_profile`, `equipment_item`, `user_restriction`, `tolerated_reference`, `wizard_draft`, `body_metric`, `rule_config`, `state_transition`, `audit_log`) nad skeletom iz D116. DB ne kaže ko konvertuje enum-e koje dele tabele iz više tiketa (`ChangeSource`, `DataSource`, `BodyRegion`, `Goal`), a Room odbija dva konvertera za isti tip. Ticket kaže da audit `metadata` ne sme da drži zdravstvene vrednosti (u DB-u je kolona `details_json`).
- **Odluka:**
  - **Zajednički enum-i** (`Goal`, `ChangeSource`, `DataSource`, `BodyRegion`) i `ReasonCode` se konvertuju samo u `CommonConverters`, a njihovi kodeci su u `CommonCodecs` (isti fajl). Tiketi T031–T033 ih ne dodaju u svoje holdere nego koriste `CommonCodecs.<ime>.codes` u svojim `*Constraints`. Enum-i samo oblasti T030 (`ThyroidStatus`, `EquipmentKind`, `RestrictionKind`, `ToleratedSource`, `WizardStep`, `AuditEntity`, `CommandStatus`) su u `ProfileConverters` / `ProfileCodecs`.
  - `reason_code` je u entitetima `ReasonCode?` (app odbija nepoznat kod, DB §2.3), a trigger je otvoren (`GLOB '[a-z]*'` i bez znakova van `a-z0-9_`, `ConstraintSql.badCode`); isto za `audit_log.event`. `ConstraintSql` dobija `notBool`, `badLength`, `badCode` (samo dodavanje).
  - `wizard_step` provera čita kodove iz `WizardStep` (D103): `confirm` se odbija, `tolerated` i `backup` prolaze.
  - Pored svih `check:` iz DB-a dodate su: `imm_rule_config` (red je adresiran sadržajem, "ne briše se", DB §3.1 i §7.1: `UPDATE` i `DELETE` zabranjeni); `chk_tolerated_reference_superseded` (`current_marker IS NULL` ⇔ `superseded_at` upisan, DB §1.6); `chk_user_restriction_hang_target` (`forbid_hang` nema `target_code`); `chk_audit_log_details_json_length` (najviše 2000 znakova, audit nije mesto za tekst); neprazan `completion_key`, `idempotency_key`, `command`, `exercise_code`, `variant_code`.
  - Audit `details_json` se pravi samo kroz `AuditDetails` (`mapper/AuditDetails.kt`): id-jevi (ključ se završava sa `_id` / `_ids`) i kratki kodovi koji počinju slovom, pa čist broj (ocena bola, masa, ponavljanja) i slobodan tekst ne prolaze. Isti ulaz daje isti tekst (ključevi po abecedi).
  - `ProfileDao` je apstraktna klasa (ne interfejs) da bi `replaceToleratedReference` (stari red `current_marker = NULL` + `superseded_at`, pa nov red) i `ensureRuleConfig` (`INSERT … IGNORE` pa čitanje po hash-u) bili `@Transaction`. `AuditDao` ostaje interfejs: `insertStateTransitionIfAbsent` vraća -1 kad idempotency ključ već postoji, a komanda pre toga čita `stateTransitionByKey` (D102).
  - Optimistic concurrency za `training_profile` i `wizard_draft` (DB §1.9) su dve metode: `bump…Version(expected, updatedAt)` (0 redova = `stale`) pa `update…` sa entitetom čija je `version` = očekivana + 1, u jednoj transakciji pozivaoca.
  - Mapperi (`db/mapper/`): `TrainingProfile` (raspored `Schedule`, pragovi `RuleOverrides`, `ZoneId`) ↔ `TrainingProfileEntity` (raspored prolazi `validateSchedule`, uz `elbowMode`), `UserRestrictionEntity` ↔ `Restriction` (`target_code` je vežba za `forbid_exercise` i `limit_*`, porodica za `forbid_family`, obrazac za `forbid_pattern`; `reason` se ne čuva), `ToleratedReferenceEntity` ↔ `ToleratedVolume` (varijanta i izvor ostaju u redu), `ruleConfigEntity(overrides, createdAt)` (hash = SHA-256 kanonskog `effective_json`).
  - `RuleConfigEntity` zadržava Kotlin default-e za `engineVersion`, `ruleConfigVersion`, `overridesJson`, `effectiveJson` samo da testovi drugih oblasti mogu da naprave bilo koji red; pravi redove pravi `ruleConfigEntity`.
  - JSON provere (`json_valid`) se ne izvršavaju u Robolectric-u (D117): `ProfileConstraintsTest` proverava njihov SQL i listu svih sedam JSON kolona, a izvršavanje ostaje za instrumentovani test u T043.
- **Razlog:** Jedan konverter po tipu sprečava Room grešku pri spajanju tiketa; sve provere iz DB-a su proverljive bez uređaja osim JSON-a; audit bez zdravstvenih vrednosti je tipski garantovan, ne samo dokumentovan.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/db/{entity/ProfileEntities.kt,entity/AuditEntities.kt,converter/CommonConverters.kt,converter/ProfileConverters.kt,constraint/ProfileConstraints.kt,constraint/ConstraintSql.kt,dao/ProfileDao.kt,dao/AuditDao.kt,mapper/*}`, testovi `db/{ProfileAreaDaoTest,ProfileConstraintsTest}.kt`, `db/mapper/*Test.kt`, `TreningDatabaseTest.kt` (lista triggera bez JSON provera).

## D155-data: oblast povrede, oporavka i specijalizacije: kolone, provere, DAO i mapperi (T033)

- **Kontekst:** DB §3.7–3.9 definiše sedam tabela (`injury_state`, `phase_decision`, `pain_log`, `safety_event`, `recovery_phase`, `specialization_target`, `accessory_progress`). DB.md ne kaže sve (npr. `proposed_at`/`decided_at` bez "Null", čime se `phase_decision.status` povezuje sa markerima, kako engine `reps` ide u opseg ponavljanja), a tipovi koje koristi više oblasti (`ChangeSource`, `DecisionStatus`, `RetestReadiness`) moraju imati tačno jedan konverter (D116, D154).
- **Odluka:**
  - **Kolone/tipovi:** sve kolone iz DB §3.7–3.9 su u entitetima, enum-i su tipovi iz `:engine` (`InjuryCodecs` daje kodeke, `chk_*` triggeri čitaju kodove iz njih). Izuzeci su `phase_decision.from_phase`/`to_phase` (`String`: L0–L4 ili P0–P4 po `phase_kind`, a jedna kolona ne može biti dva enum-a), `*_json` (sirov `String`, tipizovan kroz mapper), `exercise_code` (`String`, katalog sme da se promeni bez rušenja čitanja). `proposed_at` je NOT NULL, `decided_at`/`decided_by` su NULL dok je odluka `proposed`.
  - **Markeri su usklađeni sa statusom (DB §1.6)** i podrazumevana vrednost u Kotlin entitetu se izvodi iz statusa: `injury_state.active_marker = 1` ⇔ status nije `resolved`; `phase_decision`/`recovery_phase`/`accessory_progress.open_marker = 1` ⇔ status `proposed`; `specialization_target.active_marker = 1` ⇔ `deactivated_at` je NULL. Potvrda/odbijanje u istom `update` skida marker.
  - **Dodatne provere preko DB teksta:** `pain_log.location` je `spolja`/`unutra` za lakat a `opste` za ostale regije; `phase_decision` `from_phase` je NULL samo za `pocetna`; `activation`/`immediate_regression` sa `decided_by = safety` moraju biti `confirmed` (DB §3.7 "odmah confirmed"); `confirmed` traži `decided_at`; `injury_state` `resolved` traži `resolved_on`/`resolved_at`; `recovery_phase` `status = merged` ⇔ `merged_into_id` (i nikad sam u sebe), `planned_end >= planned_start`; `safety_event.symptoms_json` je neprazan JSON niz kodova `safety_symptom` (CASE izraz sa `json_each`, kao ostale JSON provere nije proverljiv u Robolectric-u, D117; sintaksa proverena na običnom SQLite-u). `safety_event` nema nijednu kolonu za zaobilaženje (test).
  - **DAO (`InjuryDao`, samo dodato na kraj):** aktivna povreda po regiji; otvorene odluke (po epizodi i po vrsti); potvrđene odluke i poslednja potvrđena po vrsti (za keš `current_*_phase`); bol po datumu, prozoru, epizodi i sesiji; **idempotentan upis bola** `upsertPainLogByKey` (`INSERT ... ON CONFLICT(prirodni ključ) DO UPDATE`: čuva `id` i `logged_at` (D45), pomera `updated_at`); nerešeni sigurnosni događaji; faze ciklusa, važeće (`scheduled`/`active`), otvoren predlog i **guard preklapanja `overlappingRecoveryPhasePairs`** (tačan SQL iz DB §5.7, 0 posle spajanja); aktivni prioriteti, istorija po grupi i `deactivateSpecializationTarget` (promena prioriteta = deaktivacija + nov red u istoj transakciji pozivaoca); otvoreni predlozi dodatnih vežbi, važeća preskripcija po datumu (`currentAccessory`, `currentAccessories`) i istorija revizija. Kompoziciju u transakcije (aktivacija povrede DB §5.5, spajanje DB §5.7) radi `tx/` (T034 i kasnije), ne DAO.
  - **Konverteri:** `InjuryConverters` ima kodeke samo za tipove oblasti plus `DecisionStatus`, `RetestReadiness`, `MuscleGroup`, `SpecPriority`... `BodyRegion`, `ChangeSource` i `ReasonCode` su već u `CommonConverters` (T030, D154), pa `InjuryCodecs` samo upućuje na `CommonCodecs`. **`DecisionStatus` i `RetestReadiness` koriste i T031 tabele:** ko se drugi rebasuje briše svoj duplikat iz `MacrocycleConverters` (Room odbija dva konvertera za isti tip) i ostavlja ovaj ili obrnuto, svejedno čiji ostane, bitno je da bude jedan.
  - **Mapperi (`db/mapper/InjuryMapper.kt`, `SpecializationMapper.kt`):** `PhaseEvidence` (JSON `{painLogIds, worst, windowStart, trainings, completeness, reason}`), `PhaseProposal` ↔ `PhaseDecisionEntity` (`toDecisionEntity` / `toProposal`), potvrđena odluka → `PhaseHistoryEntry`, `InjuryStateEntity.toElbowPhases()` (nepotvrđeno je L0/P0, PRD D5), `PainLogEntity` ↔ engine `PainLogEntry` (`side` je engine `arm`, `location` je engine `side`; `planDayId` daje pozivalac iz sesije; nepoznat kod vežbe postaje `null`), `SafetySymptoms` (encode odbija prazno), `SpecializationTarget` ↔ entitet, `AccessoryProgress` ↔ entitet preko `AccessoryEntityContext` (engine `reps` je gornja granica opsega `rep_max`; `rep_min`, RIR, izlaganja, razlog i metapodaci su u kontekstu), `changedDimensions`/`isSingleDimensionJump` (DB §3.9: skok menja najviše jednu dimenziju, provera aplikacije i engine-a, ne trigger). `RecoveryPhaseEntity` još nema engine model (T040), pa nema mapper; `constraints_json`/`reasons_json` ostaju sirov JSON.
  - **Testovi:** `InjuryAreaTest` (27: kolone/NOT NULL/default, `unique` ključevi, trigeri, markeri, DAO, guard preklapanja, RESTRICT/SET NULL), `InjuryMapperTest` (10, round-trip kroz bazu), `InjuryTestFixtures` (jedino mesto koje pravi tuđe roditeljske redove `rule_config`/`cycle`/`plan_version`, pa promena tuđeg entiteta menja samo taj fajl). Testovi ne prave `session`/`readiness_log` red (FK ka njima je SET NULL i pokriva ga T032).
- **Razlog:** Jedan izvor kodova za enum-e i triggere sprečava razilaženje; markeri izvedeni iz statusa sprečavaju najčešću grešku (zaboravljen marker pri potvrdi); guard i upsert su u SQL-u da budu atomarni i bez trke.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/db/{entity/InjuryEntities.kt,entity/RecoveryPhaseEntity.kt,entity/SpecializationEntities.kt,converter/InjuryConverters.kt,constraint/InjuryConstraints.kt,dao/InjuryDao.kt,mapper/InjuryMapper.kt,mapper/SpecializationMapper.kt}`, `android/data/src/test/kotlin/dev/trening/data/db/{InjuryAreaTest,InjuryMapperTest,InjuryTestFixtures}.kt`.

## D156-data: makrociklus, ciklus, testovi i training max: kolone, markeri, `imm_*` i deljeni konverteri (T031)

- **Kontekst:** DB §3.2-3.4 traži sve kolone, `check:` provere, markere (§1.6), nepromenljivost (`imm_macrocycle_revision_confirmed`, `imm_test_observation_locked`) i DAO upite; ne kaže kako se `planned_cycles_json` mapira na engine, ni ko drži konvertere za tipove koje koristi više oblasti.
- **Odluka:**
  - **Enum kolone** su enum-i iz `:engine`. Konverteri enum-a samo ove oblasti su u `MacrocycleConverters`, a `MacrocycleCodecs` daje iste kodove za `chk_*` triggere (jedan izvor istine), kao `ProfileCodecs` u D154. **Deljeni tipovi** su u `CommonConverters` / `CommonCodecs` (D154): `Goal`, `ChangeSource` i `ReasonCode` su već tamo; T031 dodaje `TestCode` (koristi ga i plan, T032). `DecisionStatus` i `RetestReadiness` već konvertuje T033 (`InjuryConverters`, D155), pa ih `MacrocycleConstraints` čita iz `InjuryCodecs`; T032 koristi iste kodeke i ne dodaje konvertere.
  - **Markeri se izvode iz statusa** (`EntityMarkers`: `activeMacrocycle`, `activeCycle`, `planCycle`, `openProposal`); entiteti ih podrazumevano postavljaju, a DAO upiti za prelaz stanja primaju izračunat marker. Trigger `chk_*_marker` proverava `(marker IS 1) <> (status ...)`, plus `chk_*_active_marker` za vrednost (NULL ili 1). Pravilo `plan_marker IS NULL ⇔ discarded` je `chk_cycle_plan_marker_status`.
  - **`imm_*`:** `imm_macrocycle_revision_confirmed` i `imm_training_max_revision_confirmed` (UPDATE i DELETE kad je `OLD.status = 'confirmed'`); `imm_test_observation_locked` (UPDATE i DELETE kad je baterija `locked`) i, strože od DB teksta, `imm_test_observation_locked_new` (INSERT u zaključanu bateriju): zaključana baterija ne dobija ni nova posmatranja, ispravka ide kroz reviziju TM-a. Sa `locked` baterija se ne menja preko trigera na `test_battery` (nema `imm_test_battery_*` u DB-u); `chk_test_battery_locked_at` drži `status = 'locked' ⇔ locked_at IS NOT NULL`.
  - **`planned_cycles_json`** je serijalizovana `List<PlannedCycle>` iz `:engine` (`EngineJson`, čita se sa `EngineStorageJson`), a ne oblik `{seq, goal, devWeeks...}` iz DB tabele: bez gubitka polja (prelazne nedelje, lakat deload, `provisional`) i bez drugog formata. `CycleEntity.toPlannedCycle(revision)` vraća ta polja iz revizije.
  - **`macrocycle.horizon_weeks`** ostaje `IN (12, 26, 52)` kao u DB-u, iako `MacrocycleInput` dozvoljava svaku vrednost >= 1 (produženje, AT27). Produženi horizont se čuva u `macrocycle_revision.horizon_weeks` (check >= 1) i `planned_end_date`; ko hoće produženje kao tip makrociklusa, bira najbliži preset ili proširuje check (follow-up za T042/wizard).
  - **Dodatni opsezi** koje DB ne navodi: `factor_bp`/`conservative_factor_bp` 1-10000, `template_week_cursor >= 0`, `macrocycle_revision.horizon_weeks >= 1`, zbir prioriteta 100 i svaki 0-100.
  - **DAO:** upiti iz ticketa (aktivan makrociklus/ciklus kao `suspend` i `Flow`, važeća i otvorena revizija, baterija sa posmatranjima, važeći TM po bazi/datumu, otvoreni predlozi, DB §5.6 `CycleDao.initialObservations`) i optimistični prelazi stanja (`... WHERE id AND version`, vraćaju 0 za `stale`). `null` datumi/trenuci u `updateMacrocycleState`/`updateCycleState` znače "ne diraj" (`COALESCE`).
  - **Mapperi** (`dev.trening.data.db.mapper`): `PlannedCycle` ↔ `cycle` red i JSON, `MacrocyclePlan` → `macrocycle_revision`, `TestRecord` ↔ `test_observation` (dan testa prosleđuje pozivalac; `conditions_hash` NOT NULL, bez ključa nosi `-`), lista TM redova → `Map<TestCode, Int>`.
- **Razlog:** Jedan izvor kodova i markera sprečava razilaženje trigera i konvertera; deljeni konverteri na jednom mestu sprečavaju dvosmislen Room konverter; JSON engine modela je lossless.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/db/{entity/{MacrocycleEntities,CycleEntity,TestEntities,EntityMarkers},converter/MacrocycleConverters,constraint/MacrocycleConstraints,dao/{MacrocycleDao,CycleDao,TestDao,TestBatteryWithObservations}}.kt`, `data/db/mapper/{MacrocycleMappers,TestMappers}.kt`; testovi `MacrocycleDataTest`, `db/mapper/MacrocycleMappersTest`, `MacrocycleFixtures`, `TreningDatabaseTest` (fabrike) (T031).

## D157-app: logika tajmera u `:app` `timer/logic/`: dva sata, oporavak posle reboot-a, tokovi serije (T035)

- **Kontekst:** TECH §8.2 traži port `clock.ts`/`rest.ts`/`timer-store.ts` sa `now` kao parametrom, monotoni sat i oporavak preko `startWall`. TS je koristio jedan zidni sat i `sessionStorage`.
- **Odluka:**
  - `TimerClock` ima oba sata: `startElapsed` (monotoni) i `startWall`, a pauza `pausedAtElapsed`/`pausedAtWall`. Upiti (`clockState`, `upcomingCues`) primaju samo `nowElapsed: Long`; promene (start, pauza, nastavak, preskoči) primaju `Moment(elapsedMs, wallMs)`. Signali (`Cue.atElapsed`) su u monotonom satu. "Preskoči" skraćuje trajanje na proteklo, "+15 s" produžava samo odbrojavanje.
  - Reboot se prepoznaje u `elapsedWasReset`: monotoni sat pao ispod starta, ili zidni odmakao više od monotonog za > 10 s (`REBOOT_TOLERANCE_MS`). Tada `restoreClock` pomera sat na novu osu iz zidnog sata (`startElapsed = nowElapsed - (nowWall - startWall)`, pauza iz `pausedAtWall`). Zidni sat pomeren unazad bez reboot-a se ignoriše; pomeren unapred > 10 s daje lažni reboot (greška ograničena na pomeraj). Nije dodat `boot id`: logika ostaje bez Android zavisnosti.
  - `RestBlock`/`RestItem` koriste engine enume (`BlockKind`, `RestKind`) i `BlockMeta` (JSON, ključevi `groups`, `restExtraSec`, `restMaxSec`, `groupRestSec`, `holds`, `hold`, `rotate`, `circuit`). Tekstovi izdržaja i EMOM napretka ostaju srpski kao u TS-u.
  - `ActiveTimer` (`RestTimerState`, `EmomTimerState`) je `@Serializable` (JSON za DataStore); ID-ovi dana/bloka/stavke su `Long`. `ActiveTimerCodec.restore` dekodira, vraća vreme i odbacuje zastarele (pauza istekla > 10 min, stoperica > 1 h, pauziran > 1 h, EMOM završen > 10 min; zastarelost ne računa trajanje pauze, za razliku od TS-a).
  - Tokovi: `onSetChecked` (afterSet → pauza/izdržaj, inače tajmer ostaje) i `onSetEdited` (uvek isti tajmer, F22). `startEmom` gradi intervale iz bloka. Beep test u `BeepTest` (Z 60, S 30, P 45 s, sat bez kraja, `result` = poslednji završeni nivo).
- **Razlog:** TECH §8.2/§8.3, D70, PRD F6.1–F6.3, F22; deterministički testovi bez sata.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/timer/logic/{TimerClock,Rest,BeepTest,ActiveTimer,TimerFlow}.kt`, testovi u `android/app/src/test/kotlin/dev/trening/app/timer/logic/`.

## D158-data: plan i sesija: kolone, provere, nepromenljivost snapshot-a, DAO i mapperi (T032)

- **Kontekst:** DB 3.5-3.6 (`plan_version` ... `rehab_log`) su bili skelet. Treba kompletna oblast: kolone, `chk_*`/`imm_*`, upiti, mapiranje engine tipova i testovi.
- **Odluka:**
  - **Entiteti i konverteri:** sve kolone iz DB, enum-i iz `:engine` (`PlanConverters`/`PlanCodecs` za tipove ove oblasti). `DecisionStatus`, `ElbowPhase`, `DipsPhase` su u `InjuryConverters` (T033), `ChangeSource`, `DataSource`, `ReasonCode`, `TestCode` u `CommonConverters`; `PlanConstraints` čita kodove iz tih kodeka. JSON kolone su sirov `String`; tipizovan pristup daje `db/mapper/PlanJson` (piše strogi `EngineJson`, čita blagi `EngineStorageJson`, D121). Procenti su `*_bp` (`Basis`), masa gramima.
  - **Provere:** svaki `check:` iz DB je `chk_<tabela>_<kolona>` trigger; dodatno `chk_plan_version_marker` (`open_marker = 1` ⇔ `proposed`), `chk_plan_day_marker_layer`, `chk_plan_item_cancel_layer`, `chk_session_plan_day_layer`, `chk_set_log_session_layer` i `chk_set_log_session_match` (stavka je iz snapshot-a upisane sesije). `plan_version.scope` je ograničen na `week/cycle/macrocycle` (DB 3.5).
  - **Nepromenljivost:** `imm_plan_version_confirmed` (samo `pruned_at`), `imm_plan_day_plan_layer` (samo `current_marker`, `superseded_*`), `imm_plan_{day,block,item}_session_started` (sesija `in_progress`/`completed`/`partial`/`skipped`: samo `cancelled_from_set` i `cancel_reason_code` na stavki). Prošireno iznad DB: i `DELETE` započetog snapshot-a je zabranjen (`*_session_started_delete`), jer se samo neodrađen snapshot regeneriše (DB 7.1). Liste kolona u `PlanConstraints` poredi `PlanSchemaTest` sa stvarnom šemom.
  - **Mapperi (`db/mapper/PlanMappers.kt`, `PlanJson.kt`):** `Generated{Item,Block,Day,Week}` <-> entiteti; v2 atributi stavke čuvaju se kao u D138, a podrazumevane vrednosti (`std`, `main`, `false`) vraćaju se kao `null`, pa legacy dan ide kroz bazu nepromenjen. `Modification` -> `provenance_json` (lista `ProvenanceEntry` sa ključem `reasonCode`, procenat u bp, lossless) i -> `plan_adjustment` (najuži opseg: serija, stavka, blok, inače opseg izmene; doza u `DoseJson`). Razvrstavanje izmena: `ItemRef.date` = dan, `blockIndex` = `plan_block.position`, `itemIndex` = `plan_item.position` u bloku; izmene bez datuma ne idu u dan.
  - **Uloga dana:** `plan_day.day_role` je obavezan, a `GeneratedDay` ga nema; mapper uzima ulogu iz slot mappera (T029) ili `fallbackDayRole` (`test`/`rest` po tipu dana, inače `strength_control`).
  - **DAO:** `PlanDao` (`currentPlanDay` po ciklusu i po datumu, nedelja ciklusa, dani nedelje, relacije dan -> blok -> stavka, koraci 4-6 potvrde iz DB 5.4, retencija, `insertDayTree` / `insertGeneratedPlan` za plan i snapshot sloj); `SessionDao` (sesija po datumu, snapshot sesije, upsert serije kao DB 5.3, izmene po sesiji/reviziji/danu, upsert check-in-a i rehaba po prirodnom ključu). Guard-ovi komandi (opseg `set_index`, zatvorena sesija, `effective_from`, audit) ostaju u T034.
- **Razlog:** Baza sama čuva invarijante D91 (set_log samo na session sloj, nepromenljiv započet snapshot), a engine tipovi se mapiraju na jednom mestu.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/db/{entity/PlanEntities.kt,entity/SessionEntities.kt,converter/PlanConverters.kt,constraint/PlanConstraints.kt,dao/PlanDao.kt,dao/SessionDao.kt,relation/PlanRelations.kt,mapper/{Basis,PlanJson,PlanMappers}.kt}`, testovi `Plan*Test`, `SessionDaoTest`, `PlanFixtures`, `ParityPlans` (T032).

## D159-security: kapija zaključavanja, `SessionManager` i životni ciklus sesije (T034)

- **Kontekst:** TECH §6.2 daje tok, a tiket traži `SessionManager`, pozajmice, auto-lock, odlaganje za trening i obradu svake `DbOpenFailure`. Nejasno: šta znači "acquire() odlaže zaključavanje", kako `KljucNevazi` bez sesije, kako `ViewModel`-i umiru pri zaključavanju, kako "Imam backup" stiže do restore-a, kako test emulatora bez zaključavanja ekrana.
- **Odluka:**
  - **Stanja** (`lock/LockState.kt`): `NoScreenLock`, `FirstStart(failure)`, `Locked(failure, failures)`, `Recovery(failure)`, `SchemaMismatch`, `Unlocked(session, restoreHandoff)`. Nijedno osim `Unlocked` ne nosi podatke; `LockGate` komponuje navigaciju tek u `Unlocked` (AT31). Početno stanje: bez zaključavanja ekrana `NoScreenLock` (ključ se ne pravi), inače `Locked` ako postoji `db_key.bin` ili fajl baze, inače `FirstStart`. `refresh()` na `ON_RESUME` i dugme "Proveri ponovo".
  - **Greške** (`LockPolicy.afterFailure`, kompletan `when` bez `else`, D140): `KeyInvalidated`, `KeyFileMissing`, `KeyFileCorrupt`, `WrongKey`, `DatabaseCorrupt` (`needsRecovery`) → `Recovery`; `NotAuthenticated`, `KeystoreUnavailable`, `KeyFileReadFailed` → "pokušaj ponovo", posle 3 uzastopna neuspeha ekran nudi dugme `KljucNevazi` (korisnik bira, nema automatskog skoka); `KeyFileWriteFailed` → poruka o slobodnom prostoru i ponovo; `SchemaMismatch` → ekran "ažuriraj aplikaciju", nikad "Počni od nule". Test proverava da je `needsRecovery == (stanje je Recovery)` za svaki podtip.
  - **`KljucNevazi` bez sesije:** baza ne može da se otvori, pa se ekran ne može naći u NavHost-u (traži `SessionContainer`). `LockGate` za `Recovery` prikazuje placeholder `PlaceholderScreen("KljucNevazi")` sa "Nazad" na lock ekran; T070 menja taj poziv u `LockGate` svojim ekranom bez sesije. Ruta `KljucNevazi` u grafu ostaje placeholder.
  - **Ručni backup na ekranu šeme:** backup traži otvorenu bazu, a ovde nije otvorena, pa `LockGate(onManualBackup)` je `null` (dugme skriveno) dok T053/T061 ne daju izvoz bez sesije. Tekst ekrana kaže da podaci nisu oštećeni i da se ništa ne briše.
  - **Auto-lock:** `AutoLockObserver` (`ProcessLifecycleOwner`, registrovan u `TreningApp.onCreate`) zove `onProcessStopped()` (pamti monotoni sat, `ElapsedTime`, odvojen od `AppClock`) i `onProcessStarted()`. Odmah = svaki povratak; ostalo kad je odsustvo **duže** od opcije; negativno odsustvo zaključava; uklonjeno zaključavanje ekrana zaključava. Opcija se čita iz `AppPreferences.lockTimeout` (skuplja se u `SessionManager`, pa promena važi pri sledećem povratku).
  - **Trening:** `setLockDeferral(LockDeferral)` (T062/T044) odlaže auto-lock najviše 3 h od odlaska u pozadinu; `onDeferralEnded()` zaključava odmah ako je app u pozadini i vreme je isteklo. Nema tajmera u pozadini: baza ostaje otvorena do povratka ili kraja treninga.
  - **Zaključavanje:** `lock()` odmah postavlja stanje, briše ViewModel-e sesije (pre baze, da upiti stanu), obaveštava `LockListener`-e (`LockReason`), a bazu zatvara u pozadini. **Tumačenje "acquire() odlaže zaključavanje":** ekran je zaključan odmah (bezbednost); odlaže se samo zatvaranje baze dok postoji pozajmica (`acquire()`/`release()`, `withSession {}`), najviše 60 s; posle toga se posao otkazuje (`SessionLease.cancelled`, `CancellationException` u `withSession`) i baza zatvara. `acquire()` posle zaključavanja vraća `null`.
  - **`SessionContainer` je `ViewModelStoreOwner`:** `LockGate` ga postavlja kao `LocalViewModelStoreOwner` ispod kapije, pa svi ViewModel-i i `NavController` žive koliko sesija (preživljavaju rotaciju) i brišu se zaključavanjem. DAO-i koji danas postoje su izloženi kao polja (profile, macrocycle, cycle, test, plan, session, injury, audit, backup); `SessionContainer()` bez baze ostaje za UI testove (pristup DAO-u baca `IllegalStateException`). T043 proverava potpunost, repozitorijumi dolaze sa tiketima oblasti.
  - **"Imam backup":** isto pravljenje ključa i prazna baza, pa `Unlocked.restoreHandoff`; `LockGate` daje `GateSession.startRoute = Restore`, a `AppShell(startRoute, onConsumeStartRoute)` ga otvara jednom (rotacija ga ne ponavlja). Ruta `Restore` je placeholder do T061.
  - **Šeme testova:** `SessionOpener` / `CipherAuthenticator` / `ScreenLockCheck` / `ElapsedTime` su interfejsi, pa se `SessionManager` proverava bez Keystore-a (JVM, Robolectric). Produkcija: `KeystoreSessionOpener` (`KeyManager` + `DatabaseOpener`), `BiometricAuthenticator` (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL`, `CryptoObject`, log samo kod greške). `TreningApp.overrideContainer` je jedini hook za testove. Emulator `Pixel_9_Pro_XL` nema zaključavanje ekrana (D127) i agent ga ne menja: instrumentovano su provereni AT31 (pravi `ProcessLifecycleOwner` + lažna sesija) i ekran bez zaključavanja; pravi tok sa `BiometricPrompt`-om je test `RealFirstStartInstrumentedTest` koji se na uređaju bez PIN-a preskače (nije izvršen).
  - **Build:** `:app` dobija `implementation(libs.room.runtime)` (postojeći unos kataloga), jer `SessionContainer` koristi `TreningDatabase` (nasleđuje `RoomDatabase`).
- **Razlog:** Ekran zaključan odmah, a pozadinski posao ne gubi bazu pod nogama; nijedan podatak se ne komponuje pre otključavanja; prolazna greška nikad ne nudi brisanje.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/lock/**`, `di/{AppContainer,SessionContainer}.kt`, `TreningApp.kt`, `MainActivity.kt`, `nav/AppShell.kt`, `res/values/strings_lock.xml`, `app/build.gradle.kts`, testovi `lock/{LockPolicyTest,SessionManagerTest,LockGateTest,LockTestSupport}`, instrumentovani `lock/{LockFlowTest,LockAndroidTestSupport}`, `MainActivityTest` (T034).

## D160-ui: tekstovi formata, razlozi i datumi u `:app` `format/` (T036)

- **Kontekst:** T036 pretvara izlaz engine-a (notacija, formule, `ReasonCode` + argumenti, `NextAction`, `PhaseProposal`) u srpski tekst. TECH §9.6 traži `java.time` formatere sa `sr-Latn-RS`, tekstovi razloga treba da postoje za svaki kod (i za one koje dodaju kasniji tiketi), a TS `PhaseProposal.reason` je u Kotlinu izbačen (D143).
- **Odluka:**
  - **Tekst je u Kotlinu, ne u `strings.xml`:** `format/` je čist JVM kod (testira se bez Robolectric-a). `ReasonTexts.kt` je iscrpan `when` nad `ReasonCode`, pa nov kod bez teksta ne kompajlira `:app`; tiket koji dodaje kod dodaje i tekst na kraj odgovarajuće grupe (README §5). `ReasonText.of(code, args)`, `of(Modification)`, `of(HorizonWarning)`. Tekst nikad ne ispisuje "null" kad argumenta nema (stariji zapisi). Test `ReasonTextTest` prolazi sve kodove: svaki ima tekst, svaki argument koji tekst čita ima primer, argumenti menjaju tekst, a svi ključevi koje engine zaista upisuje (SlotMapper nad svim šablonima i rasporedima, `resolveTests`) moraju biti medju onima koje tekst čita.
  - **Argumenti po kodu** (ključevi `Modification.args`): `slot_omitted` (`title`, `weekday`, `cause` = `schedule`/`elbow_slot3`), `slot_deheavy` (`from`, `kind`), `slot_emom_only` (`from`, `intervalSec`), `slot_heavy_cap` (`kind`, `capPct`), `safety_stop`/`local_pain` (`region` = `BodyRegion.code`), `tm_*`/`retest_submax`/`tm_deferred`/`injury_forbidden_family` (`test` = `TestCode.code`), `readiness_yellow_*` (`sets`), `macrocycle_extend`/`macrocycle_fewer_cycles` (`horizonWeeks`, `extensionWeeks`, `fittingCycles`, `requiredWeeks`, iz `HorizonWarning`). Ostali kodovi nemaju argumente; ko ih doda, dopisuje ključ u `reasonSpec` (spisak ključeva je deo `ReasonSpec`).
  - **`resolveNextAction`:** `NextActionText.of(NextAction)` daje `ActionText(title, detail, cta)` (dugme uvek ima tekst), `RETEST_OR_EVALUATION` se deli po `args["mode"]`; `NextActionText.banner(kind)` za baner.
  - **Formula i TM (F4.4):** `Formula.lines(block, item, trainingMax = true)` i `formulaText(..., trainingMax)` pišu `⌈60% × TM Z 45⌉ = 27`; nikad "% stvarnog maksimuma". Engine ne nosi oznaku da je `baseValue` TM, pa je poziva ekran (T052/T054, zna iz plana da su baze TM). `Formula.TRAINING_MAX_NOTE` je objašnjenje za ekran.
  - **Datumi:** `DateFormat` ima tabele naziva dana i meseci (sr-Latn CLDR), ne `DateTimeFormatter`: JDK (testovi) i ICU (telefon) se razlikuju u skraćenicama, a "pon 16. nov" mora biti isto svuda. Odstupanje od TECH §9.6; stilovi `LONG/MEDIUM/SHORT/DAY_MONTH/WEEKDAY`, `range`.
  - **Obrazloženje predloga faze:** `PhaseProposalText.reason(proposal, today)` gradi isti tekst kao TS `reason`; `today` je ulaz jer predlog nosi samo `windowStart`. Dodato i `phaseName("L2")` = "L2 (Volumen)".
  - **Oznake lakta:** `PainMoment.TOKOM` je "Tokom treninga" (TS je imao "Posle treninga" jer se obrazac popunjava posle treninga; v2 ima poseban `POSLE`, pa bi oznake bile iste). Forma bola (`PainForm`, `PainCell`) i `History`, `SettingsFormat` su portovani sa Kotlin tipovima (`ParsedInt` umesto `NaN`).
  - **`setSquareLabel`** ostaje u `:engine` (T025): premeštanje bi menjalo engine testove bez dobiti; `format/` ga ne duplira.
  - Nazivi Android unit testova ne smeju da sadrže `:` ni `.` (D8 odbija ime metode), pa su u backtick imenima razdvojeni crticom.
- **Razlog:** Jedan iscrpan `when` je najjača garancija da svaki razlog ima tekst; čist JVM kod drži testove brzim; tabele naziva izbegavaju razlike u lokalnim podacima.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/format/*`, `android/app/src/test/kotlin/dev/trening/app/format/*` (T036).
## D161-engine: zavrsni validator cuva polaznu dozu i ceo blok (T039)

- **Kontekst:** T038 daje gotove `SafetyConstraints` sa faznim plafonima, zabranama, faktorom pauze i najvecim brojem dana za vucu. Posle vise prolaza isti faktor volumena ili pauze ne sme ponovo da se primeni na vec smanjenu dozu; skracena sema mora da sacuva oblik i meta podatke.
- **Odluka:** `validatePlan` koristi ulazni nacrt kao referencu za faktore serija i pauze u sva tri prolaza, a po dimenziji uzima najstrozi plafon. Procent i ponavljanja se beleze kao odvojene `Modification` promene. Piramide i lestvice se grade iz manjeg vrha, EMOM runde i formule u `meta` se skracuju uz blok, a dodatni dani vuce preko `maxPullDays` se uklanjaju redom iz nacrta. Ako je clan kompleksa zabranjen ili pada na nulu, ceo kompleks se izostavlja: nema odobrene zamene u ovom koraku; T058 ostaje vlasnik lakat zamena. Prazni tekst/test i ABS/HIIT placeholder blokovi ostaju informativni blokovi. Ako se blok i dalje menja u trecem prolazu, izostavlja se uz `assessment_required` i `validator_no_safe_solution`.
- **Razlog:** Ovim se izbegava povecanje doze, duplo mnozenje faznih faktora i nevalidna struktura slozenog bloka bez izmisljenih zamena.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/validation/{ValidatePlan,Rounding,SafetyPass}.kt`, test `validation/ValidatePlanTest.kt`, `EngineFacadeTest.kt` (T039).

## D162-engine: oporavak iz stvarne tolerisane nedelje i strozi spoj faza (T040)

- **Kontekst:** T027 vec ubacuje lakat deload posle tri razvojne nedelje i ne dodaje duplikat uz zavrsni deload; T040 treba da oblikuje dozu i spoji ogranicenja te nedelje. PRD F18.1 zabranjuje da ekstreman neizveden plan bude osnova za 30-50% smanjenje, a DB 5.7 trazi jedan najstrozi plafon po dimenziji.
- **Odluka:** `recovery/shapeRecoveryWeek` bira poslednju raniju nedelju eksplicitno oznacenu kao zavrsena, reprezentativna i tolerisana, pa po vezbi i jedinici (ponavljanja ili sekunde) racuna budzet. Bez takvog oslonca nema nacrta za objavu (`NEEDS_TOLERATED_WEEK`); pri hard stop-u ili nesigurnom taperu vraca `POSTPONED`. Planirani deload cilja 40% manji volumen (sredina konfigurisanog raspona 30-50%), reaktivni/povredni 50%, taper 20%; celobrojno zaokruzivanje i strozi bezbednosni plafon mogu spustiti dozu jos vise, nikad je ne povecavaju. Blokovi sa penalty/myo/top-backoff/agresivnom piramidom/lestvicom se izostavljaju, HIIT i u taperu; RIR je najmanje 2, pauze i EMOM interval ne postaju kraci od stvarno izvedenog oslonca. Sema i poznati metapodaci se skracuju zajedno; sve promene imaju `Modification` u koraku 7.
- **Odluka:** `mergeRecoveryPhases` daje jednu fazu za preklop sa minimumom plafona i maksimumom donjih granica, bez mnozenja faktora. Dve odvojene faze koje obe dodiruju jednu kalendarsku nedelju daju konzervativni spoj za oblikovanje te nedelje, iako DB zadrzava dve zasebne faze. Za lakat deload vazi minimum stvarnih L/P plafona, tolerisane doze i L1 plafona; izlazna stvarna L/P faza se ne menja. `TemplateCursor` zamrzava indeks u dodatnom/reaktivnom deloadu i pauzi, a pri povratku bira prethodnu tolerisanu ili modifikovanu sledecu nedelju bez nadoknade. Raspored dodatnih nedelja ostaje u T027, a T047/T076 odlucuju o pokretanju reaktivnog deloada; T074 poziva ovaj korak pre validatora. DB transakcija spajanja i plan verzija ostaju posao app/data integracije.
- **Razlog:** Stvarna tolerancija je merilo oporavka, a ne prvobitna aspiracija plana; granice razlicitih izvora moraju biti monotone i auditable bez duplog rasterecenja ili podizanja L0 na L1.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/recovery/*`, test `recovery/RecoveryTest.kt` (T040).

## D163-engine: odvojene dimenzije budzeta i konzervativna progresija (T041)

- **Kontekst:** F15.2 trazi zbir po danu i nedelji, ali ne daje pretvaranje izometrije, tegova i vremena u ponavljanja; D97 ne cuva istoriju budzeta u bazi. T074 tek poziva korak 8 pipeline-a.
- **Odluka:** `countBudget` racuna odvojene serije, ponavljanja, izometrijske sekunde, rad, pauzu, intenzivne serije, RIR, opterecenje i varijante po vezbi i obrascu, kao i grubu procenu direktnih/indirektnih zahtevnih serija iz T026 tagova. Samo stavke sa unetom dozom ulaze u zbir; tekstualni rehab i prazni ABS/HIIT blokovi ne dobijaju izmisljenu dozu. `limitBudget` koristi stvarno tolerisanu prethodnu nedelju kao granicu, racuna plafon po danu i nedelji, ogranicava rast po vezbi u lakat rezimu na 15%, vraca vise istovremenih dimenzija napretka na tolerisane vrednosti i ne nadoknadjuje propustenu nedelju. Bez pouzdane baze dozvoljava najvise pet ponavljanja ili 30 sekundi po vezbi i ne dodaje teg/varijantu. Pauza se ne skracuje ispod stvarno tolerisane. `Modification` nosi `budget_cap`, `weekly_growth_cap` ili `progression_one_dimension`; finalni validator T039 ostaje poslednji sigurnosni korak.
- **Razlog:** Nepoznato vreme rada iz ponavljanja i neupisana rehab doza ne smeju se procenjivati kao izmereni podaci. Strozi plafon je bezbedniji od automatske nadoknade ili napretka u vise dimenzija.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/week/Budget.kt`, `android/engine/src/test/kotlin/dev/trening/engine/week/BudgetTest.kt` (T041).

## D164-engine: preporuka sledeceg ciklusa sa proverom bezbednog stimulansa (T042)

- **Kontekst:** T009 ugovor nema tolerisanu dozu, stvarne nedelje, trend, pouzdanost ni cilj za datum, a F14.3 trazi da oni uticu na izbor. T027 vec daje `Priorities`, `CycleDurations` i `TemplateMeta`.
- **Odluka:** `NextCycleInput` dobija opciona polja sa podrazumevanim vrednostima. Ako je prosledjena lista zavrsenih nedelja, deficit broji samo stvarno zavrsene `trening` nedelje; inace koristi vec agregiranu mapu. Kandidat mora imati dovoljno upper/noge termina, izvodljiv osnovni vucni i potisni stimulans sa raspolozivom opremom, dozvolu L/P faza i u lakat rezimu bar jednu pozitivnu dimenziju tolerisane doze po relevantnom pokretu. Nedostatak sigurnog kandidata daje 2 nedelje `bridge` bez maksimalnog testa. Datum kandidata sadrzi razvoj, lakat deload, prelaz i retest, bez skracivanja oporavka; prekoracenje ciljnog datuma je izvodljiv predlog sa `macrocycle_extend`, a ne bezbednosna zabrana. Rang prvo bira kandidate koji staju, zatim deficit uz oznacene signale trenda/pouzdanosti/oporavka i blizinu ciljnog datuma, potom prioritet, deficit i stabilan redosled `Goal`; dobar Max sme da se ponovi. Izlaz cuva sve kandidate, dozvoljene alternative, njihove datume i odrzavanje; aplikacija prikazuje tekst iz kodova.
- **Razlog:** Bezbednost i stvarni razvoj imaju prednost nad fiksnim redosledom ciljeva, a nepotpun podatak o toleranciji u lakat rezimu ne sme otvoriti challenge. Opcionim poljima stari serijalizovani ulazi ostaju citljivi.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/periodization/{RecommendNextCycle,NextCycleModels}.kt`, testovi `periodization/RecommendNextCycleTest.kt` i `EngineFacadeTest.kt` (T042).

## D165-engine: spremnost plana posle odloženog testa

- `resolveTests` zadržava `deferred` ili `not_tested` iz tekuće baterije i na kraju izvodi `blocking` i `missing` iz dostupnih baza. Dozvoljena rezerva od 80% koristi raniji maksimum pod traženim uslovima kada su oni zadati. Zabrana obavezne baze bez odobrene zamene ostavlja plan blokiranim. Kada je P odložen ili zabranjen, izlaz označava plan bez P maksimuma, a zamena iz F2.6 traži pozitivan S trening maksimum.
- F19.2 dopušta izostavljanje stavke čija konačna doza iznosi nula. Zahtev za ponovni test sa gumom i dalje daje `bandRetest`.

## D166-engine: oba unosa bola za napredovanje L/P faze

- Android prema F7.8 i AT12 daje `NAPRED` tek kada svaki relevantan trening u posmatranom periodu ima i `tokom` i `sutradan`. L i P se procenjuju nezavisno. Jak bol iz jednog unosa i dalje daje neposredan predlog `NAZAD`. `evaluateInjury` prijavljuje konkretan trening i polje koje nedostaje.
- Ovo je namerno odstupanje od legacy vektora `samo tokom (bez sutradan)` i `samo sutradan` u `parity/elbow.json`. Vektori beleže stari predlog `NAPRED`, a Android testovi za iste ulaze očekuju blokirano napredovanje.

## D167-data: zamrznuta Room šema v1 i kopija pre migracije (T043)

- Room JSON u `android/data/schemas` je jedini izvor za `assets/schemas/1.json`. Gradle generiše asset iz istog izvoza. Redosled iz DB §7.2 je u `BackupTableOrder`; `plan_day` se pri obnovi umeće u dva sloja, a pri izvozu ima jedan ključ.
- `DatabaseOpener` pravi atomsku kopiju šifrovanog fajla pre prvog upisa migracije. Sufiks `pre-v<n>` označava izvornu verziju. Ako otvaranje zatim padne, po zatvaranju SQLCipher-a vraća se kopija. Greška ide na postojeći ekran za ažuriranje sa tačkom za ručni backup (T053). Čuva se poslednja kopija prema TECH §7.7. T053 preuzima njeno uklanjanje nakon prvog uspešnog izvoza.
- Provera kompletnosti povezuje DB §3 sa deklaracijama triggera. `safety_event.symptoms_json` odbija elemente koji nisu stringovi, a `plan_version.scope` izvodi kodove dozvoljenih vrednosti iz Kotlin enum-a.

## D168-app: životni ciklus servisa i privatnost tajmera (T044)

- `AppContainer.timerController` pokreće i završava servis. T062 povezuje te pozive sa pravim treningom i odlaganjem zaključavanja. T055 implementira `TimerSound` i `TimerVibration`, a T075 traži dozvolu za notifikacije.
- DataStore čuva oba sata i stanje tajmera, uključujući potrošeni `eventId`. Naziv iz plana se uklanja iz zapisa, a obe verzije notifikacije koriste opšte poruke. Akcije notifikacije i alarm vezani su za konkretnu instancu tajmera.

## D169-security: auto-lock meri odsustvo od zaustavljanja aktivnosti (T045)

- Potpisani release na Samsungu vratio se na „Danas” bez ponovne potvrde posle 5 min 32 s, u istom procesu. `ProcessLifecycleOwner` odlaže `ON_STOP`, pa se za vreme zaključavanja telefona taj događaj može zabeležiti tek nakon buđenja.
- `MainActivity` sada prijavljuje `onStart` i `onStop` direktno. `AutoLockObserver` beleži odlazak poslednje aktivnosti i proverava istek pri povratku prve. Promena konfiguracije zadržava sesiju. Pravilo isteka, monotoni sat i odlaganje za aktivan trening ostaju u `SessionManager`-u.
- `AutoLockInstrumentedTest` pomera lažni sat odmah posle zaustavljanja aktivnosti, bez prethodnog čekanja na odloženi `ON_STOP`.
- Ponovljena provera potpisanog APK-a na istom Samsungu je prošla. Posle 5 min 31 s u pozadini, isti proces je tražio potvrdu pre prikaza „Danas”.

## D170-engine: popunjavanje ABS i HIIT blokova (T046)

- **Kontekst:** Legacy šabloni već nose mesta i metapodatke za ABS i HIIT. Izvozni vektori pokrivaju i popunjenu specifikaciju i izračunati blok.
- **Odluka:** Paket abshiit nudi fillAbsHiit i expandAbsHiit. Prvi čuva metapodatke šablona i beleži zamene u formatu D17. Drugi koristi postojeći dispatcher i vraća poreklo zamene na stavku. Redni brojevi nedelje i ciklusa su celobrojni.
- **Razlog:** T068 i T074 mogu da popune šablon bez novog ulaza u postojeći dispatcher. Fiksna doza i lakat pravila zadržavaju paritet sa zamrznutim web engine-om.
- **Fajlovi:** android/engine/src/main/kotlin/dev/trening/engine/abshiit i testovi istog paketa.

## D171-engine: budžet rebalansa potiska (T049)

- **Kontekst:** Stari šabloni ne označavaju svaku pomoćnu incline stavku, a incline i decline imaju različit zahtev za lakat.
- **Odluka:** U starijem planu bez uloge mogu se smanjiti kontrolisani incline blokovi u cilju izgleda ili volumenskom slotu. Potisak specijalizacije koristi samo oslobođena ponavljanja i serije, uz zaseban plafon zahtevnih serija i relativnog zahteva za lakat iz kataloga. Za novi decline u lakat režimu traže se tolerisana doza i kalibrisana visina. Za subotu je potreban potvrđen prostor za oporavak, a ponedeljak služi kao rezervni termin.
- **Razlog:** Rebalans čuva glavni rad, rehabilitacione zamene i ukupan zahtev potiska. Kod kompleksa preostali članovi zadržavaju sopstvenu dozu.
- **Fajlovi:** android/engine/src/main/kotlin/dev/trening/engine/specialization i InclineRebalanceTest.

## D172-engine: dvostruka progresija pomoćnih vežbi i bočno odručenje (T050)

- **Kontekst:** PRD F20.3 i F20.4 traže kalibraciju, dvostruku progresiju i smanjenje u deload-u, a T009 `AccessoryProgress` nosi samo gornju granicu ponavljanja. Baza (DB §3.9) pamti i donju granicu, varijantu, tempo, traku i jednostranost.
- **Odluka:** `AccessoryProgress` dobija opciona polja `targetReps` (donja granica / sledeća preskripcija), `variantCode`, `tempo`, `band`, `unilateral`; mapper ih čita i piše uz zadržavanje starih podrazumevanih vrednosti iz konteksta. `evaluateAccessoryProgression` (čista funkcija nad zabeleženim izlaganjima) poredi samo uporediva izlaganja (isti teg ili visina, varijanta, tempo, traka, broj serija, bez dvostrukih zapisa istog dana). Predlog uvek traži potvrdu: prvo ponavljanja, zatim najmanji sledeći korak tega (bočno odručenje) ili visine oslonca (decline), nikad oba, pa serija tek kad nema sledećeg koraka i ima budžeta; broj izlaganja na vrhu dolazi iz `progressionExposuresAtTop`. Simptomi, odbijen korak, loša reakcija sledećeg dana, nedostatak opreme ili budžeta daju `paused` sa razlogom (`accessory_reduce`, `spec_no_equipment`, `spec_no_budget`); deload smanjuje serije za `deload.plannedReductionMinFraction`, pauza i most ih zaustavljaju. `placeLateralRaise` u `applySpecialization` dodaje blok ponedeljkom i četvrtkom posle glavnog rada, subotom tek uz dva uzastopna tolerisana uporediva izlaganja i do `exposuresPerWeekMax`; u lakat režimu samo uz potvrđenu toleranciju. Napredak se prenosi kroz cikluse jer ulaz ne zavisi od šablona.
- **Razlog:** Predlog bez automatskog povećanja drži kontrolu kod korisnika (AT17), a izostavljanje sa razlogom pokriva AT18 bez izmišljene doze.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/specialization/{AccessoryProgression,LateralRaise,ApplySpecialization,SpecializationModels}.kt`, `android/data/.../mapper/SpecializationMapper.kt`, testovi `AccessoryProgressionTest.kt`, `InjuryMapperTest.kt` (T050).

## D173-engine: readiness, uporedive sesije i trend (T047)

- **Kontekst:** D97 kaže da za „uporedive sesije” nema sačuvanog ključa, a F16 traži dnevnu korekciju i predloge trenda bez prosečnog skora.
- **Uporedivost:** `SessionComparisonKey` = verzija šablona + dan šablona + po pokretu (vežba, traka, visina oslonca, tempo, varijanta, opterećenje). Sesija je uporediva samo ako joj je ključ jednak današnjem; ne računaju se namerno smanjene sesije, sesije bez ključa, današnje i buduće. Za prozor se uzima po jedna sesija po datumu, najnovije prve (`trend.windowSessions`).
- **Status:** crveno (neuobičajen umor, bolest, značajan gubitak funkcije, bezbednosni signal ili `hardStop`) ima prednost, pa nedostajući ili nepotpun unos (nema današnjeg check-ina ili nema unosa bola za aktivnu povredu), zatim žuto, zatim zeleno. Dobra energija ne poništava bol: regija sa bolom koja se pogoršava ili prelazi prag, kao i regija bez provere u aktivnoj povredi, zadržava ograničenja tkiva i zabranjuje TEST blok. Bez unosa nema povećanja, a `requiresSafetyCheck` zahteva proveru pre provokativnog rada.
- **Smanjenje:** jedan žuti signal ne menja dozu. Više signala ili potvrđen pad smanjuje serije i ponavljanja za sredinu raspona 15–25% (`floor`), izbacuje HIIT/TEST/PENALTY/MYO, accessory/optional blokove i setove do otkaza; odmor i gustina se ne dira. Rezultat ide kroz `validatePlan`; relativni plafoni se kombinuju sa faznim samo ako je to dozvoljeno `RuleConfig`-om (inače važi najstroži faktor).
- **Trend (samo predlozi):** reaktivno rasterećenje kad su ≥ 2 od poslednje 3 uporedive sesije loše podnete ili 3 uzastopna dana teškog umora; revizija TM samo kad je pad ≥ 10% uz lošiji RIR u istim uslovima. Jutarnji puls ulazi tek uz dovoljno pouzdanih merenja iz lične baze (prvih 14 dana, `personalBaselineMinDays`).
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/readiness/{EvaluateReadiness,ReadinessEvidence,ReduceReadinessDay,ReadinessModels}.kt`, `validation/ValidatePlan.kt` (preopterećenje sa referentnim planom), test `readiness/ReadinessTest.kt`.

## D174-ui: Pregled tri sačuvana nivoa plana (T052)

- **Kontekst:** Sačuvani početni plan, važeća revizija i snapshot sesije mogu imati različitu dozu istog datuma. Revizija od sredine nedelje daje više redova za isti indeks nedelje.
- **Odluka:** Plan tab prikazuje aktivan ciklus. Nedelja grupiše važeće dane po `week_index`, a ruta dana prenosi identitet ciklusa kad se otvara iz nedelje. `PlanRepository` čita dosledan Room snapshot bez zavisnosti od engine fasade. Ekran dana uzima početni plan iz prve revizije, prilagođeni iz snapshot-a sesije kad postoji ili inače iz odobrenog dana, a izvedeno iz `set_log`. Oznaka TM dolazi iz veze ka reviziji TM-a na stavci ili iz baza vezanih za verziju plana.
- **Razlog:** Čitanje je bez ponovnog generisanja i zadržava plan koji je korisnik imao pri izvođenju. Robolectric test koristi sačuvani šablon `fixture_v1` koji engine ne poznaje i proverava da pregled ostavlja iste verzije i sesije.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/repo/PlanRepository.kt`, `android/app/src/main/kotlin/dev/trening/app/feature/plan/` (T052).

## D175-engine: spremnost za retest, delimičan test i bridge (T048)

- **Kontekst:** PRD F18.2 traži check-in, pregled sesija, stabilan oporavak, bez bolesti i sigurnosnog signala, bez pogoršanja lokalne funkcije i toleranciju konkretnog pokreta; ne iznuđuje test. `RetestInput` iz T009 nema bolest, istoriju check-in-ova, zabrane ni kalendarske podatke, a DB kodovi razloga se ne proširuju.
- **Odluka:** `evaluateRetestReadiness` proverava opšte uslove za sve testove i nezavisno svaki planirani test. Opšti uslovi koji fale idu u `missingConditions` kao postojeći `ReasonCode`: `missing_check_in` (nema današnjeg check-ina, nema pregleda sesija ili aktivna regija bez unosa bola), `readiness_yellow_multi` (bar `yellowMultiSignals` žutih signala, 2 od 3 loše podnete sesije ili tri dana teškog umora), `readiness_red` (akutna bolest ili neuobičajen umor), `safety_stop` (novi sigurnosni simptom, `hardStop` ili bilo koja sigurnosna akcija), `local_pain` (pogoršanje bola ili značajan gubitak funkcije). Po testu: `injury_forbidden_family` za zabranjen i `injury_tolerated_reference` za netolerisan pokret. Zabranjeno je: test u `forbiddenTests`, lakat režim i `ELBOW_NOT_TESTED`, propadanje dok faza P nije P4 (bez faze u lakat režimu važi P0) i vežba koju `SafetyConstraints.forbids` zabranjuje; ne zavisi od kalendara. Pokret je tolerisan ako je poslednja sesija sa tim pokretom u prozoru (ili poslednja uopšte kad pokret nije zapisan) dobro podnesena.
- **Odluka:** Ishod: opšti uslov koji fali ili nijedan dozvoljen test → `defer`; samo zabranjeni testovi, ili nesigurno stanje bez slota za ponovnu procenu (`recheckSlotAvailable = false`), uz `safeDoseAvailable` i bez bolesti ili sigurnosnog signala → `bridge` (postojeći konzervativni maxevi, bez novog testa); deo testova dozvoljen → `partial` sa ostalim u `deferredTests`; svi dozvoljeni uz jedan žuti signal, bol ili lakat RIR test (Z, N, A, P) → `submaximal` (`submaximalTests`); inače `standard`. Bolest i sigurnosni signal nikad ne daju `bridge`. `recommendAssessment` se postavlja uz sigurnosni signal ili lokalno pogoršanje. Neizmeren test ostaje u `deferredTests`, bez procene vrednosti (nikad lični rekord).
- **Razlog:** Bezbednost ima prednost nad završetkom ciklusa, a postojeći kodovi razloga čuvaju DB §2.3 i Serbian tekstove iz `format/`. Nova polja ulaza/izlaza imaju podrazumevane vrednosti pa stari JSON ostaje čitljiv.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/readiness/{EvaluateRetestReadiness,RetestModels}.kt`, testovi `readiness/RetestReadinessTest.kt`, `EngineFacadeTest.kt` (T048).

## D176-app: zvuk, vibracija i ekrani tajmera (T055)

- **Kontekst:** TECH 8.4 traži SoundPool sa tri zvuka, `USAGE_ALARM` uz podešavanje za `USAGE_ASSISTANCE_SONIFICATION`, audio fokus koji utišava muziku, `ToneGenerator` rezervu i vibraciju preko `VibrationAttributes`. T044 je ostavio samo interfejse `TimerSound` i `TimerVibration` i servis koji zove signale. Ekrani pauze, EMOM-a i beep testa nisu postojali, a `ActiveTimer` nije imao beep test.
- **Odluka:**
  - **Mapiranje signala** (`timer/sound/CuePatterns.kt`): `TICK` (3-2-1) → `beep_short`, `START` (početak intervala ili nivoa) → `beep_long`, `END` (kraj pauze, EMOM-a, testa) → `beep_triple`. TECH kaže "kratki na početku EMOM minuta, dugi na kraju", ali servis šalje samo tri vrste signala, pa su sva tri zvuka (i tri talasa vibracije) različita: 3-2-1 se razlikuje od početka, a kraj se čuje i bez gledanja u ekran.
  - **Zvuk:** `AlarmTimerSound` drži jedan SoundPool po izboru upotrebe (atributi su vezani za instancu pa se pri promeni izbora pravi nov). Zvukovi se učitavaju pri pravljenju (`preload`). Ako zvuk nije učitan ili `play` vrati 0, koristi se `ToneGenerator` (`STREAM_ALARM` odnosno `STREAM_SYSTEM`). Audio fokus `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` se traži pre prvog zvuka i drži 1,5 s posle poslednjeg, pa 3-2-1 ne utišava i vraća muziku svake sekunde; zatim se oslobađa.
  - **Podešavanja:** `SignalSettings` se čita sinhrono (servis ne čeka DataStore); `PreferenceSignalSettings` prati tokove u procesnom scope-u. Novi ključ `sound_usage_alarm` (`AppPreferences.soundUsageAlarm`, podrazumevano `true` = alarm, ide u `BACKED_UP`); prekidač u Podešavanjima pravi T056. Zvuk i vibracija se isključuju odvojeno.
  - **Vibracija:** `VibratorManager.defaultVibrator.vibrate(createWaveform(...), VibrationAttributes.createForUsage(USAGE_ALARM))`; dodata je normalna dozvola `VIBRATE`.
  - **Ton fajlovi:** čisti sinusi generisani `ffmpeg`-om (`android/app/tools/generate-beeps.sh`): `beep_short` 1000 Hz 150 ms, `beep_long` 700 Hz 500 ms, `beep_triple` tri impulsa od 100 ms na 1000 Hz. Nema spoljnih izvora ni licenci.
  - **Beep test u servisu:** novi `BeepTimerState` (`@SerialName("beep")`, `testCode`) je treći `ActiveTimer`; sat je `BeepTest.clock` (interval bez kraja), pa servis već daje 3-2-1 i početak nivoa. `TimerController.stopTimer(eventId?)` gasi tajmer, a sesija ostaje (EMOM završen, "Nisam stigao").
  - **Ekrani** (`timer/ui/`): `RestTimerSheet` (`TgSheet`), `EmomTimerScreen`, `BeepTestScreen`, svi sa `TgTimerDisplay`. Primaju stanje i `now: () -> Long` (monotoni sat) i osvežavaju se ~5 puta u sekundi; ne znaju za bazu. Upis serije (`onCheckInterval`) i rezultata (`onMiss` daje poslednji završeni nivo) rade pozivaoci (T062, ekran testa). `Connected*` varijante vezuju ekran za `AppContainer.timerController`. Živa regija (`Polite`) javlja samo događaje: "Još 10 sekundi", "Pauza završena", novi krug ili nivo, kraj. Izgovoreno vreme koristi srpske oblike množine (`spokenDuration`).
  - **Ekran ostaje upaljen** samo na EMOM i beep ekranu (`KeepScreenOn` postavlja `View.keepScreenOn`, podešavanje `keepScreenOn`); pauza ga ne drži.
  - Sigurnosni stop (F6.5) je opcioni povratni poziv `onSafetyStop` na sva tri ekrana ("Prijavi problem"); rutu `PrijaviProblem` povezuje pozivalac.
- **Razlog:** TECH 8.3, 8.4, 9.5; PRD F2.3, F6.1–F6.5, F11; AT33. Ekrani bez veze sa bazom mogu da se ugrade u T062 i ekran testa bez menjanja fajlova feature-a `trening`.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/timer/{sound,ui}/`, `timer/logic/ActiveTimer.kt` (`BeepTimerState`), `timer/service/{TimerController,TimerPersistence}.kt`, `di/AppContainer.kt`, `res/raw/beep_*.ogg`, `res/values/strings_timer_ui.xml`, `AndroidManifest.xml`, `android/app/tools/generate-beeps.sh`, `android/data/.../prefs/{PreferenceKeys,AppPreferences}.kt`, testovi u `app/src/test/.../timer/{sound,ui,service}/`.

## D177-backup: izvoz kao tok, provera upisa i status (T053)

- **Kontekst:** T008 daje `BackupContainer` nad nizom bajtova; ticket traži izvoz kroz SAF kao tok (review T090, D114), proveru header-a i GCM taga posle upisa i status u DataStore. JCA `Cipher` za AES-GCM čuva ceo ulaz do `doFinal`, pa bi izvoz držao ceo fajl u memoriji.
- **Odluka:**
  - **Tok:** `BackupContainer.writeTo(out, payload, password, kdf, random)` upisuje JSON → gzip → AES-256-GCM → `out` u komadima od 64 KiB; `write` (niz bajtova) je omotač nad njim. Enkripcija i provera idu kroz Bouncy Castle `GCMBlockCipher` (`GcmStreams.kt`), isti standardni format kao JCA (stari testovi i `read` prolaze nepromenjeni). JSON se piše red po red (`tables` se nikad ne gradi kao jedan tekst); izlaz je isti kao `Json.encodeToString(BackupPayload)`. Ključ se izvodi pre prvog bajta, a `out` zatvara pozivalac. Jedino što je u memoriji ceo je snapshot baze (`BackupPayload.tables`, jednom; godina podataka je reda desetina MB, DB §8).
  - **Provera:** `BackupContainer.verify(input, password, schema)` ponovo otvara upisani fajl kao tok, čita header, **iznova** izvodi ključ iz lozinke (nezavisna provera), dešifruje u komadima kroz `GZIPInputStream` do kraja i čita do EOF, jer BC GCM tek tada proverava tag (plaintext se isporučuje pre provere, pa se ništa ne koristi). Uspeh znači: header ispravan, tag ispravan, gzip ispravan, `schemaVersion` i `createdAt` iz header-a odgovaraju upisu. Nema memorije proporcionalne fajlu.
  - **Čitanje baze:** `BackupDatabaseReader` ide kroz `SupportSQLiteDatabase` (ne kroz DAO-e i konvertere), `beginTransactionNonExclusive` ... `endTransaction` na jednoj niti, `SELECT * ... ORDER BY <primarni ključ iz PRAGMA table_info>`, sirove vrednosti (`INTEGER` → broj, `TEXT` → string, `NULL` → `JsonNull`; BLOB ne postoji u šemi pa je greška). Jedna konekcija (D128) znači da druge niti čekaju dok čitanje traje; Argon2id i upis fajla zato idu **posle** čitanja. Ključevi su `BackupTableOrder.export` (33 ključa: 34 tabele bez `app_meta`, `plan_day` jedan ključ). `source_installation_id` je iz `app_meta` u istoj transakciji.
  - **`preferences`:** `AppPreferences.backedUpSnapshot()` vraća samo `PreferenceKeys.BACKED_UP` sa podrazumevanim vrednostima, pod imenom DataStore ključa; `reminder_plan_json` je sirov JSON string (ne ugnježden objekat kao u primeru DB §7.2, da ostane bajt-identičan).
  - **Odredište:** `BackupDestination.Folder(treeUri)` (novi datiran fajl kroz `DocumentsContract.createDocument`, ime iz `BackupFileName.generate` nad spiskom imena u folderu; stvarno ime je ono koje provajder vrati) ili `Document(uri)` (dokument koji je UI dobio od `ACTION_CREATE_DOCUMENT`; mora biti **prazan**, inače `file_not_empty` i ništa se ne piše). Bez izabranog odredišta izvoz uzima `backup_folder_uri`. `SafBackupStorage` koristi mime `application/octet-stream`; da li Drive provajder dodaje ekstenziju proverava se na telefonu (T045/T069). Pre zatvaranja izlaza traži se `fsync` (best-effort).
  - **Ništa se ne briše:** ni stari fajlovi ni fajl koji je upravo nastao a nije prošao proveru (PRD F12.4 je bezuslovan); neuspeh upisuje ime tog fajla u status, da ga korisnik vidi i ukloni.
  - **Razlozi neuspeha** (`BackupFailureReason`, kodovi su deo formata DataStore-a, samo se dodaju): `folder_unavailable` (`FileNotFoundException`, `IllegalArgumentException`), `permission_revoked` (`SecurityException`), `no_space` (`ErrnoException(ENOSPC)` ili poruka u lancu uzroka), `verification_failed`, `no_password`, `no_destination`, `file_not_empty`, `interrupted`, `read_failed`, `unknown`.
  - **Zaključavanje:** `ExportBackupUseCase` radi kroz `BackupSessionAccess` (produkcija: `SessionManager.withSession`, dakle `acquire()`). Zaključano → `BackupResult.Locked` i `backupDue = true`, bez statusa neuspeha; prekid posle 60 s (`CancellationException` dok je spoljni posao aktivan) → `interrupted`, `backupDue = true`. Neuspeh ne dira poslednji uspeh i `backupDue` (D118); uspeh ih postavlja i skida `backupDue`. Raspored, ponovno pokretanje posle otključavanja, baner i notifikacije su T069.
  - **Posle uspeha:** audit `backup_exported` (`entity_type = app`, `entity_id = 1`, `source` `user` za ručni i `system` za zakazani izvoz, detalji samo kodovi `trigger` i `destination`), pa `MigrationCopies.deleteAll` (D167: zadržana kopija `trening.db.pre-v<n>` se uklanja posle prvog proverenog izvoza). Greška audita ili čišćenja se samo beleži kodom i ne poništava uspešan izvoz.
- **Razlog:** Tok i nezavisna provera ispunjavaju kriterijume T053 i T090 bez novog ugovora formata; sirovo čitanje čuva `*_json` bajt-identično; "ništa se ne briše" je pravilo, ne preporuka.
- **Fajlovi:** `android/data/.../backup/{GcmStreams,BackupContainer,BackupDatabaseReader,BackupFailureReason}.kt`, `.../prefs/AppPreferences.kt`, `.../security/MigrationCopies.kt`, `android/app/.../feature/backup/{ExportBackupUseCase,BackupStorage}.kt`, `di/{AppContainer,SessionContainer}.kt`, testovi `data/.../backup/{BackupStreamingTest,BackupDatabaseReaderTest}`, `app/.../feature/backup/*Test`, instrumentovani `ExportBackupSafInstrumentedTest` + `LocalTestDocumentsProvider` (T053).

## D178-security: backup lozinka, escrow i promena lozinke (T053)

- **Kontekst:** TECH §7.2 i §6.3 opisuju `backup_pw.bin` i `db_key_escrow.bin` bez formata; ticket traži postavljanje i promenu lozinke uz jedan `BiometricPrompt`.
- **Odluka:**
  - **`backup_pw.bin`** (`BackupPasswordStore`): `"TGBP" | verzija 1 | iv 12 B | AES-GCM(lozinka NFC UTF-8) + tag`, AAD `trening.backup.pw.v1`, Keystore ključ `trening.backup.kek.v1` (AES-256-GCM, bez potvrde pri upotrebi, `setUnlockedDeviceRequired(true)`, `setInvalidatedByBiometricEnrollment(false)`; `KeystoreSecretWrapper.spec` je javno radi provere zastavica). Čitanje vraća `PasswordRead.Present | Missing | Unreadable`; nestao ključ ili oštećen fajl je `Unreadable` (izvoz javlja `no_password`, lozinku treba postaviti ponovo), nikad izuzetak. `Present.toString()` ne otkriva tekst. Upis je atomski (`AtomicFiles`, isto kao `db_key.bin`).
  - **`db_key_escrow.bin`** (`DbKeyEscrow`, `DbKeyEscrowStore`): 87 B, `"TGEK" | verzija 1 | m u32 BE | t | p | so 16 B | nonce 12 B | AES-GCM(dbKey 32 B) + tag`, AAD su prvih 39 B plus `trening.db.escrow.v1`. KDF parametri su u fajlu (isti opseg čitanja kao backup, `KdfParams.isReadable`). `DbKeyEscrow.open(bytes, password)` vraća `dbKey` ili `WrongPasswordOrCorrupt`; njega zove T070 (`KljucNevazi`, opcija "otključaj backup lozinkom").
  - **`ChangeBackupPasswordUseCase`** (isti tok za prvo postavljanje i promenu): `BackupPasswordPolicy.validate` (bez prompta ako ne prolazi) → **jedan** `BiometricPrompt` kroz `DbKeyProvider` (`KeyManager.decryptCipher` → potvrda → `unwrap`) → escrow se pravi u memoriji (Argon2id na `io`) → `dbKey` se briše odmah → lozinka se upisuje, pa escrow; ako escrow ne uspe, vraća se prethodni `backup_pw.bin` (ili se briše ako ga nije bilo), pa dva fajla ne razilaze. Ishodi su `Changed | Rejected | NotAuthenticated | KeyUnavailable | StorageFailed`, bez teksta lozinke. Audit `backup_password_changed` sa kodom `kind` (`initial` ili `changed`). Stari backup fajlovi ostaju šifrovani starom lozinkom (PRD F12.6); ekran sa upozorenjem je T069.
  - **Lozinka i log:** feature ne prosleđuje lozinku u `Logx` (test `BackupPasswordLogTest` proverava `Log` u debug i release načinu, kroz sve puteve grešaka, i skenira izvore).
- **Razlog:** Escrow ne krši "nema oporavka" (TECH §7.2): lozinka otvara samo lokalni ključ. Povratak prethodne lozinke je jeftin način da promena bude sve-ili-ništa bez novog formata.
- **Fajlovi:** `android/data/.../security/{BackupPasswordStore,DbKeyEscrow,AtomicFiles}.kt` (`DbKeyFile.kt` koristi `AtomicFiles`), `android/app/.../feature/backup/ChangeBackupPasswordUseCase.kt`, testovi `DbKeyEscrowTest`, `BackupPasswordStoreTest`, `KeystoreSecretWrapperSpecTest`, `ChangeBackupPasswordUseCaseTest`, `BackupPasswordLogTest` (T053).
## D179-ui: Podešavanja hub, bezbednost, zvuk, podaci (JSON izvoz) i o aplikaciji (T056)

- **Kontekst:** T056 zamenjuje placeholdere `Podesavanja`, `Bezbednost`, `ZvukIVibracija`, `Podaci` i `OAplikaciji`. T053 (izvoz backup-a, D177) i T055 (zvuk tajmera, D176) su već u `main`: koriste se `BackupDatabaseReader`, `AppPreferences.backedUpSnapshot()` i `soundUsageAlarm`.
- **Odluka:**
  - **Hub** (`PodesavanjaHubScreen`) navodi svih 12 podekrana iz TECH 5.5 u tri grupe (Trening: Raspored, Oprema, Prioriteti, Mišićne grupe, Napredno; Aplikacija: Zvuk i vibracija, Podsetnici, Bezbednost, O aplikaciji; Podaci i backup: Backup, Vrati iz backupa, Podaci). Ekrani kasnijih tiketa (T069, T081, T084, T085) ostaju placeholderi, ali su već povezani. Svaki red je `TgListItem` (≥ 56dp, tekst + strelica).
  - **Bezbednost:** radio grupa odmah / 1 / 5 / 15 min (D104) preko `AppPreferences.setLockTimeout`, i dugme "Zaključaj" koje zove `SessionManager.lock()` (ekran se zaključava odmah, D159).
  - **Zvuk i vibracija:** tri odvojena prekidača (zvuk, vibracija, ekran ostaje upaljen) i radio izbor "kao alarm" / "kao obaveštenje" nad `soundUsageAlarm` iz T055.
  - **O aplikaciji:** verzija (`BuildConfig`) i `ENGINE_VERSION`, pet kartica licenci čiji se tekst čita iz `assets/licenses/`: fontovi (OFL) i Phosphor (MIT) već postoje u `:core:designsystem`; ovaj tiket dodaje `BouncyCastle-MIT.txt`, `SQLCipher-BSD.txt` i `Apache-2.0.txt` (kratko obaveštenje + URL, za AndroidX/Kotlin/Room) u `:app`. Tekstovi su prepisani iz javnih upstream licenci jer ih ni AAR ni JAR ne sadrže; pre release-a ih treba uporediti sa originalom.
  - **JSON izvoz:** isti sadržaj kao plaintext backup-a (`BackupPayload`: `format`, `schema_version`, `app_version`, `engine_version`, `created_at`, `preferences`, `tables` u redosledu DB 7.2), ali nešifrovan i pretty-print, upisan tokom serijalizacije (`encodeToStream`). `Json` koristi `encodeDefaults = true`, inače `format` i `format_version` ispadaju iz fajla. Tok: dugme → dijalog "Fajl nije šifrovan" → jedna potvrda → `ACTION_CREATE_DOCUMENT` (`application/json`, ime `trening-podaci-YYYYMMDD-HHmm.json`) → tek tada se baza čita i piše. `JsonExportViewModel` ignoriše izbor fajla bez prethodne potvrde. Pri grešci upisa nepotpun dokument se briše (`DocumentsContract.deleteDocument`, najbolji pokušaj); poruka ne sadrži sadržaj. Ako je app zaključana tokom izvoza, izvoz ne uspeva sa porukom (`withSession`).
  - **Čitanje tabela i podešavanja:** JSON izvoz koristi `BackupDatabaseReader` (jedna transakcija, sirove vrednosti) i `AppPreferences.backedUpSnapshot()` iz T053 (D177), pa je sadržaj isti kao u backup-u; ništa nije dupliran. `Json` ima `encodeDefaults = true` da `format` i `format_version` ostanu u fajlu.
  - Audit zapis za JSON izvoz se ne piše (izvoz je samo čitanje; PRD ga ne traži). Ekrani su `internal` jer primaju `internal` ViewModel-e kroz podrazumevani parametar (compose-rules `vm-injection-check`).
- **Razlog:** Hub i podekrani su dostupni odmah, bez čekanja na T053; izvoz je bezbedan po konstrukciji (potvrda pre čitanja), a licence su na jednom mestu.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/podesavanja/**` (uključujući `export/`), `res/values/strings_podesavanja.xml`, `app/src/main/assets/licenses/*`, testovi `feature/podesavanja/*`, `nav/AppNavigationTest.kt` (T056).

## D180-ui: ekran Trening: čekiranje, razlozi, automatski status i rehab (T054)

- **Kontekst:** T054 traži čekiranje serije jednim tapom, obavezan razlog preskakanja, automatski status dana i rehab sa dozom. Nejasno: šta radi drugi tap na čekiranu seriju, može li se čekiranje poništiti, kad se sesija zatvara, kako se broje kaznene serije i da li preskočena serija pokreće trening.
- **Odluka:**
  - **Stanje je baza.** `TreningViewModel` posle svake komande ponovo čita dan (`TreningRepository.load`): snapshot sesije ako postoji, inače sačuvan važeći plan. Stavke se adresiraju ključem `(blok, stavka)`, jer ID reda prelazi sa plan stavke na snapshot stavku posle prvog tapa. Prvi tap ide kroz `RecordSet.recordFromPlan`, svaki sledeći kroz `record`. Ponovljen tap dok je prvi u toku se odbacuje, a upis je ionako idempotentan (AT23).
  - **Tap čekira, ne poništava.** Tap na neurađenu ili preskočenu seriju je čekira na cilj (`actual = null`); tap na čekiranu je ništa (serije se ne brišu, F22.1). Izmena stvarnog broja je dugi pritisak (TalkBack: akcija "Izmeni stvarni broj") i otvara list sa brojačem (ponavljanja ili sekunde po cilju).
  - **Preskakanje:** serija ("Ne mogu ovu seriju" = sledeća neurađena), vežba (sve preostale) i dan; razlog je obavezan (šest vrednosti `SkipReason`), bez izabranog razloga nema upisa. Dan se preskače samo dok nijedna serija nije čekirana (`resolveDayStatus`).
  - **Izmena `RecordSet`:** preskočena serija (`done = false`) više ne pokreće sesiju; pokreće je samo prva čekirana. Inače bi preskakanje prve vežbe zabranilo preskakanje dana (mašina stanja ne dozvoljava `skip` iz `in_progress`). Zatvorena sesija i dalje odbija i preskočenu seriju. Dodat `SessionDao.transitionSession` (uslovni upis po `version`) za `TransitionRunner`.
  - **Status dana:** poslednja potrebna serija automatski zatvara sesiju kao `completed` (`TransitionKeys.automatic`, izvor `system`, `ended_at`, `end_reason = normal`). "Završi trening" sa neurađenim serijama traži potvrdu i daje `partial` (UUID ključ iz `IdempotencyKeys`, D102). Posle zatvaranja serije se ne menjaju (DB 5.3). Zatvoren dan nudi "Unos posle treninga" (`PostWorkout`).
  - **Kaznena serija** je brojač (`TgNumberStepper`) sa najviše `sets` mesta: + čekira prvu neurađenu, − vraća poslednju uz `done = 0` i razlog `other` (red se ne briše). Ne ulazi u status dana (D150).
  - **Rehab/prehab** (`tekst` blok sa `meta.exerciseCode`): "Označi kao urađeno" i neobavezna doza (minuti 1-180, napomena do 500) u `rehab_log`, upsert po `(datum, vrsta)`; bez doze se ništa ne pretpostavlja (F9). Ne traži sesiju.
  - **Kuka za tajmer:** `TreningDependencies.setChecked` (`SetCheckedListener`, podrazumevano ništa). Događaj nosi `edit`: `true` za izmenu već čekirane serije, koja ne sme da resetuje pauzu (T062).
  - **Navigacija:** bezbednosni stop (uvek vidljiv u gornjoj traci) i "Prijavi bol" vode na `PrijaviProblem` (placeholder do T079). `TreningScreen` je `internal` (ViewModel kroz podrazumevani parametar, `vm-injection-check`).
- **Razlog:** Jedan sledeći korak na ekranu, bez gubitka ostvarenih serija i bez duplih upisa; status prati čekirane serije bez dodatne akcije.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/trening/**`, `res/values/strings_trening.xml`, `android/data/.../db/RecordSet.kt`, `dao/SessionDao.kt`, testovi `feature/trening/*`, `nav/AppNavigationTest.kt`, `RecordSetTest`, `SessionDaoTest` (T054).

## D181-ui: Wizard I: nacrt kao JSON, koraci goals/priorities/state/tolerated (T057)

- **Kontekst:** T057 gradi okvir wizarda i prva četiri koraka (D103). PRD F13.1-F13.3 i F7.4 ne kažu gde žive odgovori pre potvrde, kako se broji "Korak N od M", šta je tolerisana doza od 0 ni šta tačno znači Hashimoto "samo kontekst".
- **Odluka:**
  - **Nacrt:** svi odgovori su jedan JSON u `wizard_draft.payload_json` (`feature/wizard/WizardPayload`, sva polja imaju podrazumevanu vrednost, `ignoreUnknownKeys`, pokvaren JSON = prazni odgovori). Pre koraka `proposal` ništa se ne upisuje u `training_profile`, `user_restriction` ni `tolerated_reference`: sve to radi T075 u jednoj transakciji iz `WizardPayload.priorities`, `.restrictions` i `.toleratedVolumes` (izvor `wizard`). T064 i T075 samo dodaju polja na kraj `WizardPayload`.
  - **Autosave:** `WizardViewModel` menja stanje odmah, a svaka izmena (odgovor, korak) se odmah upisuje preko `WizardDraftRepository` (`:data`, nova klasa, jedna transakcija po upisu, `version + 1`, `completion_key` i `started_at` se postave pri prvom upisu). Upisi idu jedan po jedan i pišu najnovije stanje. Prvi otvoren wizard odmah pravi nacrt. Korak dolazi iz nacrta; `Wizard(step)` iz rute važi samo kad nacrta nema. Nazad (dugme i sistemsko) vraća na prethodni korak i taj korak se upisuje.
  - **Brojanje:** "Korak N od M" broji sve korake iz D103 koji važe za odgovore (9, a 10 uz lakat), uključujući T064/T075 korake koji se još prikazuju kao napomena ("stiže uskoro", "Dalje" isključeno), pa se brojevi kasnije ne menjaju.
  - **Ciljevi:** tri pitanja 0-4 iz F13.2 su obavezna za "Dalje". Dodatna pitanja (konkretan rezultat, datum `d.M.gggg` posle današnjeg, omiljeni testovi, napredak/održavanje) su iza dugmeta "Dodatna pitanja". Pitanje "koji cilj je najvažniji" se postavlja samo kad bi izbor promenio zaokružen predlog (izjednačene ocene) ili su sve ocene 0; tada je dodatna opcija "Balansiran razvoj" (`mostImportant = null`, engine daje 34/33/33).
  - **Prioriteti:** predlog je `Priorities.fromAnswers` (T027), prikaz je "Max 50%, Izgled 38%, Izdržljivost 12%" od najvećeg ka manjem. Izmena jednog procenta (korak 5) ostala dva prilagođava srazmerno, largest-remainder, pa je zbir uvek 100 i izabrana vrednost ostaje tačna; izmene se čuvaju u `priorityEdits`. Nova ocena ili izbor najvažnijeg cilja izmene odbacuje; "Vrati predlog" ih briše.
  - **Stanje:** ograničenja su fiksan spisak na jednostavnom jeziku (bez visa, bez propadanja, bez sklekova, bez zgibova, bez vežbi za noge) koji se pretvara u `forbid_hang` / `forbid_family` / `forbid_pattern`; plus "lekar mi je zabranio ili ograničio trening" (`medical_training_restriction`) uz savet da se odloži naporan rad. Povreda lakta prikazuje medicinsku napomenu iz Sistema 13 (PRD 1.4) i belešku da se kreće od L0/P0 (injury_state pravi T075).
  - **Hashimoto:** samo kontekst: prekidač, pa tri stanja (`stable`, `unregulated` = "nije uređena ili imam nove tegobe", `unknown`). Neuređeno daje upozorenje da se naporan trening i testovi odlože i da se ode kod lekara; stabilno i nepoznato daju belešku da plan ne menja opterećenje. Nijedan izlaz (`priorities`, `restrictions`, `toleratedVolumes`, koraci) ne čita ta polja (test u `WizardLogicTest`), a `HashimotoNotAnInputTest` u `:engine` pada ako se Hashimoto ili štitasta žlezda pojave u izvoru engine-a osim u šifrarniku `DbCodes.kt`. T075 upisuje `thyroid_status` samo kad je `hashimoto` uključen.
  - **Tolerisana doza:** korak postoji samo uz lakat režim. Spisak vežbi: zgib, neutralni zgib, chin-up, australijski zgib, propadanje, propadanje na šipci, sklek, incline sklek, bez onih koje ograničenja isključuju (uključivanje ograničenja izbacuje njihove doze iz nacrta). Dva brojača po vežbi (ponavljanja po seriji do 100, ukupno po treningu do 500 u koraku 5); 0 znači "nije uneto", pa se red bez pozitivne vrednosti ne čuva. Doza je referenca, ne donja granica (D11). Isključivanje lakta zadržava doze u nacrtu, ali `toleratedVolumes` ih ne vraća.
  - **Ekran:** `WizardScreen` je `internal` (ViewModel kao podrazumevani parametar, pravilo compose-rules); koren nosi `WIZARD_SCREEN_TAG`, pa `AppNavigationTest` više ne traži placeholder za `Wizard`. "Dalje" je jedina glavna akcija (56dp), "Nazad" je sporedno dugme (na prvom koraku izlazi iz wizarda).
- **Razlog:** Nacrt bez ranog upisa u prave tabele omogućava odustajanje bez tragova i jednu atomsku potvrdu (D103); jedan JSON znači da T064 i T075 ne menjaju šemu. Zbir 100 po konstrukciji izbegava stanje u kome korisnik ne može da nastavi.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/wizard/**`, `android/app/src/main/res/values/strings_wizard.xml`, `android/app/src/main/kotlin/dev/trening/app/di/SessionContainer.kt` (`wizardDraftRepository`), `android/data/src/main/kotlin/dev/trening/data/repo/WizardDraftRepository.kt`, testovi `app/.../feature/wizard/{WizardLogicTest,WizardScreenTest}.kt`, `data/.../repo/WizardDraftRepositoryTest.kt`, `engine/.../HashimotoNotAnInputTest.kt`, `app/.../nav/AppNavigationTest.kt`.

## D182: Zaključavanje pri izvozu, trend spremnosti i upis treninga

- **Backup (TECH 7.4).** Lozinka se čita na I/O dispečeru tek po otvaranju pozajmice sesije. Dok trening sa tajmerom drži sesiju otvorenom, zaključan uređaj može privremeno da uskrati Keystore ključ. Taj slučaj i zatvorena sesija daju `Locked` i postavljaju `backupDue` bez evidentiranja neuspeha. Nedostajuća i nečitljiva lozinka i dalje daju `NO_PASSWORD`.
- **JSON izvoz (PRD F10).** Ako je sesija zaključana ili zaključavanje prekine čitanje, izvoz vraća `LOCKED`. Otkazivanje pozivajuće korutine se prosleđuje. Greška baze pri čitanju daje `READ_FAILED`. U tim slučajevima pokušava se uklanjanje dokumenta koji je picker napravio. Ekran završava stanje `Writing` i kad korutina završi bez rezultata.
- **Prozor tolerancije (dopuna D173 i D175, PRD F16.3).** Spremnost i retest koriste poslednjih `trend.windowSessions` relevantnih sesija pre datuma procene, jednu po datumu i bez namerno modifikovanih sesija. Pad i blagi pad performansi proveravaju se uz isti `SessionComparisonKey`.
- **Rasterećenje dodatnih vežbi.** Kada deload ili taper spuste broj serija ispod minimuma, vežba se pauzira sa `ACCESSORY_REDUCE`. Isti razlog se beleži kada se zbog premalo propisanih serija izostavi bočno odručenje. Redovan trening može da nastavi od minimalne doze uz prethodno potvrđeno opterećenje ili visinu oslonca.
- **Zaokruživanje dnevnog smanjenja (dopuna D173).** `floor` je namerno konzervativan i kod malog broja serija može da prekorači 25% smanjenja. Dve serije postaju jedna, a tri postaju dve.
- **Automatsko zatvaranje treninga.** Ključ i provera zastarelosti koriste verziju sesije iz istog prikaza napretka. Ista verzija daje isti ključ. Posle promene verzije sledeći upis serije može ponovo da pokuša zatvaranje.
- **Prvi upis serije bez snapshot-a.** Za planiranu sesiju ekran prikazuje trenutno važeći dan, a prvi upis u istoj transakciji pravi njegov snapshot i ažurira `planDayId`, `engineVersion`, `ruleConfigId` i `readinessStatus = MISSING` na postojećem redu.
- **Fajlovi.** `BackupPasswordStore`, `ExportBackupUseCase`, `JsonExport` i ekran Podaci, `EvaluateReadiness`, `EvaluateRetestReadiness`, `ReadinessEvidence`, `AccessoryProgression`, `LateralRaise`, `TransitionKeys`, `TreningRepository` i `RecordSet`.

## D183-engine: lakat modifikatori, zamene i politika (legacy 1.1.0) u `:engine` `elbow/` (T058)

- **Kontekst.** T022 je preneo tabele faza, projekciju i pravilo bola; ostao je ostatak `elbow/`: modifikatori (`modifiers.ts`), zamene (`substitutions.ts`) i politika (`policy.ts` + ugovor iz `elbow-policy.ts`). Ticket traži tačno TS 1.1.0 ponašanje (parity); stroža v2 pravila (D11 tolerisana doza kao referenca, D13 penalty u L4, konačna doza 0) ostaju u T038/T039/T074 i ovde se ne menjaju.
- **Odluka (API).** `ElbowModifiers.kt`: `ElbowModifierEnv`, `exerciseVolume`, `blockVolumeFactor`, `queryVolumeFactor`, `capFor`, `floorPct`, `elbowCapPct`, `elbowRestFactor`, `elbowBlockModifiers(env, factor?)` (vraća `PartialModifiers`), `itemVolume`, `isGrowthTracked`, `dayVolumes`, `controlVolume` (`VolumeControl` / `VolumeResult` / `VolumeLimit`). `scaleSets` i `scalePeak` ostaju u `formula/` (već portovani iz `modifiers.ts`); elbow ih samo koristi. `ElbowSubstitutions.kt`: `SubstitutionContext`, `substituteItem/Block/Day`, `substitutionNote`, `GRIP_SUBSTITUTIONS`, `BAND_PULL_BELOW`. `ElbowPolicyContracts.kt`: `ElbowPolicy` (+ `ElbowWeekContext`, `ElbowDayContext`, `ElbowScheduleOptions`, `ElbowPolicyInput`, `DayExpander`, `ElbowPolicyFactory`, `NO_ELBOW_POLICY`). `ElbowPolicy.kt`: `prohibitBlock`, `noMinimalPullRest`, `elbowPolicyFactory` (stanje: volumen prošle trening nedelje po slotu za rast do 15%), `defaultElbowPolicyFactory`, `basicElbowPolicy`. Generator (T068) samo pita politiku: `phasesFor`, `scheduleOptions`, `transformDay`, `minEmomIntervalSec`, pa `expandDay(...) ?: expand { modifiers(ctx) }`.
- **Kotlin razlike od TS-a.** (1) `ElbowPolicy.expandDay` je uvek član i vraća `null` kad politika ne kontroliše proširenje dana (TS opcioni član). (2) `ElbowScheduleOptions.elbowSlot3EmomOnly` je `Boolean?` da bi izostavljeno polje (TS `{}`) ostalo izostavljeno u JSON-u (`encodeDefaults = true`). (3) `NO_ELBOW_POLICY` je `val` nad privatnim objektom (ktlint ne dozvoljava objekat sa velikim slovima). (4) `noMinimalPullRest`: TS proverava prisustvo ključa `rest`; u Kotlinu je `null` pauza (opciono polje myo, kruzni, ABS, HIIT) isto što i izostavljen ključ, pa blok ostaje isti. (5) `lower()` u napomeni zamene koristi `lowercase(Locale.ROOT)` (EngineHygieneTest zabranjuje `lowercase()` bez locale-a).
- **Provera.** Svih 604 lakat vektora iz `parity/blocks.json` (T037 ih je preskakao) sada prolaze (`ElbowModifiersSupport.elbowModifiers` je povezan na `elbowBlockModifiers`). Svi vektori `elbow.json` za modifikatore, zamene, zabrane, `noMinimalPullRest` i `policy` prolaze. Test-only skelet generatora (`ElbowDayHarness`, test `ElbowCycleParityTest`) pušta 87 TS golden ciklusa sa `elbowMode` kroz pravu politiku (dani trening, lakat deload i deload) i poredi ih dan po dan sa TS izlazom: poklapanje je potpuno, uključujući tolerisanu dozu i rast do 15%. T068 može da preuzme ili zameni skelet.
- **Razlog.** Isti izvor istine (TS 1.1.0) kao ostatak legacy porta; politika bez stanja u fabrici bi pokvarila rast do 15%, a to je deo parity ponašanja.
- **Fajlovi.** `android/engine/src/main/kotlin/dev/trening/engine/elbow/{ElbowModifiers,ElbowSubstitutions,ElbowPolicy,ElbowPolicyContracts}.kt`, testovi `android/engine/src/test/kotlin/dev/trening/engine/elbow/{ElbowModifiersTest,ElbowSubstitutionsTest,ElbowPolicyTest,ElbowCycleParityTest,ElbowDayHarness,ElbowTestSupport}.kt`, `blocks/{BlocksParityTest,ElbowModifiersSupport}.kt`.

## D184-data: revizija plana: predlog, potvrda, odbijanje i bezbednosni put (T059)

- **Kontekst:** DB 5.4 opisuje predlog i potvrdu u 10 koraka, TECH 5.4 `ConfirmRevisionUseCase`. Nije rečeno gde živi logika, kako se mapiraju `rejected_stale` / `rejected_guard`, šta se dešava sa uzrocima (faza, deload, TM) pri odbijanju i zastarelosti, ni kako se računa kraj ciklusa.
- **Odluka:**
  - **Mesto:** transakcija je u `:data` `repo/PlanRevisionRepository` (propose / confirm / reject / preview / effectiveFrom), tanki use case-ovi sa `AppClock` su u `:app` `domain/revision/` (`ProposeRevisionUseCase`, `ConfirmRevisionUseCase`, `RejectRevisionUseCase`, `RevisionPreviewUseCase`, `RevisionRecomputer`). Ulaz je `RevisionDraft` (`GeneratedPlan` + uloge dana + izmene + TM revizije + uzroci); engine računa van klase. Čisti `RevisionDates.effectiveFrom` i `RevisionDiffs` nemaju bazu ni sat.
  - **`effective_from`:** DB 5.4 pravilo, s tim da se i neodrađena sesija koja već ima zapis serije (preskočena serija ne pokreće sesiju, D182) računa kao započeta. Pri potvrdi predlog važi samo dok `effective_from >= danas` i dok ništa `>= effective_from` nije započeto (prošli dani se nikad ne menjaju); inače je ishod `Stale`.
  - **Potvrda** ide kroz `TransitionRunner` (ključ `confirm:plan_version:{id}:v{version}`, D102). Redosled u transakciji: korak 2 (uslovni `cycle.version`), 6, 4, 5, pa 7-9 kao efekti; isto kao DB redosled jer je sve jedna transakcija, a unique `(cycle_id, date, marker)` traži 4 pre 5. Korak 2 = 0 redova ili zastareo uzrok daje `rejected_stale` (predlog i uzroci `obsolete` u istoj transakciji, `StaleStateException` posle commit-a). Neispunjen korak 3 daje `rejected_guard` sa `GUARD_STALE_BASIS` preko engine guard-a `basedOnCurrent`, pa se predlog posle toga zatvara kao `obsolete`; oba ishoda su za ekran `RevisionDecision.Stale` ("Stanje se promenilo"). Nov `ReasonCode` nije dodat.
  - **Uzroci** se izvode iz baze: `phase_decision.plan_version_id`, `recovery_phase.plan_version_id` (vezuje se pri predlogu preko `RevisionCause`) i `plan_version_training_max` (TM revizije sa statusom `proposed`). Potvrda, odbijanje i zastarelost uzroka uzimaju ciljno stanje iz tabela `:engine` `state/` (`recovery_phase`: `scheduled` / `rejected` / `cancelled`). Odbijanje revizije odbija i uzroke (jedna odluka, F22.2). Nov predlog zatvara prethodni otvoren, ali ostavlja uzroke koje ponovo koristi.
  - **Kraj ciklusa:** `GeneratedPlan.endDate` pozivaoca je novi `cycle.planned_end_date` (čuva se u `diff_summary_json` kao `endAfter`); `cycle.end_date` je stvarni kraj i ne dira se. Pomeraj planiranog kraja pomera `macrocycle.planned_end_date` za isti broj dana (`macrocycle.version`).
  - **Ključ predloga** `propose:plan_version:{ciklus}:v{osnova}:{inputsHash}:{outputHash}` (hash celog izlaza, ne okrnjenog) daje idempotentan predlog i idempotentan bezbednosni put; `source = safety` potvrđuje odmah u istoj transakciji (greška poništava i predlog). `RevisionPreview` / `RevisionDiff` nose razlog, "pre → posle" i stanje za list "Potvrdi promenu" (`:app` `feature/revision`, `RevisionSheetHost`).
  - **Dopune zajedničkih mesta (samo dodavanje):** DAO upiti u `PlanDao`, `SessionDao`, `CycleDao`, `MacrocycleDao`, `InjuryDao`; `insertDayTree` / `insertGeneratedPlan` dobijaju opcione `trainingMaxRevisions` i `recoveryPhases`; `TransitionKeys.reject` i `proposePlanVersion`; `SessionContainer.planRevisionRepository`. Room entiteti i šema se ne menjaju (`1.json` nepromenjen).
- **Razlog:** Jedan tok za sve promene, atomičan i idempotentan, bez novog stanja u šemi; prošli i započeti dani se nikad ne diraju.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/{repo/PlanRevisionRepository.kt,revision/*,tx/TransitionKeys.kt,db/dao/*}`, `android/app/src/main/kotlin/dev/trening/app/{domain/revision/*,feature/revision/*,di/SessionContainer.kt}`, `strings_revision.xml`, testovi `repo/PlanRevision*Test`, `revision/*Test`, `feature/revision/*Test` (T059).


## D185-backup: tok restore-a, zamena baze i ključa otporna na pad (T061)

- **Kontekst:** TECH 7.6 i DB 7.2 opisuju restore u koracima, D127 daje redosled rotacije ključa (`db_key.bin.new`, `.pre-restore`), D114 i D121 granice čitanja. Nije bilo određeno ko drži fajlove tokom zamene, šta se dešava sa ViewModel-ima kad se sesija zatvori, ni koja lozinka postaje backup lozinka posle restore-a.
- **Odluka:**
  - **Čitanje kao tok:** `BackupContainer.readHeader(InputStream)` (pregled pre lozinke, noviji format/šema se odbijaju bez KDF-a) i `readFrom(InputStream, ...)`: GCM, gunzip i JSON (`EngineStorageJson`, D121) idu redom, bez niza celog fajla ni celog plaintext-a; u memoriji ostaje samo `BackupPayload` (jednom). Plaintext stiže pre provere taga, pa se payload vraća tek posle čitanja do EOF (tag, gzip trailer). Raspakovani tok je ograničen na 256 MiB.
  - **Šema backupa:** `RestoreSchema` čita `assets/schemas/<N>.json` (`createSql`, indeksi, `setupQueries` sa identity hash-om). `RestorePayloadValidator` proverava poznate tabele, tačan skup kolona, tip po afinitetu, `NULL`, sloj `plan_day` i da su `*_json` ispravan JSON; enum vrednosti i opsege proveravaju `chk_*` triggeri pri umetanju (ista pravila se ne pišu dvaput). Greške nose samo kod tabele/kolone, nikad vrednost.
  - **Privremena baza:** `RestoreDatabaseBuilder` pravi SQLCipher bazu (novi `dbKey`) u šemi backupa, `DbConstraints.reinstall`, jedna transakcija sa `PRAGMA defer_foreign_keys = ON`, redovi sa originalnim id-jevima po `BackupTableOrder.restore`, pa `foreign_key_check` i `integrity_check`. Constraint-i su funkcija verzije (`constraintsFor`); do T088 postoji samo v1, pa važe sve provere iz koda. Zatim `DatabaseOpener` otvara bazu Room-om (migracije do tekuće verzije). `app_meta` je nov (novi `installation_id`, `created_schema_version = N`); `restored_*` i audit `backup_restored` (`source = restore`, detalj `source_schema`) upisuju se tek posle potvrde (`RestoreStager.finalize`), u privremenoj bazi, pre zamene.
  - **Zamena (`RestoreSwap`, `RestoreFiles`):** (1) `db_key.bin.new` umotan Keystore ključem (jedan prompt); (2) živa baza (sa `-journal`/`-wal`/`-shm`) -> `trening.db.pre-restore`, privremena -> živa; (3) `db_key.bin.new` -> `db_key.bin` (atomski `ATOMIC_MOVE`); (4) `.pre-restore` se briše. Posle koraka 3 `.pre-restore` nema vrednost (stari ključ je prepisan), pa se briše odmah, a ne tek posle prvog otključavanja. Escrow, backup lozinka i `preferences` se upisuju posle zamene i ne poništavaju uspeh. I/O greška pre koraka 3 vraća staro stanje; neočekivan izuzetak usred zamene ostavlja fajlove kao posle pada, da ih sredi sledeći start.
  - **Oporavak pri startu (`RestoreSwap.settle`, poziva `KeystoreSessionOpener.hasStoredKey/unlock`):** nema `.new` -> briše se otpad (privremena baza, stari `.pre-restore`; `.pre-restore` bez žive baze se vraća); `.new` bez `.pre-restore` -> pad pre zamene, `.new` i privremena baza se brišu; `.new` + `.pre-restore` bez žive baze -> `.pre-restore` se vraća; `.new` + `.pre-restore` + živa baza -> `NEEDS_KEY_PROBE`: pri otključavanju jedan prompt odmotava `db_key.bin.new`, nova baza se otvara tim ključem (uspeh: `confirmNew`, ključ postaje važeći; kvar ključa/baze koji traži oporavak: `rollback`, vraća se stara baza i ide običan tok sa `db_key.bin`). Otkazan prompt i prolazne greške ne vraćaju staro. Dok proces sam radi restore (`markActive`), `settle` ne dira fajlove.
  - **Nema `createKek()` u običnom restore-u:** `createKek` zamenjuje Keystore ključ pod istim aliasom i pokvario bi stari `db_key.bin` pre nego što je zamena sigurna. Novi ključ se umotava postojećim KEK-om; `createKek` samo kad KEK ne postoji ili ga pozivalac traži (`recreateKek`, za `KljucNevazi` T070, gde se stari ključ ionako ne može odmotati).
  - **Sesija:** `SessionManager.replaceDatabase(block)` zatvara sesiju, čeka zatvaranje baze, drži `busy` (lock ekran ne pokreće otključavanje dok se fajlovi menjaju), izvršava posao i odmah otvara novu sesiju (`LockState.Unlocked`), pa korisnik posle restore-a bez drugog prompta završava na Danas. Radi i bez otvorene sesije (prvi start, `KljucNevazi`). Zaključavanje briše ViewModel-e ekrana, pa `RestoreBackupUseCase.commit` radi u opsegu procesa (`scope.async`) i preživljava nestanak ekrana.
  - **Lozinka:** lozinka iz backupa postaje backup lozinka aplikacije (`backup_pw.bin`) i osnova novog escrow-a (`DbKeyEscrow.create`, novi `dbKey`), pa automatski izvoz radi odmah; menja se u Backup podešavanjima (T069). SAF folder se briše (`AppPreferences.applyRestored`), korisnik ga bira ponovo. Primenjuju se samo poznati ključevi iz `PreferenceKeys.BACKED_UP` ispravnog tipa i opsega.
  - **Oporavak escrow-a i lozinke:** D195 dopunjuje redosled zamene i navodi preostalu granicu za DataStore podešavanja.
- **Razlog:** Redosled iz D127 plus stanje na disku koje samo kaže šta je sledeće daje oporavak bez zapisa o toku; jedan prompt pri potvrdi i bez drugog pri otključavanju posle restore-a. Tok bez kopija celog fajla ispunjava D114.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/restore/*`, `data/backup/BackupContainer.kt`, `data/prefs/AppPreferences.kt`, `data/security/KeyManager.kt` (`wrap`/`decryptCipher`/`unwrap` sa izvorom, `keyFile`), `android/app/.../feature/backup/{RestoreBackupUseCase,RestoreViewModel,RestoreScreen}.kt`, `lock/{SessionManager,SessionOpener}.kt`, `di/AppContainer.kt`, `core/designsystem/.../TgTextField.kt` (`visualTransformation`), testovi `data/.../restore/*`, `BackupStreamReadTest`, `AppPreferencesRestoreTest`, `app/.../RestoreBackupUseCaseTest`, `SessionManager{Replace,CloseFailed}Test`, instrumentovani `RestoreSwapInstrumentedTest` (T061).

## D186-app: ekran Trening i tajmer zajedno, odlaganje auto-locka (T062)

- **Kontekst:** T054 je ostavio kuku `SetCheckedListener`, a T055 ekrane tajmera sa `Connected*` varijantama. T062 ih povezuje: pauza posle cekiranja, EMOM i beep ekrani, sigurnosni stop, servis tajmera i odlaganje zakljucavanja (TECH 6.2, 8.1, 8.2). Nejasno: kad pocinje i staje sesija tajmera, kako EMOM adresira serije, ko cuva "broj cekiranih intervala", kako se sklanja list pauze.
- **Odluka:**
  - **`TreningTimers`** (`feature/trening/`) je jedino mesto koje zove `TimerController`: posle upisa serije `TreningViewModel` ponovo cita dan, pa tek onda zove `onSetChecked(dan, kljuc, indeks, edit, dayCompleted)`. Prvo cekiranje pokrece servis (`startSession`) i, preko `afterSet` / `restPlan` (T035), pauzu iz plana; izmena vec cekirane serije (`edit = true`) samo obezbedi servis i ne dira tajmer koji radi (F22). Kaznena serija nema pauzu; dok radi EMOM, cekirani intervali ne pokrecu pauzu; u superset, kompleks, kruzni, talas i ABS blokovima pauza ide tek kad je krug gotov (kao PWA). `po_ponavljanju` cita ponavljanja referentne stavke (stvarni broj, inace cilj).
  - **Kraj sesije tajmera:** poslednja potrebna serija (`dayCompleted`) ili zatvaranje dana komandom ("Zavrsi trening", preskakanje) zove `endSession()`; pri otvaranju ekrana zatvoren dan gasi samo sesiju ciji tajmer pripada tom danu. Servis ionako staje 15 min posle poslednjeg aktivnog tajmera (T044).
  - **Neuspeh pokretanja servisa** (`IllegalStateException`, `SecurityException`) se hvata i loguje samo kodom `timer_start_failed`; upis serije se nikad ne obara zbog tajmera.
  - **EMOM:** dugme bloka ("Pokreni" / "Nastavi EMOM" / "EMOM odrađen") pokrece `startEmom` od prvog intervala sa neuradjenom serijom, sa pripremom od 10 s (kao PWA). `EmomTimerState.blockId` je **pozicija bloka**, a `EmomSet.planItemId` **pozicija stavke** (ID reda prelazi sa plan stavke na snapshot stavku posle prvog tapa i ne bi preziveo ubijen proces; D180). Cekiranje intervala upisuje preostale neuradjene serije intervala bez menjanja vec cekiranih. Novi `TimerController.markEmomChecked(indeks)` cuva broj cekiranih intervala u tajmeru (T055 ga je prikazivao, ali ga niko nije azurirao).
  - **Beep:** blok `test` sa protokolom `beep` dobija "Pokreni beep test" (priprema 10 s, `BeepTimerState`); ekran javlja poslednji zavrseni nivo kao poruku na ekranu Trening. Upis rezultata u `test_result` radi ekran testa (T063), jer ovaj ekran nema bateriju testova.
  - **Prikaz:** pauza je list (`ConnectedRestTimerSheet`), EMOM i beep su ekran preko celog ekrana (`TreningTimerHost`); svi imaju "Prijavi problem" (F6.5), a gornja traka ekrana Trening ostaje sa bezbednosnim stopom. Zatvaranje lista (ili "nazad" na EMOM/beep ekranu) samo sklanja ekran; tajmer radi dalje, a traka "Tajmer u toku" (dugme 56dp) ga vraca. Stanje sklonjenog tajmera se pamti po ID-ju tajmera (`rememberSaveable`), pa novi tajmer opet otvara ekran.
  - **Odlaganje auto-locka:** `TrainingLockDeferral` (`lock/`) vezuje `SessionManager.setLockDeferral` za `TimerController.sessionRunning` i zove `onDeferralEnded()` kad sesija prede iz aktivne u zavrsenu. Veze se u `AppContainer.sessionManager`. Najvise 3 h drzi `LockPolicy.shouldAutoLock` (T034); posle kraja sesije zakljucavanje je opet normalno. `AppContainer` dobija opcioni `controllerOverride` (testovi).
  - **Notifikacione akcije** (+15 s, Preskoci, Pauza) menjaju isto stanje kontrolera koje ekran posmatra (`controller.state`), pa ih ekran odmah prikazuje bez dodatnog koda.
- **Razlog:** Jedan sledeci korak bez gubitka stanja (F22.2), tajmer tacan i pri ugasenom ekranu, a baza ne ostaje zakljucana usred treninga ni zauvek otkljucana.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/trening/{TreningTimers,TreningTimerHost,TreningViewModel,TreningModel,TreningParts,TreningScreens,TreningDependencies}.kt`, `lock/TrainingLockDeferral.kt`, `di/AppContainer.kt`, `timer/service/TimerController.kt`, `res/values/strings_trening.xml`, testovi `feature/trening/TreningTimerTest`, `lock/TrainingLockDeferralTest`, instrumentovani `feature/trening/TreningTimerInstrumentedTest` (T062).

## D187-ui: "Danas": snimak iz jedne transakcije, StateReconciler i tumačenje činjenica (T060)

- **Kontekst:** `TodaySnapshot` (T024) traži činjenice koje nijedan dokument ne preslikava na tabele jednoznačno (kraj testa, unos posle treninga, upozorenje lakta, kraj ciklusa), a D101/DB 5.1 traže `StateReconciler` pre čitanja bez da kažu koje tačno prelaze radi.
- **Odluka:**
  - `TodayReader` (`:data` `repo/`) čita sve u jednoj `withTransaction` i vraća `TodayState(snapshot, view)`; upiti koje DAO-i nisu imali su u novom `TodayDao` (samo upiti i uslovni upisi isteka, registrovan u `TreningDatabase`). Backup činjenice (DataStore) ulaze kao `BackupFacts`; `PreferenceBackupFacts` (u `TodayLoader`) ih čita iz `AppPreferences` pa baneri za backup rade odmah, T069 samo dopunjuje poruke i dugmad.
  - Tumačenja: dan testa je gotov kad je zaključana baterija ciklusa (`initial`, u retestu `retest`); tada je `todaySessionStatus = completed` i `postWorkoutDone = true`. Unos posle treninga je gotov kad sesija ima `session_rpe` ili bol sa `moment = posle`. `retestReady` = ciklus `retesting` bez zaključane retest baterije; `cycleEndPending` = zaključana retest baterija, ili nema aktivnog ciklusa a makrociklus ima završen/prekinut ciklus. `elbowMode` = aktivno stanje lakta (`status = active`); `elbowWarning` = bol lakta >= 4 u poslednja 3 dana (Sistem 13.4). `planChangedToday` = ima `plan_adjustment` vezanih za današnji dan ili sesiju; razlozi se grupišu, a `sets` argument je zbir uklonjenih serija iz doza pre/posle.
  - Otvoreni predlozi nose prioritet iz DB 5.1 (faza 1, oporavak 2, TM 3, plan 4, dodatna vežba 5, makrociklus 6).
  - `StateReconciler` (`:data` `tx/`) radi pre čitanja, svaki korak je zaseban prelaz kroz `TransitionRunner` sa ključem `auto:…:{datum}`, uz proveru uslova unapred (nema `rejected_guard` redova svaki dan): `training → deload` (nedelja `deload`/`lakat_deload`/`reaktivni_deload`), `deload → training`, `training → taper`, `training|deload|taper → retesting` (nedelja `retest`; samo bez nerešenog bezbednosnog događaja i bez procene povrede, spremnost je `standard`, dnevna procena je na danu testa), makrociklus `active → review` kad nijedan ciklus nije u toku a bar jedan je završen/prekinut, i `expired` za otvorene predloge čiji `based_on_version` nije verzija roditelja (plan i oporavak: `cycle.version`, faza lakta: `injury_state.version`, revizija makrociklusa: `macrocycle.version`). TM i dodatna vežba nemaju `based_on_version`, pa ne ističu.
  - UI: glavna akcija (56dp) je zakucana uz dno ekrana, ostalo (baneri, kartica akcije, ciklus, dan, promena) se skroluje, pa je dugme vidljivo i na `fontScale` 2.0. Rute: bezbednost → `PrijaviProblem`, procena/jutarnji bol/faza lakta → `Lakat`, predlog plana → `RevisionSheetHost` (T059) na samom ekranu, TM/dodatna vežba/makrociklus → tab Plan, retest → `TestDan` (prvi dan testa), evaluacija → `Evaluacija`, odmor → tab Plan. Stari testovi koji su tražili placeholder `Danas` sada traže `DANAS_SCREEN_TAG`.
  - Merenje (emulator `Pixel_9_Pro_XL`, SQLCipher, 4 ciklusa, ~455 dana plana, ~200 sesija): otvaranje baze + prvi prikaz glavne akcije posle komponovanog zaključanog ekrana ~0,4 s; hladan Compose (bez prethodnog ekrana) ~1,5 s.
- **Razlog:** Činjenice su najbliže D101/DB 5.1 i Sistemu, bez novih tabela; reconciler je idempotentan po ključu.
- **Fajlovi:** `android/data/.../db/dao/TodayDao.kt`, `repo/{TodayReader,TodayState}.kt`, `tx/StateReconciler.kt`, `android/app/.../feature/danas/*`, `strings_danas.xml`, testovi u `data/.../repo`, `data/.../tx`, `app/.../feature/danas`.

## D188-ui: Wizard II: oprema, mišićne grupe, raspored i horizont (T064)

- **Kontekst:** T064 dodaje korake `equipment`, `muscles`, `schedule` i `horizon` na T057 okvir (D103, D181). PRD F13.3, F20.1 i F3.4 ne kažu šta je "potvrda" podrazumevanih mišićnih grupa, koje vrednosti oprema ima pre unosa, koliko grupa se nudi ni koji datum početka je dozvoljen.
- **Odluka:**
  - **Nacrt:** nova polja idu na kraj `WizardPayload` (`equipment`, `muscles`, `schedule`, `horizon`), sva sa podrazumevanim vrednostima; stari nacrti se čitaju bez migracije. Ništa se ne upisuje u `equipment_item`, `specialization_target` ni profil pre `proposal` (T075). T075 čita izvedena svojstva: `equipmentItems` (kolone DB 3.1: `kind`, `loadG` u gramima, `quantity`, `heightCm`, rang gume = položaj na spisku od najlakše), `specializationTargets` (`SpecializationDraft`, izvor `engine`), `resolvedSchedule` (svih 7 dana), `horizon.weeks` i `horizon.startDate(today)`.
  - **Oprema:** sipka za zgibove i razboj su unapred uključeni (Sistem ih pretpostavlja), niska šipka je isključena (uključena = visina 100 cm, korak 5, 5-200). Bučice: tačna težina jedne bučice u kg ("7,5" ili "7.5", najviše dve decimale, 0,25-100 kg, bez duplikata, najviše 20), količina 1-10 (podrazumevano 2 = par). Gume: naziv do 30 znakova, bez duplikata (bez obzira na velika slova), najviše 10, rang = redosled unosa. Visine oslonca 5-200 cm, najviše 8. Korak uvek dopušta "Dalje" (oprema je opciona).
  - **Mišićne grupe:** nude se svih 15 grupa iz `MuscleGroup`, prioritet "Ne ističem" / održavanje / razvoj / visok. Podrazumevani profil (`chest_upper` i `delt_side` visok) se prikazuje unapred popunjen, ali `MuscleAnswers.targets == null` dok korisnik ništa ne izmeni, a `confirmed` postaje `true` tek pri "Dalje" na ovom koraku (`WizardViewModel.next` poziva `confirmMuscles`). Do potvrde `specializationTargets` je prazan. Prazan izbor (nijedna grupa) je dozvoljen i potvrđuje se kao prazan. Ekran iskreno kaže da engine za sada razvija samo gornji deo grudi i srednje rame (`ApplySpecialization`), ostale grupe se samo pamte.
  - **Raspored:** podrazumevano pon gornji, uto noge, sre odmor, čet gornji, pet noge, sub gornji, ned odmor. Provera `ScheduleCheck.problems` daje spisak problema (broj gornjih dana 2-4, dana nogu 1-2, uz lakat dva gornja dana zaredom uključujući nedelja-ponedeljak) kao jednostavan srpski tekst koji blokira "Dalje"; test poredi je sa `validateSchedule` za svih 3^7 rasporeda u oba režima. Pregled mapiranja koristi `slotOrder` (T015): slot 1 je prvi gornji dan posle odmora, redosled slotova gornjeg dela i nogu, pred-teški dan (vuča do 75%), i uz lakat napomena da treći gornji slot sadrži samo EMOM >= 60 s. Lakat uključen kasnije (povratak na raniji korak) proverava se ponovo na koraku rasporeda.
  - **Horizont i početak:** 12, 26 (podrazumevano) ili 52 nedelje. Datum početka je polje `d.M.gggg` unapred popunjeno prvim sledećim ponedeljkom posle današnjeg (`StartDate.nextMonday`; ako je danas ponedeljak, onaj za nedelju dana). `startDateText == null` znači "nije menjano" pa podrazumevani datum prati današnji; kad korisnik ukuca tekst, važi njegov. Dozvoljen je svaki datum od danas do 366 dana unapred (pre toga greška, ponedeljak nije obavezan: samo napomena), prikazuje se i okvirni kraj (početak + nedelje, samo orijentir po PRD F13.3). Dugme "Vrati na sledeći ponedeljak".
  - **UI:** izbor jedne opcije (prioritet, tip dana) su cipovi u redu koji se prelama (`WizardChipChoice`): izabrani ima kvačicu i tekst, opis za TalkBack je "Dan: opcija", meta >= 48dp. Spiskovi imaju tekst "Ukloni" sa opisom stavke.
- **Razlog:** Nacrt bez ranog upisa (D181) i jedna atomska potvrda u T075; potvrda podrazumevanih grupa pri "Dalje" ispunjava "sačuvano samo posle potvrde" bez dodatnog dugmeta (jedna glavna akcija po koraku).
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/wizard/{WizardSetupAnswers,EquipmentStep,MusclesStep,ScheduleStep,HorizonStep,WizardControls,WizardPayload,WizardFlow,WizardViewModel,WizardScreens}.kt`, `res/values/strings_wizard.xml`, testovi `WizardSetupLogicTest`, `WizardScreenTest`, `WizardLogicTest` (T064).

## D189-ui: Istorija završenih ciklusa, brojevi i pregled samo za čitanje (T065)

- **Kontekst:** PRD F10 traži listu završenih ciklusa i makrociklusa sa rezultatima pre/posle (samo uporedivi protokoli, F19.1), procentom odrađenih serija (baseline / adjusted / actual), prioritetima i razvojnim nedeljama po cilju, i otvaranje starog ciklusa samo za čitanje. Ni jedan dokument ne definiše tri imenioca ni kako se prepoznaje lakat režim prošlog ciklusa (`inputs_json` se ne parsira, DB 1.5).
- **Ruta:** `Istorija` je u grafu taba Plan (`istorijaDestinations`, paket `feature/istorija`); ulaz je dugme "Istorija ciklusa" na vrhu Plana. Napredak (T066) isti ekran otvara rutom `Istorija`. Stari ciklus se otvara rutama `PlanCycle(id, readOnly = true)` → `PlanWeek` → `PlanDay`, koje prenose `readOnly`; ekrani Plana ga prikazuju trakom "samo za pregled" i `PlanPage` ne iscrtava `editActions` kad je `readOnly`. Nova akcija izmene na ekranima Plana (npr. T067) mora ići kroz `editActions`. Nije uveden `CompositionLocal` jer ktlint dozvoljava samo tokene design systema.
- **Lista:** završeni su ciklusi `completed` i `aborted` (prekinut ima značku "Prekinut"); grupišu se po makrociklusu (najnoviji prvi), makrociklus bez završenog ciklusa se ne prikazuje. Prioriteti ciklusa dolaze iz revizije makrociklusa na kojoj je planiran, a makrociklusa iz važeće revizije. Razvojne nedelje po cilju su zbir `development_weeks` završenih ciklusa.
- **Uporedivost:** rezultat pre = posmatranja `initial_battery_id`, posle = `retest_battery_id`. Poredi se samo `observed` vrednost (beep nivo ili ponavljanja) istog testa sa istim `conditions_hash`, metodom, protokolom, verzijom i vežbom (i bez zapisane `not_comparable` veze). Inače je to "nova referenca" bez razlike i %, a test bez retesta je "nije ponovo testirano". % = `round(razlika / pre × 100, 1)`, pola naviše kao u web referenci.
- **Serije:** tri procenta dele isti brojilac, čekirane serije (`set_log.done`), a imenioci su: baseline = serije početne verzije plana, adjusted = snapshot sesije gde postoji, inače važeći dan plana, actual = snapshot započetih sesija (`in_progress`, `completed`, `partial`). Bezbednosno prekinute serije (`cancelled_from_set`) se ne računaju u adjusted i actual. Dani posle `end_date` (ili `planned_end_date`) se ne računaju. Brojanje koristi `engine.session` (`daySetCount`, `dayProgress`), isto kao status dana.
- **Lakat režim prošlog ciklusa:** bar jedan dan plana (baseline, važeći ili snapshot) ima `elbow_phase`; engine ga upisuje samo u lakat režimu.
- **Razlog:** čisto čitanje iz Rooma bez engine-a i bez generisanja; imenioci prate tri nivoa plana iz DB 3.5.
- **Fajlovi:** `android/data/.../repo/{HistoryRepository,HistoryMath}.kt`, DAO upiti `CycleDao.closedCycles`, `SessionDao.sessionsOfCycle`, `android/app/.../feature/istorija/`, `feature/plan/{PlanNavigation,PlanScreens,PlanDayScreen}.kt`, `strings_istorija.xml`, testovi `HistoryMathTest`, `HistoryRepositoryTest`, `IstorijaTest`.

## D190-ui: Napredak: ProgressReader, uporedive serije, tri sloja volumena (T066)

- **Kontekst:** PRD F22/F5.4/F16.3/F19.1 traže statistiku bez rekorda iz procene, bez zbira različitih protokola, sa baseline/adjusted/actual i bez predviđanja. Nije rečeno kako se grupišu testovi, šta je "gustina", šta je uporedivo za pomoćne vežbe i bol, ni kako se tretira namerno smanjenje.
- **Odluka:**
  - `ProgressReader` (`:data` `repo/`, upiti u novom `ProgressDao`, registrovan u `TreningDatabase`) čita sve u jednoj transakciji, samo zaključane baterije (`test_battery.status = locked`); čista logika je u `:data` `progress/` (bez Rooma, testabilna). Ne zove engine pipeline; `today` je ulaz (nedelje koje nisu počele se ne prikazuju).
  - **Test serija** = isti test + protokol (`method`, `protocol_code`, verzija) + vežba + `conditions_hash` + beep interval (iz sačuvanog bloka `emom_interval_sec`, inače `TEST_DEFS.intervalSec`). Rekord je najbolja *posmatrana* vrednost (`observed_reps`/`observed_level`) u poslednjem uporedivom segmentu; `estimated_max` je samo odvojena oznaka "Procena (nije rekord)". Zapis sa `conditions_hash = "-"` ima vrednosti ali nema rekord ni poređenje. `new_reference`/`not_comparable` počinje novi segment. Odloženi/neizvedeni testovi se samo broje.
  - **Training max** je zaseban odeljak (potvrđene revizije po bazi, oznake izvedeno/konzervativno), nikad u istoj seriji kao rezultat testa.
  - **Bol:** najjači bol regije po nedelji (ponedeljak); promena samo za dve uzastopne nedelje sa unosima (nedostatak unosa nije oporavak, F16.3). **Tolerisano:** cela istorija `tolerated_reference` po vežbi i varijanti, kao referenca.
  - **Volumen/gustina po porodici** (vuča, potisak, noge; stomak/HIIT van): serije se broje istim funkcijama kao status dana (`statusSetCount`, bez penalty stavke, prekinute serije `cancelled_from_set` ne ulaze u prilagođeni plan), ponavljanja i izdržaj iz `setTarget`, gustina = prosečna *planirana* pauza po seriji (pravilo kao budžet engine-a: EMOM interval - rad, inače `rest_sec × (serije - 1)`); stvarna pauza se ne čuva pa se ne izmišlja. Slojevi: baseline = baseline verzija, adjusted = snapshot sesije ako postoji inače važeći dan, actual = čekirane (`done`) serije. Ostvarenost je urađeno / prilagođeno (nedelja u toku: ne računa se); procenat prvobitnog plana je samo informacija uz tekst da namerno smanjenje nije neuspeh.
  - **Dodatne vežbe:** serije sa `role = accessory`, niz po (vežba, varijanta, guma, visina oslonca); promena težine ili ponavljanja samo između poslednja dva izvođenja; "bez promene" (stagnacija) tek posle 3 uporediva izvođenja.
  - **Prioriteti:** nedelja razvoja (`trening`) je odrađena kad ima završen ili delimičan trening; planirane su `development_weeks` ciklusa po cilju, uz ciljni udeo iz važeće revizije makrociklusa.
  - **UI:** jedan skrol sa karticama po odeljku, sažet prikaz (3 reda, "Prikaži sve"), svaka promena je i reč (Veće/Isto/Manje), `fontScale` 2.0 bez horizontalnog skrola; ulaz "Istorija ciklusa" (T065) otvara `Istorija`. Tekstovi su u `NapredakText` (čiste funkcije) i `strings_napredak.xml`.
- **Razlog:** Najbliže PRD F19.1/F19.2/F22 i Sistemu 12.1, jedna osnova brojanja serija sa ekranom Trening, bez novih tabela i bez promene šeme.
- **Fajlovi:** `android/data/.../db/dao/ProgressDao.kt`, `progress/*`, `repo/ProgressReader.kt`, `android/app/.../feature/napredak/*`, `strings_napredak.xml`, `SessionContainer`, testovi `ProgressReaderTest`, `NapredakScreenTest`, `AppNavigationTest` (T066).

## D191-ui: ekran TestDan: lista testova, unos rezultata, beep i guma (T063)

- **Kontekst:** T063 puni `TestDan(date)` (PRD F2, F19, TECH 5.5, DB 3.4). Nejasno: odakle ekran uzima testove dana (nije jos postojao tiket koji upisuje plan dane test nedelje), kako se racuna `conditions_hash`, kako se beep rezultat upisuje kad se beep blok pokrece i sa ekrana Trening (T062 samo prijavljuje nivo porukom), kako se prikazuju lakat varijanta, guma i izvedene vrednosti.
- **Odluka:**
  - **Baterija po datumu:** `TestDao.batteryCovering(date)` (najnovija nije-otkazana baterija ciji `[start_date, end_date]` pokriva datum). Testovi dana se ne citaju iz `plan_day`, nego se racunaju iz engine-a: `TestWeekTemplate.days` (dan = pomak od `start_date`; lakat varijanta po danu u nedelji, jer testovi idu na upper slotove rasporeda) i `resolveTests` (T028) nad zapisima baterije; prikazuju se samo testovi koje `resolveTests` trazi (i, ako je `required_codes_json` JSON niz kodova ili objekata sa `testCode`, samo oni iz njega; nepoznat oblik ne filtrira). Dan bez testova (odmor, dan 7) je **pregled** svih testova nedelje sa izmenom, jer je to dan provere (Sistem 2.2). Lakat rezim = aktivna epizoda povrede lakta, faze iz `injury_state`.
  - **Stanja kartice:** unesen (`observation` je `observed`), odlozen/izostavljen (`resolveTests` status; odlozeni su samo oznaceni sa razlogom, izostavljeni su jedan red teksta), preuzet iz prethodnog zakljucanog retesta (`reusedFrom`, ne ponavlja se), za unos. Izvedene baze (`derivedFrom`) su u posebnom odeljku "Izvedene vrednosti", uvek oznacene kao izvedene i nikad kao izmerene.
  - **Unos:** `TestObservationRepository` (`:data/repo`, `SessionContainer.testObservationRepository`) upisuje jedan red po `(baterija, test)`; izmena je dozvoljena dok baterija nije `planned`/`in_progress` (zakljucana ili otkazana vraca `BatteryClosed`, a trigger `imm_test_observation_locked` je druga linija odbrane). Prvi upis pokrece bateriju `planned -> in_progress` kroz `TransitionRunner` (kljuc `auto:test_battery:{id}:to_in_progress:{datum}:v{verzija}`); izmene posmatranja ne prolaze kroz runner da ne pune audit na svaki unos. Rezultat: `observed_reps` (ili `observed_level` za beep), `reported_rir` samo za submaksimalni test i kalibraciju (obavezan), `estimated_max = reps + RIR` (ekran ga pise kao "Procena, nije izmeren rekord"), `band_label`, `body_mass_g` iz `body_metric` istog dana ako postoji, `observed_at` iz sata aplikacije. `session_id` i `plan_block_id` ostaju prazni (dan testa nema snapshot sesije).
  - **Uslovi i uporedivost (`:engine` `trainingmax/TestConditions.kt`):** `testConditionsKey` = `v1|test|protokol|vezba|pauza|tempo|guma|visina` (guma bez razlike velikih slova), `TEST_PROTOCOL_VERSION = 1`, `estimatedMax`, `normalizeBandLabel` (<= 40 znakova), `testComparability` (bez prethodnog ili drugi protokol = nova referenca, isti kljuc = uporedivo, drugi = neuporedivo). Referenca je poslednji uradjeni zapis istog testa u ranijoj bateriji. `TestRecord.bandLabel` se sada cuva i cita u mapperu (`TestMappers.kt`), da `resolveTests` vidi gumu.
  - **Guma (F2.4):** rezultat ispod minimuma bez oznake gume (`resolveTests.bandRetest`) pokazuje upozorenje na kartici i dugme "Upiši test sa gumom" (prazno polje rezultata, oznaka gume kao tekst); sa oznakom upozorenje nestaje. Test sa gumom zamenjuje raniji pokusaj u istom redu.
  - **Lakat varijanta:** kartice samo dozvoljenih testova (`TestWeekTemplate` + `resolveTests`), upozorenje "Lakat: vuča se testira submaksimalno", RIR je obavezan (skala 0-5, cilj bar 2). Engine uputstvo `testInstructions(code, rir)` kaze "tehnicki otkaz" za lakat, pa se za `submaks_rir` i `kalibracija` koristi tekst iz `feature/test/TestTexts.kt` ("submaksimalni test, ne do otkaza", test zakljucan da nigde ne sadrzi "tehnic*"); engine tekst ostaje nedirnut zbog parity-ja.
  - **Beep:** `TestDanScreen` koristi isti `TreningTimers` / `TreningTimerHost` kao Trening (nema nove timer logike); `TreningTimers.startBeepTest(code, ownerId, title)` je izdvojen iz `startBeep`. Kad tajmer javi "Nisam stigao", poslednji zavrseni nivo se **automatski upisuje** (`TestDayRepository.recordBeep`), na ekranu TestDan i na ekranu Trening (`TreningScreen.onBeepResult`, poruka kaze da je nivo upisan); rucna ispravka je obican unos dok baterija nije zakljucana. Beep nema RIR ni minimum.
  - **Telesna masa:** neobavezno polje (kg, 30-250) pise `body_metric` za taj dan; kopira se u `body_mass_g` kasnije upisanih rezultata.
  - **Ne radi se ovde:** "Zaključaj rezultate" i plan (T082); `nextGoal` retesta (T086; za sada cilj ciklusa); upis redova baterije i plan dana test nedelje (T075).
- **Razlog:** Jedan sledeci korak, deterministicko ponasanje iz engine-a, rezultat beep testa se nikad ne gubi, a lakat varijanta ne zove submaksimalni test "tehnickim otkazom" (F2.6, F19.2).
- **Fajlovi:** `android/engine/.../trainingmax/TestConditions.kt`, `android/data/.../repo/TestObservationRepository.kt`, `TestDao.kt`, `TestMappers.kt`, `android/app/.../feature/test/*`, `feature/trening/{TreningTimers,TreningScreens,TreningDependencies}.kt`, `di/SessionContainer.kt`, `res/values/strings_test.xml`, `strings_trening.xml`.

## D192-ui: Plan kao vremenska linija makrociklusa, prekid ciklusa i odbacivanje okvirnog ciklusa (T067)

- **Kontekst:** PRD F4.3 traži da koren taba Plan prikaže makrociklus sa stvarnim i okvirnim datumima faza, trenutnu poziciju i akcije izmene; DB 5.9 daje `* → aborted` i `proposed → discarded` ("nova revizija makrociklusa"), ali ne kaže šta se dešava sa otvorenim predlozima, kako se računaju datumi okvirnih ciklusa kad se aktivan ciklus pomeri, ni šta tačno znači odbacivanje jednog ciklusa usred niza.
- **Odluka:**
  - **Čitanje** (`:data` `MacrocycleTimelineRepository`): aktivan makrociklus (inače poslednji), važeća revizija, neodbačeni ciklusi (`plan_marker = 1`) sa okvirnim oblikom iz `planned_cycles_json` (po rednom broju) i važećim nedeljama plana. Greška čitanja JSON-a druge verzije daje prikaz bez okvirnih faza. Prikaz (`:app` `PlanTimelineBuilder`) je čista funkcija nad tim i današnjim datumom.
  - **Datumi:** počeo ili prekinut ciklus nosi stvarne datume; kraj ciklusa u toku je kraj poslednje nedelje važećeg plana, pa odloženi retest ili dodata nedelja odmah pomera kraj. Okvirni ciklus se nadovezuje: početak = kraj prethodnog minus 6 dana (retest nedelja prethodnog je test nedelja sledećeg), trajanje je iz okvirnog plana; posle prekinutog ciklusa počinje dan posle prekida. Sačuvani `planned_*` datumi okvirnih ciklusa se ne prepisuju. Okvirni razvoj prikazuje lakat deload nedelje unutar razvoja ("od toga lakat deload N"), jer redosled ne čuva ni revizija ni ciklus; faze počelog ciklusa dolaze iz `plan_week` (uzastopne nedelje iste vrste su jedna faza).
  - **Cilj:** za počet ciklus je "Zaključan cilj" (`cycle.goal`), a "Planirani cilj" se pokazuje odvojeno samo kad se razlikuje; za okvirni ciklus je samo planirani, uz napomenu da se potvrđuje na retestu. Okvirni je ciklus iza prvog koji još nije počeo (tekst "Okvirni ciklus", ne samo boja).
  - **Pozicija:** ciklus X od Y, faza i nedelja u njoj, "Razvoj: nedelja A od B" kroz sve razvojne faze, nedelja makrociklusa; pre početka broj dana; bez ciklusa u toku "Danas ti predlaže sledeći korak".
  - **Prekid** (`CycleLifecycleRepository.abort`, `AbortCycleUseCase`): jedna potvrda na ekranu, jedna komanda kroz `TransitionRunner` (`ABORT`, ključ `abort:cycle:{id}:v{version}`, izvor `user`): `aborted`, marker aktivnosti skinut, `end_date` = danas (ne pre početka), jedan `audit_log` red (`cycle_abort`). U istoj transakciji se zatvaraju otvoren predlog plana (`obsolete`) i otvoren predlog prelazne faze (`cancelled`) tog ciklusa, jer `StateReconciler` istek proverava samo za aktivan ciklus. Sesije, serije i plan ostaju; sesija u toku se ne prekida. Makrociklus prelazi u `review` pri sledećem učitavanju Danas (D187). Dupli tap vraća sačuvan rezultat; zastarela verzija je `Stale`; već prekinut ciklus je `NotAllowed`.
  - **Odbacivanje** (`discardProvisional`, `DiscardProvisionalCycleUseCase`): odbacuje izabrani okvirni ciklus **i sve okvirne posle njega** (nema rupe u nizu, a kasniji ciklusi zavise od prethodnih; ponuđeno samo kad su svi od izabranog nadalje `proposed`, a bar jedan raniji ciklus ostaje). Jedna transakcija: otvorena revizija makrociklusa postaje `obsolete`, nova revizija (`user_choice`, izvor `user`, isti prioriteti i ulaz, `planned_cycles_json` samo preostali ciklusi) se potvrđuje kroz `TransitionRunner` (`macrocycle_revision` `CONFIRM`, ključ `discard:cycle:{prvi odbačen}:v{version}`), makrociklus pokazuje na nju (`setCurrentRevision`, kraj = kraj poslednjeg preostalog ciklusa), ciklusi dobijaju `discarded` (`plan_marker` NULL) uz audit `cycle_discarded`, a makrociklus `macrocycle_revision_applied`. Svaki neuspeh (zastareo upis, odbijena mašina) poništava celu transakciju.
  - **UI:** koren Plana je `PlanPage` sa dugmetom "Istorija ciklusa" (T065) na vrhu, karticama pozicije i makrociklusa i karticom po ciklusu (dodir otvara `PlanCycle`, T052). Akcije izmene idu kroz `PlanPage(editActions)` (T065, pa ih arhivski prikaz nema): "Prekini ciklus N" i "Odbaci okvirni ciklus N", svaka sa jednim `TgConfirmDialog`-om; rezultat je `TgAlert` (prekinut, odbačen, stanje se promenilo, nije moguće, nije sačuvano).
- **Razlog:** Jedna nova revizija i jedan audit po komandi drže istoriju proverljivom; nadovezivanje datuma zadržava PRD pravilo da se odloženi retest pomera okvirne datume bez diranja prošlosti, a odbacivanje do kraja izbegava rupe i ponovno računanje ciljeva koje pripada retestu (T042).
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/{repo/MacrocycleTimelineRepository.kt,repo/CycleLifecycleRepository.kt,tx/TransitionKeys.kt}`, `android/app/src/main/kotlin/dev/trening/app/{domain/plan/CycleActionUseCases.kt,feature/plan/{PlanTimeline,PlanTimelineViewModel,PlanTimelineScreen,PlanDependencies,PlanNavigation}.kt,di/SessionContainer.kt}`, `res/values/strings_plan.xml`, testovi `data/.../repo/CycleLifecycleRepositoryTest`, `app/.../feature/plan/{PlanTimelineBuilderTest,PlanTimelineScreenTest,PlanBrowseTest}` (T067).

## D193-plan: prekid ciklusa zatvara započete treninge (T092)

- **Kontekst:** D192 je ostavljao započete sesije otvorene posle prekida ciklusa.
- **Odluka:** Prekid ciklusa zatvara svaku njegovu `in_progress` sesiju kao `partial`, sa vremenom završetka i razlogom `user_stop`. Svaka dobija audit `session_closed_by_cycle_abort` u istoj transakciji kao prekid. Planirane, spremne i prilagođene sesije zadržavaju status. Komanda vraća ID-jeve dana zatvorenih sesija i pri ponavljanju istog zahteva. Aplikacija gasi aktivni tajmer ako pripada jednom od tih dana. Dijalog prikazuje upozorenje kada ciklus ima trening u toku.
- **Razlog:** Započete sesije ostaju vidljive kao delimične u istoriji. Nezapočete sesije ne ulaze u ostvarenje kao delimični treninzi.
- **Fajlovi:** `CycleLifecycleRepository.kt`, `MacrocycleTimelineRepository.kt`, `CycleActionUseCases.kt`, `PlanTimelineScreen.kt`, `strings_plan.xml`.

## D194-timer: vlasništvo nad tajmerom dana ili baterije (T092)

- **Kontekst:** TestDan i Trening koriste isti servis tajmera, a ID baterije može biti isti kao ID dana plana.
- **Odluka:** Uz ID se čuva `TimerOwner` (`PLAN_DAY` ili `TEST_BATTERY`). Prikaz i zatvaranje dana proveravaju vlasnika i ID. Stariji zapisi bez vlasnika dobijaju `PLAN_DAY`. Restore gasi sesiju tajmera i čisti njegovo sačuvano stanje posle zatvaranja baze, pre zamene fajlova. Otkazan prompt i zauzeta kapija ne pokreću gašenje.
- **Razlog:** Aktivni tajmer je vezan za tačan ekran i ne prelazi u restauriranu bazu.
- **Fajlovi:** `ActiveTimer.kt`, `TreningTimers.kt`, `TreningTimerHost.kt`, `TestDanViewModel.kt`, `RestoreBackupUseCase.kt`.

## D195-backup: oporavak escrow-a i backup lozinke zajedno sa ključem (T092)

- **Kontekst:** D185 je upisivao escrow i umotanu backup lozinku nakon zamene baze i ključa. Pad procesa u tom prozoru mogao je ostaviti važeći ključ bez odgovarajućeg escrow-a.
- **Odluka:** Posle finalizacije privremene baze pišu se `db_key_escrow.bin.new` i `backup_pw.bin.new`, uz postojeći `db_key.bin.new`. Greška pri pisanju escrow-a prekida restore ishodom `STORAGE` pre zamene. Ako umotavanje ili upis lozinke ne uspe, beleži se kod greške i restore nastavlja sa novim escrow-om i postojećim fajlom lozinke, ako ga ima. Posle promocije ključa, zamena ili oporavak promovišu preostale pripremljene tajne atomskim preimenovanjima. Pri vraćanju starog stanja i odbacivanju pripreme prvo se brišu pripremljene tajne pa ključ, čime njihov opstanak bez `.new` ključa označava da je ključ već promovisan.
- **Poznata granica:** Ako proces padne posle zamene a pre `AppPreferences.applyRestored`, baza, ključ i escrow će biti iz backupa, dok DataStore podešavanja mogu ostati stara.
- **Razlog:** Lozinka iz backupa otvara escrow za novi ključ i kad se proces prekine između promocije ključa i promocije pripremljenih tajni.
- **Fajlovi:** `RestoreSwap.kt`, `RestoreBackupUseCase.kt`, `AppContainer.kt`, `RestoreSwapTest.kt`, `RestoreBackupUseCaseTest.kt`, `RestoreSwapInstrumentedTest.kt`.

## D196-engine: legacy generator ciklusa, kalendar i preracun (T068)

- **Kontekst:** `generateCycle` i `recomputeFrom` su bili stubovi, a T058 je ostavio test-only skelet `ElbowDayHarness` za dane. `cycleCalendar` (TS) nije imao Kotlin ekvivalent, pa je `CalendarTest` preskakao 13 njegovih vektora iz `units.json`.
- **Odluka:** `legacy/LegacyGenerator.kt` je port `generate.ts` korak po korak (kalendar, `mapWeek`, lakat politika, `expandBlock`/`expandAbsHiit`, fiksne stavke, retest preko `testWeekDays` iz T021). `generateCycle(input, policyFactory = defaultElbowPolicyFactory)` i `recomputeFrom(input, fromDate: LocalDate, history, policyFactory)` imaju dodatni opcioni parametar za politiku (kao TS `GenerateOptions`); fasada `Engine` ih poziva bez njega. `inputsHash` je `Canonical.legacyInputsHash` nad kodiranim `CycleInput` sa razresenim sablonom (`explicitNulls = false` ostavlja izostavljena polja izostavljenim, kao TS); preracun dodaje `fromDate` i `history` u ovojnicu, a vraca samo dane `>= fromDate` i nedelje sa `endDate >= fromDate` (kalendar i indeks sablona se racunaju za ceo ciklus, pa se ne resetuju). Greske ulaza: `invalid_input` (`cycleOrdinal < 1`), `missing_max`, `invalid_date`, `invalid_schedule` (isti kodovi kao TS). Dodat `cycleCalendar(goal, startDate, elbowMode, template?)` (+ `CycleCalendarWeek`) preko `buildCalendar`; svih 13 vektora iz `units.json` sada prolazi u `CalendarTest` (filter uklonjen). `LegacyParityTest` pokriva svih `cycle-*` i `recompute-*` fixture-a bez ijednog izuzetka (`parity-exceptions.json` nije potreban). `ElbowDayHarness` je sveden na omotac oko `generateCycle`, a `ElbowCycleParityTest` je uklonjen jer ga zamenjuje `LegacyParityTest`.
- **Razlog:** TECH 4.3: svaka razlika od TS je greska porta, pa je generator doslovan port bez preuredjivanja; jedan izvor istine za dane lakat politike.
- **Fajlovi:** `legacy/LegacyGenerator.kt`, `LegacyParityTest.kt`, `LegacyGeneratorTest.kt`, `CalendarTest.kt`, `ElbowDayHarness.kt`, `EngineFacadeTest.kt`.

## D197-security: `KljucNevazi` bez sesije: opcije po grešci, oporavak escrow-om i "Počni od nule" (T070)

- **Kontekst:** TECH 6.4 nabraja tri puta (lozinka za backup, restore, počni od nule), D159 je ostavio `LockGate` da za `Recovery` prikaže placeholder, a D140 zabranjuje da prolazna greška ponudi brisanje. Nejasno: kad se koja opcija nudi, kako se menja Keystore ključ bez gubitka podataka, šta sa ručnim ulazom posle tri prolazna neuspeha (D159), kako ekran bez sesije drži ViewModel-e.
- **Odluka:**
  - **Ekran** je `feature/kljuc/KljucNevaziRecoveryScreen.kt` (`KljucNevaziRecovery`), prikazuje ga `LockGate` za `LockState.Recovery`, bez `SessionContainer`-a i NavHost-a. Ruta `KljucNevazi` u grafu ostaje samo zbog TECH 5.5 (placeholder, nedostižna: nema deep link-ova, D139). ViewModel-i ekrana žive u `RecoveryStoreHolder` (ViewModel aktivnosti sa sopstvenim `ViewModelStore`): preživljava rotaciju, a prazni se kad ekran nestane (otključavanje, nazad), pa sledeći ulaz ne vidi staro stanje restore-a.
  - **Opcije** (`KljucNevaziUseCase.options`): (a) lozinka samo kad je greška `KeyInvalidated`, `KeyFileMissing`, `KeyFileCorrupt` ili `WrongKey`, fajl baze postoji i postoji escrow; `WrongKey` je uključen jer oštećena prva stranica izgleda isto (D127), a pokušaj ne menja ništa dok ključ ne otvori bazu. `DatabaseCorrupt` ne nudi (a). (b) restore se nudi uvek i traži nov Keystore ključ (`recreateKek`) samo za `KeyInvalidated`, `KeyFileMissing`, `KeyFileCorrupt`. (c) "Počni od nule" samo kad je `needsRecovery == true`; `KljucNevaziUseCase.startOver(typed, failure)` ga odbija (`NotAllowed`) za `NotAuthenticated`, `KeystoreUnavailable`, `KeyFileReadFailed`, `KeyFileWriteFailed` i `SchemaMismatch`, i traži tačno "OBRIŠI" (`matchesTypedConfirmation`) pre bilo kog brisanja.
  - **Ručni ulaz posle tri prolazna neuspeha** (D159, dugme "Oporavak pristupa") ostaje, jer bez njega korisnik sa trajno nedostupnim Keystore-om nema izlaz, ali tada ekran nudi samo restore: bez lozinke i bez "Počni od nule". Time `LockState.Recovery` iz tog puta ne otvara brisanje.
  - **Oporavak escrow-om** (`SessionManager.recover`, `SessionOpener.recover`): `DbKeyEscrow.open(escrow, lozinka)` daje `dbKey` (pogrešna lozinka = `WrongPassword`, ništa se ne dira); `KeystoreSessionOpener.recover` prvo otvara postojeću bazu tim ključem i odmah je zatvara (probni otvor), tek tada `createKek()`, jedna potvrda identiteta, `wrap` u `db_key.bin` i konačno otvaranje. Ako baza ne prihvata ključ iz escrow-a, Keystore i `db_key.bin` ostaju kakvi su bili. Radi samo iz `Recovery`, jedna operacija odjednom (`busy`), u opsegu menadžera, a greška ne menja stanje (korisnik ostaje na `KljucNevazi`). Escrow ostaje važeći (isti `dbKey`).
  - **Restore iz `KljucNevazi`** koristi isti `RestoreContent` kao Podešavanja (T061) sa `RestoreViewModel(recreateKek)`; "Imam backup" pri prvom startu je već `restoreHandoff` iz T034/D159 i nije menjan.
  - **"Počni od nule"** zatvara kapiju kroz `SessionManager.replaceDatabase { SessionSwap(null, eraser.erase()) }` (D185), pa kapija ostaje na `FirstStart` i korisnik bira "Počni od nule" ili "Imam backup" kao pri svakom prvom startu.
- **Razlog:** Korisnik ne gubi podatke zbog greške koja nije kvar (D140), nijedan put ne briše fajl baze pre nego što je zamena sigurna ili korisnik potvrdi, a oporavak lozinkom ne traži ništa novo osim jednog prompta.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/kljuc/{KljucNevaziUseCase,KljucNevaziViewModel,KljucNevaziRecoveryScreen}.kt`, `lock/{LockGate,SessionManager,SessionOpener}.kt`, `feature/backup/{RestoreScreen,RestoreViewModel}.kt`, `res/values/strings_kljuc.xml`, testovi `KljucNevaziUseCaseTest`, `KljucNevaziScreenTest`, `KljucNevaziStartOverDialogTest`, `SessionManagerRecoverTest`, `LockGateTest`, instrumentovani `KljucNevaziInstrumentedTest` (AT32) (T070).

## D198-security: brisanje svih lokalnih podataka (T070)

- **Kontekst:** TECH 6.7 i DB 7.3 opisuju brisanje korak po korak, a "Počni od nule" iz `KljucNevazi` treba isto. Nejasno: redosled, šta znači "obriši DataStore" kad je otvoren u procesu, šta kad brisanje ne uspe, i ko prekida poslove koje T069 i T084 tek dolaze.
- **Odluka:**
  - **Jedan `DataEraser`** (`feature/kljuc/DataEraser.kt`, `AppDataEraser`) za oba ulaza. Redosled: (1) koraci prekidanja (`TimerController.endSession`, `WorkManager.cancelAllWork`, `NotificationManager.cancelAll`), svaki sam hvata greške; (2) `LocalDataWipe` u `:data`: svi fajlovi čije ime počinje imenom baze (`-journal`, `-wal`, `-shm`, `.restore-tmp`, `.pre-restore`, `.pre-v<n>`), pa ceo folder `noBackupFilesDir/keys/` (`db_key.bin`, escrow, `backup_pw.bin`, `.new`, `.tmp`), pa Keystore alias-i (`trening.db.kek.v1`, `trening.backup.kek.v1`); (3) `AppPreferences.clearAll()`; (4) oslobađanje svih trajnih SAF dozvola.
  - **Baza prvo:** ako se fajl baze ne može obrisati, staje se pre ključeva, alias-a i podešavanja (`DATABASE_NOT_DELETED`), da baza ne ostane bez ključa. Neobrisan fajl ključa je `KEYS_NOT_DELETED` (alias-i i ostalo se ipak brišu).
  - **DataStore se prazni, ne briše:** `AppPreferences` drži jedinstven `DataStore` u procesu; brisanje njegovog fajla pod njim ostavlja pokvaren objekat, pa se koristi postojeći `clearAll()`. Posle toga nema nijednog ključa podešavanja, što je prazna instalacija.
  - **Zatvaranje sesije** ide kroz `SessionManager.replaceDatabase`; posao radi u opsegu procesa (`scope.async`), jer zatvaranje briše ViewModel-e ekrana koji ga je pokrenuo. Posle uspeha kapija je u `FirstStart` (`hasStoredKey()` je `false`).
  - **Podešavanja, Podaci:** "Obriši sve podatke" (PRD F11) prvo nudi kopiju: šifrovani backup u dokument koji korisnik izabere (`ExportBackupUseCase.export(Document)`, proverava se kao svaki izvoz) ili postojeći JSON izvoz; zatim dijalog koji kaže da se ne može poništiti i da fajlovi na Google Drive-u ostaju, kucanje "OBRIŠI" i `BiometricPrompt` (`DbKeyProvider.unwrapWithConfirmation`, ključ se odmah briše). Bez backup lozinke, ponuda backupa javlja `NO_PASSWORD` i ne blokira nastavak.
  - **Poznato ograničenje:** posle zatvaranja sesije ViewModel ekrana nestaje, pa greška brisanja (`DATABASE_NOT_DELETED`, `KEYS_NOT_DELETED`) ne može da se prikaže na istom ekranu: kapija prikazuje zaključan ekran, a podaci su netaknuti (baza prvo). Greške pre zatvaranja (otkazana biometrija, nedostupan ključ, zauzeta kapija) se prikazuju.
  - **Proširenje:** T069 (zakazani backup) i T084 (alarmi podsetnika) dodaju svoje korake u `cancelSteps` u `AppContainer.dataEraser`, ako `cancelAllWork` i `cancelAll` ne pokrivaju njihove poslove.
- **Razlog:** Isti tok za oba ulaza znači jednu proveru da "sledeći start je prazna instalacija"; baza prvo ne dozvoljava da neuspelo brisanje ostavi korisnika bez ključa.
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/security/{LocalDataWipe,KeyManager}.kt`, `android/app/src/main/kotlin/dev/trening/app/feature/kljuc/DataEraser.kt`, `feature/podesavanja/{DeleteAllDataUseCase,DeleteAllViewModel,DeleteAllSection,PodaciScreen,PodesavanjaDependencies}.kt`, `di/AppContainer.kt`, `res/values/strings_kljuc.xml`, testovi `LocalDataWipeTest`, `AppDataEraserTest`, `DeleteAllDataUseCaseTest`, `DeleteAllSectionTest`, instrumentovani `KljucNevaziInstrumentedTest` (T070).

## D199-backup: raspored, posao u pozadini, obaveštenja i pravila 7/14 dana (T069)

- **Kontekst:** TECH 7.3-7.5 opisuju nedeljni WorkManager posao, izvoz pri otključavanju, karticu "fajl po fajl" i upozorenje na 14 dana, ali ne i tačne pragove, ko drži pravila i šta se dešava kad backup nije podešen.
- **Odluka:**
  - **Pravila na jednom mestu:** `BackupPolicy` (čiste funkcije nad `BackupSnapshot` i trenutkom) koristi i pozadinski posao i ekran: podešeno = lozinka postoji i (folder izabran ili režim "fajl po fajl"); izvoz dospeva kad je automatika uključena, backup podešen i (`backupDue` ili prošlo >= 7 dana od uspeha ili uspeha nema); upozorenje ("duže od 14 dana") važi samo kad se backup prati (`backup_tracking_since` ili već postoji uspeh); kartica "fajl po fajl" = režim "fajl po fajl" + izvoz dospeo. Tekstovi razloga, popravke i upozorenja su u `format/BackupText.kt` (isti za baner, status i obaveštenje).
  - **WorkManager:** `backup-weekly` je `PeriodicWorkRequest` 7 dana (fleks 1 dan, `KEEP`) sa `setRequiresBatteryNotLow` i `setRequiresStorageNotLow`, bez mrežnog uslova; `backup-unlock` je jednokratan `setExpedited(RUN_AS_NON_EXPEDITED_WORK_REQUEST)` bez uslova (expedited ne podržava uslove baterije) sa `KEEP`. `BackupScheduler.onUnlocked()` obnavlja nedeljni raspored (po prekidaču) i pokreće jednokratan posao samo kad je izvoz u folder režimu dospeo ili je održavanje baze na redu; `BackupUnlockHook` ga zove pri svakom prelasku u `Unlocked` (ne kad se `SessionManager` pravi u testu, `sessionManagerFactory != null`). Podrazumevani `WorkManagerInitializer` je uklonjen iz manifesta; `TreningApp` je `Configuration.Provider` sa `BackupWorkerFactory` (posao dobija `BackupJobs` iz `AppContainer`-a tek pri pokretanju).
  - **Posao (`BackupJobs`, `BackupWorker`):** uvek vraća `success`. Redosled: održavanje baze (samo u otvorenoj sesiji), pa izvoz: folder režim ide kroz `BackupExportRunner` (zatvorena sesija: `ExportBackupUseCase` postavlja `backupDue` i ne otvara bazu; nedeljni prolaz izvozi i kad je prozor stigao dan ranije, prag 6 dana, da se nedelja ne preskoči zbog fleksa); režim "fajl po fajl" ne piše sam, nego postavlja `backupDue` kad je prošla nedelja; nepodešen backup se ne pokušava i ne upisuje neuspeh (upozorenje o 14 dana ili "nikad" pokriva obaveštenje). Obaveštenja (kartica i upozorenje) šalje samo nedeljni prolaz, ne otključavanje, jer je tada korisnik u aplikaciji i vidi "Danas".
  - **Jedan ulaz za izvoz:** `BackupExportRunner` (ručno dugme, kartica, posao) drži `Mutex` (Argon2id traži 64 MiB, imena se prave po minutu), radi u opsegu procesa (zaključavanje ekrana ga ne otkazuje) i posle ishoda: uspeh briše sva obaveštenja o backupu i za dokument pamti `backup_last_location_uri` (početak sledećeg pickera); neuspeh **zakazanog** izvoza šalje obaveštenje sa razlogom (ručni neuspeh vidi korisnik na ekranu).
  - **Obaveštenja:** `BackupNotifier` na kanalu `reminders`, stalni id po vrsti (7101 neuspeh, 7102 kasni, 7103 kartica), `setOnlyAlertOnce`, zaključan ekran vidi samo javni naslov "Trening" (`privateWithPublicVersion`). Tekst nikad ne nosi zdravstvene podatke ni lozinku, samo razlog iz `BackupText`. Bez `POST_NOTIFICATIONS` ne objavljuje ništa (isto upozorenje je na "Danas"). Tap otvara `MainActivity` bez extras i data (D139); obaveštenje "Sačuvaj nedeljni backup" nosi jedinu akciju sa bele liste, `ACTION_SAVE_BACKUP` (`BackupSaveRequest`, zahtev živi u procesu): posle otključavanja i učitavanja "Danas" picker (`ACTION_CREATE_DOCUMENT`) se otvara sam, ali samo ako je kartica "fajl po fajl" zaista dospela (inače se zahtev briše), pa strani Intent ne otvara ništa što korisnik ne vidi na ekranu. Kartica na "Danas" je isti tok jednim dodirom.
  - **Šta znači "po fajl":** `CreateBackupDocument` pravi `ACTION_CREATE_DOCUMENT` sa `EXTRA_TITLE` iz `BackupFileName.generate` (isto datirano ime kao u folderu) i `EXTRA_INITIAL_URI` = poslednji dokument; `OpenBackupFolder` je `OpenDocumentTree` sa `READ|WRITE|PERSISTABLE|PREFIX` zastavicama, a `takePersistableUriPermission` se zove pre nego što se folder upiše (bez dozvole se ne pamti).
  - **DataStore (samo dodavanje, nijedan nije u `BACKED_UP`):** `backup_auto_enabled` (podrazumevano uključeno), `backup_last_location_uri`, `backup_tracking_since` (upisuje se jednom, pri prvom učitavanju "Danas" posle završenog wizarda: `TodayLoader.onOnboarded`), `retention_last_run_at`, `vacuum_pending`.
  - **Zavisnost:** `androidx.work:work-testing` (verzija kao WorkManager, samo `testImplementation`) za proveru rasporeda i posla.
- **Razlog:** Jedna implementacija pravila sprečava da baner, obaveštenje i posao razilaze; pozadinski posao koji pita sesiju je jedini način da "zatvorena sesija" ostane tvrda garancija da se baza ne otvara u pozadini (TECH 7.4).
- **Fajlovi:** `android/app/.../feature/backup/{BackupStatus,BackupJobs,BackupScheduler,BackupUnlockHook,BackupExportRunner,BackupPickers}.kt`, `.../notification/{BackupNotifier,Charging}.kt`, `.../format/BackupText.kt`, `di/AppContainer.kt`, `TreningApp.kt`, `AndroidManifest.xml`, `data/.../prefs/{PreferenceKeys,AppPreferences}.kt`, `gradle/libs.versions.toml`, testovi `BackupPolicyTest`, `BackupJobsTest`, `BackupSchedulerTest`, `BackupUnlockHookTest`, `BackupExportRunnerTest`, `BackupNotifierTest` (T069).

## D200-data: retencija revizija plana i VACUUM uz backup (T069)

- **Kontekst:** DB 7.1 traži da se dani, blokovi i stavke odbijenih, isteklih i zastarelih revizija plana brišu posle 30 dana (zaglavlje ostaje, `pruned_at`), nedeljno uz backup, i `VACUUM` na punjaču. T032 je dao samo `deleteDaysOfVersion` i `markPlanVersionPruned`.
- **Odluka:**
  - `RetentionJob.pruneRevisions(now)` u jednoj transakciji bira revizije `rejected`/`expired`/`obsolete` sa `pruned_at IS NULL` čija je odluka (`COALESCE(decided_at, proposed_at)`) starija od 30 dana, briše im dane (kaskadno blokovi i stavke) i prazne nedelje, pa upisuje `pruned_at`. Potvrđene i otvorene revizije se nikad ne biraju; zaglavlje sa `inputs_json`, hešovima i statusom ostaje. Ponovni prolaz ne radi ništa.
  - `BackupMaintenance` radi retenciju samo u otvorenoj sesiji (`BackupSessionAccess`), najviše jednom u 6 dana (`retention_last_run_at`); zatvorena sesija znači da je na redu pri sledećem otključavanju (`BackupScheduler.onUnlocked` to proverava). Ako je nešto obrisano, `vacuum_pending = true`; `VACUUM` ide tek kad je uređaj na punjaču (`Charging`, sticky `ACTION_BATTERY_CHANGED`), u otvorenoj sesiji i van transakcije, pa se zastavica skida. Posebnog posla sa uslovom punjenja nema, jer `VACUUM` traži otvorenu bazu (TECH 7.4), a otvorena sesija je retka u pozadini.
- **Razlog:** Retencija ne sme da dira bazu kad je zaključana; zastavica čuva "VACUUM čeka punjač" između procesa.
- **Fajlovi:** `data/.../repo/RetentionJob.kt`, `db/dao/PlanDao.kt` (`prunablePlanVersionIds`, `deleteEmptyWeeksOfVersion`), `app/.../feature/backup/BackupMaintenance.kt`, `di/SessionContainer.kt`, testovi `RetentionJobTest`, `BackupMaintenanceTest` (T069).

## D201-ui: ekran Backup, obrazac lozinke i kartica na "Danas" (T069)

- **Kontekst:** T053 daje use case-ove, T056 hub, T060 banere bez poruka; T075 (wizard, korak "backup") treba iste komponente, a T053 je ostavio odluku kad se zove `ChangeBackupPasswordUseCase` pri onboardingu.
- **Odluka:**
  - **Ekran Backup:** status (poslednji uspeh i poslednji pokušaj sa razlogom, uvek vidljiv), odredište (radio "Folder (automatski)" / "Fajl po fajl", u folder režimu izabrani folder i dugme), lozinka (postavljena ili ne, nikad prikazana), prekidač automatskog nedeljnog backupa, "Napravi backup sada" (56dp, isključeno bez lozinke i dok izvoz traje) i "Vrati iz backupa" (ruta `Restore`). Bez izabranog foldera ili u režimu "fajl po fajl" ručni izvoz otvara `ACTION_CREATE_DOCUMENT`. Izvoz ide kroz `BackupExportRunner`, pa ga zaključavanje ekrana ne prekida.
  - **Lozinka:** `BackupPasswordForm` + `BackupPasswordFormState` (komponente za T075): dva polja (uvek sakrivena, bez dugmeta "prikaži"), upozorenje "ne može da se povrati" i savet o menadžeru lozinki, najmanje 12 znakova; stanje živi u `ViewModel`-u (ne u `rememberSaveable`) i briše se čim je lozinka sačuvana ili obrazac zatvoren. Čuvanje je `ChangeBackupPasswordUseCase.change` sa jednom potvrdom identiteta; posle uspeha se lozinka nigde ne prikazuje, a stari fajlovi ostaju šifrovani starom lozinkom (tekst saveta).
  - **Onboarding (TECH 6.4):** korak "backup" (T075) zove `changeBackupPassword.change` tek kad korisnik potvrdi lozinku i izabere folder (isti `BackupPasswordForm`, `rememberBackupFolderPicker`, `FolderAccess`); "Kasnije" ne zove ništa, a upozorenje na "Danas" i obaveštenje važe od prvog "Danas" posle wizarda (`backup_tracking_since`).
  - **"Danas":** baner `BACKUP_FAILED` nosi razlog (`BackupFacts.failureReason`) i dugme popravke (`BackupText.failureFix`: izaberi folder, postavi lozinku ili napravi backup, sve vodi na ekran Backup); `BACKUP_OVERDUE` razlikuje "nikad napravljen" od "duže od 14 dana". Kartica "Sačuvaj nedeljni backup" (`BackupFacts.fileDue`) stoji ispod banera, iznad kartice akcije, ne menja glavnu akciju i ne blokira trening; dodir otvara picker, upis ide kroz `BackupExportRunner`, neuspeh se pokazuje na kartici. Engine (`BannerKind`) nije menjan: razlog i kartica su činjenice aplikacije (`DanasData.backup`), ne pravila D101.
- **Razlog:** Jedna komponenta lozinke i foldera za ekran i wizard; razlozi ostaju uz postojeće D101 baner pravilo.
- **Fajlovi:** `app/.../feature/backup/{BackupScreens,BackupViewModel,BackupPasswordForm,BackupPickers,BackupDependencies,BackupNavigation}.kt`, `feature/danas/{DanasScreens,DanasViewModel,DanasDependencies,TodayLoader}.kt`, `data/.../repo/TodayState.kt`, `res/values/strings_backup.xml`, testovi `BackupScreenTest`, `BackupViewModelTest`, `DanasScreenTest`, `DanasBackupSaveTest`, `PodesavanjaHubTest`, `AppNavigationTest` (T069).

## D202-engine: golden provera podataka i izuzetaka (T073)

- Kontekst: JSON iz T002 sadrži originalni plan i očekivani izlaz zamrznutog TS generatora.
- Odluka: Kotlin poredi ceo normalizovan blok sa očekivanim izlazom, pa nezavisno proverava da se on iz originalnog plana dobija samo primenom upisanih izuzetaka. Brojevna odstupanja dozvoljena su samo za ±1 na označenoj poziciji. Raspored, lakat i tabela bola imaju postojeće direktne testove, a globalni i paketni Kover pragovi ostaju 90%.
- Fajlovi: `LegacyGoldenTest.kt`, `SistemExamplesTest.kt` i postojeći testovi rasporeda i lakta.

## D203-engine: izgradnja i validacija jednog mikrociklusa (T074)

- Kontekst: v2 gradi nedelju iz istog šablona koji koristi legacy generator, a izmena plana može da pomeri raspored i doda ograničenja.
- Odluka: `WeekInput.weekIndex` počinje od 1. Opcioni `calendarWeekIndex` čuva poziciju šablona kad se umetne pauza ili deload. TM baze su eksplicitne u snapshotu. Relativni plafoni koriste istu polaznu dozu, a finalni validator primenjuje najstrože apsolutne plafone za projektovanu fazu svakog dana.
- Oporavak koristi stvarno izvršene i potvrđeno tolerisane nedelje. Ako doza oporavka ne može bezbedno da se izračuna, rezultat je nedelja pauze sa razlogom i statusom oporavka.
- Fajlovi: `week/BuildWeek.kt`, `week/WeekModels.kt`, `legacy/LegacyGenerator.kt`, `validation/ValidatePlan.kt`.

## D204-ui: potvrda predloga i završetak podešavanja (T075)

- Kontekst: D103 traži ponovljivu potvrdu predloga i nastavak na korak za backup. Početna baterija je potrebna pre numeričkog plana u T078.
- Odluka: Room transakcija preko ključa iz nacrta aktivira prvi ciklus i makrociklus uz dnevnik prelaza, pa prebacuje nacrt na backup. Izbor drugog prvog ciklusa čuva potvrđene procente. Produženje horizonta ponovo računa okvirne datume.
- Danas koristi početnu bateriju za datum i akciju testa. Medicinska procena ima prednost kad profil odlaže testove. Sistem za obaveštenja obrađuje dozvolu, a čuvanje i podsetnici u aplikaciji funkcionišu nezavisno od odgovora.
- Fajlovi: `WizardProposal.kt`, `WizardCompletionRepository.kt`, `WizardFinalSteps.kt`, `TodayReader.kt`.

## D205-checkin: provera spremnosti, snapshot sesije i dodatno smanjenje (T071)

- **Kontekst:** DB 5.2 i PRD F16.1-F16.2 daju tok (upsert provere, `evaluateReadiness`, snapshot), ali ne kažu: šta se tačno pita i obavezno je, šta radi dan odmora i dan testa, šta dobija crvena provera, kako korisnik "dodatno smanjuje" i kako se snapshot vraća posle revizije plana.
- **Odluka:**
  - **Jedna transakcija** (`CheckInRepository`, `:data` `repo/`): čitanje dana, `evaluateReadiness` (čist račun), upis `readiness_log`, sesije, snapshot-a, `plan_adjustment` i bola. Ključ komande je UUID koji ViewModel pravi pri prikazu akcije (D102) i upisuje se u `state_transition`: isti ključ vraća sačuvano stanje bez novog upisa; nov ključ pre početka zamenjuje snapshot (`RESET`, pa `MARK_READY` ili `ADJUST`; jedan red `state_transition` i `audit_log` `session_readied`); kad je sesija `in_progress` ili zatvorena, ništa se ne upisuje (`Locked`). Bez check-in-a "Počni trening" ostaje put iz T054 (`missing`, bez povećanja).
  - **Pitanja (15-30 s):** sati sna (ceo sat 3-10 plus "po pola sata", `sleep_min`), kvalitet sna, energija, umor i stres (1-5, jedan tap), svi obavezni. Bol: regije po tipu dana (upper: rame, lakat spolja i unutra, zglob šake; noge: koleno, donji deo leđa; test: sve), uz regije aktivne povrede koje su obavezne (bez njih je ocena `missing`, `requiresSafetyCheck`). Unos je `pain_log` `pre_treninga`, strana `obe`, lakat po lokaciji (`spolja`/`unutra`, CHECK iz DB 3.7); izostavljen red pri ispravci se briše. Nove ili neobične simptome bira iz 12 `SafetySymptom`; "Da" traži bar jedan izbor, a dugme "Prijavi problem" vodi na `PrijaviProblem` (T079 pravi `safety_event`; check-in ga ne piše).
  - **Prošireni upitnik** samo kad postoji signal: sistemski prag iz `RuleConfig.readiness` (san, energija, umor, stres), bol veći od 0 ili simptom. Sadrži neuobičajen umor i slabiji nego inače (`none`/`mild`/`significant`) i ide u `extended_json` zajedno sa simptomima; skriveni odgovori ne ulaze u unos. Hashimoto je samo tekst iz profila (neuređeno: odloži naporan trening i testove i javi se lekaru; inače: dijagnoza sama ne menja opterećenje), nikad ulaz u engine (F13.3).
  - **Puls** je pod "Više", ručno, upisuje se kao `manual` i računa se pouzdanim tek kad ga korisnik unese (D78).
  - **Snapshot** se pravi samo za trening dane (upper, noge). Dan odmora i dan testa dobijaju samo `readiness_log` i bol (TestDan ne koristi snapshot sesije). Neizmenjeni blokovi i stavke se kopiraju red po red, izmenjeni se grade iz engine tipa (`provenance_json` dobija izmenu). Sesija je `ready` bez izmena, inače `adjusted`. Crvena ocena (simptom, neuobičajen umor, značajan gubitak funkcije) daje snapshot bez blokova: validator uklanja sav rad, a Trening ekran i Danas pokazuju "Crveno" rečju; plan se ne vraća sam.
  - **Dodatno smanjenje:** `reduceDayByUser` u `:engine` `readiness/` primenjuje isto smanjenje kao žuta (sredina 15-25%, `floor`) sa razlogom `USER_REDUCE` i izvorom `user`, uz završni validator sa trenutnim danom kao referencom, pa doza nikad ne raste. Sama izmena prepisuje snapshot, čuva ranije izmene sa novim ciljevima i pravi `session_user_reduced`; ponavljanje staje kad nema šta da se smanji. Preskakanje ceo dana je postojeće "Preskoči dan" na ekranu Trening (obavezan razlog).
  - **Posle revizije plana** (`resetOpenSession`, DB 5.4 korak 7) check-in ostaje, a sesija je `planned` bez snapshot-a: `TodayLoader` zove `reapplyStored`, koji ponovo računa sačuvanu proveru nad novim danom (ključ vezan za verziju sesije i dan).
  - **Trend nije deo T071:** `recentSessions` i `comparison` se ne šalju (T076 sklapa tolerancije iz unosa posle treninga); šalje se istorija check-in-ova (14 dana) za lični puls, umor i pogoršanje bola. `proposeReactiveDeload` iz ishoda se ne koristi ovde.
  - **Danas:** `TodayView.readiness` (ocena današnje provere) prikazuje kartica "Provera spremnosti" sa ulazom u pregled i izmenu (`CheckIn` otvara rezultat kad provera postoji); izmene dana i razlog ostaju u kartici "Današnja promena".
- **Razlog:** Jedna transakcija sa čistim engine-om je reproducibilna (ista ulaza daju isti snapshot) i otporna na dupli tap i ubijen proces; prag bola i bezbednost ostaju u engine-u, a ekran samo prikazuje ishod rečima.
- **Fajlovi:** `android/engine/.../readiness/DayReduction.kt` (+ `ReduceByUserTest`), `android/data/.../repo/{CheckInRepository,CheckInModels,SessionSnapshotWriter}.kt`, `SessionDao` (check-in upiti), `TodayState`/`TodayReader` (`readiness`), `android/app/.../domain/checkin/CheckInUseCases.kt`, `feature/checkin/*`, `feature/danas/{DanasScreens,TodayLoader,DanasDependencies}.kt`, `feature/trening/TreningScreens.kt` (crveni baner), `strings_checkin.xml`, `strings_danas.xml`, testovi `CheckInRepositoryTest`, `CheckInScreenTest`, `DanasReadinessCardTest`, `AppNavigationTest`.

## D206-backup: nedeljni posao ostaje kad je automatski izvoz isključen (T094)

- **Kontekst:** Isključivanje automatskog izvoza otkazivalo je posao `backup-weekly`, koji šalje upozorenje posle 14 dana bez uspešnog backupa (PRD F12.5, AT34).
- **Odluka:** Nedeljni posao se zakazuje uz `KEEP` pri otključavanju i promeni podešavanja. Prekidač menja `backup_auto_enabled`, a posao i dalje proverava kašnjenje i obavlja retenciju kada je na redu. Kartica za režim „fajl po fajl” prikazuje se prema postojećem pravilu koje uključuje `backup_auto_enabled`.
- **Razlog:** Upozorenje o zastarelom backupu i održavanje baze potrebni su bez obzira na izbor korisnika o automatskom izvozu.
- **Fajlovi:** `BackupScheduler.kt`, `BackupViewModel.kt`, `BackupScreens.kt`, `WizardDependencies.kt`, `WizardFinalSteps.kt`, `TECH.md` §7.5.

## D207-android: FragmentActivity i Activity Result API (T094)

- **Kontekst:** `androidx.biometric:biometric:1.1.0` povlači Fragment 1.2.5. Njegov `FragmentActivity` odbija kodove zahteva veće od 16 bita, pa Compose SAF picker i zahtev za dozvolu za obaveštenja padaju u `MainActivity`.
- **Odluka:** `:app` eksplicitno zavisi od stabilnog `androidx.fragment:fragment:1.6.2`. I dalje koristi `FragmentActivity` za biometriju i Activity Result API za sistemske dijaloge.
- **Razlog:** Noviji Fragment podržava Activity Result API bez provere koja je obarala pokretanje pickera.
- **Fajlovi:** `android/gradle/libs.versions.toml`, `android/app/build.gradle.kts`, `MainActivityBackupActionTest.kt`.

## D208-readiness: tolerancija treninga iz unosa posle treninga (T076)

- **Kontekst:** PRD F16.3 traži "2 od poslednja 3 relevantna treninga sa lošom tolerancijom", ali ne kaže šta je loše podnet trening, šta znači nedostatak unosa ni koje sesije su "relevantne". D173 je rešio samo prozor i uporedivost (`SessionTolerance`); ništa nije punilo taj ulaz iz sačuvanih podataka.
- **Odluka:**
  - **Loše podnet** je trening sa bar jednim jakim signalom: session RPE >= 9; bol posle treninga >= 4 (Sistem 13.4: 4-5 je oprez) ili porast od >= 2 u odnosu na check-in pre treninga; EMOM intervali nisu završeni bez gubitka tehnike; RIR poslednje relevantne radne serije je >= 2 ispod ciljnog; serije preskočene zbog umora ili bola. Pragovi su konstante u `:engine` `readiness/PostWorkoutTolerance.kt`, ne `RuleConfig`: nisu korisnički podesivi (F16 daje samo transparentna pravila). Nema prosečnog skora: jedan jak signal je dovoljan, dobar signal ne poništava loš.
  - **Nedostatak podataka** nije dokaz oporavka (F16.3), ali ni dokaz problema: trening bez ijednog unosa se ne računa kao loše podnet, a ne važi ni kao potvrđeno tolerisan. Nedelja je "tolerisana" za oslonac deloada (T040) samo kad je svaka njena sesija `completed` i ima session RPE bez lošeg signala; "reprezentativna" kad nijedna sesija nije namerno smanjena (ima `plan_adjustment`).
  - **Relevantne sesije** su `completed` / `partial` sesije razvojnih nedelja (`week_kind = trening`) bez namerne izmene. Deload, taper, test, pauza i lakat deload nedelje se ne računaju. Dokaz koji je već iskorišćen se ne računa ponovo: sesije do kraja već započete faze oporavka, i do najkasnijeg datuma dokaza odbijenog (ili otkazanog) predloga, ispadaju iz prozora. Zato ponovna procena posle sledećeg treninga ne pravi isti predlog (ni posle odbijanja, ni posle potvrde).
  - **Procena** je `evaluateReadiness` (T047) nad `on = datum treninga + 1` bez check-in-a i bez planiranog dana: dan treninga je tada u prozoru, a ishod koristi samo `proposeReactiveDeload` (ocena spremnosti se ne koristi). Istorija check-in-ova do tog dana ide uz to (3 uzastopna dana jakog umora). `proposeTrainingMaxRevision` ostaje za T083; čitalac `SessionTolerances` (`:data`) već pravi `SessionTolerance` sa ključem uporedivosti i `performanceRatio` za taj tiket.
  - **RIR:** poslednja urađena serija svake glavne vežbe (`role = main`, radni blokovi: ravne, top/backoff, superset, silazne, tempo, talas, kompleks; najviše 4 pitanja) dobija `rir` i `is_rir_reference`. Odgovor je neobavezan; RIR ranijih serija se ne pita.
- **Razlog:** Jedan jak signal je transparentan i objašnjiv korisniku; prag bola i RPE prate Sistem i PRD, a izostanak unosa ne sme da proizvede ni lažnu uzbunu ni lažan oporavak.
- **Fajlovi:** `android/engine/.../readiness/PostWorkoutTolerance.kt` (+ `PostWorkoutToleranceTest`), `android/data/.../repo/SessionTolerances.kt`, `PostWorkoutRepository.kt`, `ReactiveDeloadRepository.kt` (T076).

## D209-plan: reaktivni deload i pauza kao revizija sačuvanog plana (T076)

- **Kontekst:** PRD F18.1 kaže da reaktivni deload zahteva potvrdu, pauzira indeks šablona i da se veliki volumen ne vraća sam. T040 daje `shapeRecoveryWeek` i kurzor šablona, T059 daje generički tok revizije, ali ne postoji generisanje baseline plana iz baze (T078 je paralelan tiket), pa deload ne može da se računa iz `CycleInput`.
- **Odluka:**
  - **Polazi se od sačuvanog važećeg plana** (`:engine` `recovery/ReactiveRecovery.kt`, `buildReactiveRecovery`): nedelje i dani se čitaju kao `GeneratedWeek` / `GeneratedDay`, ništa se ne generiše ponovo. Revizija važi od `effective_from` (DB 5.4). Nedelja deloada je **prva nedelja koja počinje na ili posle `effective_from`**: ostatak tekuće nedelje ostaje nepromenjen (dnevna korekcija i hard stop ga i dalje štite), a pomeranje je uvek ceo broj nedelja da raspored po danima ostane isti. Ako ta nedelja nije razvojna (već deload, taper, test, pauza) ili nema nedelje, predloga nema.
  - **Deload nedelja** zadržava datume i sadržaj sidrene nedelje i prolazi `shapeRecoveryWeek` (T040, oko pola volumena tolerisane nedelje, bez penalty/myo/otkaza, `RIR >= 2`) i završni `validatePlan`; dani bez rada postaju odmor. Dani deloada nemaju `template_week` (šablon je pauziran). Ograničenja lakta se uzimaju iz faza dana (kao u `evaluateReadiness`).
  - **Posle deloada se ponavlja poslednja stvarno tolerisana nedelja** (`ResumeChoice.REPEAT_TOLERATED`), pa tek onda ide ostatak plana: veliki volumen se ne vraća odjednom (F16.3), ništa se ne preskače i ne nadoknađuje. Ciklus je duži za dve nedelje (`cycle.planned_end_date` i makrociklus preko T059 koraka 8).
  - **Pauza:** kad nema tolerisane reprezentativne nedelje kao oslonca (T040 `NEEDS_TOLERATED_WEEK`), predlog je nedelja pauze (`week_kind = pauza`, dani odmora, `RecoveryPhaseType.PAUSE`, razlog `pause_entry`), pa se nastavlja sa sidrenom nedeljom (`MODIFIED_NEXT`); ciklus je duži za nedelju.
  - **Pauziran šablon:** `recovery_phase.paused_template_week` = sidrena nedelja šablona, `resume_template_week` = nedelja od koje se nastavlja (ponavljana tolerisana, ili ista sidrena). `cycle.template_week_cursor` se ne menja (nijedan tok ga ne piše). Deload nedelja ima `plan_week.recovery_phase_id`.
  - **Tok upisa:** u jednoj transakciji se upisuje `recovery_phase` (`proposed`, `based_on_version = cycle.version`, `constraints_json`, `reasons_json` sa datumima sesija iz prozora) i predlog revizije (`source = engine`, `RevisionCause.Recovery`, `explanation` na srpskom iz `:app` `ReactiveDeloadText`). Ako revizija ne može da se upiše (zastarelo stanje, nema dana), poništava se i faza. Potvrda i odbijanje su T059 (potvrda: faza `scheduled`; odbijanje: faza `rejected`, plan ostaje).
  - **Zaštite:** nema predloga dok čeka drugi predlog plana ili faze (ne gazi se tuđi), kad je sidrena nedelja već oporavak, ni uz aktivan hard stop. Uloge dana se prenose po izvornom datumu. Datumi drugih planiranih faza koje se pomeraju (planirani deload, lakat deload) u `recovery_phase` redovima se ne ažuriraju (nijedan tok ih ne čita po datumu); to preuzima T078/T086 kad budu pisali te faze.
  - **"Danas":** predlog faze oporavka uz otvorenu reviziju plana vodi na list "Potvrdi promenu" (ne na Lakat).
- **Razlog:** Najbliže PRD F18.1 i T040 bez novog generisanja ciklusa; pomeranje celih nedelja čuva raspored, a pauza je jedini bezbedan izlaz kad nema dokaza tolerisane doze.
- **Fajlovi:** `android/engine/.../recovery/ReactiveRecovery.kt` (+ `ReactiveRecoveryTest`), `android/data/.../repo/ReactiveDeloadRepository.kt`, `android/app/.../format/ReactiveDeloadText.kt`, `feature/danas/DanasDestination.kt` (T076).

## D210-ui: unos posle treninga (T076)

- **Kontekst:** PRD F5.5 i F16.1 nabrajaju polja, ali ne kažu šta je obavezno, kako se pita lakat po strani, ni šta je sa serijama bez odgovora.
- **Odluka:**
  - **Obavezno** je samo session RPE (1-10, jedan tap). Uz to razlog za nezabeležene serije (F5.2; serije koje nisu ni urađene ni preskočene dobijaju preskok sa tim razlogom) i bol za regije aktivne povrede. RIR (0-5, po glavnoj vežbi), EMOM tehnika (samo kad dan ima urađen EMOM blok) i trajanje su neobavezni; trajanje se predlaže iz `started_at` / `ended_at`.
  - **Bol posle treninga** (`pain_log`, `moment = posle`): ista pitanja kao u check-in-u (lakat spolja/unutra, rame, zglob; noge: koleno, donji deo leđa), uz stranu lakta (levi, desni, oba) koja se pita tek kad je bol lakta veći od nule. Ispravka uklanja unos koji više ne postoji.
  - **Idempotentnost:** upis je upsert po prirodnim ključevima; isti odgovori ne menjaju `session.version`. Posle upisa se trend procenjuje; neuspeh procene ne poništava unos. Ako postoji predlog, ekran to kaže jednom rečenicom, a potvrda je na "Danas" ("Potvrdi promenu").
  - Ekran je dijalog preko celog ekrana kao `CheckIn`, dugmad idu jedno ispod drugog (`fontScale` 2.0), mete >= 48dp, značenje je uvek i reč.
- **Razlog:** Najmanje unosa koji daje dokaz za trend; obavezan je samo ono što bez unosa pravi rupu u podacima.
- **Fajlovi:** `android/app/.../feature/checkin/PostWorkout{Screens,Form,Logic,ViewModel}.kt`, `domain/checkin/PostWorkoutUseCases.kt`, `strings_checkin.xml`, testovi `PostWorkoutScreenTest`, `PostWorkoutLogicTest`, `PostWorkoutRepositoryTest` (T076).

## D211-engine: projektovani plafoni, porast bola i povratak posle deloada (T095)

- **Kontekst:** Pregled faze 9 je našao tri slučaja u kojima plan ili procena tolerancije zaobilaze ograničenja iz D203, D208 i D209.
- **Odluka:** `buildWeek` u završnom validatoru spaja postojeća ograničenja sa plafonima projektovane L/P faze za svaki dan. Legacy politika primenjuje svoje modifikatore u koraku 3, pa korak 5 zadržava isti ulaz i iste `INJURY_*` izmene. Bez overlay-a ostaje legacy izlaz za AT24. Uz overlay, validator može sniziti planiranu dozu na `floor(plafon × baza)` jer završni plafon ima prednost (TECH §4.6).
- **Odluka:** Porast bola se računa samo za uparenu regiju i lokaciju pre i posle treninga. Za svaki unos koristi se maksimum preko strana jer check-in beleži `obe` (D205). Najveći bol posle treninga i dalje je zaseban signal, čak i kada nema check-in-a.
- **Odluka:** Ponovljena tolerisana nedelja preuzima strožu od izvorne i sidrene faze, nezavisno za L i P. Validator koristi tako dobijena ograničenja i po potrebi smanjuje dozu ili pretvara dane bez rada u odmor. Njegove izmene nastavljaju redosled izmena posle deloada.
- **Fajlovi:** `BuildWeek.kt`, `PostWorkoutTolerance.kt`, `SessionTolerances.kt`, `ReactiveRecovery.kt`.

## D212-safety: "Prijavi problem", hard stop i bezbednosna revizija (T079)

- **Kontekst:** PRD F7.1/F17/F22.1, DB 5.5 i TECH 5.4 traže stop odmah, bez override-a, aktivaciju ili pooštravanje lakat režima i preračun budućih dana sa `buildWeek`. Nisu rečeni: kako se pooštrava već aktivan režim, šta je sa današnjim treningom koji nije počeo, kako se `safety_event` rešava (Danas pravilo 1 bi inače blokiralo zauvek), i kako preračun preživi ubijen proces. Generator ciklusa iz baze (T078) je paralelan tiket, pa `CycleInput` za `buildWeek` ne postoji u `:data`.
- **Odluka:**
  - **Dva koraka.** (1) Lokalni stop je jedna Room transakcija sa ključem komande (UUID iz `SavedStateHandle`, D102; `state_transition` `ReportProblem`): `safety_event`, `injury_state` + potvrđene `phase_decision` (`decided_by = safety`), `cancelled_from_set` = prva nečekirana serija pogođenih stavki, `plan_adjustment` `stop_remaining` po stavci, zatvaranje/preskakanje današnje sesije. Ponovljen ključ vraća sačuvan ishod. (2) Preračun budućih dana ima svoj ključ `safety_replan:{ključ prijave}` i upisuje se u istoj transakciji kao revizija; ekran ga ponavlja pri otvaranju, pa pad između koraka samo odlaže reviziju (AT23).
  - **Hard stop:** svaki simptom sa liste (12 `SafetySymptom`) daje `safety_event` sa najstrožom akcijom (`urgent_care` > `stop_session` > `stop_affected` > `seek_assessment`), `advice_code` = kod akcije. Trening u toku: sistemski simptomi prekidaju sve preostale serije i zatvaraju sesiju (`end_reason = safety_stop`); lokalni prekidaju pogođene obrasce (`SafetyConstraints.forbids`), ostalo (npr. noge) sme da se nastavi, a sesija se zatvara samo kad ništa obavezno ne ostane. Trening koji **nije počeo** se preskače sa razlogom `safety` (konzervativno; pre početka nema "pola" treninga). Regija lakat uz hard stop uključuje/pooštrava i lakat režim (`activation_source = safety_event`).
  - **"Imam bol / ograničenje"** (bez simptoma sa liste): uključuje lakat režim preko `evaluateInjury` (L0/P0 ili bezbedan prenos poslednje potvrđene faze prethodne epizode, F7.2; prikazano korisniku), ili ga pooštrava **jednu fazu nazad** za L i za P (`rucno` / `user_request`; uz hard stop `nazad` / `immediate_regression`), odmah potvrđeno. Na L0/P0 ništa se ne menja. Otvoren predlog iste vrste postaje `obsolete`; `paused` epizoda se vraća u `active`. Pitaju se samo ROM i blag gubitak funkcije; značajan gubitak funkcije je simptom hard stop-a ("Iznenadna slabost"). Bol log se ovde ne upisuje (T080). `injury_state.status` ostaje `active` (procenu nosi `safety_event`), da ne nastane slepa ulica pre T080 toka procene.
  - **Rešavanje stopa:** "Razumem" upisuje `acknowledged_at` (stop ostaje). "Simptomi su prošli" (`resolved_at`) je moguć tek od narednog dana i traži potvrdu; istog dana ne postoji nijedna akcija koja vraća zaustavljen rad (AT11, Compose test traži "nastavi/ignoriši/zanemari/poništi/ipak").
  - **Budući dani (odstupanje od "recomputed with `buildWeek`"):** `:engine` `safety/replanForSafety` primenjuje na **sačuvan važeći plan** od `effective_from` iste korake koje `buildWeek` radi za povredu: nove faze dana + `validatePlan` (zabrane, plafoni procenta, serija i pauze), dan bez blokova postaje odmor. Rezultat ide kroz `PlanRevisionRepository.propose` sa `source = safety` (odmah potvrđen, DB 5.5 korak 3), razlog `injury_activated`/`injury_tightened`. Ne generiše se šablon ponovo: zamene vežbi iz Sistema 13.5 i lakat deload nedelje (F7.10) ne nastaju u ovoj reviziji, zabranjene vežbe se izbacuju (strože, nikad više doze). Razlog: generator ciklusa iz baze pravi T078 u paraleli (kao D209 za T076); dok ne postoji, ovo je najbliže `buildWeek` bez duplog generatora. Bez sačuvanog plana preračun je `NoPlan` (generator kasnije gradi plan sa aktivnim režimom).
  - **Ulaz:** jedno dugme "Prijavi problem ili bol" na "Danas" (uvek, ne menja glavnu akciju); Trening, TestDan i ekrani tajmera već imaju bezbednosni stop koji vodi na istu rutu. Ruta `PrijaviProblem` ostaje u `feature/lakat` (T016), a ekran i logika su u `feature/problem` (da T080 i T079 ne menjaju iste fajlove).
- **Razlog:** Lokalni stop je atomičan i odmah (F22.1), preračun ne sme da ga blokira (TECH 5.4); jednokoračno pooštravanje je predvidivo i nikad ne preskače u P0 iz P2–P4; rešavanje tek sutradan čuva "bez override-a" a ne blokira aplikaciju zauvek.
- **Fajlovi:** `android/engine/src/main/kotlin/dev/trening/engine/safety/{SafetyReplan,SessionStop}.kt`, `android/data/src/main/kotlin/dev/trening/data/repo/ReportProblem{Repository,Models}.kt`, `db/dao/SessionDao.kt` (`cancelSnapshotItemFrom`), `db/dao/AuditDao.kt` (`latestInjuryChange`), `android/app/src/main/kotlin/dev/trening/app/{domain/problem/*,feature/problem/*,di/SessionContainer.kt}`, `feature/lakat/LakatNavigation.kt`, `feature/danas/{DanasScreens,DanasDependencies,TodayLoader}.kt`, `res/values/strings_problem.xml`, testovi `safety/SafetyReplanTest`, `repo/ReportProblemRepositoryTest`, `feature/problem/ProblemScreenTest`, `feature/danas/DanasReportEntryTest` (T079).

## D213-plan-baseline: baseline iz zaključane baterije (T078)

- Kontekst: baseline nastaje pre izvršene, potvrđeno tolerisane razvojne nedelje, a postojeća pravila prelaza važe i za kasnije adaptivne revizije.
- Odluka: `resolveTests` određuje TM, a `buildWeek` sastavlja razvoj, deload, taper i retest iz šablona. Progresija prema tolerisanoj nedelji čeka dokaz iz izvršenja. Prvi planirani deload i kontrolna nedelja lakta mogu da dele nedelju. U tom slučaju ostaje raspored završnog deloada, a privremena projekcija lakta u toj nedelji primenjuje strožu fazu, najviše L1.
- Odluka: `CyclePlanRepository` upisuje baseline i njegove TM revizije i faze u jednoj transakciji. Datum procene je dan zaključavanja baterije, a planirani početak ciklusa je početak te baterije. Pri prvom upisu ponovo se proverava snimak ulaza da promena profila ili povrede tokom računanja ne objavi zastareo plan.
- Fajlovi: `CyclePlan.kt`, `BuildWeek.kt`, `LegacyGenerator.kt`, `CyclePlanRepository.kt`, `GenerateCyclePlanUseCase.kt`.

## D214-injury: detaljni dnevnik, odluke L/P i revizije (T080)

- **Kontekst:** F7.7–F7.9 traži četiri ocene po treningu i obrazloženje za odluke L i P. Kratki unos posle treninga (T076) već ima sažeti bol. T059 menja samo dane od prvog nezapočetog dana i čuva prethodne verzije.
- **Odluka:** Dnevnik čuva četiri reda po prirodnom ključu DB §3.7. Skala za jutarnji unos iz Danas pokreće se za najraniji nedostajući datum. Sažeti unos `posle` koristi se za procenu kao zamenski izvor kada detaljan unos `tokom` još ne postoji. Nedostajući jutarnji unos blokira napredovanje. Podaci su dostupni samo u aplikaciji i ne ulaze u notifikacije.
- **Revizija:** L i P se procenjuju zasebno. Otvorene odluke dele reviziju plana kada su dostupne u istom trenutku. Ako drugi predlog plana čeka, korisnik prvo odlučuje o njemu. Pri potvrdi se ponovo proveravaju aktuelni dokazi i otvoreni bezbednosni događaji. Bez aktivnog plana sa budućim danima odluka se upisuje u istoriju epizode od danas. Pooštravanje ima prednost i primenjuje se kroz sigurnosni put T059.
- **Razlog:** Revizija sačuvanih dana zadržava najstrože postojeće doze i primenjuje strože nove plafone. Potvrda napretka ažurira istoriju faze, a povećanje ranije smanjene doze zahteva ponovno generisanje iz izvornih ulaza. Time se ne ukidaju ranije primenjena ograničenja niti menja započeti trening. Veze sa TM i fazom oporavka prenose se u reviziju.
- **Isključivanje:** Potvrda u istoj transakciji proverava najsvežije kriterijume motora i otvorene predloge. Za kraj režima traže se L4/P4, minimalno trajanje, stabilni potpuni unosi i očuvana funkcija i pokret prema `elbowExitCheck`.
- **Fajlovi:** `feature/lakat/`, `ElbowRepository.kt`, `ElbowEvidence.kt`, `engine/injury/{ElbowExit,PhaseRevision}.kt`, `PlanRevisionRepository.kt`, `TodayDao.kt`.

## D215-plan: posledice izmene podešavanja treninga (T081)

- PRD F11 traži pregled posledica po buduće stavke. Revizija u T059 koristi sačuvane dane od `effective_from`, konfiguraciju aktivnog plana i jednu potvrdu korisnika. Ako se prikazane posledice promene pre upisa, ekran traži ponovni pregled.
- Uklonjena oprema i nova ograničenja uklanjaju pogođene vežbe. Tolerisana doza u aktivnom lakat režimu prolazi kroz završni validator. Uključivanje prethodno uklonjene opreme, ukidanje ograničenja i veće doze važe pri sledećem računanju plana. Tekst ili isključivanje postojećih rehab/prehab stavki važe kroz reviziju. Ponovno uključivanje vraća stavku pri sledećem računanju, uz pravila rasporeda.
- Raspored i prioriteti važe za sledeći ciklus, a heuristički pragovi za naredne procene i generisanje planova. Prikaz formula čuva se u uređajskim podešavanjima i može se menjati odmah.
- Implementacija je u `engine/settings/ReviseForSettings.kt`, `data/repo/TrainingSettingsRepository.kt` i `app/feature/podesavanja/trening/`.

## D216-safety-rebuild: bezbedne zamene iz plana ciklusa (T079)

- **Kontekst:** T078 čuva ulaze za ponovno računanje, a važeći plan može već sadržati smanjenu dozu, izmenjene termine ili oporavak.
- **Odluka:** Bezbednosna revizija koristi ulaze početnog plana, važeće TM vrednosti i potvrđene L/P odluke da iz `buildWeek` dobije moguće zamene. Prihvata uporedivu zamenu u istoj stavci uz sačuvanu dozu kao plafon. Završni validator primenjuje ograničenja na svaki pogođeni dan. Za starije planove bez ulaza validator koristi sačuvane stavke. Postojeći datumi i veze sa oporavkom važe i u reviziji.
- **Razlog:** Revizija primenjuje nova ograničenja odmah i čuva prethodne odluke o smanjenju opterećenja.
- **Fajlovi:** `ReportProblemRepository.kt`, `SafetyReplan.kt`, `SafetyDayRebuild.kt`.

## D217-data: zaključavanje početne test baterije i prelaz u trening (T082)

- Korisnik na ekranu testa jednom potvrđuje zaključavanje. Ekran prikazuje nedostajuće obavezne baze i čeka da se završi aktivan beep test.
- U jednoj Room transakciji izvršava se prelaz baterije, generisanje i upis baseline-a iz T078 i prelaz ciklusa u trening kroz `TransitionRunner`. Zaključavanje koristi ključ `lock:test_battery:{id}:v{version}`. Ako su sve potrebne vrednosti prenete i baterija još ima stanje `planned`, prolazi kroz `in_progress` u istoj transakciji. Neuspeh poništava i dotadašnje upise i audit.
- Od poslednjeg dana otvorene početne baterije Danas vodi na pregled cele test nedelje. Datum rute ostaje unutar baterije i posle kalendarskog kraja. Posle uspešne potvrde Danas osvežava novi plan i stanje ciklusa.
- Pozitivni TM u standardnom ciklusu bez dodatnih ograničenja daje bazu za postojeću legacy formulu. Završni validator ostaje aktivan za nultu bazu, lakat sa TM vrednostima i postojeće slojeve bezbednosti, oporavka, specijalizacije ili budžeta.
- Implementacija je u `LockInitialTestBatteryRepository.kt`, `feature/test/`, `TodayReader.kt` i `ResolveNextAction.kt`.

## D218-training-max: revizija baze u važećem planu (T083)

- **Kontekst:** F19.3 i DB §5.8 traže potvrdu baze i budućih dana u jednoj komandi. Važeći plan može već imati pomerene nedelje, rasterećenje, bezbednosne zamene i dodatne vežbe.
- **Odluka:** predlog menja doze vezane za izabranu bazu u sačuvanim budućim danima. Zadržava raspored, ranije korekcije, nedelje testiranja i nezavisne baze. Za rast proverava ograničenje po reviziji, postojeći nedeljni budžet po vežbi i porodici, dostupnu tolerisanu nedelju i validator. Aktivni događaj bezbednosti odlaže predlog, a aktivna povreda i rasterećenje odlažu rast.
- **Trend:** najnovija i najmanje još jedna uporediva izloženost u prozoru razvojnih treninga moraju da podrže istu promenu. Procena koristi cilj i ostvarenje za tu bazu, RIR referentne serije, toleranciju i readiness. Standardni zapis bez ciljanog RIR-a ima konzervativnu referencu 2. Po završetku treninga prednost ima postojeći predlog oporavka. Korisnik može ručno predložiti vrednost kroz Napredak.
- **Razlog:** plan posle potvrde ostaje kontinuitet prethodnih odluka, a jedna izuzetna serija ili smanjena nedelja ne menja osnovu.
- **Fajlovi:** `trainingmax/`, `TrainingMaxRevisionRepository`, `TrainingMaxHistory`, `TrainingMaxEditSheet`.

## D219-reminders: lokalni termini i prikaz bez sistemske dozvole (T084)

- **Kontekst:** TECH §8.6 traži sedmodnevni plan dostupan dok je baza zaključana. PRD F11 ne određuje početne sate.
- **Odluka:** Provera spremnosti počinje u 18:00, jutarnji unos u 08:00, a podsetnik za backup je uključen. Tri izbora se čuvaju u DataStore-u i prenose šifrovanim backupom. Provera spremnosti se zakazuje za dane gornjeg dela tela ili nogu, od danas do šestog narednog dana. Jutarnji unos se zakazuje posle dana gornjeg dela tela u aktivnom režimu za lakat. Za današnji jutarnji podsetnik sesija od juče mora imati status završene ili delimične i još nemati jutarnji unos.
- **Raspored:** Ekran se zaključava odmah. `SessionManager` posle pozajmica daje podsetnicima ograničeno vreme za čitanje pre zatvaranja baze. Zatvaranje treninga i učitavanje ekrana Danas takođe osvežavaju plan. Sačuvana zona omogućava da se isti lokalni termini i datumi prebace u novu zonu bez otvaranja baze. Alarm se zakazuje sa desetominutnim prozorom, a zastareli događaj proverava se prema sačuvanom terminu.
- **Prikaz:** Dopušteni tap otvara Danas posle kapije aplikacije. Kada su obaveštenja isključena, Danas prikazuje dospele podsetnike. Prekidač backupa gasi opciona nedeljna obaveštenja o čuvanju, podešavanju i starosti backupa. Status neuspeha i obavezno upozorenje na Danas iz F12.5 ostaju dostupni.
- **Fajlovi:** `feature/reminders/`, `ReminderCalendarReader.kt`, `ReminderSettingsPage.kt`, `SessionManager.kt`, `DanasReminders.kt`, `AppPreferences.kt`.


## D220-accessory: kalibracija, dokaz tolerancije i potvrda doze (T085)

- Kontekst: Room v1 čuva parametre serije na `set_log` i varijantu na stavci snapshot-a. `accessory_progress` nema kolonu za reviziju plana.
- Odluka: Početni plan daje probnu submaksimalnu dozu na najmanjoj dostupnoj opremi kad postoji budžet. U režimu lakta zadržavaju se postojeće provere tolerancije i ograničenja. Proba ne daje novu preskripciju dok nije evidentiran unos posle treninga i prošao dan izloženosti. Aktivni lakat zahteva i jutarnji unos. Serije moraju imati iste parametre, upisan ciljani RIR i potvrđenu kontrolu pokreta. Odbijen predlog se ne ponavlja iz iste sesije.
- Odluka: Veza između predloga dodatne vežbe i plan revizije čuva se u audit redu sa oba identifikatora. T059 odlučuje o oba zapisa u jednoj transakciji i proverava dostupnost opreme pri potvrdi. Napredovanje menja samo budući razvojni rad. Izvršeni snapshot-i i baseline ostaju sačuvani.
- Fajlovi: `data/repo/AccessoryRepository.kt`, `AccessoryPlanRevision.kt`, `PlanRevisionRepository.kt`, `engine/specialization/`, `app/feature/trening/AccessorySetSheet.kt` i `app/feature/podesavanja/MisicneGrupeScreen.kt`.

## D221-retest: potvrđena spremnost, pomeren kalendar i poređenje (T086)

- **Kontekst:** F18.2 i DB §5.6 vezuju završni retest za spremnost, toleranciju i uslove testa. Raniji D187 je otvarao stanje `retesting` na osnovu kalendara.
- **Odluka:** Danas na datum retesta otvara proveru, koristi današnji check-in i poslednje sesije sa dokazom o toleranciji. Potvrda ponovo proverava dokaze i tek onda pokreće retest, odlaganje ili prelaznu nedelju. Ograničenja L/P i korisnička ograničenja se ponovo proveravaju pri upisu testa. Protokoli bez submaksimalne varijante se odlažu kada je potreban submaksimalni rad.
- **Kalendar:** Odlaganje ponavlja procenu posle pune nedelje oporavka. Bridge koristi najviše jedan dodatno smanjen blok ravnih serija iz podnete sesije rasterećenja sa čekiranim dozama. Potvrda čuva plan i reviziju makrociklusa u istoj transakciji, pomera datume preostalih okvirnih ciklusa i čuva protekle dane. Provera ostaje dostupna i posle isteka prvobitne nedelje.
- **Zapisi:** Retest u `required_codes_json` čuva parove koda i odobrenog protokola. Odloženi testovi imaju redove bez izmerene vrednosti. Na kraju baterije mogu se odložiti i neizvršeni testovi. Zaključavanje upisuje referencu na početni test istog ciklusa i njegovu uporedivost pre aktiviranja DB zaštite. Nastavak makrociklusa se potvrđuje na evaluaciji.
- **Fajlovi:** `data/repo/RetestRepository.kt`, `RetestTiming.kt`, `MacrocycleRevisionRepository.kt`, `TodayReader.kt`, `StateReconciler.kt`, `app/feature/retest/` i `app/feature/test/`.

## D222-cycle-evaluation: nastavak sa zaključanim retestom (T087)

- **Odluka:** Potvrda u jednoj transakciji upisuje evaluaciju i zatvara ciklus, a zatim aktivira naredni ciklus sa istim ID-jem zaključane retest baterije. Prvi razvojni dan sledi posle završetka ciklusa i baterije. Ako korisnik potvrdi drugi dozvoljeni cilj, bira se njegov šablon i potvrđuje revizija okvirnih datuma.
- **Baze:** Nova merenja dobijaju oznaku `retest`. Za odložene testove koristi se do 80% važeće potvrđene baze prethodnog ciklusa, zaokruženo naniže, uz primenu pravila Sistema za izvedene baze. Ako bezbedna baza nedostaje, ciklus ulazi u `bridge` bez objavljivanja punog plana.
- **Makrociklus:** Završni pregled i zatvaranje dostupni su kad su završeni svi važeći ciklusi. Wizard može da prenese završni retest prethodnog makrociklusa kad odgovara svim potrebnim testovima i pravilu D223.
- **Fajlovi:** `data/repo/CycleContinuationRepository.kt`, `CycleEvaluationReader.kt`, `CyclePlanRepository.kt`, `WizardCompletionRepository.kt`, `engine/trainingmax/` i `app/feature/evaluacija/`.

## D223-cycle-abort: izbor sledećeg koraka i svežina baterije (T093)

- **Kontekst:** F19.1 traži iste uslove testa. F19.3 dopušta prenos neposrednog retesta. Sistem 2.4 i 9.5 razlikuju test sa gumom i retest na kraju prelazne faze. Prekinuti ciklus može imati otvorenu nedelju testiranja ili validan zaključani retest.
- **Odluka:** Sledeći ciklus po pravilu počinje novom test nedeljom. Početak može biti najranije dan posle prekida i van ranije zakazanih neotkazanih baterija. Računanje potrebnih testova nove baterije kreće bez nasleđenih rezultata.
- **Ponovna upotreba:** Prenosi se samo zaključani retest ili parcijalni retest koji pripada prethodnom ciklusu. Svaki potreban test mora biti zabeležen u okviru te baterije i najviše 14 dana pre novog početka. Važeća verzija protokola, pokret, metod, pauze i kanonski ključ standardnih uslova moraju se poklopiti. Ako zapis ima referencu, mora biti uporediv sa početnim posmatranjem istog ciklusa. Ako nema referencu, prihvatljiv je samo rezultat iz standardnih uslova. Nedostajući, nedovoljni ili asistirani rezultati zahtevaju novu test nedelju.
- **Izbor:** Danas otvara pregled prekinutog ciklusa. Ako postoji sledeći ciklus, prikazuje se njegov datum početka i posledica za preostale okvirne cikluse. Završetak makrociklusa odbacuje okvirni nastavak i primenjuje `active → review → completed` u jednoj transakciji. Poslednji prekid i dalje pokreće postojeći automatski `review`.
- **Fajlovi:** `data/repo/AbortContinuationRepository.kt`, `data/repo/ReusableTestBattery.kt`, `app/feature/evaluacija/AbortEvaluationRoute.kt`.

## D224-release: Android 1.0.0 i Room šema v1 (T088)

- **Odluka:** Kandidat prvog izdanja nosi verziju `1.0.0` i `versionCode 10000`. Room šema v1 se zamrzava. Svaka naredna izmena šeme dobija novu verziju i migraciju prema D106 i D167.
- **Provera:** `assembleRelease` uključuje R8 i postojeću konfiguraciju potpisa. Za SQLCipher važe pravila aplikacije, a Room i `kotlinx.serialization` daju pravila uz biblioteke. U APK-u se proveravaju sertifikovani potpis, dozvole manifesta i DEX instrukcije koje pozivaju `Log.v`, `Log.d` ili `Log.i`.

## D225-state: deload → taper u prelaznoj nedelji

- **Kontekst:** DB §5.9 i PRD (stanja ciklusa) imaju `training → deload/taper → retesting`. Podrazumevani prelaz od dve nedelje (`BuildMacrocycle.timeline`) uvek daje prvo deload, pa taper. `start_taper` je bio dozvoljen samo iz `training`.
- **Odluka:** `start_taper` važi iz `training` i iz `deload`, a `StateReconciler` prvog dana taper nedelje prevodi ciklus iz `deload` u `taper`. Retest i dalje čeka potvrđenu spremnost (D221).
- **Razlog:** Bez ovog prelaza ciklus celu taper nedelju ostaje u `deload`, "Danas" prikazuje pogrešnu fazu, a istorija nema prelaz u taper.
- **Fajlovi:** `engine/state/TransitionTables.kt`, `data/tx/StateReconciler.kt`, `TransitionTest`, `StateReconcilerTest`.

## D226-state: ključ automatskog prelaza ciklusa i makrociklusa nosi verziju

- **Kontekst:** D102 daje automatskim prelazima ključ `auto:…:{datum}`. `TransitionRunner` pod ključem pamti i odbijanje, pa je `rejected_stale` (verzija promenjena između čitanja i upisa) odlagao prelaz do sutra.
- **Odluka:** `StateReconciler` dodaje verziju reda na kraj ključa i za ciklus i makrociklus (`auto:cycle:{id}:to_deload:{datum}:v{verzija}`), kao što već radi za isticanje predloga. Posle promene verzije isti dan dobija nov ključ. Ponovljeno pokretanje i dalje daje jedan prelaz, jer posle njega uslov za prelaz više ne važi.
- **Razlog:** Retka trka sa korisničkom akcijom ne sme da zadrži ciklus u pogrešnoj fazi ceo dan.
- **Fajlovi:** `data/tx/StateReconciler.kt`, `StateReconcilerTest`.

## D227-injury: trening koji je vratio fazu ne računa se ponovo

- **Kontekst:** nalaz A iz `CODE_REVIEW.md`. Vraćanje faze važi od istog dana, pa trening koji ga je izazvao ostaje u prozoru pravila bola. `usedForRegression` je odbacivao predlog na bilo kom zajedničkom ID-ju unosa, pa novi loši treninzi nisu vraćali fazu, a "napred" i "ponovi" nisu nastajali.
- **Odluka:** `InjuryInput.spentTrainings` (vrsta faze + dan treninga) puni se iz dokaza (`PhaseEvidence.painLogIds`) svih `nazad` odluka epizode. Engine unose potrošenog dana izbacuje za tu vrstu faze pre akutnog puta, pravila bola i kriterijuma za isključivanje režima. `usedForRegression` je obrisan, pa postoji jedan mehanizam. Prenos faze pri aktivaciji (`effectivePhases`) i legacy `proposePhase` / `phaseCandidate` nisu menjani (TS parity).
- **Razlog:** Po danu, a ne po ID-ju: naknadni `sutradan` za isti trening ne vraća fazu drugi put, a svaki nov loš trening je vraća tačno jednom.
- **Posledice:** Posle ažuriranja ranije ignorisan loš trening u prozoru može pri prvom sledećem unosu bola spustiti fazu jedan korak (namerno). Sačuvani budući dani se samo pooštravaju (D214), pa se doza u tekućem ciklusu posle toga ne vraća.
- **Fajlovi:** `engine/injury/{InjuryModels,InjuryPolicy,ElbowExit}.kt`, `data/repo/{ElbowEvidence,ElbowRepository}.kt`, `EvaluateInjuryTest`, `PhaseDecisionsTest`, `ElbowRepositoryTest`.

## D228-injury: kod dve odluke istog dana sidro faze je kasnija

- **Kontekst:** nalaz B. `phaseAnchor` je sa `maxByOrNull` kod istog datuma uzimao stariju odluku, čija se faza razlikuje od trenutne, pa je sidro svakog dana bilo "danas" i prozor procene nikad nije rastao.
- **Odluka:** `sortedBy { effectiveFrom }.lastOrNull()`: kod istog datuma važi kasnija odluka, kao u `Projection.lastAnchor`. Istorija iz baze je poređana po `decided_at, id`.
- **Razlog:** Isto sidro koriste predlog faze, kriterijum trajanja za isključivanje režima i nedelja u fazi.
- **Fajlovi:** `engine/injury/InjuryPolicy.kt`, `PhaseDecisionsTest`, `ElbowRepositoryTest`.

## D229-safety: značajan gubitak funkcije u bol logu je hard stop

- **Kontekst:** nalaz C. PRD F17 navodi gubitak funkcije, a D212 ga već tretira kao simptom "Iznenadna slabost". Unos bola ga je samo upisivao.
- **Odluka:** `ElbowRepository.save` posle upisa četiri reda, a pre procene, za trening od danas ili juče poziva `ReportProblemRepository.report` (`HardStop(SUDDEN_WEAKNESS, ELBOW)`, ključ `pain_function:{injuryId}:{datum}`). ID-jevi unosa idu u dokaze odluka o fazi, pa je trening potrošen (D227) i faza se vraća tačno jedan korak. Greška stopa se ne guta: ekran javlja neuspeh, a ponovljen unos je bezbedan (upsert i idempotentan ključ). Stariji unos ne zaustavlja ništa. Ekran upozorava pre čuvanja, a posle prikazuje crveno upozorenje sa putem do "Prijavi problem".
- **Razlog:** Postojeći stop daje bezbednosni događaj, prekid pogođenog rada, preračun budućih dana i uputstvo, bez drugog toka i bez izmene šeme. Istog dana nema poništavanja (D212, AT11).
- **Poznato ograničenje:** ključ je po datumu treninga, pa rešen stop nije pravio nov. Rešeno u D231.
- **Fajlovi:** `data/repo/{ElbowRepository,ElbowModels,ReportProblemRepository}.kt`, `app/feature/lakat/{PainEntryScreen,LakatViewModels}.kt`, `res/values/strings_lakat_bol.xml`, `ElbowRepositoryTest`, `PainEntryScreenTest`.

## D230-release: Android CI, verzija 1.0.1 i verzija engine-a

- **Kontekst:** nalaz D. CI je pokretao samo zamrznuti `web/`. Popravke nalaza A–E idu na telefon kao nova instalacija.
- **Odluka:** `.github/workflows/android.yml` na `push` na `main` i na `pull_request` pokreće `./gradlew preCommit` (JDK 21, platforma 36), bez tajni i keystore-a. Filter putanja je `android/**`, plus `DB.md` (testovi šeme ga čitaju) i sam workflow. `app.versionName=1.0.1` (`versionCode 10001`). `ENGINE_VERSION` ostaje `2.0.0`.
- **Razlog:** Instalacija traži veći `versionCode` (TECH 11.3). Zadržana verzija engine-a odstupa od TECH §4 (minor za nova pravila), kao i kod D225: izdanje razlikuje verzija app-a, a legacy izlaz i parity se ne menjaju. `ci.yml` i `backup.yml` (web) nisu dirani.
- **Fajlovi:** `.github/workflows/android.yml`, `android/gradle.properties`, `README.md`.

## D231-safety: nov značajan gubitak funkcije posle rešenog stopa pravi nov stop

- **Kontekst:** ograničenje iz D229. Ključ `pain_function:{injuryId}:{datum}` je po danu treninga. Ako je stop za dan D rešen ("Simptomi su prošli", najranije D+1), pa se za isti trening unese jutarnji bol sa značajnim gubitkom funkcije, ključ je već postojao i prijava je vraćala sačuvan ishod. Današnji rad se nije zaustavljao, a faza se nije vraćala.
- **Odluka:** `ReportProblemRepository.nextKey(base)` bira ključ po generacijama: `base`, pa `base:2`, `base:3`... Generacija čiji je bezbednosni događaj rešen se preskače. Ključ koji nije upisan, ili čiji stop još važi, ostaje isti, pa je ponovljen unos i dalje idempotentan (i posle pada pre ili posle lokalnog commit-a, D229). `ElbowRepository.save` koristi `nextKey`. Nov stop vraća faze još jedan korak (`tighten`), pošto korisnik posle "Simptomi su prošli" ponovo javlja gubitak funkcije. Tekst za ponovljen stop sada kaže da stop "još važi".
- **Razlog:** Bezbednost ima prednost (PRD F17: pri nesigurnosti konzervativnije). Ručni zaobilazak preko "Prijavi problem" više nije potreban. Šema se ne menja, a postojeći ključevi prve generacije ostaju važeći.
- **Posledice:** I ponovno čuvanje istog unosa sa "Znatno slabija" posle rešenog stopa pravi nov stop. Ekran pre čuvanja upozorava da čuvanje zaustavlja rad, pa je to namerno. Unos zaustavlja rad samo do dana posle treninga (`lossIsFresh`), a stop se rešava najranije narednog dana, pa po treningu nastaju najviše dva stopa.
- **Fajlovi:** `data/repo/{ReportProblemRepository,ElbowRepository}.kt`, `res/values/strings_lakat_bol.xml`, `ElbowRepositoryTest`.

## D232-readiness: provera stanja ne primenjuje ponovo fazne faktore lakta

- **Kontekst:** Generator ugrađuje fazu lakta u plan, a `evaluateReadiness` je posle upitnika primenjivao iste faktore još jednom, i na zeleno (suprotno PRD F16.2 i D161). Na L0/P0 danu, uz upitnik bez problema: 4x3 → 2x3, pauze 180 → 270 s, a na danu za noge 60 → 90 s. Procentualni plafon je uz to računat sa nedeljom u fazi 0, pa je bio stroži od plana.
- **Odluka:**
  - Validacija već izgrađenog dana primenjuje samo razliku između faze sačuvane u danu i važeće faze (`injury/StoredPhaseLimits.relativeToStoredPhases`): u proveri stanja, korisničkom smanjenju, reviziji faza i reaktivnom deload-u i nastavku. Nastavak relativizuje po fazi izvornog dana. Zabrane, procentualni plafoni, `maxPullDays` i minimalni EMOM interval ostaju.
  - Faktor pauze važi samo za blok sa vučom ili potiskom i za samostalan P blok. Noge i core ga ne dobijaju.
  - Nedelja u fazi dolazi iz `PhaseTimeline` (potvrđena istorija i nedelje plana) preko `projectPhases`, kao u generatoru. `data` ga prosleđuje iz `CheckInRepository`. `RetestTiming` ostaje bez njega (nedelja 0, konzervativnije).
  - `setsCap` normalizuje proizvod pre `floor`: odnos 0,6/0,8 je u floating pointu davao seriju manje (4 serije → 2 umesto 3).
  - `app.versionName=1.0.2`. `ENGINE_VERSION` ostaje `2.0.0` (presedan D225 i D230).
- **Razlog:** Fazni faktori se ne množe dvaput (D161). Provera stanja sme da smanji dan samo zbog onoga što je upitnik pokazao ili što se od izrade plana promenilo.
- **Odstupanja od plana popravke:**
  - `PhaseTimeline` nosi i kalendar, ne samo istoriju: projekcija sama pomera fazu, pa bi se samo iz istorije nedelja opet računala kao 0.
  - Faktor pauze u relativizaciji je najveći od zajedničkog odnosa i odnosa zasebno za L i P. Ranije je L3/P3 → L2/P3 davalo "bez produženja", jer je P3 faktor 1,25 sakrio rast L faktora.
  - Novo polje `ReadinessInput.phaseTimeline` ulazi u `inputsHash` readiness stamp-a. `CheckInRepository` taj stamp ne čuva, a postojeći testovi ugovora prolaze.
- **Posledice:**
  - U režimu lakta deload smanjuje samo ono što daje `shapeRecoveryWeek` (D162). Ako je tolerisana nedelja bila mnogo veća od sidrene, deload može imati isti broj serija kao plan.
  - Ponovljen upitnik za otvorenu, nezapočetu sesiju prepisuje ranije prilagođen snapshot iz plana (`CheckInRepository.writeSession`).
  - Budžet naredne nedelje se ne menja: sesija sa bilo kojim `plan_adjustment` i dalje nije reprezentativna.
- **Poznata ograničenja (nisu menjana):**
  - `PhaseCaps` ima jedan `restFactor` za L i P. Prelaz P2 → P3 uz L0–L2 zato može produžiti i pauze vuče i potiska (izvedeno iz koda, bez testa; greška je ka dužoj pauzi). Zaseban `dipsRestFactor` se ne uvodi.
  - Procentualni plafon ima istu vrstu floating point greške u `maxReps` i `roundFormulaScheme` (`floor(0.7 * 90)` daje 62 umesto 63).
  - `AccessoryPlanRevision`, `TrainingMaxRevisionRepository` i `ReviseForSettings` ne prosleđuju fazne faktore, a `BuildWeek` koristi referencu pre faktora.
- **Fajlovi:** `engine/injury/{StoredPhaseLimits,InjuryConstraints,PhaseRevision}.kt`, `engine/readiness/{StoredDaySafety,ReadinessModels,EvaluateReadiness,DayReduction}.kt`, `engine/recovery/ReactiveRecovery.kt`, `engine/safety/SafetyReplan.kt`, `engine/validation/{SafetyPass,Rounding}.kt`, `data/repo/{CheckInRepository,ElbowEvidence,ElbowRepository,RetestTiming,SessionSafety}.kt`, `android/gradle.properties`, `ReadinessTest`, `ReduceByUserTest`, `ValidatePlanTest`, `StoredPhaseLimitsTest`, `PhaseDecisionsTest`, `ReactiveRecoveryTest`, `CheckInPhaseTest`.

## D233-ci: nove verzije GitHub akcija, zakačene za commit

- **Kontekst:** Android CI je javljao da `checkout@v4`, `setup-java@v4` i `setup-gradle@v4` rade na zastarelom Node 20. `gradle/actions` od v6 podrazumevano kešira preko komponente `gradle-actions-caching`, koja nije otvorenog koda i ima posebne uslove korišćenja.
- **Odluka:** `actions/checkout` v7.0.1, `actions/setup-java` v6.3.0, `gradle/actions/setup-gradle` v6.4.1 sa `cache-provider: basic`. Svaka akcija je zakačena za pun SHA commita, sa verzijom u komentaru. Pri izboru su commitovi imali verifikovan potpis. `ci.yml` i `backup.yml` (web) nisu dirani.
- **Razlog:** Tag se može pomeriti, a SHA ne. `basic` zadržava keš i proveru wrapper jar-a bez prihvatanja novih uslova. v6.4.1 sadrži i popravku GHSA-chpw-2mqm-95cc (tiče se `dependency-submission`, koji se ovde ne koristi).
- **Posledice:** Nova verzija akcije se uzima ručnom zamenom SHA.
- **Fajlovi:** `.github/workflows/android.yml`.

## D234-ui: nov vizuelni jezik, temelj dizajn sistema

- **Kontekst:** Redizajn, faza 1. Korisniku sve kartice izgledaju isto (ista siva na crnom, jedna zelena) i teško se snalazi. Vizuelna referenca je `design/redesign-mockup.html`; tabele tokena na dnu su konačne boje i veličine.
- **Odluka:**
  - **Boje:** toplija tamna paleta sa nivoima površina: pozadina `#0F0E0D`, površina 1 `#1A1917`, površina 2 `#24221F`, površina 3 `#2E2B27`, tekst `#F5F3EF` / `#B5B0A8`, okvir bela 8% / 20%, glavno dugme `#22C55E` sa tekstom `#04210F`. `TgColors` je proširen statusnim bojama, `changedContainer` i `chartLine`. `danger`/`dangerContainer` iz mockup-a su M3 `error`/`errorContainer`, `focusRing` je postojeći `ring`, a `warning*` ima iste vrednosti kao `statusPartial`/`changed*`. Nema novog `CompositionLocal`-a.
  - **Zelena** je samo za glavno dugme i "urađeno" (čekirana serija, progres). Izabran tab, prekidač, vrednost skale i podrazumevana značka su neutralni; izabrano je svetlo polje sa tamnim tekstom ili popunjena ikona.
  - **Tipografija:** fontovi su isti. Skala: naslov 24 (panel i dijalog 22), podnaslov 18, telo 16, oznaka 13, brojevi mono 28 i 64. `bodyMedium` 14→16, `labelLarge` 14→16, `labelMedium` 12→13 (donja traka), `dose` 20→28.
  - **Veličine:** `gutter` 16→12 (7 × 48 = 336 na 360dp), kartica radius 16, panel 24, `setSquare` 72 (ranije 56).
  - **Nove komponente:** `TgStatus` (+ `TgStatusMarker`, `TgStatusLabel`), `TgWeekStrip`, `TgMonthCalendar` (+ `TgCalendarDay`), `TgScreenHeader`, `TgOverflowMenu` (+ `TgMenuItem`), `TgSectionTitle`, `TgStatTile`, `TgLineChart`, `TgBottomAction`, i `TgCard(tone = ...)`. Postojeći pozivi se ne menjaju: novi parametri imaju podrazumevane vrednosti.
  - **Odstupanja od plana u detalju:** `TgCalendarDay.status` sme biti `null` (dan bez plana). `TgScreenHeader` ima i `backModifier` (za postojeće test tagove). "Poslednja"/"Najbolja" na grafiku su iznad linije, kao u mockup-u. `TgSectionTitle` velika slova crta samo na ekranu; semantika zadržava zadati tekst. `TgStatTile` na `fontScale` > 1,3 stavlja oblik stanja iznad oznake, da se "Preskočeno" ne prelomi usred reči.
- **Razlog:** Slojevi i status moraju da se razlikuju na prvi pogled. Zamenjuje stilske delove D80, D88 i D112 (shadcn izgled se ne mora pratiti; nova zelena ima kontrast i kao tekst, pa zaštita "primary nije tekst" otpada). Sva pravila pristupačnosti ostaju: mete ≥ 48dp (glavna akcija ≥ 56dp), kontrast ≥ 4,5, status po obliku, boji i reči, bez horizontalnog skrola na fontScale 2.0 i 360dp.
- **Okruženje za proveru:** emulator `Pixel_3a_API_36` sa gustinom 480 (širina 360dp), jer `Pixel_9_Pro_XL` iz D82 ne postoji na ovoj mašini. JDK 21 je Temurin. Emulator nema zaključavanje ekrana i ono se ne podešava iz sesije, pa se aplikacija vidi samo do ekrana "Postavi zaključavanje ekrana"; nove komponente su proverene na fontScale 1,0 i 2,0 privremenim instrumentisanim testom koji nije u repou.
- **Izmenjeni testovi (vrednosti tokena):** `TgTokensTest`, `TgContrastTest` (asercija "primary na pozadini < 4,5" zamenjena sa "tekst na glavnom dugmetu ≥ 4,5" i dodati statusni parovi), `TgThemeGalleryTest` (hex tekstovi).
- **Fajlovi:** `android/core/designsystem/src/main/{kotlin/dev/trening/designsystem/{theme,component,gallery},res/values/strings_redesign.xml}`, testovi u `android/core/designsystem/src/test`, `android/app/src/main/kotlin/dev/trening/app/nav/AppBottomBar.kt`, `android/app/src/main/res/values/colors.xml` (pozadina ikonice, splash-a i prozora usklađena sa temom).

## D235-plan: kalendar kao koren taba Plan, status "Propušten" u prikazu, svi ciklusi na `PlanCiklusi`

- **Kontekst:** Redizajn, faza 2. Do plana jednog dana išlo se kroz Plan → Ciklus → Nedelja → Dan. Korisnik želi da u kalendaru nađe bilo koji dan i jednim dodirom otvori njegov plan.
- **Odluka:**
  - **Koren taba Plan** (`composable<Plan>`) je `PlanCalendarScreen`: `TgScreenHeader` "Plan" sa menijem ⋮, traka ciklusa i `TgMonthCalendar` za mesec, od ponedeljka, sa strelicama (bez pagera). Ekran nosi tag `planScreenTag("Plan")`.
  - **Vremenska linija** (`PlanTimelineScreen`) se ne briše: seli se na novu rutu `PlanCiklusi` (tag `planScreenTag("PlanCiklusi")`, naslov "Svi ciklusi", dugme "Nazad"). Sve funkcije, test tagovi i `PLAN_POSITION_TAG` ostaju na njoj. `PlanCycle` i `PlanWeek` ostaju registrovani (Istorija, readOnly).
  - **Podaci:** `PlanRepository.observeCalendar(cycleIds, from, to)` (jedina izmena u `:data`, samo dodavanje). Status ide kroz postojeći `displayStatus`; kad se dva ciklusa preklapaju na isti datum, važi veći `cycleId` (kao `PlanDao.currentPlanDayOn`). Kalendar traži samo započete cikluse (sve osim `proposed`/`discarded`, dakle i završene i prekinute), za dane prikazanog meseca.
  - **Mapiranje statusa** je čista funkcija `calendarStatus(summary, today)`: `completed` → Urađeno, `partial` → Delimično, `skipped` → Preskočeno, `in_progress` → Danas, odmor → Odmor, današnji datum → Danas, raniji `planned`/`adjusted` → **Propušteno**, ostalo → Planirano. "Propušteno" postoji samo u prikazu; baza nema taj status.
  - **Okvirni dani:** datumi svih ciklusa u statusu `proposed` (okvirni ciklusi i predlog prvog ciklusa, koji još nemaju `plan_day`) dobijaju status Okvirno i nisu dodirljivi; dan plana ima prednost nad okvirnim datumom (npr. retest nedelja prethodnog ciklusa). Legenda to objašnjava ("Okvirno: plan se pravi na početku ciklusa").
  - **Danas bez plana** (npr. okvirni ili prazan dan) i dalje ima prsten, bez statusa i bez dodira. Ostali datumi bez plana su sivi i nedodirljivi.
  - **Opis za TalkBack** gradi ekran: "Ponedeljak, 16. novembar, Delimično, MAXXING" (datum, "danas", status reč, naslov dana; za odmor bez naslova, za dan van plana "bez plana").
  - **Mesec:** `PlanCalendarViewModel` čuva izabrani mesec u `SavedStateHandle`, a dane čita kroz `flatMapLatest` na `observeCalendar`. Početni mesec je mesec od `today` (`AppClock`), ograničen na `MacrocycleTimeline.start..end`; strelice su ugašene na granicama. Ciklusi dolaze iz `PlanTimelineViewModel.content` (isti `viewModel(key = "planTimeline")`).
  - **Traka ciklusa** je jedan red iz `positionLine(position)`, iste logike kao `PositionCard` (izdvojena funkcija koju koriste oba ekrana): npr. "Ciklus 2 · Razvoj, nedelja 3 od 6" (faza se zove kao na vremenskoj liniji, "Razvoj"). Dodir otvara `PlanCiklusi`. Ispod je ukrasna traka nedelja ciklusa iz mockup-a; isti podatak je već tekstom.
  - **Meni ⋮:** "Svi ciklusi" i "Istorija ciklusa" uvek; "Prekini ciklus" kad postoji ciklus u toku; "Odbaci okvirne cikluse" kad neki ciklus ima `discardCount > 0` (bira se prvi takav, pa odbacivanje uklanja i sve posle njega, kao na vremenskoj liniji). Obe destruktivne stavke traže potvrdu i ugašene su dok komanda traje.
  - **Dijalozi** za prekid i odbacivanje i poruka posle komande su izdvojeni u `CycleEditDialogs.kt` (`CycleEditDialogs`, `CycleNotice`) i koriste ih oba ekrana preko istog `PlanTimelineViewModel`. Čist refaktor: tekstovi i tagovi su isti.
- **Razlog:** Jedan dodir od taba do dana. Mapiranje je čista funkcija sa JUnit testom, a ponašanje ViewModel-a vremenske linije, use case-ovi i rute se ne menjaju (dodata je samo ruta `PlanCiklusi` i parametar `onBack` sa podrazumevanom vrednošću).
- **Izmenjeni testovi (razlog b, element premešten):** `PlanTimelineScreenTest` otvara `PlanCiklusi` umesto `Plan` (asercije iste); `IstorijaTest.planTabImaDugmeIstorijaCiklusaKojeOtvaraListu` prvo otvara meni ⋮. `AppNavigationTest`: dodat slučaj `PlanCiklusi` (postojeći slučajevi isti).
- **Novi testovi:** `PlanCalendarRepositoryTest` (`:data`: opseg, status, preklapanje, prazan rezultat), `PlanCalendarStatusTest`, `PlanCalendarScreenTest` (mreža, legenda, opis ćelije, klik otvara `PlanDay`, okvirni dan nije dodirljiv, strelice i granice, meni sa četiri stavke i potvrdom prekida, traka i meni vode na `PlanCiklusi`, fontScale 2 na 360dp bez horizontalnog skrola i sa ćelijama ≥ 48dp).
- **Fajlovi:** `android/data/src/main/kotlin/dev/trening/data/repo/PlanRepository.kt`, `android/app/src/main/kotlin/dev/trening/app/feature/plan/{PlanNavigation,PlanTimelineScreen,PlanCalendarScreen,PlanCalendarViewModel,PlanCalendarStatus,CycleEditDialogs}.kt`, `android/app/src/main/res/values/strings_plan.xml`, testovi navedeni iznad.

## D240-plan: ekran dana, kartica po vežbi, strelice za susedne dane

- **Kontekst:** Redizajn, faza 3. Ekran dana je bio dugačak spisak: tri pune liste (početni, prilagođeni, izvedeno) bez prelaza na susedni dan.
- **Odluka:**
  - **Raspored:** `TgScreenHeader` ("Ponedeljak, 16. nov", meni ⋮ sa "Prijavi problem", a za današnji dan i "Idi na Danas"), kartica dana (`Highlight`: naslov, uloga i faze, status kao `TgStatusLabel` sa istom `stateDescription`), "Prilagođeni plan" sa po jednom karticom za svaku vežbu, pa sklopljeni "Izmene plana", "Početni plan" i trend dodataka. Strelice "Prethodni dan" / "Sledeći dan" su zakačene dole (`TgBottomAction`), a od `fontScale` 1.3 stoje jedna ispod druge.
  - **Početni plan** plan redizajna ne pominje, a PRD traži razliku baseline / adjusted / actual: ostaje na ekranu, sklopljen ("Prikaži početni plan"), sa istim karticama i istim panelom detalja.
  - **Izvedeno** više nije posebna lista, nego red na kartici vežbe: "Urađeno: 8, 8, 7, 6", "Urađeno: 7 (1 od 2)" (neurađena serija u nizu je "nije urađeno") ili "Nije urađeno". Red se prikazuje kad postoje upisi, a kod zatvorenog treninga i za vežbu bez upisa. Grupisanje po `planItemId` je isto kao ranije; broj mesta za "od N" daje `itemSetCount` iz engine-a (isti kao na ekranu treninga), a opciona penalty serija nema "od N". kg, cm i RIR dodataka ostaju ispod reda.
  - **Status u zaglavlju:** oznaka iz `calendarStatus` (isti oblik i boja kao u kalendaru), reč iz `SessionStatus.planLabel()`, osim "Propušteno" i "Odmor"; za današnji dan "Danas · …". Prošli dan bez sesije dodaje "Nema upisa za ovaj trening." umesto "Izvršenje još nije zabeleženo." (budući dan više nema taj red).
  - **Pauza:** blok sa jednom vežbom nosi pauzu na kartici ("Pauza 90s"); blok sa više vežbi (npr. superset) jednom, ispod naslova bloka, jer važi za krug. Vrsta pauze i napomena o tajmeru prešli su u panel detalja; napomene bloka (tempo, lakat i dr.) ostaju vidljive.
  - **Odmor:** kartica "Dan odmora"; blokovi se i dalje prikazuju ako ih dan odmora ima (npr. rehab). **Bez plana:** postojeći prazan tekst, uz zaglavlje i strelice.
  - **Strelice:** `PlanDay.resolveCycle` (podrazumevano `false`) i `PlanRepository.cycleIdOn(date)`; kad datum nema plan, važi aktivni ciklus kao i do sada. `AppNavigator.replace` (`popBackStack` pa `navigate`) čuva kratak back stack. `readOnly` se prenosi, pa u arhivskom prikazu natpis ostaje i kad strelice pređu u drugi ciklus.
  - **"Idi na Danas"** koristi novi `AppNavigator.openStart()` (povratak na početni ekran), ne `openTab`: kad je ekran otvoren pravo sa Danas pre prvog prelaska na neki tab, `openTab(DANAS)` zbog `restoreState` vraća isti ekran. `openTab` i donja traka nisu menjani.
- **Razlog:** Doza se vidi odmah, detalji na dodir, a planirano i urađeno stoje jedno uz drugo.
- **Izmenjeni testovi:** `PlanBrowseTest` prvo otvara sklopljeni početni plan (razlog b); "Izvedeno" i "Serija 1 · Ponavljanja 7" zamenjuje "Urađeno: 7 (1 od 2)" (razlog a).
- **Novi testovi:** `PlanDayModelTest` (red "Urađeno", tekst pauze), `PlanDayScreenTest` (strelice preko granice ciklusa i povratak u kalendar, `resolveCycle`, propušten dan, meni, fontScale 2), `cycleIdOn` u `PlanCalendarRepositoryTest`.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/plan/{PlanDayScreen,PlanDayModel,PlanNavigation}.kt`, `android/app/src/main/kotlin/dev/trening/app/nav/AppNavigator.kt`, `android/data/src/main/kotlin/dev/trening/data/repo/PlanRepository.kt`, `android/app/src/main/res/values/strings_plan.xml`, testovi navedeni iznad.

## D236-danas: nedeljna traka, jedna kartica dana, jedno zakačeno dugme

- **Kontekst:** Redizajn, faza 4. "Danas" je bio niz kartica jednake težine, a nedelja se videla tek na tabu Plan. Uz to, ekran otvoren pravo sa Danas (npr. dan plana) nije se zatvarao dodirom na tab "Danas".
- **Odluka:**
  - **Raspored:** `TgScreenHeader` "Danas" sa datumom, `TgWeekStrip` (pon–ned), red ciklusa, upozorenja (baneri, backup, podsetnici, spremnost), kartica dana (`Highlight`), pa zakačeno (`TgBottomAction`) glavno dugme i "Prijavi problem ili bol" ispod njega. `DanasViewModel`, `TodayLoader`, redosled akcija i `actionDestination` nisu menjani.
  - **Traka** čita sve započete cikluse makrociklusa (kao kalendar na tabu Plan, uključujući okvirne dane), pa je tačna i kad nedelja prelazi granicu ciklusa. Dodir na dan otvara `PlanDay(date, resolveCycle = true)`.
  - **Kartica dana** spaja dosadašnje "dan" i "sledeći korak": tip i broj vežbi, naslov dana, naslov i opis akcije, status sesije, prve 4 vežbe sa dozom i "Ceo plan dana" (prema odobrenom mockup-u). Dugme je jedino primarno.
  - **Red ciklusa:** "Ciklus 2 · nedelja 3 od 6 · faza", ispod cilj, šablon i kraj (PRD F22/F4.1). Nedelja se broji preko celog ciklusa (test do retesta), za razliku od trake na tabu Plan koja broji unutar faze. Dodir otvara tab Plan.
  - **Izmena plana:** baner "Plan je promenjen" i kartica izmene su jedan red "Plan za danas je prilagođen (N)" sa do tri razloga (PRD traži razlog), koji otvara dan.
  - **Lakat:** stalno dugme i `DANAS_ELBOW_TAG` su uklonjeni; ostaju baner upozorenja i podsetnik za jutarnji bol. Ulaz u Napredak dodaje faza 6, a do tada je Lakat dostupan i iz Podešavanja.
  - **Navigacija:** `AppNavigator.openTab` za tab Danas ne vraća sačuvano stanje (`restoreState = false`). Danas nema podekrane, a `popUpTo(saveState)` je ekran otvoren pravo sa Danas čuvao kao stanje tog taba i odmah ga vraćao. `openStart()` nije korišćen jer bi bacio zapamćene podekrane drugih tabova.
  - **Dizajn sistem:** današnji broj u `TgWeekStrip`/kalendaru ima mali unutrašnji razmak, da ga pri fontScale 2 prsten ne preseče.
  - Nekorišćeni `danas_*` tekstovi su obrisani.
- **Razlog:** Jedan sledeći korak je uvek na istom mestu i vidljiv bez skrolovanja, a nedelja i dan su na jedan dodir.
- **Izmenjeni testovi:** `DanasScreenTest`: test za dugme Lakat zamenjen testom da dugmeta nema, a upozorenje vodi na Lakat (razlog b); novi tekstovi reda ciklusa, faze i izmene plana (razlog a). `DanasReportEntryTest`: dugme je zakačeno, pa nema `performScrollTo` (razlog b).
- **Novi testovi:** traka, kartica dana i fontScale 2 u `DanasScreenTest`; `cycleWeeks` u `DanasDestinationTest`; dva slučaja povratka na Danas u `AppNavigationTest`.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/danas/{DanasScreens,DanasPlan,DanasText,DanasDependencies}.kt`, `android/app/src/main/kotlin/dev/trening/app/feature/plan/{PlanCalendarStatus,PlanCalendarScreen}.kt`, `android/app/src/main/kotlin/dev/trening/app/nav/AppNavigator.kt`, `android/core/designsystem/src/main/kotlin/dev/trening/designsystem/component/TgCalendar.kt`, `android/app/src/main/res/values/strings_danas.xml`, testovi navedeni iznad.

## D237-trening: jedna vežba po ekranu, kružni blok kao jedna stranica, bez pager-a

- **Kontekst:** Redizajn, faza 5. Ekran Trening je bio jedan dugačak skrol svih blokova; korisnik je tražio jednu vežbu na ekranu. `TreningViewModel`, `TreningTimers`, `TreningTimerHost`, `SetCheckedListener`, svi sheet-ovi i `Overlays` nisu menjani.
- **Odluka:**
  - **Stranice** (`TreningPages.kt`, čista funkcija `pagesOf(day)`): blok je jedna stranica kad je kružni (`ROUND_BLOCK_KINDS` iz tajmera: superset, kompleks, kružni, talas, ABS; plus EMOM i HIIT, koji imaju zajednički interval), rehab, beep test, blok sa kaznenom (opcionom) stavkom (kaznena stavka pripada glavnoj, npr. penalty blok), ili blok sa najviše jednom stavkom. Ostali blokovi (ravne, top/backoff, JR, lestvica, piramide…) daju stranicu po vežbi. Na stranici je zaglavlje bloka (naziv, pauza, uputstva, dugme EMOM/beep) i samo njena vežba (`BlockCard(items = …)`).
  - **Početna stranica** je stranica sa `DayModel.activeItem`, inače prva. Indeks i poslednja aktivna stranica su u `rememberSaveable` (rotacija, novi proces).
  - **Automatski prelaz** (`autoAdvance`): kad se sledeći korak pomeri sa stranice na kojoj je korisnik bio (i koja je bila aktivna) na stranicu iza nje, ekran prelazi na novu aktivnu stranicu (i kad je stranica između već urađena, ide na prvu sa sledećim korakom). Važi i posle "Preskoči vežbu" jer i to završava vežbu. Ako je korisnik ručno na drugoj stranici, ne pomera se.
  - **Prelaz:** "Prethodna"/"Sledeća" (56dp, tekst; na granicama onemogućene, ali na mestu), prevlačenje levo/desno (`detectHorizontalDragGestures`, prag 64dp) i `AnimatedContent`. `HorizontalPager` nije korišćen (testovi zabranjuju horizontalni skrol). Pri sistemskom "Ukloni animacije" (`ANIMATOR_DURATION_SCALE = 0`) stranica se menja bez prelaza. Posle promene stranice skrol se vraća na "Vežba N od M".
  - **"Sve vežbe"** otvara `TgSheet` sa svim stranicama: broj i naziv ("(sada)" za prikazanu), doza ili članovi kruga, "Urađeno n od m" i stanje rečju (Nije počelo / Delimično / Urađeno / Preskočeno) uz `TgStatusMarker` (oblik + boja). Klik skače na stranicu. Sheet je zasebno stanje ekrana, `Overlays` je isti.
  - **Zaglavlje dana** je kompaktno (naslov, datum i status u jednom redu, napredak sa `TRENING_PROGRESS_TAG` i `liveRegion` kao ranije); baneri, spremnost (crveno) i napomene dana ostaju iznad stranice.
  - **Šta je zakačeno:** gore uvek `TopBar` (Nazad + bezbednosni stop, bez potvrde) i `TimerBar`; na fontScale ≤ 1.3 su Nazad i stop u jednom redu (stop zauzima ostatak širine i prelama tekst u dva reda; ranije su bila dva reda), na većem fontu svako u svom redu kao ranije. Dole je jedna `TgBottomAction` zona: "Prethodna/Sledeća", pa akcija dana (Završi / Preskoči dan / Unos posle treninga / Gotovo, iste kao ranije). **Pri fontScale ≥ 1.5 ili visini ekrana < 600dp (npr. vodoravno)** donja zona ide na kraj skrola, a zakačeni ostaju samo stop i traka tajmera. Razlog: na fontScale 2 i 360dp zakačeni vrh (oko 170dp, plus oko 170dp trake tajmera dok je tajmer sklonjen) i donja zona (oko 250dp) bi ostavili manje od trećine ekrana za vežbu; ovako je za skrol ostalo oko 400dp i naziv, doza i kvadratići se dosežu skrolom. Bezbednosni stop je jedini kritičan i uvek je zakačen. Na fontScale 2 su "Prethodna" i "Sledeća" jedna ispod druge, da se reči ne lome.
  - Naziv vežbe je krupniji (`titleLarge`), doza ostaje `TgTheme.type.dose`, kartica bloka je `TgCardTone.Elevated` (mockup "hero"). Kvadratići su i dalje `TgSetSquare` (tap samo štiklira, dugi pritisak menja broj). Ekran sam postavlja boju teksta (`onBackground`), ne oslanja se na `Scaffold`.
  - Mockup na ekranu treninga ima "Završi trening" umesto "Sledeća" na poslednjoj stranici i veliki tajmer pauze; po planu `BottomBar` i tajmeri ostaju kakvi jesu.
- **Razlog:** Jedna vežba je jedan sledeći korak; kružni blok mora ostati zajedno jer se pauza pokreće tek posle runde (`TreningTimers.roundDone`), a EMOM ima jedan tajmer za ceo blok.
- **Izmenjeni testovi (razlog b, elementi su na drugoj stranici):** `TreningScreenTest`: prvi test proverava redosled preko "Sledeća" (zgib je stranica 1, sklek 2) i ide na stranice TH/BH, ABS i rehab; "vremenska serija", "završetak sa neurađenim" (kvadratić skleka), "kaznene serije", "rehab" prvo idu na stranicu; "preskakanje vežbe" posle prelaza proverava preskočene serije na stranici zgiba (ekran sam pređe dalje); fontScale 2 test prolazi kroz sve stranice i na svakoj proverava 56dp, `stateDescription`, vidljiv stop, bez horizontalnog skrola i odsečenog teksta, plus "Prethodna/Sledeća" i red u "Sve vežbe". `TreningTimerTest`: EMOM test prvo ide na stranicu EMOM-a. `ReleaseFlowInstrumentedTest`: pre tapa na seriju bira stranicu vežbe iz "Sve vežbe". Nova pomoćna `goToPage(key)`/`goToBlockPage(block)` i `PAGES` u `TreningFixture.kt` (po ključu stavke, jer fixture ima više stranica sa istim nazivom "Zgib").
- **Novi testovi:** `TreningPagesTest` (stranice po vrsti bloka, početna stranica, `autoAdvance`, stanje stranice bez kaznene stavke); u `TreningScreenTest`: spisak "Sve vežbe" po redosledu sa stanjem rečju, automatski prelaz posle poslednje serije, ručno izabrana stranica ostaje, prevlačenje i granice (tap samo štiklira), stop vidljiv i bez potvrde na svakoj stranici.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/trening/{TreningPages,TreningPager,TreningScreens,TreningParts}.kt`, `android/app/src/main/res/values/strings_trening.xml`, `android/app/src/test/kotlin/dev/trening/app/feature/trening/{TreningPagesTest,TreningScreenTest,TreningTimerTest,TreningFixture}.kt`, `android/app/src/androidTest/kotlin/dev/trening/app/release/ReleaseFlowInstrumentedTest.kt`.

## D238-napredak: statistika i grafici, Lakat ulaz

- **Kontekst:** Faza 6 redizajna. Napredak je bio niz istih kartica sa dugačkim tekstom, a posle D236 nema drugog ulaza za Lakat iz tabova za praćenje.
- **Odluka:**
  - **Redosled:** statistika, rezultati testova (grafici), Lakat, "Istorija ciklusa", pa TM, telo, volumen, dodaci, prioriteti (sklopljeni kao ranije, sa `TgSectionTitle` iznad kartice). Opšta napomena o uporedivim podacima (`napredak_intro`) je na dnu.
  - **Statistika** (`trainingStats`): odrađeno / delimično / preskočeno je zbir `volume[].weeks[].sessions` svih ciklusa (zato naslov "Treninzi do danas", a ne broj ciklusa kao u mockupu). "Procenat plana" je `Σ actualSets / Σ adjustedSets` samo za nedelje sa `actualOfAdjustedPct != null`, zaokružen naniže kao i procenat nedelje; bez takve nedelje piše "–" i objašnjenje. Na fontScale > 1.3 pločice su u jednoj koloni.
  - **Grafik** (`TgLineChart`) po seriji testova crta samo poslednji uporediv segment (od poslednje nove reference), isti iz kojeg je `record`. Serija bez rekorda (nepoznati uslovi ili nema izvedenog rezultata) nema grafik, da se ne bi prikazalo "Najbolja" tamo gde poređenja nema. Tekstovi serije (vrednosti, rekord, promena, procena, odloženo) ostaju ispod grafika; datum poslednjeg rezultata samo kad grafika nema (inače je na x osi). Više od 3 serije se i dalje otvara sa "Prikaži sve".
  - **Kartica "Lakat"** se vidi kad je `TrainingSettingsRepository.load(today).elbowMode` (isti izvor i uslov kao dugme "Otvori Lakat" u `ElbowCard`), i na praznom Napretku. Čita se ponovo pri svakom povratku na tab (`NapredakElbowViewModel`); neuspeh čitanja samo skriva karticu. Faze L/P i datum iz mockupa nisu dodati jer traže novi izvor podataka.
- **Razlog:** Brojevi i grafik se čitaju brže od teksta; ništa od postojećih podataka i ograda (procena nije rekord) nije uklonjeno.
- **Izmenjeni testovi:** nijedna postojeća asercija; `NapredakScreenTest.show` dobio `onOpenElbow`. Novi: `TrainingStatsTest`, u `NapredakScreenTest` kartica Lakat (aktivan / pauziran), statistika i grafik.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/feature/napredak/{NapredakScreens,NapredakText,NapredakNavigation,TrainingStats,NapredakElbowViewModel}.kt`, `android/app/src/main/res/values/strings_napredak.xml`, `android/app/src/test/kotlin/dev/trening/app/feature/napredak/{NapredakScreenTest,TrainingStatsTest}.kt`.

## D239-ui: sažetak redizajna, verzija 1.1.0 i završna provera

- **Kontekst:** Redizajn Android aplikacije (grana `redesign`, faze 0–9, D234–D243). Korisniku su sve kartice izgledale isto, do plana jednog dana išlo se kroz četiri ekrana, teksta je bilo previše, a funkcije (lakat, problem, backup, istorija) bile su rasute. Dva tvrda zahteva: ništa ne sme da se pokvari (menja se prikaz; engine, use case-ovi i ponašanje ostaju), a sve se proverava lokalno na emulatoru. Ovo je jedan zapis za ceo redizajn; odluke po oblastima su u D234–D238 i D240–D243 (D240 stoji posle D235 jer je nastao u fazi 3, a D239 je rezervisan za ovaj sažetak).
- **Odluka (šta se promenilo, po ekranima):**
  - **Dizajn sistem (D234):** toplija tamna paleta sa nivoima površina, boja nosi status (urađeno / delimično / preskočeno / propušteno / danas / planirano / okvirno) uvek uz oblik i reč, krupni brojevi, bez novih ikonica. Nove komponente `TgStatus`, `TgWeekStrip`, `TgMonthCalendar`, `TgScreenHeader`, `TgOverflowMenu`, `TgSectionTitle`, `TgStatTile`, `TgLineChart`, `TgBottomAction`, `TgChoiceButton`, `TgRadioRow`, `TgCard(tone)`.
  - **Plan (D235, D240):** koren taba je mesečni kalendar celog makrociklusa sa trakom ciklusa i menijem ⋮; jedan dodir otvara ekran dana sa karticom po vežbi, panelom detalja, planiranim naspram urađenog i strelicama za susedne dane. Vremenska linija je na `PlanCiklusi` ("Svi ciklusi").
  - **Danas (D236):** nedeljna traka, red ciklusa, jedna kartica dana i jedno zakačeno glavno dugme sa "Prijavi problem ili bol" ispod; Lakat je otišao sa Danas.
  - **Trening (D237):** jedna vežba po ekranu (kružni blok, EMOM, HIIT, rehab i beep su jedna stranica), "Prethodna/Sledeća", prevlačenje, spisak "Sve vežbe" i automatski prelaz; bezbednosni stop je uvek zakačen i bez potvrde.
  - **Napredak (D238, D243):** statistika treninga, grafici testova, kartica Lakat i "Istorija ciklusa".
  - **Podešavanja (D241):** hub u grupama, red Backup sa stanjem i datumom, zajedničko zaglavlje.
  - **Forme i ostali ekrani (D242):** wizard, provera spremnosti, unos posle treninga, test dan, evaluacija, prelazni blok, retest, prijava problema, lakat, oporavak ključa i zaključavanje dobili su `TgScreenHeader`, `FormSection` i `FormFrame`; pitanja, validacija i tokovi su isti.
  - **Pregled (D243):** Lakat ulaz i bez profila treninga, svetle ikonice sistemskih traka, `selected` na `TgChoiceButton`.
  - **Verzija:** `app.versionName=1.1.0` (`versionCode` 10100 po TECH 11.3). `ENGINE_VERSION` je isti, jer se `:engine` nije menjao.
  - **Popravka u fazi 9:** `TgScaleSelector` na `fontScale` > 1,3 stavlja opise krajeva skale ("Lako" / "Maksimalno") jedan ispod drugog. Na emulatoru (fontScale 2, 360dp) se u unosu posle treninga "Maksimalno" lomilo usred reči: posle D234 (`bodySmall` 12→13) i D242 (skala u kartici forme unutar dijaloga) pola širine više nije dovoljno za reč. Isti prag kao `TgStatTile` i kalendar. Nov test `TgScaleSelectorTest.endLabelsStackAndKeepWholeWordsAtFontScaleTwo` (pada bez popravke).
- **Razlog:** Bilo koji dan je na jedan dodir od taba, jedan sledeći korak je uvek na istom mestu, a status se čita bojom, oblikom i rečju. Svi tokovi, upiti i pravila bezbednosti su isti, pa je verzija "minor".
- **Izmenjeni postojeći testovi (svi, sa razlogom iz pravila plana: a = tekst namerno promenjen, b = element premešten, c = vrednosti tokena):**
  - `TgTokensTest` (c): nove vrednosti boja, tipografije i veličina.
  - `TgContrastTest` (c): "primary na pozadini < 4,5" zamenjeno sa "tekst na glavnom dugmetu ≥ 4,5"; dodati statusni parovi.
  - `TgThemeGalleryTest` (c): hex tekstovi u galeriji.
  - `PlanTimelineScreenTest` (b): otvara `PlanCiklusi` umesto `Plan`; asercije iste.
  - `IstorijaTest.planTabImaDugmeIstorijaCiklusaKojeOtvaraListu` (b): "Istorija ciklusa" je u meniju ⋮, pa ga test prvo otvara.
  - `AppNavigationTest` (b): dodat slučaj `PlanCiklusi` i dva slučaja povratka na Danas; postojeći slučajevi isti.
  - `PlanBrowseTest` (b, a): prvo otvara sklopljeni "Početni plan" (b); "Izvedeno" i "Serija 1 · Ponavljanja 7" zamenjuje red "Urađeno: 7 (1 od 2)" na kartici vežbe (a).
  - `DanasScreenTest` (b, a): test dugmeta Lakat zamenjen testom da ga nema na Danas, a upozorenje vodi na Lakat (b); novi tekstovi reda ciklusa, faze i izmene plana (a); dodati slučajevi trake, kartice dana i fontScale 2.
  - `DanasReportEntryTest` (b): dugme je zakačeno, pa nema `performScrollTo`.
  - `DanasDestinationTest`: samo nov slučaj (`cycleWeeks`); `DanasFixture` dobio pomoćnu `exercises(count)`.
  - `TreningScreenTest` (b): vežbe su na stranicama; testovi redosleda, vremenske serije, završetka sa neurađenim, kaznenih serija, rehaba i preskakanja vežbe prvo idu na stranicu; fontScale 2 test prolazi kroz sve stranice i na svakoj proverava 56dp, `stateDescription`, vidljiv stop, bez horizontalnog skrola i odsečenog teksta. Pomoćne `goToPage`/`goToBlockPage` i `PAGES` u `TreningFixture`.
  - `TreningTimerTest` (b): EMOM test prvo ide na stranicu EMOM-a.
  - `ReleaseFlowInstrumentedTest` (b): pre tapa na seriju bira stranicu vežbe iz "Sve vežbe".
  - `NapredakScreenTest`: pomoćna `show()` dobila `onOpenElbow`, a `elbowInjury` parametar `withProfile`; postojeće asercije nepromenjene, dodati slučajevi kartice Lakat, statistike i grafika.
  - `TgChoiceTest` (nov u fazi 8): u D243 dodat `assertIsSelected` i slučaj `choiceButtonExposesSelectedState`.
  - `TgScaleSelectorTest`: samo nov slučaj (ova odluka).
  - Nijedna asercija o veličini, odsecanju, semantici ili bezbednosnom stopu nije obrisana; prenete su na nove elemente.
- **Novi testovi (ukupno):** `TgStatusTest`, `TgCalendarTest`, `TgScreenChromeTest`, `TgStatsTest`, `TgLayoutGalleryTest`, `TgChoiceTest`, `PlanCalendarRepositoryTest` (`:data`), `PlanCalendarStatusTest`, `PlanCalendarScreenTest`, `PlanDayModelTest`, `PlanDayScreenTest`, `TreningPagesTest`, `TrainingStatsTest`, `BackupHubStatusTest`, `MainActivitySystemBarsTest`.
- **Provera (faza 9, emulator `Pixel_3a_API_36`, Android 16, gustina 480 = 360dp):**
  - `./gradlew preCommit` zelen: `:app` 845, `:data` 619, `:engine` 14706, `:core:designsystem` 130 JUnit testova, bez preskočenih.
  - `:app:connectedDebugAndroidTest` 32 testa, 0 palih, 3 preskočena; `:data:connectedDebugAndroidTest` 19 testova, 0 palih, 1 preskočen. `:core:designsystem` nema instrumentisanih testova. Preskočeni (assume): `RealFirstStartInstrumentedTest` i `RealReunlockInstrumentedTest` i `KeyManagerTest.produkcijskiKljucKeyInfo` traže emulator sa zaključavanjem ekrana; `TimerServiceInstrumentedTest.oporavljaOdbrojavanjeUNovomProcesu` traži ručno pokretanje kroz ADB u dve faze (`timerDeathPhase`).
  - Ceo tok (prvo pokretanje → wizard → test dan → Danas → provera spremnosti → trening → unos posle treninga → Plan: kalendar → prošli dan → strelica → Napredak → Backup → Podešavanja) prođen je na `fontScale` 1,0 i 2,0 privremenim instrumentisanim testom nad produkcijskim `AppShell` i pravom SQLCipher bazom (kao `ReleaseFlowInstrumentedTest`), sa snimcima ekrana. Test nije u repou.
  - Umesto TalkBack-a pročitano je stablo pristupačnosti (`AccessibilityNodeInfo`, isto što čita TalkBack) na Plan (kalendar, dan, susedni dan) i Trening (stranica, "Sve vežbe", panel pauze) na oba fonta: svaka interaktivna stavka ima tekst (ćelija kalendara: "Ponedeljak, 23. novembar, Delimično, Teški dan"; kvadratić: "14" + "Serija 1, aktivna"; red "Sve vežbe" sa `selected`), naslovi su `heading`, mete ≥ 48dp. Jedini nalazi su unutrašnji čvorovi Material3 `ModalBottomSheet` (scrim "Close sheet" i omotač ručke bez teksta), koje redizajn nije menjao.
  - **Nije provereno (ostaje korisniku):** prava aplikacija na emulatoru staje na "Postavi zaključavanje ekrana" jer emulator nema zaključavanje, a ono se iz sesije ne postavlja; zato nisu prođeni pravo prvo pokretanje sa pravljenjem ključa, otključavanje otiskom, automatsko zaključavanje i izgled ekrana zaključavanja (logiku pokrivaju `AutoLockInstrumentedTest` i `NoScreenLockInstrumentedTest`). Pravi TalkBack (redosled čitanja, gestovi, `liveRegion` najave tajmera) nije uključivan. Izvoz backupa u stvarni folder kroz sistemski birač nije prođen ručno (pokriva `ExportBackupSafInstrumentedTest`). Retest, evaluacija, prelazni blok i oporavak ključa nisu gledani na snimcima (tok pokriva `ReleaseFlowInstrumentedTest`). Prenos na telefon nije deo ovog rada (`HANDOFF.md`).
- **Diff `main...redesign`:** bez `:engine`, `web/`, `app/domain` i migracija; u `:data` samo dodate funkcije `observeCalendar` i `cycleIdOn` sa testom.
- **Fajlovi:** `android/gradle.properties`, `android/core/designsystem/src/main/kotlin/dev/trening/designsystem/component/TgScaleSelector.kt`, `android/core/designsystem/src/test/kotlin/dev/trening/designsystem/component/TgScaleSelectorTest.kt`, `DECISIONS.md`.

## D241-podesavanja: hub u grupama, red sa stanjem backupa, zajedničko zaglavlje

**Kontekst:** Faza 7 redizajna. Plan traži grupe kao `TgCard`, redove od najmanje 56dp samo sa tekstom i red sa stanjem backupa na vrhu grupe "Podaci".

**Odluka:**
- Redosled i naslov grupa po mockup-u: "Podaci" (ranije "Podaci i backup", na dnu), "Trening", "Aplikacija". "Mišićne grupe" idu odmah posle "Prioriteta". Strelice su uklonjene. Red "Podaci" se na hubu zove "Izvoz i brisanje podataka" (naslov podekrana ostaje "Podaci").
- Grupa je površina sa bojom i radijusom `TgCard`, ali bez unutrašnjeg razmaka (`TgCard` ga ne može isključiti, a redovi i linije idu od ivice do ivice). Dizajn sistem nije menjan.
- Postojeći red "Backup" sada pokazuje datum poslednjeg uspeha i reč stanja, ovim redom: "Nije uspeo", "Kasni" (stariji od 14 dana), "Nije podešen", "Nema backupa", "Dospeo" (fajl po fajl), "U redu". Uslovi su iz `BackupPolicy`.
- Stanje čita hub preko `BackupStatusReader` pri svakom prikazu (na IO niti), bez novog ViewModel-a. Dok se ne učita, red ima stari opis.
- Reč stanja nije `TgBadge`, jer on pravi poseban semantički čvor; ceo red se čita odjednom. Pri fontScale iznad 1.3 reč ide ispod teksta.
- Svi podekrani (preko `PodesavanjaPage`), "Backup" i "Vraćanje iz backupa" koriste `TgScreenHeader`. Sadržaj i ponašanje se ne menjaju.

**Razlog:** Backup je jedina zaštita podataka, pa se njegovo stanje vidi bez otvaranja ekrana, istim pravilima kao na "Danas".

**Fajlovi:** `feature/podesavanja/{PodesavanjaHubScreen,BackupHubRow,PodesavanjaPage,PodesavanjaNavigation}.kt`, `feature/backup/{BackupScreens,RestoreScreen}.kt`, `res/values/strings_podesavanja.xml`, `BackupHubStatusTest.kt` (nov; postojeći testovi nisu menjani).

## D242-ui: forme i ostali ekrani u novom vizuelnom jeziku (faza 8)

**Kontekst:** Wizard, provera spremnosti, unos posle treninga, test dan, evaluacija, prelazni blok, retest, prijava problema, lakat i unos bola, oporavak ključa i zaključavanje su imali lokalna zaglavlja i naslove. Mockup skraćuje upitnik i panel hitnog prekida.

**Odluka:**
- Samo izgled: pitanja, simptomi, tekstovi, validacija, redosled, ViewModel-i i ponašanje se ne menjaju. Mockup se primenjuje samo vizuelno.
- Zaglavlje je `TgScreenHeader`. Dobio je `backLabel` i `backEnabled`, pa se "Zatvori" i "Nazad" (ranije desno na proveri, unosu posle treninga, unosu bola i prijavi problema) sada nalaze levo sa istim tekstom i test tagom. Test dan zadržava svoju gornju traku od 56dp sa bezbednosnim dugmetom.
- `FormSection` (naslov `TgSectionTitle` iznad kartice) i `FormFrame` (skrol i `TgBottomAction`) su u `app/ui/FormLayout.kt`. Na fontScale 1.5 i više, ili ekranu nižem od 600dp, u zakačenoj zoni ostaju dugme i greška upisa, a "Još nedostaje" ide na kraj skrola. Prekid ciklusa tada i sporedne akcije stavlja u skrol. U wizardu "Nazad" tada zauzima samo svoju širinu, a ponuđeni odgovori o gubitku funkcije na proveri idu jedan ispod drugog, da se reči ne lome.
- Nove komponente: `TgChoiceButton` (izabrano je svetlo, ne zeleno; semantika obično dugme, kao i ranije) i `TgRadioRow` (zamenjuje sirove `RadioButton` redove u wizardu, prijavi problema i podešavanjima; `Role.RadioButton` i `selected` su isti).
- `TgTheme` daje podrazumevanu boju sadržaja `onBackground`. Ekrani bez `Surface` (zaključavanje, oporavak ključa, vraćanje iz backupa pri prvom startu) su tekst bez zadate boje crtali crno na tamnoj pozadini.

**Razlog:** Isti raspored i iste kontrole na svim formama, bez rizika po zdravstvene i bezbednosne tokove.

**Fajlovi:** `core/designsystem` (`TgScreenHeader`, `TgChoice`, `TgTheme`, `TgChoiceTest`), `app/ui/FormLayout.kt`, `feature/{wizard,checkin,test,evaluacija,retest,problem,lakat,kljuc}`, `feature/podesavanja/BezbednostScreen.kt`, `lock/LockScreens.kt`. Postojeći testovi nisu menjani.

## D243-review: pregled redizajna pre spajanja u `main`

- **Kontekst:** Jedan pregled celog diffa `main...redesign` (faze 1–8, D234–D242) pre spajanja: bezbednost i dostupnost akcija, navigacija, nova logika, oslabljeni testovi, pristupačnost i sadržaj diffa (repo je javan).
- **Odluka (popravke):**
  - **Lakat i bez profila treninga:** kartica "Lakat" na Napretku čita lakat režim iz `TodayReader` (`snapshot.elbowMode`), istog izvora kao nekadašnje dugme na Danas, umesto iz `TrainingSettingsRepository.load`, koji bez profila treninga vraća `null`. Prijava problema radi i pre završenog wizard-a i tada uključuje lakat; posle D236 Lakat u tom stanju nije imao ulaz. Uslov je isti (aktivna povreda lakta), pa se sa profilom ništa ne menja; pauziran lakat i dalje nema karticu.
  - **Ikonice sistemskih traka:** `MainActivity` zove `enableEdgeToEdge` sa `SystemBarStyle.dark` za statusnu i navigacionu traku. Podrazumevani stil prati temu sistema, pa su u svetloj temi ikonice bile tamne na tamnoj pozadini aplikacije.
  - **`selected` na `TgChoiceButton`:** izabran odgovor (preskočene serije, EMOM, strana lakta, gubitak funkcije, unos bola) se čita i kroz TalkBack, ne samo po boji. Uloga ostaje dugme, ponašanje i izgled isti.
- **Provereno bez nalaza:** stop na treningu je u zakačenoj gornjoj traci na svakoj stranici i bez potvrde; preskakanje dana i vežbe i dalje ide kroz razlog; tap samo štiklira; "Prijavi problem" je na Danas (zakačen), u meniju dana i na proveri; sve ranije akcije Plan taba su u meniju ⋮ ili na `PlanCiklusi`; arhivski dan nema akcija izmene, a strelice prenose `readOnly`; `replace`/`openStart`/`openTab(DANAS)` imaju testove; `calendarStatus`, `calendarCells` (i preko granice meseca za nedeljnu traku), preklapanje ciklusa (veći `cycleId`, kao `currentPlanDayOn`), `pagesOf`/`autoAdvance`, `trainingStats` i stanje backupa na hubu odgovaraju planu; nigde `LocalDate.now()` ni logovanja; diff ne dira `:engine`, `web/`, `app/domain`, migracije, nema slika ni ličnih podataka. Uklonjene asercije u testovima su prenete na nove elemente (D235–D240) ili su vrednosti tokena (D234).
- **Testovi:** novi `MainActivitySystemBarsTest`, `NapredakScreenTest.karticaLakatPostojiIBezProfilaTreninga` (pomoćna `elbowInjury` dobila `withProfile`), `TgChoiceTest.choiceButtonExposesSelectedState` i `assertIsSelected` u `choiceButtonIsAPlainButtonOfAtLeast48dp`. Postojeće asercije nisu menjane.
- **Fajlovi:** `android/app/src/main/kotlin/dev/trening/app/MainActivity.kt`, `android/app/src/main/kotlin/dev/trening/app/feature/napredak/{NapredakScreens,NapredakElbowViewModel}.kt`, `android/core/designsystem/src/main/kotlin/dev/trening/designsystem/component/TgChoice.kt`, testovi navedeni iznad.

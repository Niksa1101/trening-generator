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

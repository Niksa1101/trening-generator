# TECH: Arhitektura i tehnička specifikacija

| | |
|---|---|
| Status | Odobreno za implementaciju (v1) |
| Datum | 2026-11-11 |
| Povezani dokumenti | [PRD.md](PRD.md) (šta) · [DB.md](DB.md) (podaci) · [Sistem](Sistem%20treninga%20-%20high%20reps%20kalistenika.md) (pravila) |

---

## 1. Stack

| Sloj | Izbor | Napomena |
|---|---|---|
| Framework | **Next.js** (App Router) + React + TypeScript (`strict`) | Verziju postavlja shadcn init |
| UI | **shadcn/ui**, preset `b7PaZO816h`, Tailwind CSS | `lucide-react` ikone, tamna tema |
| Package manager | **pnpm** | |
| Auth | **Better Auth** + `username` i `twoFactor` plugin | DB sesije, cookie |
| Hash lozinke | **Argon2id** (`@node-rs/argon2`) | Prosleđuje se Better Auth-u kao custom `hash`/`verify` |
| Baza | **Neon** Postgres (`@neondatabase/serverless`) | Region `aws-eu-central-1` (Frankfurt) |
| ORM / migracije | **Drizzle ORM** + **drizzle-kit** | Šema je izvor istine |
| Rate limit / keš | **Upstash Redis** + `@upstash/ratelimit` | Takođe `secondaryStorage` za Better Auth |
| Validacija | **Zod** (server i klijent) + `react-hook-form` | shadcn `Form` |
| PWA | **Serwist** (`@serwist/next`) | Service worker, precache |
| Offline skladište | IndexedDB (`idb`) | Outbox za čekiranje i bol log |
| Datumi | `date-fns` + `@date-fns/tz` | `sr-Latn`, `Europe/Belgrade` |
| QR (2FA) | `qrcode` | Render `totpURI` |
| Testovi | **Vitest** (unit/golden), Playwright (smoke e2e) | |
| Hosting | **Vercel** (functions region `fra1`) | Neon i Upstash preko Vercel Marketplace integracija |

---

## 2. Inicijalizacija projekta

```bash
pnpm dlx shadcn@latest init --preset b7PaZO816h --template next
```

Zatim:
```bash
pnpm add better-auth @node-rs/argon2 drizzle-orm @neondatabase/serverless @upstash/redis @upstash/ratelimit zod react-hook-form @hookform/resolvers date-fns @date-fns/tz qrcode idb @serwist/next
```
```bash
pnpm add -D drizzle-kit vitest @vitest/coverage-v8 @playwright/test serwist tsx @types/qrcode
```

`package.json` skripte:

| Skripta | Šta radi |
|---|---|
| `dev` / `build` / `start` | Next.js |
| `lint` / `typecheck` | ESLint / `tsc --noEmit` |
| `test` / `test:watch` | Vitest |
| `test:e2e` | Playwright smoke |
| `db:generate` | `drizzle-kit generate` (SQL migracije iz šeme) |
| `db:migrate` | `drizzle-kit migrate` (koristi `DATABASE_URL_UNPOOLED`) |
| `db:seed` | `tsx scripts/seed.ts`: pravi jedini nalog i `user_settings` |
| `auth:reset-2fa` | `tsx scripts/reset-2fa.ts`: hitno gašenje 2FA za nalog (samo uz pristup bazi) |

---

## 3. Struktura projekta

```
src/
  app/
    (auth)/
      login/page.tsx              # username + lozinka
      login/2fa/page.tsx          # TOTP ili backup kod
    (app)/                        # layout: requireUser() + obavezan 2FA
      layout.tsx
      page.tsx                    # → redirect /danas
      danas/page.tsx              # F4.1, F5, F6
      plan/page.tsx               # ciklus (F4.3)
      plan/[nedelja]/page.tsx     # nedelja (F4.2)
      plan/dan/[datum]/page.tsx   # bilo koji dan
      novi-ciklus/page.tsx        # čarobnjak (PRD §5)
      test-nedelja/page.tsx       # F2
      lakat/page.tsx              # bol log, faze, predlog (F7)
      istorija/page.tsx           # F10
      istorija/[cycleId]/page.tsx
      podesavanja/page.tsx        # F11
      podesavanja/2fa/page.tsx    # obavezno podešavanje 2FA
      podesavanja/sesije/page.tsx
    api/
      auth/[...all]/route.ts      # Better Auth handler
      today/route.ts              # GET: današnji + sutrašnji dan (offline keš)
      sync/route.ts               # POST: outbox (set_log, pain_log)
      export/route.ts             # GET: JSON izvoz (F10)
    manifest.ts                   # PWA manifest
    sw.ts                         # Serwist service worker
  components/
    ui/                           # shadcn
    plan/                         # DayView, BlockCard, ItemRow, FormulaPopover
    timer/                        # RestTimer, EmomTimer, BeepTest
    elbow/                        # PainLogForm, PhaseProposal
  lib/
    engine/                       # ČIST TypeScript, bez I/O (vidi §4)
    auth/                         # better-auth config, client, requireUser
    db/                           # drizzle client, schema/*.ts
    ratelimit/                    # Upstash limiteri
    security/                     # CSP, headeri, lockout
    offline/                      # IndexedDB outbox, sync klijent
    format/                       # prikaz notacije (F4.5), datumi
  server/
    actions/                      # Server Actions: cycle, tests, sets, pain, settings
    services/                     # generatePlanForCycle, recomputeFrom, lockMaxes…
  proxy.ts                        # zaštita ruta + CSP nonce (Next 16; ranije middleware.ts)
scripts/
  seed.ts
  reset-2fa.ts
tests/
  engine/                         # Vitest golden i unit testovi
  e2e/                            # Playwright smoke
drizzle/                          # generisane SQL migracije
```

---

## 4. Engine (`src/lib/engine`)

### 4.1 Principi
- **Čiste funkcije, bez I/O.** Engine ne zna za bazu, vreme (`Date.now`) ni slučajnost. Datum početka i "danas" se prosleđuju kao argumenti.
- **Šabloni su podaci, ne kod.** Svaki challenge je opisan deklarativno, a logika blokova je zajednička.
- **Izlaz je snapshot** (`GeneratedPlan`), koji servis upisuje u bazu (DB.md §4). Uz plan idu `ENGINE_VERSION` (semver konstanta) i `inputsHash` (SHA-256 kanonskog JSON ulaza).

### 4.2 Moduli

| Fajl | Odgovornost | Sistem |
|---|---|---|
| `types.ts` | `TestCode`, `ExerciseCode`, `Goal`, `TemplateId`, `ElbowPhase`, `DipsPhase`, `BlockKind`, `RestKind`… | — |
| `exercises.ts` | Katalog vežbi: kod, naziv (sr), obrazac (`vuca`/`potisak`/`noge`/`core`), porodica (`propadanje`…), baza | 3, 12.1 |
| `formula.ts` | `reps(p, max)` = ceil; `descendingFromBottom(pBottom, steps, max)`; `pyramidPeakByVolume(target)`; `ladderPeakByPercent(p, max)` | 1, 1.3, 4D, 4G |
| `bases.ts` | `resolveMaxes(tests)` → efektivni maxevi + izvođenje (N = 0.8Z, Zs = 1.1Z, Ps = 1.2P), oznake gume, minimumi | 2.4, 3 |
| `templates/letnji.ts` | Nedelje 2–7 kao `TemplateWeek[]` | 7.1 |
| `templates/beast.ts` | Nedelje 2–8 | 7.2 |
| `templates/zimski.ts` | Nedelje 2–7: Adaptation, Endurance, MAXXING | 7.3, PRD 3.2 |
| `templates/deload.ts` | Deload 1 i 2 + prilagođavanja po šablonu | 9.2–9.4 |
| `templates/test-week.ts` | Test i retest nedelja (normalna i lakat varijanta) | 2.2, 9.5, PRD F2.6 |
| `blocks.ts` | Pretvara `BlockSpec` u konkretne serije (ravne, superset, kompleks, silazne, piramide, lestvice, EMOM, talas, tempo, myo, JR/ladder, kružni, active rest) | 4A–4H |
| `rest.ts` | Pauza po tipu bloka i procentu + faktor pauze | 5 |
| `schedule.ts` | Mapiranje šablonskih dana na raspored korisnika, naizmenični slot, pred-teški slot plafon | 13.7, PRD F3.4 |
| `elbow/phases.ts` | Tabele L0–L4 i P0–P4 (V, I plafon, F, pauze, zabrane) | 13.2, 13.6 |
| `elbow/modifiers.ts` | Primena V/I/pauza (13.3), donja granica tolerisanog, rast ≤ 15%/ned. | 13.3, PRD F7.4 |
| `elbow/substitutions.ts` | Zamene 13.5 i P faza 13.6 | 13.5, 13.6 |
| `elbow/pain-rule.ts` | `proposePhase(painLogs, phaseHistory)` → `napred`/`ponovi`/`nazad` + obrazloženje | 13.4 |
| `abs-hiit.ts` | Biblioteka i nivoi ABS 1–6, HIIT 1–3, raspored po šablonu, lakat ograničenja | 4I, PRD F8 |
| `generate.ts` | `generateCycle(input)` i `recomputeFrom(input, fromDate, existing)` | 14 |

### 4.3 Format šablona (skica)

```ts
type Pct = number;                       // 0.05 … 1.05, uvek korak 0.05 (osim izvedenih)
type ItemSpec = {
  exercise: ExerciseCode;                // npr. "zgib", "propadanje", "bugarski"
  base?: TestCode;                       // override baze (npr. "Zs" za top seriju)
  pct?: Pct;                             // ⌈pct × MAX⌉
  fixedReps?: number;                    // npr. AZ 1 u talasu
  durationSec?: number;                  // wall sit, zadržaji
  perLeg?: boolean;
};
type BlockSpec =
  | { kind: "ravne"; sets: number; item: ItemSpec; rest: RestSpec }
  | { kind: "top_backoff"; top: ItemSpec; backoff: Pct[]; rest: RestSpec }
  | { kind: "superset" | "kompleks"; sets: number; items: ItemSpec[]; rest: RestSpec }
  | { kind: "silazne"; from: Pct; to: Pct; item: ItemSpec; rest: RestSpec }
  | { kind: "piramida_silazna" | "piramida_puna"; peak: PeakSpec; items: ItemSpec[]; rest: RestSpec }
  | { kind: "lestvica"; target: { volumeX: number } | { peakPct: Pct }; step?: 1 | 2; items: ItemSpec[]; rest: RestSpec }
  | { kind: "emom"; intervalSec: number; rounds: number; items: ItemSpec[] }
  | { kind: "talas"; groups: number[]; pcts: Pct[]; items: ItemSpec[]; rest: { perRepSec: number; extraSec?: number } }
  | { kind: "tempo"; tempo: "30X0" | "20X0"; sets: number; item: ItemSpec; rest: RestSpec }
  | { kind: "myo"; pcts: Pct[]; tail: number[]; item: ItemSpec }
  | { kind: "jr" | "ladder"; sets: number; peak: PeakSpec; item: ItemSpec; rest: RestSpec }
  | { kind: "kruzni"; rounds: number; items: ItemSpec[] }
  | { kind: "active_rest"; text: string; scheme?: number[]; windowSec?: number };
type TemplateDay = { role: DayRole; priority: number; heavyGrip: boolean; blocks: BlockSpec[] };
type TemplateWeek = { index: number; phase: string; rounding: "ceil"; days: TemplateDay[] };
```
`DayRole` = `upper` | `noge`. `priority` i `heavyGrip` pokreću mapiranje iz PRD F3.4.

### 4.4 Pipeline (`generateCycle`)
Redosled je tačno kao u Sistemu 14:

```
1. resolveMaxes(testovi)                         → efektivni maxevi, guma, izvedeni
2. izbor šablona po cilju                        → TemplateWeek[]
3. kalendar ciklusa:
     test(7d) → trening nedelje (+ lakat deload posle svake 3, PRD F7.10)
     → deload 1 → deload 2 → retest(7d)
4. schedule.map(nedelja, raspored, weekIndex)    → slot ↔ šablonski dan; naizmenični slot; izostavljeni dani
5. za svaku stavku: % iz plana
6. I plafon       (faza L / pred-teški slot)     → min(%, plafon)
7. V              (faza L, po obrascu)           → serije; ne ispod tolerisanog; rast ≤ 15%/ned.
8. F              (zabrana 2 dana vuče zaredom u lakat režimu — validacija rasporeda)
9. pauze          (rest.ts × faktor pauze)
10. zamene        (13.5) i P faza (13.6)
11. ceil          → konkretni brojevi; silazne odozdo; piramide i lestvice po vrhu ili volumenu
12. fiksne stavke (rehab/prehab tekst), ABS/HIIT
13. GeneratedPlan { days[], engineVersion, inputsHash }
```

Faze L/P za buduće nedelje se **projektuju** po minimalnom trajanju (2 ned. po fazi, bez skokova). Stvarne promene dolaze kroz potvrđene odluke (§4.5).

### 4.5 Preračun (`recomputeFrom`)
- Ulaz: isti kao `generateCycle` + `fromDate` (prvi nezapočeti dan) + istorija potvrđenih faza.
- Izlaz: samo dani `>= fromDate`.
- Servis u **jednoj transakciji**: novi `plan_version`, postojeći dani `>= fromDate` dobijaju `superseded_at`, novi dani se upisuju (DB.md §5.2).
- Indeks nedelje šablona se **nastavlja**, ne resetuje.

### 4.6 Lakat: predlog faze
`proposePhase` čita `pain_log` od poslednje potvrđene promene te faze:
- Predlog postoji tek ako je prošlo ≥ 14 dana i postoje unosi za ≥ 3 treninga.
- Za svaki trening uzima se **gori lakat i gora strana** (`max` skora). Pravilo iz Sistema 13.4 se primenjuje na najgori trening u prozoru.
- Rezultat: `{ kind: "L"|"P", from, to, decision, evidence: painLogIds[] }`. Prikazuje se na `/lakat` i kao baner na "Danas".

---

## 5. Server sloj

- **Server Actions** (`src/server/actions/*`). Svaka akcija:
  1. `const user = await requireUser()` (sesija + `twoFactorEnabled`),
  2. Zod `parse` ulaza,
  3. rate limit `actions` (§6.3),
  4. upit uvek sa `where user_id = user.id`,
  5. audit događaj gde je bitno.
- **Servisi** (`src/server/services/*`) orkestriraju engine i bazu:
  - `createCycle(input)` → ciklus `testiranje` + test nedelja (dani od `start_date`),
  - `lockMaxes(cycleId)` → `test_result` zaključan → `generateCycle` → upis plana → status `trening`,
  - `confirmPhase(decisionId)` → `phase_decision.confirmed_at` → `recomputeFrom`,
  - `completeRetest(cycleId, nextGoal, elbowMode)` → ciklus `zavrsen` + novi ciklus sa kopiranim retest maxevima, odmah generisan.
- **Route handlers:**
  - `GET /api/today`: JSON za današnji i sutrašnji dan (SW keš),
  - `POST /api/sync`: outbox stavke, idempotentno po `client_id`,
  - `GET /api/export`: JSON izvoz.
- Svi handleri proveravaju sesiju i `Origin`.

---

## 6. Bezbednost

### 6.1 Autentifikacija (Better Auth)
```ts
betterAuth({
  database: drizzleAdapter(db, { provider: "pg" }),
  secondaryStorage: upstashRedisStorage,               // sesije + rate limit
  emailAndPassword: {
    enabled: true,
    disableSignUp: true,                               // nema registracije
    minPasswordLength: 12,
    password: { hash: argon2idHash, verify: argon2idVerify },
  },
  session: { expiresIn: 60 * 60 * 24 * 30, updateAge: 60 * 60 * 24 },  // 30 d, klizno
  rateLimit: { enabled: true, storage: "secondary-storage" },
  advanced: { useSecureCookies: true, cookiePrefix: "tg" },
  plugins: [username(), twoFactor({ issuer: "Trening generator" }), nextCookies()],
  hooks: { before: lockoutCheck, after: lockoutRecord },
});
```
- **Cookie:** `HttpOnly`, `Secure`, `SameSite=Lax`, `__Secure-` prefiks.
- **Tok sa 2FA:** posle lozinke Better Auth vraća `twoFactorRedirect` i **ne pravi sesiju** dok se ne verifikuje TOTP ili backup kod.
- **Obavezan 2FA:** `(app)/layout.tsx` i `requireUser()` odbijaju sve osim `/podesavanja/2fa` dok je `user.twoFactorEnabled = false` (stanje posle seeda).
- **Seed:** `scripts/seed.ts` čita `SEED_USERNAME` / `SEED_PASSWORD` iz lokalnog env-a i poziva Better Auth API (`signUpEmail` sa privremeno dozvoljenim signupom samo u skripti). Email je placeholder `<username>@local.invalid`. Lozinka se nikad ne ispisuje.

### 6.2 Brute-force: lockout
- Tabela `login_lockout` (DB.md §3.2), ključ je **normalizovan username** (postoji i za nepostojeće username-ove, da se ne otkriva da li nalog postoji).
- `before` hook na `/sign-in/username` i `/two-factor/*`: ako `locked_until > now()`, vraća se generička greška 429.
- `after` hook: neuspeh → `failed_count++`. Kad `failed_count >= 5`, `locked_until = now() + 15 min × 2^(lockouts)`, najviše 24h. Uspeh → reset.
- Svaki pokušaj ide u `audit_log`.
- Verifikacija lozinke uvek troši Argon2 vreme (dummy hash za nepostojećeg korisnika).

### 6.3 Rate limit (Upstash, sliding window)

| Limiter | Ključ | Limit |
|---|---|---|
| `login_ip` | IP (`x-forwarded-for` od Vercela) | 10 / 15 min |
| `login_user` | normalizovan username | 5 / 15 min |
| `twofa` | IP + privremeni 2FA cookie | 5 / 5 min |
| `actions` | user id | 120 / 1 min |
| `sync` | user id | 60 / 1 min |
| `export` | user id | 5 / 1 h |

Prekoračenje vraća 429 + `Retry-After`. Ugrađeni Better Auth rate limit ostaje uključen kao drugi sloj.

### 6.4 Zaštita ruta
- `proxy.ts`: optimistička provera session cookie-ja → redirect na `/login`, generisanje CSP nonce-a.
- Prava provera je u `(app)/layout.tsx`, `requireUser()`, Server Actions i route handlerima (proxy nije jedina zaštita).

### 6.5 Security headeri (`next.config` + proxy)

| Header | Vrednost |
|---|---|
| `Content-Security-Policy` | `default-src 'self'; script-src 'self' 'nonce-{n}' 'strict-dynamic'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; connect-src 'self'; worker-src 'self'; manifest-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'; object-src 'none'` |
| `Strict-Transport-Security` | `max-age=63072000; includeSubDomains; preload` |
| `X-Content-Type-Options` | `nosniff` |
| `X-Frame-Options` | `DENY` |
| `Referrer-Policy` | `strict-origin-when-cross-origin` |
| `Permissions-Policy` | `camera=(), microphone=(), geolocation=(), payment=()` |
| `Cross-Origin-Opener-Policy` | `same-origin` |

### 6.6 CSRF
- Better Auth proverava `Origin` prema `trustedOrigins` (`BETTER_AUTH_URL`).
- Server Actions koriste ugrađenu Next.js proveru `Origin`/`Host`.
- Route handleri sa POST-om ručno proveravaju `Origin`.
- Cookie `SameSite=Lax`.

### 6.7 Validacija
- Zod šeme u `src/lib/validation/*` dele klijent i server. Na serveru se uvek primenjuju, bez obzira na klijent.
- Opsezi: maxevi 0–500, bol 0–10, stvarni broj 0–999, tekst ≤ 2000 znakova.
- Server ne prima ništa što se računa (procenti, brojevi plana). To uvek računa engine.

### 6.8 Audit log
Događaji: `login_uspeh`, `login_neuspeh`, `login_zakljucan`, `2fa_neuspeh`, `2fa_ukljucen`, `backup_kodovi_novi`, `lozinka_promenjena`, `sesija_opozvana`, `odjava_sve`, `ciklus_kreiran`, `maxevi_zakljucani`, `faza_potvrdjena`, `izvoz`. Uz događaj se čuvaju IP, user agent i metadata (bez tajni). Retencija 12 meseci (DB.md §7).

### 6.9 Backup
- **Neon PITR** (prozor zavisi od Neon plana) za brzo vraćanje.
- **Noćni `pg_dump`** kroz GitHub Actions (cron), šifrovan `age` javnim ključem, čuva se kao artifact 90 dana. Zahteva GitHub repo i secret `DATABASE_URL_UNPOOLED`. Projekat još nije git repo.
- **Izvoz iz aplikacije** (JSON, F10) kao ručna kopija.
- Postupak vraćanja je opisan u `README` (M6).

### 6.10 Tajne i env

| Promenljiva | Gde |
|---|---|
| `DATABASE_URL` | Vercel (pooled, Neon integracija) |
| `DATABASE_URL_UNPOOLED` | Vercel + lokalno (migracije) |
| `BETTER_AUTH_SECRET` | Vercel (≥ 32 B nasumično) |
| `BETTER_AUTH_URL` | Vercel (produkcioni URL) |
| `UPSTASH_REDIS_REST_URL`, `UPSTASH_REDIS_REST_TOKEN` | Vercel (Upstash integracija) |
| `SEED_USERNAME`, `SEED_PASSWORD` | **Samo lokalno** pri seedu, nikad na Vercelu |

`.env*` je u `.gitignore`. `.env.example` sadrži samo imena promenljivih.

---

## 7. PWA i offline

- **Serwist:** precache app shell-a i statike. `NetworkFirst` (timeout 3s) za `GET /api/today` i stranicu `/danas`. Ostale app rute su `NetworkOnly`.
- **Offline prikaz:** `/danas` se renderuje iz poslednjeg keširanog `/api/today` JSON-a (današnji i sutrašnji dan).
- **Outbox** (IndexedDB `outbox` store): svaka promena (`set_log` upsert, `pain_log` upsert) dobija `client_id` (UUID v4) i `client_updated_at`.
  - Slanje na `online`, na `visibilitychange` i posle svake akcije.
  - Server radi upsert po prirodnom ključu (`plan_item_id, set_index` / `plan_day_id, moment, arm, side`): **last-write-wins** po `client_updated_at`, a `client_id` čini ponovno slanje idempotentnim.
- **Sigurnost keša:** pri odjavi (i na 401 iz `/api/today`) SW briše keš i IndexedDB.
- **Manifest:** naziv, ikone, `display: standalone`, `theme_color` iz preseta, `lang: sr-Latn`.

---

## 8. Tajmeri (klijent)
- Stanje tajmera se računa iz **zidnog sata** (`endsAt = Date.now() + ms`), ne iz `setInterval` brojača, pa je tačan i posle pozadine.
- **Web Audio API** za beep (bez audio fajlova, nema CSP problema), `navigator.vibrate`, **Screen Wake Lock API** dok tajmer radi.
- Pauza se automatski startuje pri čekiranju serije (PRD F6.1).
- EMOM i beep test koriste isti `useIntervalClock` hook.
- Stanje aktivnog tajmera se čuva u `sessionStorage`, pa preživi reload.

---

## 9. Testiranje

### 9.1 Engine (Vitest), cilj pokrivenosti ≥ 90% za `src/lib/engine`
- **Formula** (Sistem 1.1): Z 45 → 5×60% = 27, 4×70% = 32, 90% = 41. S 86 → 40% = 35, 20% = 18.
- **Silazne odozdo** (1.3): S 58, 50→30% → `30/27/24/21/18`.
- **Piramide i lestvice po volumenu** (4D): Z 43, 3.5×MAX → vrh 17.
- **Primer iz Sistema 10:** Z 20, P 30 → ned. 2: `5×18`, `5×12`; ned. 3: `4×21`, `4×14`.
- **Validacioni primeri** (Sistem 11, tabela "Primeri provere") kao parametrizovani testovi.
- **Golden dani:** za svaki šablon se generiše sa maxevima iz podataka (7.1, 7.2, 7.3) i porede se izabrani dani sa Sistemom 7. Poznati izuzeci iz Sistema 11 ("Lista izuzetaka") imaju toleranciju ±1 zbog ceil-a i eksplicitno su navedeni u fixture-u.
- **Mapiranje rasporeda:** 6→5 dana, naizmenični slot (neparna/parna), izostavljeni dan se ne pojavljuje drugde, pred-teški slot plafon.
- **Lakat:**
  - L0 nema vuče > 60%, nema zabranjenih vežbi, EMOM ≥ 60s,
  - formula serija `max(2, round(s × V))`, vrh piramide × √V,
  - donja granica tolerisanog, rast ≤ 15%,
  - P0–P4 zamene,
  - lakat deload ubacivanje i pauza šablona.
- **Pravilo bola:** tabela 13.4 (napred/ponovi/nazad), gori lakat odlučuje, P nazad nikad automatski na P0 iz P2–P4.
- **Determinizam:** isti ulaz → isti `inputsHash` i identičan izlaz (snapshot test).

### 9.2 Server i integracija
- Server Actions sa test Postgres bazom (Neon branch ili lokalni Docker Postgres): `lockMaxes`, `confirmPhase` (proveriti da prošlost ostaje netaknuta), sync idempotencija.

### 9.3 E2E (Playwright smoke)
Login → 2FA → novi ciklus → unos testova → zaključavanje → "Danas" → čekiranje serije → offline čekiranje → sync.

---

## 10. Deploy
1. Vercel projekat (`fra1`), Neon i Upstash integracije iz Marketplace-a (automatski env).
2. `BETTER_AUTH_SECRET`, `BETTER_AUTH_URL` ručno.
3. Build: `pnpm build`. Migracije: `pnpm db:migrate` kao korak pre deploya (GitHub Action ili ručno), nikad u runtime-u.
4. Seed lokalno prema produkcionoj bazi (`DATABASE_URL_UNPOOLED` + `SEED_*`), jednom.
5. Prvi login → obavezno podešavanje 2FA → sačuvati backup kodove van aplikacije.
6. Preview deploymenti koriste posebnu Neon granu (branch) i nemaju pristup produkcionim podacima.

---

## 11. Faze implementacije

| Milestone | Sadržaj | Gotovo kada |
|---|---|---|
| **M1** Init + auth | shadcn init, Better Auth (username, Argon2, 2FA obavezan), seed, login/2FA stranice, lockout, rate limit, headeri, audit log | Login sa TOTP-om radi na Vercelu, brute-force test zaključava nalog |
| **M2** DB + engine | Drizzle šema i migracije (DB.md), engine moduli, šabloni Letnji/Beast/Zimski (+Intenzitet), deload, test nedelja, Vitest golden testovi | `pnpm test` zelen, golden dani se poklapaju |
| **M3** Ciklus i prikaz | Čarobnjak, vođena test nedelja, zaključavanje, upis plana, Danas / Nedelja / Ciklus, formula popover | Pun ciklus se generiše i prikazuje bez ponovnog računanja |
| **M4** Praćenje + tajmeri | Čekiranje serija, stvarni broj, statusi dana, napredak, tajmeri pauza/EMOM/beep | Ceo trening može da se odradi kroz aplikaciju |
| **M5** Lakat režim | L/P faze, zamene, tolerisano, bol log, predlog i potvrda, preračun, lakat deload, ABS/HIIT ograničenja | Testovi iz §9.1 Lakat prolaze, preračun ne dira prošlost |
| **M6** PWA + hardening | Serwist, offline outbox, izvoz, backup workflow, e2e smoke, pregled bezbednosti | Offline čekiranje se sinhronizuje, e2e zelen |

# Trening generator

> **2026-11-14: prelazak na nativnu Android aplikaciju** (Kotlin + Compose, samo lokalno, D71–D97).
> PRD/TECH/DB su prepisani za Android i PRD v2 (adaptivna periodizacija); kod ide u `android/`.
> Opis ispod važi za zamrznutu web verziju u `web/`, koja ostaje kao referenca.

Lična web aplikacija (PWA) koja iz rezultata test nedelje generiše high-reps kalistenički plan
(šabloni Zimski / Beast / Letnji, deload, retest), vodi kroz trening (čekiranje serija, tajmeri,
offline rad) i ima režim "Povreda laktova" (faze L0–L4 / P0–P4, bol log, predlog faze i preračun).
Jedan korisnik, prijava korisničkim imenom + lozinkom + obaveznim TOTP-om.

Izvori istine: [`PRD.md`](PRD.md) (šta), [`TECH.md`](TECH.md) (kako), [`DB.md`](DB.md) (podaci),
`Sistem treninga - high reps kalistenika.md` (pravila računanja). Odluke i odstupanja:
[`DECISIONS.md`](DECISIONS.md). Bezbednosni pregled: [`SECURITY_REVIEW.md`](SECURITY_REVIEW.md).

## Struktura

```
.
├── PRD.md, TECH.md, DB.md, DECISIONS.md, SECURITY_REVIEW.md
├── .github/workflows/       android.yml (Android preCommit), ci.yml (web), backup.yml (noćni pg_dump)
└── web/                     Next.js 16 aplikacija (sve pnpm komande se pokreću odavde)
    ├── src/app/             rute: (auth) login/2FA, (app) Danas, Plan, Lakat, Istorija,
    │                        Podešavanja, čarobnjak; api/ (auth, today, sync, export, cron)
    ├── src/lib/engine/      čist TypeScript generator plana (bez I/O), šabloni, lakat režim
    ├── src/lib/{auth,db,security,ratelimit,offline,validation,format}/
    ├── src/server/          server akcije (requireUser → Zod → rate limit → servis) i servisi
    ├── src/components/      UI (shadcn/Base UI), plan, tajmeri, offline
    ├── drizzle/             SQL migracije (Drizzle)
    ├── scripts/             seed, reset-2fa, migracije test baze, e2e, ikone
    ├── tests/               Vitest (engine, format, integracija) i Playwright (tests/e2e)
    └── docker-compose.yml   lokalni Postgres 17 + Upstash-kompatibilan Redis HTTP
```

Folder `Podaci/` i folderi sa slikama originalnih planova su lični podaci i nisu u gitu.

## Lokalno pokretanje

Potrebno: Node ≥ 22, pnpm 11, Docker.

```bash
cd web
docker compose up -d            # Postgres :5433 (baze trening, trening_test, trening_e2e)
                                # i Redis HTTP (serverless-redis-http) :8079
cp .env.example .env.local      # popuni vrednosti (vidi ispod)
pnpm install
pnpm db:migrate                 # migracije na DATABASE_URL_UNPOOLED
pnpm db:seed                    # nalog iz SEED_USERNAME / SEED_PASSWORD (jednom, idempotentno)
pnpm dev                        # http://localhost:3000
```

`.env.local` (nikad u gitu; `.env.example` ima samo imena):

| Promenljiva | Lokalno |
|---|---|
| `DATABASE_URL`, `DATABASE_URL_UNPOOLED` | `postgres://trening:trening@localhost:5433/trening` |
| `DATABASE_URL_TEST` | isto, baza `trening_test` (integracioni testovi; e2e koristi `trening_e2e`) |
| `BETTER_AUTH_SECRET` | nasumično, ≥ 32 B (`openssl rand -base64 32`) |
| `BETTER_AUTH_URL` | `http://localhost:3000` |
| `UPSTASH_REDIS_REST_URL`, `UPSTASH_REDIS_REST_TOKEN` | `http://localhost:8079` i token iz `docker-compose.yml` |
| `SEED_USERNAME`, `SEED_PASSWORD` | lokalni nalog (lozinka ≥ 12 znakova) |
| `CRON_SECRET` | nasumično, ≥ 16 znakova |

Prva prijava traži podešavanje 2FA (QR + ručni ključ, pa 10 backup kodova). Service worker
(offline) radi samo u produkcionom režimu: `pnpm build && pnpm start`.

## Testovi

| Komanda | Šta |
|---|---|
| `pnpm typecheck` | TypeScript (aplikacija i service worker) |
| `pnpm lint` | ESLint |
| `pnpm test` | Vitest: engine (golden testovi Letnji/Beast/Zimski), format, offline, i integracioni testovi nad `trening_test` (preskaču se bez `DATABASE_URL_TEST`; ratelimit test traži lokalni Redis) |
| `pnpm test:e2e` | Playwright smoke, jednom komandom (vidi ispod) |

`pnpm test:e2e` (`scripts/e2e.ts`):

1. pravi bazu `trening_e2e` ako ne postoji, primenjuje migracije, seed nalog i vraća čisto stanje
   (bez ciklusa, 2FA isključen, Redis `rl:*` i `ba:*` obrisani);
2. `pnpm build` (preskače se sa `pnpm test:e2e --skip-build`);
3. `playwright test`: Playwright sam pokreće `next start -p 3100` sa `DATABASE_URL*` →
   `trening_e2e` i `BETTER_AUTH_URL=http://localhost:3100` (env procesa ima prednost nad
   `.env.local`), pa razvojna baza `trening` i dev server na :3000 ostaju netaknuti.
   Posle testova `globalTeardown` vraća `trening_e2e` u čisto stanje.

Ostali argumenti idu Playwright-u (npr. `pnpm test:e2e --skip-build -g brute`). Pregledač:
`pnpm exec playwright install chromium` ako nedostaje. Testovi: glavni tok (prijava kroz formu →
obavezan 2FA → odjava → prijava sa TOTP-om → čarobnjak → testovi → zaključavanje → Danas →
čekiranje → offline čekiranje → reload offline → sync), lakat ciklus i `/lakat`, brute-force
lockout (nepostojeći username), security headeri. Screenshotovi na 375px su u
`web/test-results/screenshots/` (gitignorisano), sa izveštajem `layout-report.json`
(horizontalni scroll, dodirne mete < 44px). Trace i video su isključeni (forme sadrže lokalne
test kredencijale); QR, ručni ključ, backup kodovi i korisničko ime su maskirani na slikama.

## Deploy (Vercel, TECH §10)

1. Vercel projekat iz GitHub repoa, **Root Directory `web`**, region `fra1`, build `pnpm build`.
2. Marketplace integracije **Neon** (Postgres 17) i **Upstash** (Redis) — automatski postavljaju
   `DATABASE_URL`, `DATABASE_URL_UNPOOLED`, `UPSTASH_REDIS_REST_URL`, `UPSTASH_REDIS_REST_TOKEN`.
   Preview deploymenti koriste posebnu Neon granu (bez produkcionih podataka).
3. Ručno u Vercel env: `BETTER_AUTH_SECRET` (≥ 32 B nasumično), `BETTER_AUTH_URL` (produkcioni
   URL, npr. `https://trening.example.com`), `CRON_SECRET` (≥ 16 znakova). **`SEED_*` nikad na
   Vercel.**
4. Migracije **pre** deploya, nikad u runtime-u:
   `DATABASE_URL_UNPOOLED=<neon unpooled> pnpm db:migrate` (lokalno ili iz CI-ja).
5. Seed jednom, lokalno prema produkcionoj bazi:
   `DATABASE_URL_UNPOOLED=<neon unpooled> SEED_USERNAME=… SEED_PASSWORD=… pnpm db:seed`
   (lozinka se ne ispisuje; skripta je idempotentna).
6. `web/vercel.json` zakazuje `/api/cron/retention` mesečno (1. u mesecu, 03:00 UTC); Vercel Cron
   šalje `Authorization: Bearer $CRON_SECRET`. Bez `CRON_SECRET` ruta vraća 503.
7. Prva prijava → obavezno podešavanje 2FA → backup kodove sačuvati van aplikacije.

## Backup i vraćanje

**Slojevi:** Neon PITR (point-in-time restore, prozor zavisi od Neon plana), noćni šifrovan
`pg_dump` (GitHub Actions, `.github/workflows/backup.yml`), i ručni JSON izvoz iz aplikacije
(Podešavanja → Izvoz podataka).

**Podešavanje noćnog backupa** (jednom):

```bash
age-keygen -o trening-backup.key     # privatni ključ: čuvati VAN repoa i van GitHub-a
                                     # (menadžer lozinki / offline); ispisuje javni ključ age1...
```

U GitHub repo → Settings → Secrets and variables → Actions:

- secret `DATABASE_URL_UNPOOLED` = Neon **unpooled** URL (sa `sslmode=require`);
- secret (ili variable) `BACKUP_AGE_PUBLIC_KEY` = javni ključ `age1...` (može više, jedan po redu).

Bez ovih vrednosti posao se završava zeleno sa porukom "Backup preskočen". Ručno pokretanje:
Actions → "Backup baze" → Run workflow. Artifact `trening-<vreme>` (`.dump.age` + `.sha256`)
se čuva 90 dana. `pg_dump` je verzije 17 (PGDG), u custom formatu; nešifrovan dump nikad ne
dodiruje disk runnera.

**Vraćanje iz Neon PITR** (brže, za greške u poslednjih N dana): Neon konzola → Branches →
Restore (ili nova grana iz trenutka pre greške), pa proveriti podatke na grani i prebaciti
`DATABASE_URL*` u Vercelu na nju (ili vratiti glavnu granu na taj trenutak).

**Vraćanje iz šifrovanog dump-a:**

```bash
gh run download <run-id> -n trening-<vreme>          # ili preuzeti artifact iz Actions UI
sha256sum -c trening-<vreme>.dump.age.sha256
age --decrypt -i trening-backup.key trening-<vreme>.dump.age > trening.dump
pg_restore --list trening.dump | head                # provera sadržaja

# U praznu bazu (nova Neon grana ili lokalni Docker), pa provera, pa prebacivanje env-a:
pg_restore --dbname="$TARGET_DATABASE_URL" --no-owner --no-privileges \
  --clean --if-exists --exit-on-error trening.dump
# Ili kao SQL (pregled / delimično vraćanje):
pg_restore --file=trening.sql trening.dump && psql "$TARGET_DATABASE_URL" -f trening.sql

shred -u trening.dump trening.sql 2>/dev/null || rm -f trening.dump trening.sql
```

Lokalna proba vraćanja: `TARGET_DATABASE_URL=postgres://trening:trening@localhost:5433/<nova_baza>`
(`createdb` u Docker kontejneru). Posle vraćanja sesije u Redisu možda ne odgovaraju bazi:
odjaviti se i prijaviti ponovo.

## Hitni reset 2FA

Izgubljen telefon i backup kodovi: lokalno, prema produkcionoj bazi (unpooled URL):

```bash
cd web
DATABASE_URL_UNPOOLED=<neon unpooled> pnpm auth:reset-2fa <username>        # samo opis
DATABASE_URL_UNPOOLED=<neon unpooled> pnpm auth:reset-2fa <username> --yes  # izvršenje
```

Briše `two_factor` red i isključuje 2FA; sledeća prijava ponovo traži podešavanje. Postojeće
sesije se ne opozivaju (po potrebi: Podešavanja → Sesije → odjava svih). Zaključan nalog
(lockout) se otključava sam (15 min, pa duže) ili brisanjem reda u `login_lockout`.

## Poznata ograničenja

- Jedan korisnik; nema registracije ni oporavka lozinke emailom (nalog pravi `db:seed`).
- Offline: radi samo današnji i sutrašnji dan sa čekiranjem serija i bol logom; generisanje,
  preračun i podešavanja traže mrežu. Service worker radi samo u produkcionom build-u.
- Plan je snimak u bazi: izmena engine-a ne menja postojeće planove (`engine_version`).
- Deload, ABS/HIIT biblioteka i lakat režim su dizajnirani (nisu iz originalnih podataka), vidi
  PRD §3–§4 i DECISIONS. Zimski ned. 6–7 (MAXXING) su iz podataka.
- Rate limit je fail-open kad Redis nije dostupan (lockout u bazi ostaje zaštita).
- `pnpm audit --prod`: preostali nalazi su u alatima za build (vidi `SECURITY_REVIEW.md`).
- E2E se ne pokreće u CI-ju (traži Redis, build i seed nalog); pokreće se lokalno.

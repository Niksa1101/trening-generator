# Bezbednosni pregled (M6)

Pregled prema TECH §6 i PRD §7 (F1 PK), 12. 11. 2026. Detalji odluka: DECISIONS D63–D68-m6.

## Provereno

| Oblast | Kako | Ishod |
|---|---|---|
| Server akcije (8 fajlova, 23 akcije) | čitanje koda + grep | svaka zove `requireUser()` (redirect bez sesije / bez 2FA), Zod `safeParse` za svaki ulaz (`revokeOtherSessionsAction` nema ulaz), `enforceRateLimit("actions", user.id)`, servis dobija `user.id` iz sesije |
| Route handleri | čitanje koda | `/api/today` (GET): `assertNotCrossSite` → `requireApiUser` → limiter; `/api/sync` (POST): `assertSameOrigin` → `requireApiUser` → limiter → telo ≤ 512 KB, JSON, Zod; `/api/export`: `assertNotCrossSite` → `requireApiUser` → limiter `export` → audit; `/api/cron/retention`: Bearer `CRON_SECRET` (konstantno vreme), 503 bez tajne; `/api/auth/*`: Better Auth sa lockout/limiter hookovima i `disabledPaths` (D26) |
| IDOR | novi integracioni test `tests/integration/idor.test.ts` | tuđ `cycleId` (ciklus, testovi, plan, istorija, napredak, bol log, predlozi), `planItemId` (akcija i `/api/sync`), `planDayId` (preskakanje, bol), `decisionId` (potvrda, odbacivanje), `versionId` → `not_found`/prazno, ništa se ne upisuje |
| 2FA kapija | e2e (`smoke.spec.ts`), posle lozinke a pre 2FA | 11 `(app)` ruta (uključujući dinamičke) → 307 na `/podesavanja/2fa`; `/api/today`, `/api/export` → 403; `POST /api/sync` → 403. Svaka `(app)/**/page.tsx` zove `requireUser()` (osim `/`, koja samo preusmerava na `/danas`) |
| Headeri (§6.5) | e2e test nad `next start` | CSP sa nonce-om + `strict-dynamic`, bez `unsafe-eval` u produkciji, HSTS, `nosniff`, `DENY`, Referrer-Policy, Permissions-Policy, COOP; bez `X-Powered-By`; API bez sesije 401, POST bez `Origin` 403 |
| Brute-force | e2e kroz formu | 5 pogrešnih lozinki → `login_lockout.locked_until` u budućnosti, 6. pokušaj "Previše pokušaja…" (nepostojeći username, isti odgovor kao za pravi) |
| Konzola pregledača | e2e beleži `console.error` i `pageerror` na svim stranicama | bez CSP i drugih grešaka (osim očekivanih 401/429 u brute-force testu i mrežnih grešaka dok je offline) |
| Izvoz bez tajni | postojeći test `execution-services.test.ts` ("izvoz: … bez lozinke, 2FA tajne i sesija") | prolazi: ne čita `account`, `two_factor`, `session`, `verification`, `login_lockout`; podmetnute tajne se ne pojavljuju u JSON-u |
| Logovanje tajni | `grep console. src/` (5 mesta van engine-a) | nijedno ne loguje lozinku, TOTP tajnu, backup kodove ni tokene; Better Auth loguje samo "User not found"/kod greške |
| Zavisnosti | `pnpm audit --prod` | vidi ispod |

## Nađeno i popravljeno

1. **`getSettings` upisivao pri svakom renderovanju** (`INSERT … ON CONFLICT DO NOTHING` iz `(app)/layout.tsx`): sada prvo čita, a red pravi lenjo samo ako ne postoji (seed ga pravi). Manje upisa i nema upisa na GET zahtevima.
2. **`pnpm audit --prod`, high: `zod` < 4.6.6** (memorija pri validaciji velikih kolekcija), uvučen kroz `@serwist/turbopack` koji pinuje 4.6.5: `overrides: zod: 4.6.7` u `web/pnpm-workspace.yaml` (patch istog minora). Aplikacija je već bila na 4.6.7.
3. **`shadcn` (CLI) je bio produkciona zavisnost**: premešten u `devDependencies` (koristi se samo pri build-u za `shadcn/tailwind.css` i za dodavanje komponenti); uklanja `deepmerge` (low) i deo `minimatch` putanja iz produkcionog stabla.
4. **Logovi grešaka sa parametrima upita**: `audit()` i sync logovali su `error.message`, a Drizzle poruka sadrži `params: …` (username, metadata, IP). Novi `errorSummary()` (`src/lib/security/log.ts`) loguje samo prvi red (SQL bez vrednosti).
5. `/api/today` je imao lokalnu kopiju `assertNotCrossSite`: sada koristi zajedničku iz `same-origin.ts` (jedna implementacija za GET rute).
6. UI hardening iz e2e pregleda (dodirne mete, čitljivost indikatora offline) — vidi DECISIONS D65-m6.

## Preostali rizici (prihvaćeni)

- **`pnpm audit --prod` (3 × moderate), samo alati za build/dev, ne runtime:**
  `esbuild` ≤ 0.24.2 (dev server CORS) kroz `better-auth > drizzle-kit > @esbuild-kit/*` — `esbuild serve` se nigde ne pokreće; `glob` 9–14.0.1 i `minimatch` < 11.0.1 kroz `@serwist/build` — koriste se samo pri build-u nad našim obrascima za precache. Override bi bio skok glavne verzije (rizik loma build-a); pratiti nove verzije Serwist-a i Better Auth-a.
- Rate limit je fail-open kad Redis ne odgovara (D28); lockout u bazi ostaje, a bez Redisa ne rade ni sesije.
- `/api/auth/get-session` vraća sopstvene podatke korisnika (ime, username) i pre uključenja 2FA — potrebno za tok podešavanja 2FA; podaci plana se ne vraćaju.
- TOTP kod nema zaštitu od ponovne upotrebe u istom 30 s prozoru (Better Auth); ublaženo lockout-om i limiterom `twofa` (5 / 5 min).
- Lokalni `next start` radi preko http-a (Secure cookie na `localhost` prihvata Chromium); u produkciji je sve HTTPS + HSTS.
- Backup: privatni `age` ključ je jedina tačka oporavka šifrovanih dump-ova; čuvati van GitHub-a (README "Backup i vraćanje"). Neon PITR je nezavisan od njega.
- `SEED_*` i `.env.local` postoje samo lokalno; ako se lokalni uređaj kompromituje, seed lozinka je izložena (promeniti je u Podešavanjima posle prvog deploya).

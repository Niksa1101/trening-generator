# Trening generator: pravila za rad u repou

## Izvori istine
- `PRD.md` (šta), `TECH.md` (kako), `DB.md` (podaci), `Sistem treninga - high reps kalistenika.md` (pravila računanja, "Sistem").
- Kad se PRD i Sistem razlikuju, važi PRD (PRD §4). Kad TECH/DB ne pokriva detalj, bira se rešenje najbliže Sistemu i PRD-u.
- `Podaci/*.md` su transkribovani originalni planovi. Smeju da se čitaju (npr. za golden fixture), ali folder se **nikad** ne commituje (u `.gitignore`). Isto važi za foldere sa slikama.

## Raspored
- Repo je ovaj folder. Aplikacija (Next.js) je u `web/`. Sve `pnpm` komande se pokreću iz `web/`.
- Struktura unutar `web/` prati TECH.md §3.

## Odluke
- Ne postavljaj pitanja korisniku. Svaku nejasnoću ili odstupanje od dokumenata reši sam i upiši u `DECISIONS.md` (koren): `## Dxx-<oblast>: naslov`, kontekst, odluka, razlog, fajlovi. Nastavi numeraciju od poslednje.

## Lokalna infrastruktura (dev i testovi)
- Docker compose u `web/docker-compose.yml`: Postgres i Upstash-kompatibilan Redis HTTP (serverless-redis-http). Neon/Upstash su samo za produkciju.
- `.env.local` (nije u gitu) drži lokalne vrednosti, `.env.example` samo imena. Lokalni test nalog i lozinka su test vrednosti generisane za ovaj projekat; nikad ih ne ispisuj u izlazu.

## Kvalitet
- TypeScript `strict`, bez `any` gde se može izbeći. Komentari kratki, na srpskom ili engleskom, dosledno sa okolnim kodom.
- Pre commita: `pnpm typecheck`, `pnpm lint`, `pnpm test` moraju da prođu (za ono što postoji).
- Engine (`web/src/lib/engine`) je čist TypeScript bez I/O, bez `Date.now()` i slučajnosti.
- UI je na srpskom (latinica), mobile-first, tamna tema, dodirne mete ≥ 44px.

## Git
- Commit na kraju svakog zadatka, poruka u formatu `<oblast>: opis` i na kraju:
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- Commituj samo fajlove svog zadatka (`git add <putanje>`, ne `git add -A` ako paralelno radi drugi agent). Ne pushuj, to radi glavni agent.

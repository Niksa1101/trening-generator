# Trening generator: pravila za rad u repou

## Izvori istine
- `PRD.md` (šta, v1 + v2), `TECH.md` (kako), `DB.md` (podaci), `Sistem treninga - high reps kalistenika.md` (pravila računanja, "Sistem").
- Kad se PRD i Sistem razlikuju, važi PRD (PRD §4, §23). Kad TECH/DB ne pokriva detalj, bira se rešenje najbliže Sistemu i PRD-u.
- `Podaci/*.md` su transkribovani originalni planovi. Smeju da se čitaju (npr. za golden fixture), ali folder se **nikad** ne commituje (u `.gitignore`). Isto važi za foldere sa slikama.

## Raspored
- Repo je ovaj folder. Aplikacija je **nativna Android app** (Kotlin + Jetpack Compose) u `android/`, radi samo lokalno na telefonu (D71). Struktura prati TECH.md §3 (`:app`, `:engine`, `:data`, `:core:designsystem`).
- `web/` (Next.js PWA) je **zamrznut**: služi kao referenca i izvor TS↔Kotlin parity fixture-a (TECH §10). Ne menja se, osim skripte za izvoz fixture-a opisane u TECH-u.
- Gradle komande se pokreću iz `android/` preko wrapper-a (`./gradlew`).

## Odluke
- Ne postavljaj pitanja korisniku. Svaku nejasnoću ili odstupanje od dokumenata reši sam i upiši u `DECISIONS.md` (koren): `## Dxx-<oblast>: naslov`, kontekst, odluka, razlog, fajlovi. Nastavi numeraciju od poslednje.

## Lokalno okruženje
- JDK 21, Android Studio, SDK u `%LOCALAPPDATA%\Android\Sdk` (`ANDROID_HOME`), platforma 36, emulator `Pixel_9_Pro_XL` (D82). `android/local.properties` i `android/keystore.properties` nisu u gitu.
- Release keystore i njegovu lozinku pravi korisnik (TECH §2.5); nikad ih ne pravi, ne čitaj i ne ispisuj.

## Kvalitet
- Kotlin, bez `!!` i nepotrebnih `Any`. Komentari kratki, na srpskom ili engleskom, dosledno sa okolnim kodom.
- Pre commita: `./gradlew preCommit` (`ktlintCheck lintDebug test :engine:koverVerify`) mora da prođe (za ono što postoji).
- Engine (`:engine`) je čist Kotlin/JVM bez Android zavisnosti, bez I/O, bez sata (`System.currentTimeMillis`, `Clock`, `LocalDate.now()`) i slučajnosti; datum procene je ulaz.
- Zdravstveni podaci se nikad ne loguju; app nema `INTERNET` dozvolu.
- UI je na srpskom (latinica), intuitivan ("jedan sledeći korak"), shadcn/ui kao stilski vodič, tamna tema, dodirne mete ≥ 48dp, tekst uvek prisutan (ne samo boja/ikona).

## Git
- Commit na kraju svakog zadatka, poruka u formatu `<oblast>: opis` i na kraju:
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`
- Commituj samo fajlove svog zadatka (`git add <putanje>`, ne `git add -A` ako paralelno radi drugi agent). Ne pushuj, to radi glavni agent.

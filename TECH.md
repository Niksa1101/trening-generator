# TECH: Arhitektura i tehnička specifikacija

| | |
|---|---|
| Status | v2 (Android, lokalno), odobreno za implementaciju |
| Datum | 2026-11-14 |
| Platforma | Nativna Android aplikacija (Kotlin, Jetpack Compose), samo telefon korisnika, Android 14+ |
| Povezani dokumenti | [PRD.md](PRD.md) (šta) · [DB.md](DB.md) (podaci) · [Sistem](Sistem%20treninga%20-%20high%20reps%20kalistenika.md) (pravila računanja) · [DECISIONS.md](DECISIONS.md) (D71–D81 i dalje) |

> `web/` (Next.js PWA) je **zamrznut**: služi kao referenca i izvor golden/parity fixture-a (§10). Ne razvija se dalje i ne deployuje. Prethodni TECH (Next.js, Better Auth, Neon, Upstash, Serwist) je u git istoriji (poslednja verzija pre ovog dokumenta: commit `4c5850f`). Android projekat je u `android/`.

Osnovne odluke (D71–D81): nema servera ni mreže; svi podaci su u lokalnoj šifrovanoj bazi (Room + SQLCipher); engine je čist Kotlin modul portovan iz TS-a; pristup preko biometrije/PIN-a telefona; backup je šifrovan fajl koji korisnik čuva preko sistemskog pickera (npr. Google Drive); instalacija potpisanog APK-a preko `adb`.

---

## 1. Stack

Verzije su polazne (stabilne, poznate u trenutku pisanja). U A0 (§12) se fiksiraju u `android/gradle/libs.versions.toml`; ako Android Studio template predloži novije stabilne kompatibilne verzije (npr. AGP 9.x sa ugrađenim Kotlinom), prihvataju se i upisuju u DECISIONS. Bez alpha/beta/RC.

| Sloj | Izbor | Verzija (polazna) | Napomena |
|---|---|---|---|
| Jezik | **Kotlin** (K2) | 2.2.20 | `allWarningsAsErrors` u `:engine` |
| Build | **Gradle** wrapper + Kotlin DSL, version catalog `libs.versions.toml` | Gradle 8.14.3 | Configuration cache i build cache uključeni |
| Android plugin | **AGP** | 8.13.0 | `compileSdk = 36`, `targetSdk = 36`, `minSdk = 34` |
| JDK | Temurin **21** (instaliran) | 21 | Bytecode `jvmTarget = 17` za sve module (D8/ART bez iznenađenja) |
| Anotacije | **KSP** | 2.2.20-2.0.3 | Samo Room |
| UI | **Jetpack Compose** (BOM) + **Material 3** kao osnova | BOM 2025.09.01 (M3 1.4.x) | Stil po shadcn tokenima (§9), dynamic color isključen |
| Navigacija | **Navigation Compose**, type-safe rute (`@Serializable`) | 2.9.5 | Jedna Activity |
| Lifecycle / VM | `lifecycle-viewmodel-compose`, `lifecycle-runtime-compose`, `lifecycle-process` | 2.9.4 | Sesijski ViewModel-i i praćenje životnog ciklusa |
| DI | **Ručni DI** (`AppContainer` + `SessionContainer`) | — | Vidi §5.2; bez Hilt-a |
| Baza | **Room** + KSP, exportovane šeme | 2.8.1 | `openHelperFactory` = SQLCipher |
| Šifrovanje baze | **SQLCipher** `net.zetetic:sqlcipher-android` + `androidx.sqlite` | 4.10.0 / 2.6.1 | Raw 256-bit ključ (§6.3) |
| Serijalizacija | **kotlinx.serialization** (JSON) | 1.9.0 | Engine modeli, JSON kolone, backup, parity fixture-i |
| Coroutines / Flow | kotlinx.coroutines | 1.10.2 | Room `Flow`, `StateFlow` u VM-u |
| Datumi | **java.time** (`LocalDate`, `Instant`, `ZoneId`) | JDK / ART | Na minSdk 34 bez desugaring-a; kotlinx-datetime nije potreban |
| Pozadinski rad | **WorkManager** | 2.10.5 | Nedeljni backup (§7.4–7.5) |
| Zaključavanje | **androidx.biometric** (`BiometricPrompt`) | 1.1.0 | `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` + `CryptoObject` |
| Mala podešavanja | **DataStore** (Preferences) | 1.1.7 | Samo ne-osetljivo: timeout, URI backupa, stanje tajmera, plan podsetnika |
| Argon2id | **Bouncy Castle** `org.bouncycastle:bcprov-jdk18on` (`Argon2BytesGenerator`) | 1.82 | Čist Java (§7.2), R8 izbacuje ostatak |
| AES-GCM | `javax.crypto` (JCA) + Android Keystore | platforma | Bez dodatne biblioteke |
| Unit testovi | **JUnit 5** (Jupiter); u Android modulima preko `de.mannodermaus.android-junit5` | 5.13.4 / plugin 1.14.0.0 | JUnit 4 samo gde ga traže Compose/Robolectric (vintage engine) |
| Property testovi | **Kotest property** (`io.kotest:kotest-property`), poziva se iz JUnit 5 testova | 6.0.3 | Fiksni seed u CI-u, shrinking (§10.4) |
| Flow testovi | **Turbine** | 1.2.1 | ViewModel i repozitorijumi |
| JVM Android testovi | **Robolectric** | 4.16 | Room (bez SQLCipher-a), ViewModel, Compose UI |
| UI testovi | Compose `ui-test-junit4` (iz BOM-a) | BOM | Robolectric lokalno + instrumented na telefonu |
| Pokrivenost | **Kover** | 0.9.2 | `:engine` ≥ 90% (verify pravilo) |
| Stil / lint | **ktlint** (`org.jlleitschuh.gradle.ktlint`) + Compose ktlint pravila (`io.nlopez.compose.rules:ktlint`) + **Android Lint** | 13.1.0 (ktlint 1.7.1) / 0.4.27 / AGP | Detekt nije izabran (§2.4) |
| Fontovi | IBM Plex Sans, Source Sans 3, Geist Mono kao **TTF u `res/font`** | — | OFL; pune datoteke sadrže latin-ext (č ć š ž đ) |
| Ikone | Phosphor SVG → vector drawable (samo korišćene) | — | Isto kao web (D02), MIT licenca, bez dodatne zavisnosti |

**Nema:** mrežnih biblioteka (OkHttp, Ktor, Retrofit), analitike, crash reportinga, Firebase-a, Google Play Services-a, Health Connect-a (D78), WebView-a, downloadable fontova.

---

## 2. Inicijalizacija projekta i alati

### 2.1 Okruženje (Windows)
- JDK 21 (Temurin) je instaliran; `JAVA_HOME` pokazuje na njega. Gradle daemon radi na JDK 21.
- Android SDK je u `%LOCALAPPDATA%\Android\Sdk` (platforme 35/36/36.1, build-tools 34/36.1/37, `cmdline-tools`, platform-tools sa `adb`, emulator i AVD `Pixel_9_Pro_XL` sa API 37; D82). Android Studio 2025.3 je instaliran (koristi se za template, Layout Inspector i emulator; build radi i iz CLI-ja).
- `android/local.properties` (nije u gitu): `sdk.dir=C\:\\Users\\<korisnik>\\AppData\\Local\\Android\\Sdk`. Korisnička promenljiva `ANDROID_HOME` je postavljena (D82), pa Gradle radi i bez `local.properties`.
- Komande se pokreću iz `android/`: u PowerShell-u `.\gradlew.bat <task>`, u Git Bash-u `./gradlew <task>`.

### 2.2 Inicijalizacija (A0)
1. Android Studio → *New Project* → *Empty Activity* (Compose, Kotlin DSL, version catalog), lokacija `android/`, package `dev.trening`, minSdk 34. Template daje wrapper (`gradle/wrapper/*`, `gradlew*`) i kompatibilan skup verzija.
2. Ručno se dodaju moduli `:engine` (Kotlin/JVM), `:data` i `:core:designsystem` (Android library), `settings.gradle.kts` ih uključuje (§3).
3. `libs.versions.toml` dobija sve zavisnosti iz §1; moduli koriste samo aliase (`libs.room.runtime`, `libs.plugins.ksp`…).
4. `gradle.properties`: `org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8`, `org.gradle.configuration-cache=true`, `org.gradle.caching=true`, `android.useAndroidX=true`, `android.nonTransitiveRClass=true`, `kotlin.code.style=official`, `app.versionName=0.1.0` (§11.3).
5. `android/.editorconfig` za ktlint (`ktlint_code_style = ktlint_official`, `max_line_length = 120`, Compose pravila: `ktlint_function_naming_ignore_when_annotated_with = Composable`).
6. Room: `room { schemaDirectory("$projectDir/schemas") }` u `:data`; šeme se commituju.

### 2.3 `.gitignore` (dopuna korena)
```
android/local.properties
android/keystore.properties
android/.gradle/
android/.kotlin/
android/**/build/
android/.idea/
android/captures/
*.jks
*.keystore
*.apk
*.aab
```
Commituju se: `gradle/wrapper/gradle-wrapper.jar`, `gradle-wrapper.properties`, `android/data/schemas/**`, `android/engine/src/test/resources/{parity,golden}/**` (§10.3). `Podaci/` ostaje ignorisan i Android testovi ga ne čitaju.

### 2.4 Gradle zadaci (ekvivalenti `typecheck` / `lint` / `test`)

| Zadatak | Šta radi | Zamenjuje (web) |
|---|---|---|
| `./gradlew assembleDebug` | Kompajlira sve module (Kotlin tipovi su provera) | `pnpm typecheck` |
| `./gradlew ktlintCheck` / `ktlintFormat` | Stil + Compose pravila / automatska ispravka | `pnpm lint` (deo), Prettier |
| `./gradlew lintDebug` | Android Lint (`warningsAsErrors` za bezbednosne provere: `ExportedReceiver`, `HardcodedDebugMode`, `AllowBackup`, `UnsafeIntentLaunch`…) | `pnpm lint` (deo) |
| `./gradlew :engine:test` | Engine: unit, golden, parity, property (JUnit 5) | `pnpm test` (engine) |
| `./gradlew test` | Svi lokalni testovi (`:engine:test` + `testDebugUnitTest` za Android module, Robolectric) | `pnpm test` |
| `./gradlew :engine:koverVerify` / `koverHtmlReport` | Pokrivenost `:engine` ≥ 90% / izveštaj | `vitest --coverage` |
| `./gradlew :app:checkNoInternet` | Proverava da spojeni release manifest nema `INTERNET` ni `ACCESS_NETWORK_STATE` (§6.5) | CSP test |
| `./gradlew connectedDebugAndroidTest` | Instrumented testovi na telefonu/emulatoru (SQLCipher, Keystore, FGS) | Playwright e2e |
| `./gradlew assembleRelease` | Potpisan, R8-ovan APK (§11) | `pnpm build` |
| `./gradlew installDebug` | Debug build na povezani uređaj | `pnpm dev` |

Pre commita: `ktlintCheck lintDebug test :engine:koverVerify` (agregat `./gradlew preCommit` definisan u root `build.gradle.kts`). Instrumented testovi se pokreću na kraju milestone-a i pre release-a.

**Zašto ktlint, a ne detekt:** detekt 1.x kasni za Kotlin K2 (tip-rezolucija), a 2.0 nije stabilan; ktlint je brz, sam ispravlja format i ima Compose pravila. Code smell provere pokriva Android Lint i review.

### 2.5 Keystore za potpis (korisnik ga pravi sam, D77)
```powershell
keytool -genkeypair -v -storetype PKCS12 -keystore "$env:USERPROFILE\.android-keys\trening-release.jks" -alias trening -keyalg RSA -keysize 4096 -validity 36500
```
Zatim `android/keystore.properties` (nije u gitu):
```properties
storeFile=C:/Users/<korisnik>/.android-keys/trening-release.jks
storePassword=...
keyAlias=trening
keyPassword=...
```
**Važno:** `adb install -r` radi samo sa istim potpisom. Gubitak keystore-a znači deinstalaciju (briše bazu i Keystore ključeve), pa keystore i lozinke čuvati i van računara (npr. menadžer lozinki). Agenti ne kreiraju keystore i ne ispisuju lozinke.

---

## 3. Moduli i struktura

### 3.1 Moduli

| Modul | Tip | Package | Zavisi od | Sadržaj |
|---|---|---|---|---|
| `:engine` | Kotlin/JVM (`kotlin("jvm")`) | `dev.trening.engine` | kotlinx-serialization-json | Sva čista domenska logika: legacy generator, v2 pipeline, state machine-i, "Danas" resolver, broj serija. Bez Android-a, I/O-a, sata, slučajnosti |
| `:data` | Android library | `dev.trening.data` | `:engine`, Room, SQLCipher, DataStore, Bouncy Castle | Room baza, DAO, entiteti, mapperi engine ↔ baza, repozitorijumi, transakcije tranzicija, Keystore/ključevi, backup format i kripto, SAF |
| `:core:designsystem` | Android library | `dev.trening.designsystem` | Compose, M3 | Tema (boje, tipografija, oblici), fontovi, ikone, komponente u duhu shadcn-a (§9) |
| `:app` | Android application | `dev.trening.app` (applicationId `dev.trening`) | sve gore | Activity, navigacija, ekrani, ViewModel-i, use case-ovi, lock tok, tajmer servis, podsetnici, WorkManager, formatiranje notacije |

Četiri modula su dovoljna za jednog developera: `:engine` mora biti odvojen (čist JVM, brzi testovi, paritet), `:data` drži sve osetljivo (ključevi, šifrovanje) na jednom mestu, a design system se ne meša sa ekranima. Feature moduli se ne uvode.

### 3.2 Stablo
```
android/
  settings.gradle.kts  build.gradle.kts  gradle.properties  .editorconfig
  gradle/libs.versions.toml  gradle/wrapper/
  engine/src/main/kotlin/dev/trening/engine/
    Engine.kt                 # javna fasada (§4.4)
    EngineVersion.kt          # ENGINE_VERSION, LEGACY_RULES_VERSION
    model/  catalog/  formula/  bases/  rest/  blocks/  calendar/  schedule/
    templates/  abshiit/  elbow/  legacy/          # port TS-a (§4.2)
    canonical/  config/  provenance/               # determinizam, pravila, poreklo
    periodization/  trainingmax/  week/  readiness/  injury/
    specialization/  recovery/  validation/        # v2 pipeline (§4.5)
    state/  today/  session/                       # state machine-i, Danas, broj serija
  engine/src/test/kotlin/…   engine/src/test/resources/{parity,golden}/
  data/schemas/                                    # Room JSON šeme (u gitu)
  data/src/main/kotlin/dev/trening/data/
    db/{entity,dao,converter,migration}/  TreningDatabase.kt
    repo/  mapper/  tx/  security/  backup/  prefs/
  core/designsystem/src/main/kotlin/dev/trening/designsystem/{theme,component,icon}/
  core/designsystem/src/main/res/{font,drawable}/
  app/src/main/kotlin/dev/trening/app/
    TreningApp.kt  MainActivity.kt
    di/  lock/  nav/  domain/  format/
    feature/{danas,plan,napredak,podesavanja,wizard,checkin,trening,test,lakat,evaluacija,backup}/
    timer/{logic,service,audio}/  reminders/  work/
```

### 3.3 Mapiranje `web/src` → Android

| Web | Android | Napomena |
|---|---|---|
| `lib/engine/**` | `:engine` | Port 1:1 (§4.2) |
| `lib/plan/set-count.ts` | `:engine` `session/` | Status dana je domenska logika |
| `lib/format/*` (notacija, oznake, datumi) | `:app` `format/` | Samo formatira izlaz engine-a (`SetFormula`, reason kodovi); ne računa |
| `components/timer/{clock,rest,timer-store}.ts` | `:app` `timer/logic/` | Čist Kotlin, lokalni JVM testovi |
| `components/ui/*` | `:core:designsystem` `component/` | shadcn → Compose (§9.4) |
| `components/{plan,elbow,cycle,history,settings,tests}/*` | `:app` `feature/*` | |
| `lib/db/schema/*`, `drizzle/` | `:data` `db/`, `data/schemas/` | Fizička šema po DB.md |
| `server/services/*` | `:app` `domain/` (use case) + `:data` `repo/` | Bez servera, ista odgovornost |
| `lib/validation/*` | `:app` `domain/validation/` + CHECK u bazi | Opsezi iz PRD-a |
| `lib/{auth,ratelimit,security,offline}`, `proxy.ts`, `app/api/*`, `sw.ts` | — | Otpada (D71, D74) |
| `tests/engine/**` | `engine/src/test` | §10.2–10.3 |
| `tests/{plan,timer,format}/**` | `:app` `src/test` | |
| `tests/integration/**` | `:data`/`:app` `src/test` (Robolectric) | Bez IDOR/rate limit/lockout testova |
| `tests/{e2e,offline,security}/**` | Compose UI + instrumented (§10.7) | |

---

## 4. Engine (`:engine`)

### 4.1 Principi
- **Čiste funkcije.** Nema I/O-a, `System.currentTimeMillis()`, `Clock`, `Random`, `UUID.randomUUID()`, `Locale.getDefault()` ni `ZoneId.systemDefault()`. Datum procene (`on: LocalDate`) i konfiguracija pravila (`RuleConfig`) su eksplicitni ulazi. `java.time.LocalDate` je dozvoljen (čist tip).
- **Šabloni su podaci**, logika blokova je zajednička (kao u TS-u).
- **Izlaz je snapshot** sa brojevima, razlozima i pečatom (`EngineStamp`), koji `:data` upisuje u bazu. Promena engine-a nema retroaktivan efekat (PRD F21.2).
- **UI ne računa** paralelne formule (PRD F21.3): prikaz formule koristi `SetFormula` iz izlaza.
- Gradle pravilo: `:engine` nema `android*`/`androidx*` zavisnosti; ktlint/review proverava zabranjene API-je iz prve tačke.

### 4.2 Port TS → Kotlin

| TS (`web/src/lib/engine`) | Kotlin (`dev.trening.engine…`) | Sadržaj |
|---|---|---|
| `types.ts` | `model/` (`Codes.kt`, `Specs.kt`, `Generated.kt`) | Enum-i (`TestCode`, `Goal`, `TemplateId`, `ElbowPhase`, `DipsPhase`, `BlockKind` sa `th_bh`/`penalty`, `RestKind`, `WeekKind`…), `ItemSpec`, `BlockSpec` (sealed), `TemplateDay/Week`, `Generated*` |
| `errors.ts` | `model/EngineError.kt` | `EngineException(code, message)` |
| `exercises.ts` | `catalog/Exercises.kt` | Katalog, obrasci, porodice; v2 dobija `muscleTags`, opremu, klasifikaciju tkiva (F17, F20) |
| `formula.ts` | `formula/Formula.kt`, `formula/JsMath.kt` | `reps`, `ceilSafe`, silazne odozdo, piramide/lestvice, `peakBySumPct`, myo, `jsRound` |
| `bases.ts` | `bases/Bases.kt` | `resolveMaxes`, izvođenja, guma, minimumi, RIR bonus |
| `rest.ts` | `rest/Rest.kt` | Pauze po tipu bloka (Sistem 5) |
| `blocks.ts` | `blocks/Blocks.kt` (+ `blocks/kinds/*` po vrsti) | `expandBlock(s)`, `BlockModifiers` |
| `calendar.ts` | `calendar/Calendar.kt` | Nad `LocalDate` (`toEpochDay`), dan u nedelji |
| `schedule.ts` | `schedule/Schedule.kt` | `mapWeek`, slotovi, pred-teški plafon, `deHeavy*`, `validateSchedule` |
| `templates/{letnji,beast,zimski,deload,test-week,common,helpers,index}.ts` | `templates/*.kt` | Šabloni kao `val` liste; registar `Templates` |
| `abs-hiit.ts` | `abshiit/AbsHiit.kt` | Nivoi ABS 1–6, HIIT 1–3 |
| `elbow-policy.ts`, `elbow/{phases,modifiers,substitutions,projection,policy,pain-rule}.ts` | `elbow/*.kt` | Tabele L0–L4/P0–P4, V/I/pauze, zamene, projekcija, `proposePhase` |
| `generate.ts` | `legacy/LegacyGenerator.kt` | `generateCycle`, `recomputeFrom`, `generateTestWeek`, `buildCalendar` |
| `hash.ts` | `canonical/Canonical.kt` | JCS + SHA-256 (§4.9) |
| `version.ts` | `EngineVersion.kt` | §4.9 |

**Verzije šablona:** portuju se `letnji_v1`, `beast_v1` i `zimski_maxxing_v2` (stanje TS engine-a 1.1.0, D69). Dizajnirana faza Intenzitet (`zimski_design_v1`) postoji samo u git istoriji pre D69 i ne portuje se: Android počinje bez podataka (D79), pa nema snapshot-a koji bi je koristio (PRD AT24 se odnosi na legacy verziju 1.1.0).

### 4.3 Pravila porta (paritet sa TS-om)
- **Modeli:** TS discriminated union → `sealed interface` sa `@Serializable` i diskriminatorom `"kind"`; enum kodovi preko `@SerialName` (isti string kao TS i kao TEXT u bazi). `Record<K, V>` → `Map<K, V>` (redosled ključeva nebitan za JCS). Ulazni modeli nemaju podrazumevane vrednosti: opciono = `T? = null` (izostavlja se iz JSON-a, `explicitNulls = false`), podrazumevano se primenjuje unutar engine-a. Tako `inputsHash` legacy ulaza ostaje isti kao u TS-u.
- **Brojevi:** ponavljanja/serije/sekunde su `Int`, procenti `Double` (`typealias Pct = Double`). Redosled float operacija se ne menja pri portu. `normalize`/`ceilSafe` (FLOAT_PRECISION 1e9) se prenose doslovno.
- **Zaokruživanje:** JS `Math.round` = `jsRound(x) = floor(x + 0.5)`. Zabranjeno `kotlin.math.round` (half-even). `Math.floor/ceil/sqrt` su isti IEEE 754. JS deljenje nije celobrojno: Kotlin `Int / Int` se ne koristi tamo gde TS deli brojeve.
- **Redosled:** `sortedBy`/`sortedWith` su stabilni kao `Array.sort`; poređenje stringova `compareTo` = UTF-16 kao JS `<`; `localeCompare` se ne koristi. Iteracija po `Object.keys` se prevodi u eksplicitnu listu (npr. `ScheduleDay.entries`), ne u `HashMap`.
- **Nepromenljivost:** `Object.freeze` → `List`/`Map` iz `listOf`/`mapOf`, `data class` sa `val`.
- **Merilo je paritet** (§10.3): svaka razlika u izlazu legacy generatora je greška porta, osim eksplicitno navedenih izuzetaka (`parity-exceptions.json` + DECISIONS).

### 4.4 Javni API (`Engine.kt`)
Sve funkcije su čiste; svaki rezultat nosi `stamp: EngineStamp` i, gde menja dozu, `modifications: List<Modification>` (§4.7).

```kotlin
// v2 (PRD F21.3)
fun buildMacrocycle(input: MacrocycleInput, config: RuleConfig, on: LocalDate): MacrocyclePlan
fun recommendNextCycle(input: NextCycleInput, config: RuleConfig, on: LocalDate): CycleRecommendation
fun resolveTests(input: TestResolutionInput, config: RuleConfig, on: LocalDate): TestResolution
fun buildWeek(input: WeekInput, config: RuleConfig, on: LocalDate): WeekPlan
fun evaluateReadiness(input: ReadinessInput, config: RuleConfig, on: LocalDate): ReadinessOutcome
fun evaluateInjury(input: InjuryInput, config: RuleConfig, on: LocalDate): InjuryOutcome
fun applySpecialization(draft: WeekDraft, input: SpecializationInput, config: RuleConfig): SpecializationOutcome
fun evaluateRetestReadiness(input: RetestInput, config: RuleConfig, on: LocalDate): RetestOutcome
fun validatePlan(draft: PlanDraft, constraints: SafetyConstraints, config: RuleConfig): ValidationOutcome
// legacy (TS 1.1.0, golden i paritet)
fun generateCycle(input: CycleInput): GeneratedPlan
fun recomputeFrom(input: CycleInput, fromDate: LocalDate, history: List<PhaseHistoryEntry>): GeneratedPlan
fun generateTestWeek(input: TestWeekInput): TestWeekPlan
// pomoćno (čisto)
fun proposePhase(painLogs: List<PainLogEntry>, history: List<PhaseHistoryEntry>, on: LocalDate): List<PhaseProposal>
fun transition(machine: Machine, state: State, event: Event, guards: GuardContext): TransitionResult   // §5.3
fun resolveNextAction(snapshot: TodaySnapshot, on: LocalDate): NextAction                              // §5.6
```

| Funkcija | Odgovornost (PRD) | Ključni izlaz |
|---|---|---|
| `buildMacrocycle` | F13.2–F14.2: prioriteti (largest-remainder, stabilan tie-break), simulacija trajanja, okvirni ciklusi `provisional` | Faze sa datumima, predlog prvog ciklusa, upozorenje o horizontu (AT02, AT27) |
| `recommendNextCycle` | F14.3: filter, deficit `priority × (realized + prospective)`, rang, tie-break | Jedna preporuka + obrazloženje (kodovi) + dozvoljene alternative |
| `resolveTests` | F19: potrebni testovi, observed/estimated/training max, kompatibilnost, `deferred` | Lista testova, `TrainingMaxRevision` predlozi |
| `buildWeek` | F15 + pipeline koraci 3–11 za jedan mikrociklus | `WeekPlan` (baseline doza po danu) |
| `evaluateReadiness` | F16: zeleno/žuto/crveno, dnevne redukcije, trend (2 od 3) | Status, `adjusted` dan (već validiran), predlog reaktivnog deloada |
| `evaluateInjury` | F17: aktivacija/pooštravanje odmah, L/P kriterijumi, hard stop | `SafetyConstraints`, predlog faze, `assessment_required` |
| `applySpecialization` | F20: rebalans incline/decline, lateral raise, double progression, budžet | Izmenjen draft + izostavljanja sa razlogom |
| `evaluateRetestReadiness` | F18.2: standardni/submaksimalni/delimičan test/odlaganje/bridge | Odluka + uslovi koji fale |
| `validatePlan` | F21.1 finalni validator | Ispravljen plan ili `skip / rest / assessment_required` po stavci |

### 4.5 Pipeline (PRD F21.1)

| # | Korak | Funkcija / modul | Izmene koje beleži |
|---|---|---|---|
| 1 | Periodization Planner: cilj, šablon, razvojna faza, raspored | `periodization/` (`buildMacrocycle`, `recommendNextCycle`) | — (odluka nivoa ciklusa) |
| 2 | Test & TrainingMax Resolver | `trainingmax/` (`resolveTests`) | `TM_*` |
| 3 | Legacy Template Engine (izvorni koeficijenti, `ceil`) | `legacy/`, `templates/`, `blocks/` | — (baseline) |
| 4 | Slot Mapper (F3.4 + uloge dana F15.1) | `schedule/`, `week/` | `SLOT_*` |
| 5 | Injury constraints + selekcija/alternativa | `injury/` (`evaluateInjury`) + `elbow/` | `INJURY_*` |
| 6 | Specialization / maintenance | `specialization/` | `SPEC_*` |
| 7 | Planned / reactive deload / taper | `recovery/` | `DELOAD_*`, `TAPER` |
| 8 | Readiness + budžet + nedeljni limiti progresije | `readiness/`, `week/Budget.kt` | `READINESS_*`, `BUDGET_*`, `PROGRESSION_*` |
| 9 | Final safety validator (sve stavke: accessories, active rest, ABS/HIIT, superset) | `validation/` (`validatePlan`) | `VALIDATOR_*` |
| 10 | Zaokruživanje + ponovna provera plafona i strukture bloka | `validation/Rounding.kt` | `ROUNDING_*` |
| 11 | Snapshot + razlog/poreklo svake izmene | `provenance/` | — |

- Koraci 1–2 rade se na nivou makrociklusa/ciklusa (retko); 3–7 i 9–11 u `buildWeek`; 8 i 9–11 ponovo u `evaluateReadiness` za dan (session snapshot). Validator se uvek poziva poslednji, i posle svake dnevne korekcije.
- **Najstroži plafon po dimenziji** (ponavljanja, serije, procenat, pauza, gustina): plafoni iz više izvora se ne množe, uzima se minimum; nezavisne redukcije (npr. deload volumena i readiness serija) kombinuju se samo kad pravilo to eksplicitno dozvoljava (`RuleConfig.combinable`). Ponavljanja, relativni napor (RIR) i pauza su odvojene dimenzije.
- **Golden šabloni se izvode bez overlay-a** (koraci 4–10 isključeni osim legacy lakat režima), safety/periodization testovi zasebno (PRD §22).
- Faze L/P budućih nedelja se i dalje **projektuju** (2 ned. po fazi, bez skokova); stvarne promene dolaze kroz potvrđene odluke, a pooštravanje odmah (F17).
- `recomputeFrom` (legacy) i v2 revizija: izlaz samo za dane `>= fromDate`, indeks nedelje šablona se nastavlja; započete/čekirane stavke se ne menjaju (§5.4).
- **Lakat predlog** (`proposePhase`, Sistem 13.4) ostaje: prozor od poslednje potvrđene promene, ≥ 14 dana i ≥ 3 treninga, gori lakat i gora strana odlučuju. U v2 je jedan od ulaza `evaluateInjury` (uz funkcionalnost, ROM, sutradan reakciju i kompletnost podataka; jedan bol ≤ 3 nije dovoljan, AT12).

### 4.6 Zaokruživanje
| Kontekst | Pravilo |
|---|---|
| Legacy šablon (korak 3), golden, paritet | `ceil` (`ceilSafe(normalize(p × max))`), silazne odozdo, piramide/lestvice po vrhu ili zbiru, kao TS 1.1.0 (PRD D4) |
| Baza u adaptivnom planu | `training_max[baza]` umesto nepromenljivog MAX-a (F19.2); procenat se ne prikazuje kao "% stvarnog maksimuma" kad je baza TM |
| Smanjenja (deload, readiness, injury, budžet) | `floor` na celobrojnu dozu; modifikator nikad ne povećava dozu (osim koraka progresije u okviru limita) |
| Plafon | konačno `reps ≤ floor(cap × base)` po seriji (i `capReps` za silazne/TH-BH); isto za serije, trajanje i gustinu |
| Struktura posle zaokruživanja | Piramida/lestvica se **ponovo gradi od vrha** (ne zaokružuje se član po član), silazne ostaju nerastuće, EMOM interval ≥ 60s u L0–L2, kompleks se preračunava ceo |
| Nula | Doza 0 → stavka se izostavlja (`ZERO_DOSE_OMITTED`) ili se nudi odobrena varijanta; ne forsira se minimum 2 serije/ponavljanja (F19.2). Legacy `max(2, round(s × V))` važi samo za legacy projekciju; validator ima prednost |
| Fiksna tačka | Validator + zaokruživanje se ponavljaju dok nema promena, najviše 3 prolaza; ako ne konvergira, blok dobija `assessment_required` i izostavlja se (`VALIDATOR_NO_SAFE_SOLUTION`) |

### 4.7 Poreklo izmena i reason kodovi
```kotlin
@Serializable data class Modification(
  val seq: Int,                    // redosled u pipeline-u (deterministički)
  val stage: PipelineStage,        // korak iz §4.5
  val reason: ReasonCode,
  val source: RuleRef,             // ruleConfigId + ključ pravila, npr. "injury.L0.pullCap"
  val target: ItemRef,             // datum, blok, stavka (ili ceo dan/nedelja)
  val before: Dose?, val after: Dose?,
  val scope: Scope,                // SESSION, WEEK, CYCLE, MACROCYCLE
  val requiresConfirmation: Boolean,
  val args: Map<String, String> = emptyMap(),  // za tekst u UI-ju
)
```

| Grupa | Primeri kodova |
|---|---|
| `SLOT_*` | `SLOT_PRE_HEAVY_CAP`, `SLOT_DEHEAVY`, `SLOT_OMITTED`, `SLOT_EMOM_ONLY` |
| `INJURY_*` | `INJURY_PHASE_CAP`, `INJURY_FORBIDDEN_FAMILY`, `INJURY_SUBSTITUTION`, `INJURY_HOLD_BH_TO_TH`, `INJURY_PENALTY_REMOVED`, `INJURY_HARD_STOP`, `INJURY_TOLERATED_REFERENCE` |
| `TM_*` | `TM_FROM_OBSERVED`, `TM_CONSERVATIVE_FACTOR`, `TM_DERIVED`, `TM_DEFERRED` |
| `SPEC_*` | `SPEC_INCLINE_REDUCED`, `SPEC_DECLINE_ADDED`, `SPEC_LATERAL_RAISE`, `SPEC_NO_EQUIPMENT`, `SPEC_NO_BUDGET`, `SPEC_REHAB_PROTECTED` |
| `DELOAD_*`, `TAPER` | `DELOAD_PLANNED`, `DELOAD_REACTIVE`, `DELOAD_INJURY`, `DELOAD_MERGED`, `TAPER` |
| `READINESS_*` | `READINESS_YELLOW_HOLD`, `READINESS_YELLOW_REDUCE`, `READINESS_RED_STOP`, `READINESS_MISSING_NO_INCREASE` |
| `BUDGET_*`, `PROGRESSION_*` | `BUDGET_FAMILY_LIMIT`, `BUDGET_ACCESSORY_DROPPED`, `PROGRESSION_ONE_DIMENSION`, `PROGRESSION_WEEKLY_CAP` |
| `VALIDATOR_*`, `ROUNDING_*` | `VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK` (AT28), `VALIDATOR_CAP_EXCEEDED`, `VALIDATOR_NO_SAFE_SOLUTION`, `ROUNDING_CAP_RECHECK`, `ZERO_DOSE_OMITTED` |

Engine vraća kodove i argumente, ne rečenice; `:app` `format/ReasonText.kt` pravi srpski tekst (npr. "Danas 2 serije manje zbog umora"). Lista kodova je zatvoren `enum` (isti kod kao TEXT u bazi, DB.md).

### 4.8 Verzionisana konfiguracija pravila
- `RuleConfig` je nepromenljiva `data class` sa svim inicijalnim heuristikama PRD v2: pragovi readiness-a (san < 6h, energija ≤ 2, umor/stres ≥ 4, redukcija 15–25%), trend (2 od 3, pad performansi 10%), TM revizija (+5% ili +1), planirani deload (30–50%), incline rebalans (30–50%), decline (1–2 serije, 8–15, 2–4 RIR), lateral raise (1–2 × 12–20, 3–4 RIR, 60–90s), rast u lakat režimu ≤ 15%, minimum faze 2 ned., lakat deload posle 3 razvojne nedelje, `combinable` parovi.
- Registar `RuleConfigs.byId` (npr. `rules-2026.11-v1`); vrednosti se nikad ne menjaju na mestu: nova vrednost = novi id. Snapshot čuva `ruleConfigId` i `ruleConfigHash` (SHA-256 JCS-a konfiguracije).
- Korisnička podešavanja pragova (PRD F22 Podešavanja) su `RuleOverrides`: zatvorena lista ključeva sa opsegom `[min, max]` iz konfiguracije; spajaju se deterministički i ulaze u heš. Hard stop pravila (F17 simptomi) nemaju override (AT11).

### 4.9 Determinizam, heš i verzija
- **Kanonski JSON = RFC 8785 (JCS):** ključevi sortirani po UTF-16, bez razmaka, brojevi po ECMAScript `Number::toString` (najkraći round-trip; `-0 → 0`, ne-konačni bacaju grešku), stringovi sa JSON escape-om. TS `canonicalJson` (D15) daje isti rezultat za vrednosti koje engine koristi, pa se legacy heš poklapa (test vektori u §10.3). Kotlin implementacija radi nad `JsonElement`; broj se formatira preko `BigDecimal` traženjem najkraće preciznosti 1–17 koja se vraća na isti `Double`, ne preko `Double.toString` (ART i JVM se razlikuju u starijim verzijama).
- **SHA-256:** `java.security.MessageDigest` (deterministički, bez I/O-a).
- **`inputsHash`:** legacy = `sha256(JCS(CycleInput))` (kao TS); v2 = `sha256(JCS({ input, ruleConfigId, overrides, on }))`.
- **`EngineStamp`** = `{ engineVersion, legacyRulesVersion, ruleConfigId, ruleConfigHash, evaluationDate, inputsHash }`, upisuje se uz svaki snapshot i reviziju (DB.md).
- **Verzije:** `ENGINE_VERSION = "2.0.0"` (Kotlin, semver; minor za nova pravila, major za promenu izlaza postojećih ulaza), `LEGACY_RULES_VERSION = "1.1.0"` (TS verzija čiji izlaz legacy generator reprodukuje). Paritet poredi izlaz osim polja `engineVersion`.
- Isti ulaz + konfiguracija + datum → isti rezultat i isti redosled `Modification` (AT26). Kolekcije u izlazu su liste u definisanom redosledu, nikad `Set`/`HashMap` iteracija.

---

## 5. App sloj (`:app`, `:data`)

### 5.1 Arhitektura (UDF / MVVM)
```
Compose ekran ──event──▶ ViewModel ──▶ UseCase ──▶ Engine (čist, Dispatchers.Default)
     ▲                        │                └──▶ Repository (:data) ──▶ Room (SQLCipher)
     └──── StateFlow<UiState> ◀┘◀───────────── Flow iz DAO-a
```
- **Ekran** je bez stanja osim UI detalja (otvoren sheet, fokus); čita `UiState` preko `collectAsStateWithLifecycle()`.
- **ViewModel** drži `StateFlow<UiState>` (`stateIn(viewModelScope, WhileSubscribed(5_000))`), pretvara korisničke događaje u pozive use case-ova i generiše **idempotency key** za svaku nameru (§5.3).
- **Use case** (`domain/`, npr. `StartCycleUseCase`, `LockTestResultsUseCase`, `CompleteSetUseCase`, `SubmitCheckInUseCase`, `ReportProblemUseCase`, `ConfirmRevisionUseCase`, `ConfirmPhaseUseCase`, `ExportBackupUseCase`, `RestoreBackupUseCase`) orkestrira: čita stanje → poziva engine → upisuje kroz repozitorijum u jednoj transakciji.
- **Repository** (`:data/repo`) izlaže `Flow` i suspend metode; mapperi (`:data/mapper`) prevode Room entitete ↔ engine modele. Engine modeli nisu Room entiteti.
- **Sat i zona:** `AppClock` (`now(): Instant`, `today(): LocalDate`, `zone(): ZoneId`) se injektuje; testovi koriste lažni sat. Zona je **zona telefona** (`ZoneId.systemDefault()`), podrazumevano `Europe/Belgrade` (ako sistem vrati nevažeću zonu ili `UTC` bez podešavanja, koristi se `Europe/Belgrade`; PRD §7). Kalendarski dan treninga se računa u toj zoni; trenuci se čuvaju kao UTC `Instant` (DB.md). Promena zone (`TIMEZONE_CHANGED`) ne pomera već planirane datume, samo podsetnike. Engine dobija samo `LocalDate`.

### 5.2 DI: ručni
- `AppContainer` (u `TreningApp`, živi koliko i proces): `AppClock`, DataStore, `KeyManager`, `SessionManager`, notifikacije, `AlarmScheduler`, `WorkManager`, `TimerController`.
- `SessionContainer` se pravi **posle otključavanja** (otvorena baza, DAO-i, repozitorijumi, use case-ovi) i uništava pri zaključavanju. ViewModel-i ga dobijaju kroz `viewModelFactory { initializer { … } }`; WorkManager kroz sopstveni `WorkerFactory` (`Configuration.Provider`).
- **Zašto ne Hilt:** baza postoji samo dok je app otključana, što je dinamički opseg koji Hilt komponentama ne odgovara bez custom komponenti; za jednog developera i četiri modula ručni kontejner je kraći, bez KSP vremena i magije. Može se uvesti kasnije bez promene engine-a.

### 5.3 State machine-i, guard-i, idempotentnost, audit (PRD F21.2)
```
macrocycle: draft → active → review → completed | archived
cycle:      proposed → testing → training → deload → retesting → completed
                         ↘ bridge | paused | assessment_required ↗   (čuva indeks šablona)
                         (tačan skup kodova, uklj. calibrating/taper/aborted/discarded: DB.md §2)
session:    planned → ready | adjusted → in_progress → completed | partial | skipped
```
(`testing` uključuje kalibraciju, `deload` uključuje taper. Tačni kodovi stanja su u DB.md.)

- Tabele prelaza i guard-i su u `:engine` `state/` (čisto, testabilno, property testovi): `transition(machine, state, event, guards)` vraća `Allowed(to, effects)` ili `Rejected(reasonCode)`. Primeri guard-a: ciklus ne ide u `training` bez potrebnih baza, osim eksplicitno dozvoljene baze ili `bridge`; makrociklus ne ide u `completed` dok postoji ciklus u toku; retest samo uz `evaluateRetestReadiness` ≠ odlaganje.
- Izvršava ih `:data` `tx/TransitionRunner` u **jednoj Room transakciji** (`withTransaction`):
  1. ako `state_transition.idempotency_key` već postoji → vrati sačuvan rezultat (dupli tap, ponovljen poziv posle ubijenog procesa),
  2. učitaj entitet sa `version`,
  3. engine guard,
  4. `UPDATE … SET state = ?, version = version + 1 WHERE id = ? AND version = ?`; 0 redova → `StaleStateException` (UI ponovo čita stanje i prikazuje "Stanje se promenilo"),
  5. efekti (npr. nova revizija plana) u istoj transakciji,
  6. upis u `state_transition` (entitet, od → do, događaj, `idempotency_key` unique, reason kodovi, `EngineStamp`, vreme).
- **Idempotency key** = UUID v4 koji ViewModel pravi kad se prikaže akcija (ne pri tapu), pa dva tapa nose isti ključ. Upisuje ga samo app sloj (engine ne generiše slučajnost).
- **Optimistic concurrency** (`version` kolona) postoji na agregatima koje mogu da menjaju dva izvora (UI, tajmer servis preko akcije iz notifikacije, worker): makrociklus, ciklus, revizija plana, profil, stanje povrede.
- Ostali događaji (izvoz, restore, brisanje podataka, promena backup lozinke, invalidacija ključa) idu u `audit_log` (DB.md), bez zdravstvenih vrednosti u `metadata`.

### 5.4 Nivoi plana i revizije
- Tri nivoa (F21.2): **baseline** (prva verzija plana ciklusa), **odobrene revizije** budućih dana (nova verzija plana, stari dani `superseded`), **izvršenje** (`set_log`, RIR, bol, preskakanje sa razlogom). Dnevne korekcije prave **session snapshot** (`adjusted` doza + `Modification` lista), veće korekcije reviziju ciklusa/makrociklusa.
- `ConfirmRevisionUseCase`: jedna transakcija = nova verzija + supersede dana `>= fromDate` + upis novih dana + izmene sa poreklom + tranzicija stanja + audit. Ili sve, ili ništa.
- Započete/čekirane stavke se ne prepisuju. Sigurnosni stop (`ReportProblemUseCase`, AT04/AT11) odmah označava preostale serije pogođenih pokreta kao **prekinute** (ne briše ih), pa tek zatim pokreće preračun budućih dana. Ovo je "lokalni safety subset" iz PRD §22: radi bez ikakvog preračuna celog ciklusa.
- Prikaz u Napretku razlikuje `baseline planned`, `adjusted planned` i `actual` (AT22).

### 5.5 Navigacija
- Jedna `MainActivity` (`FragmentActivity`, zbog `BiometricPrompt`), `NavHost` sa type-safe rutama. Lock ekran je **iznad** NavHost-a (gate u Activity-ju), ne ruta.
- Donja traka (uvek sa tekstom): **Danas**, **Plan**, **Napredak**, **Podešavanja** (PRD F22).

| Ruta | Sadržaj |
|---|---|
| `Danas` | Jedna dominantna akcija (§5.6), cilj ciklusa, faza, izmene dana |
| `Plan` → `PlanCycle(id)` → `PlanWeek(cycleId, index)` → `PlanDay(date)` | Makrociklus (vremenska linija) → ciklus → nedelja → dan; formula na zahtev |
| `Napredak` | Testovi po protokolu, TM odvojeno, bol/tolerisano, volumen po porodici, accessories |
| `Podesavanja` → `Backup`, `Restore`, `Bezbednost`, `Raspored`, `Oprema`, `Prioriteti`, `MisicneGrupe`, `Podsetnici`, `OAplikaciji` | F22 + D74/D75 |
| `Wizard(step)` (ugnežden graf, bez donje trake) | Onboarding/makrociklus (F13), autosave |
| `CheckIn`, `PostWorkout(dayDate)` (bottom sheet) | F16.1 |
| `Trening(dayDate)` | Izvršenje, tajmeri, "ne mogu / preskoči / prijavi bol" |
| `TestDan(date)` | Vođeni test (F2, F19) |
| `Lakat` / `PrijaviProblem` | Stanje L/P, bol log, hard stop (uvek dostupan iz Treninga i Danas) |
| `Evaluacija(cycleId)` | F22 evaluacija + jedna preporuka |
| `KljucNevazi` | Oporavak posle invalidacije ključa (§6.4) |

Wizard: indikator "Korak 3 od 7", nazad/nastavi, svaki korak se odmah upisuje u `wizard_draft` (šifrovana baza), pa nastavak posle zaključavanja/ubijanja procesa ne gubi podatke (F13.1, AT01). Napredna podešavanja su sekundarna.

### 5.6 "Danas": resolver sledeće akcije
`resolveNextAction(snapshot, on)` je čista funkcija u `:engine` `today/`; `TodaySnapshot` pravi `:data` jednim read upitom/transakcijom. Prvo pravilo koje važi pobeđuje:

| # | Uslov | Akcija |
|---|---|---|
| 1 | Aktivan hard stop / `assessment_required` | "Potrebna procena" + uputstvo (bez override-a) |
| 2 | Nema profila ili je wizard nedovršen | "Nastavi podešavanje" (korak iz `wizard_draft`) |
| 3 | Predlog koji čeka potvrdu (revizija, L/P faza, reaktivni deload, TM revizija) | "Potvrdi promenu" (jedna potvrda + obrazloženje) |
| 4 | Lakat režim, juče trening, nema jutarnjeg bola | "Jutarnji unos bola" (AT12) |
| 5 | Danas je test/kalibracija | "Test" (sa `resolveTests` listom) |
| 6 | Dan treninga bez check-in-a | "Kratka provera spremnosti" |
| 7 | Dan treninga, check-in urađen | "Počni trening" / "Nastavi trening" |
| 8 | Trening završen bez post-workout unosa | "Kratak unos posle treninga" |
| 9 | Kraj ciklusa: retest spremnost ili evaluacija | "Retest" / "Evaluacija" |
| 10 | Dan odmora | "Odmor" + sledeći trening |

Nezavisno od glavne akcije, iznad nje se prikazuju baneri: neuspeo backup ili backup stariji od 14 dana (§7.5), lakat upozorenja, izmena dana. Baner nikad ne blokira trening.

---

## 6. Bezbednost i privatnost

### 6.1 Model pretnji
Jedan korisnik, jedan telefon. Štiti se od: krađe/gubitka telefona, izvlačenja fajlova (adb backup, root, forenzika), curenja kroz recents/screenshot/notifikacije/logove, gubitka podataka (kvar, reset). Nema mreže, pa nema udaljenog napadača. Nema više naloga, lockout-a ni rate limita (D74).

### 6.2 Tok zaključavanja
1. **Prvi start:** ako `KeyguardManager.isDeviceSecure == false`, app traži da se postavi zaključavanje ekrana i ne pravi ključ. Inače nudi dva puta: **"Počni od nule"** (generiše ključ baze, `BiometricPrompt` (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL`) sa `CryptoObject` (šifrovanje), umotava ključ i otvara praznu bazu) ili **"Imam backup"** (isto pravljenje ključa, zatim restore §7.6 pre onboarding-a; PRD F12.7).
2. **Otključavanje:** `BiometricPrompt` + `CryptoObject` (dešifrovanje) → ključ → otvaranje SQLCipher baze → `SessionContainer`.
3. **Auto-lock:** `onStop` poslednje aktivnosti pamti `SystemClock.elapsedRealtime()`, a `onStart` prve aktivnosti zaključava posle više od podešenog vremena (odmah, 1, 5 ili 15 min, podrazumevano 5 min). Rotacija ekrana čuva sesiju. Zaključavanje = zatvaranje baze, uništavanje `SessionContainer`-a i ViewModel stanja, prikaz lock ekrana. **Izuzetak:** dok radi tajmer servis aktivnog treninga (§8), zaključavanje se odlaže do kraja sesije, najviše 3 h (telefon ima svoj zaključan ekran, a servis mora da upisuje serije iz notifikacije).
4. Ručno "Zaključaj" u Podešavanjima.

### 6.3 Ključ baze (životni ciklus)
| Korak | Detalj |
|---|---|
| Generisanje | `SecureRandom` 32 B (`dbKey`) |
| Keystore ključ | Alias `trening.db.kek.v1`, AES-256-GCM, `setUserAuthenticationRequired(true)`, `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL)` (svaka upotreba traži potvrdu), `setUnlockedDeviceRequired(true)`, `setInvalidatedByBiometricEnrollment(false)`, StrongBox ako postoji (fallback na TEE) |
| Umotavanje | `AES/GCM/NoPadding` kroz `CryptoObject`; `{iv, ciphertext}` u `noBackupFilesDir/keys/db_key.bin` |
| Otvaranje baze | SQLCipher sa **raw ključem** (`x'<64 hex>'`), bez PBKDF2 (ključ je već nasumičan); `SupportOpenHelperFactory` u Room-u. Kopija ključa u memoriji se briše (`fill(0)`) odmah posle otvaranja |
| Escrow | Kad se postavi backup lozinka: `db_key_escrow.bin = AES-GCM(Argon2id(lozinka, so), dbKey)` u `noBackupFilesDir/keys/` (§6.4) |
| Promena ključa | `PRAGMA rekey` (npr. posle restore-a) + novo umotavanje |

`setInvalidatedByBiometricEnrollment(false)` je obavezan (PRD §9): dodavanje novog otiska ili lica **ne poništava** ključ. Pošto je PIN/lozinka telefona ionako dozvoljena, invalidacija pri upisu biometrije ne bi dodala zaštitu, a rizikovala bi gubitak pristupa. Ključ i dalje nestaje ako se ukloni zaključavanje ekrana ili resetuje telefon (§6.4). Instrumented test proverava da je zastavica postavljena (`KeyInfo`).

### 6.4 Invalidacija ključa i oporavak
- Baza ne može da se otvori (`KeyPermanentlyInvalidatedException`, npr. uklonjeno zaključavanje ekrana; nedostaje ili je oštećen `db_key.bin`; SQLCipher odbija ključ; fajl baze oštećen) → app ne pada (PRD AT32), nego otvara ekran `KljucNevazi` sa opcijama: (a) **otključaj backup lozinkom** (escrow → `dbKey` → novi Keystore ključ, bez gubitka podataka; samo ako je problem u Keystore ključu, a escrow postoji), (b) **vrati iz backupa** (§7.6, PRD F12.7), (c) **počni od nule** (brisanje uz potvrdu kucanjem "OBRIŠI"). Postojeći fajl baze se ne briše dok korisnik ne izabere (c) ili dok restore ne uspe.
- Fabrički reset / novi telefon: lokalni podaci i Keystore nestaju; posle instalacije APK-a ide restore sa Drive-a uz backup lozinku. Zato podešavanje backupa (lozinka + odredište) je korak u onboarding-u, uz objašnjenje da bez lozinke nema oporavka.

### 6.5 Platforma i manifest
- `android:allowBackup="false"`, `android:fullBackupContent="false"`, `android:dataExtractionRules` isključuje sve (cloud i device-to-device). Backup ide samo kroz §7.
- **Bez mreže:** nema `INTERNET` dozvole; `<uses-permission android:name="android.permission.INTERNET" tools:node="remove"/>` štiti od biblioteka koje je dodaju; `:app:checkNoInternet` ruši build ako se pojavi.
- `FLAG_SECURE` na **celom prozoru** (svi ekrani sadrže zdravstvene podatke ili vode ka njima) + `setRecentsScreenshotEnabled(false)`. Debug build ga može isključiti (`BuildConfig.SECURE_SCREENS`) radi screenshot-a u razvoju.
- Samo `MainActivity` je `exported` (launcher). Receiveri (podsetnici, boot) i servis su `exported="false"`; `PendingIntent`-i su `FLAG_IMMUTABLE` i eksplicitni.
- Nema WebView-a, clipboard-a za zdravstvene podatke, deep link-ova.

### 6.6 Logovi i notifikacije
- Zdravstveni podaci (bol, simptomi, san, Hashimoto, RIR, beleške) se **nikad** ne loguju. Logovanje ide kroz `Logx` omotač; u release-u R8 uklanja `Log.v/d/i` (`-assumenosideeffects`), ostaju samo kodovi grešaka bez sadržaja.
- Notifikacije: `VISIBILITY_PRIVATE` sa javnom verzijom bez detalja ("Trening u toku", "Podsetnik"); tekst ne otkriva bol ni dijagnozu.

### 6.7 Izvoz i brisanje
- **Šifrovani backup** (§7) je podrazumevani izvoz. **Čitljiv JSON** (PRD F10/F22) postoji uz upozorenje i potvrdu, upisuje se samo kroz SAF (`ACTION_CREATE_DOCUMENT`).
- **Brisanje svih podataka:** potvrda kucanjem "OBRIŠI"; briše bazu, ključeve, escrow, DataStore, otkazuje workere i alarme. Fajlovi backupa na Drive-u ostaju (korisnik ih briše tamo); app to kaže u dijalogu.
- Bez eksternog AI servisa i bez slanja podataka bilo kome (PRD F22.1).

---

## 7. Backup i restore

### 7.1 Format fajla (`.tgbak`)
```
"TGBK" (4 B) | format: u8 = 1 | headerLen: u16 BE | header (UTF-8 JSON) | ciphertext | GCM tag (16 B)
```
- **Header** (nešifrovan, ali autentifikovan kao AAD): `{ "format": 1, "createdAt": "…Z", "appVersion": "0.1.0", "schemaVersion": 3, "engineVersion": "2.0.0", "kdf": { "alg": "argon2id", "m": 65536, "t": 3, "p": 1, "salt": "<b64 16 B>" }, "cipher": { "alg": "AES-256-GCM", "nonce": "<b64 12 B>" } }`. Ne sadrži zdravstvene podatke.
- **Plaintext:** gzip JSON-a `{ "schemaVersion": 3, "exportedAt": "…", "tables": { "<tabela>": [ {…red…} ] } }` (sve tabele osim `room_master_table` i SQLite internih; JSON kolone ostaju stringovi).
- Ime fajla: uvek novo, sa datumom i vremenom: `trening-backup-YYYYMMDD-HHmm.tgbak` (lokalno vreme telefona). Ako ime već postoji, dodaje se `-2`, `-3`… Postojeći fajl se nikad ne prepisuje (PRD F12.4).
- Format verzija: app čita `format ≤ 1` i `schemaVersion ≤` tekuće; noviji fajl se odbija porukom "Backup je napravila novija verzija aplikacije, ažuriraj aplikaciju" (PRD F12.7).

### 7.2 Kriptografija
- Ključ = **Argon2id**(lozinka NFC/UTF-8, so 16 B, m = 64 MiB, t = 3, p = 1) → 32 B; **AES-256-GCM**, nasumičan nonce 12 B po fajlu, header kao AAD. Parametri su u header-u, pa se mogu pojačati bez preloma starih fajlova.
- Biblioteka: **Bouncy Castle** `Argon2BytesGenerator` (čist Java): isti kod radi u JVM testovima i omogućava malu desktop alatku za dešifrovanje backupa bez telefona; brzina (~1–2 s na telefonu za nedeljni backup) je prihvatljiva. Argon2kt (JNI) je brži, ali vezan za Android i ne testira se na JVM-u.
- **Backup lozinka** (PRD F12.6): najmanje 12 znakova (preporuka: fraza od 4+ reči), unosi se **dvaput**, uz upozorenje da se **ne može povratiti** (preporuka: menadžer lozinki). App je nigde ne šalje i ne prikazuje. Za automatski izvoz se čuva umotana Keystore ključem `trening.backup.kek.v1` (AES-GCM, `setUnlockedDeviceRequired(true)`, `setInvalidatedByBiometricEnrollment(false)`) u `noBackupFilesDir/keys/backup_pw.bin`. Promena lozinke: novi escrow, sledeći fajlovi sa novom lozinkom; stari fajlovi ostaju šifrovani starom (app to kaže).
- Escrow (§6.3) ne krši "nema oporavka": lozinka se ne može povratiti, ona samo otvara lokalni ključ baze.

### 7.3 Odredište (SAF, Google Drive)
| Režim | Kako | Kada |
|---|---|---|
| **Folder** (podrazumevano, jedini potpuno automatski) | `ACTION_OPEN_DOCUMENT_TREE` + `takePersistableUriPermission(READ or WRITE)`; svaki backup je **novi datirani fajl** (`DocumentsContract.createDocument`) | Provajder podržava izbor foldera (lokalni folder, većina cloud provajdera; Google Drive se proverava na telefonu) |
| **Fajl po fajl** (rezerva) | Kad je backup dospeo: kartica na "Danas" i notifikacija "Sačuvaj nedeljni backup"; jedan tap otvara `ACTION_CREATE_DOCUMENT` sa predloženim datiranim imenom i `EXTRA_INITIAL_URI` = poslednja lokacija | Provajder ne nudi izbor foldera (Google Drive u nekim verzijama) |
| **Ručni** | "Napravi backup sada": u folder režimu odmah u folder, inače `ACTION_CREATE_DOCUMENT` | Uvek |

- App **nikad ne briše** stare backup fajlove (ni na Drive-u ni lokalno); čišćenje je na korisniku (PRD F12.4). Postojeći fajl se ne prepisuje.
- Posle upisa app ponovo čita fajl i proverava header i GCM tag (verifikacija); tek tada je backup "uspešan".
- Upload na Drive radi Drive provajder; app nema mrežnu logiku (D75). Koji režim Drive na ovom telefonu podržava proverava se u A0/A2 i upisuje u DECISIONS. Ako Drive ne podržava folder, a korisnik hoće potpuno automatski backup, bira folder drugog provajdera; F12.4 ("automatski") važi potpuno samo u folder režimu.
- Opozvana dozvola ili nedostupan folder (`SecurityException`, `FileNotFoundException`) → status "neuspeh" sa razlogom i ponuda da se folder ponovo izabere.

### 7.4 Ključ baze i pozadinski backup
**Konflikt:** ključ baze se otvara samo posle biometrijske potvrde (D73, §6.3), a nedeljni backup (D75) treba da radi u pozadini. Backup ne može da pročita šifrovanu bazu bez otvorenog ključa.

**Odluka: backup radi samo nad otvorenom sesijom; dospeo backup se izvršava odmah posle sledećeg otključavanja** (PRD F12.4). Keystore ključ baze ostaje vezan za potvrdu pri svakoj upotrebi.
- "U pozadini kad je moguće" znači kad je sesija otvorena, a app nije na ekranu: u okviru auto-lock vremena posle izlaska iz app-a i dok traje trening sa tajmer servisom (zaključavanje odloženo, §6.2). Tada worker radi izvoz u pozadini bez ikakve interakcije.
- Kad je sesija zatvorena, worker upisuje `backupDue = true` (DataStore) i završava se uspešno. Pri **svakom otključavanju** `BackupScheduler.onUnlocked()` proverava `backupDue` ili da je od poslednjeg uspešnog backupa prošlo ≥ 7 dana i odmah pokreće `OneTimeWorkRequest` (`setExpedited`, fallback na običan). Korisnik ništa ne radi; export ide u pozadini dok koristi app.
- Izvoz drži referencu na sesiju (`SessionManager.acquire()`), čita sve tabele u **jednoj read transakciji** (konzistentan snapshot) i ne drži ključ duže od sesije: zaključavanje sačeka kraj izvoza najviše 60 s, pa ga prekine (fajl se ne smatra uspešnim, ponavlja se pri sledećem otključavanju).
- **Odbijena alternativa:** Keystore ključ bez zahteva za potvrdom (samo `setUnlockedDeviceRequired(true)`) i biometrija samo kao UI kapija. To bi omogućilo backup i kad app nije otvorena, ali bi ključ baze mogao da otvori bilo koji kod pod UID-om aplikacije dok je telefon otključan, bez korisnika. To slabi D73 za zdravstvene podatke. Kašnjenje je malo: app se otvara skoro svakog trening dana, a upozorenje posle 14 dana (§7.5) hvata zanemarivanje.
- Backup lozinka (`trening.backup.kek.v1`) ne traži potvrdu po upotrebi, jer se koristi samo unutar otvorene sesije, a izvoz ne sme ponovo da traži biometriju.

### 7.5 Raspored i status (WorkManager)
- `PeriodicWorkRequest` 7 dana (flex 1 dan), unique `backup-weekly`, `KEEP`; ograničenja `setRequiresBatteryNotLow(true)`, `setRequiresStorageNotLow(true)`; bez mrežnog ograničenja. Podešavanja uključuju i isključuju automatski izvoz. Posao ostaje zbog upozorenja i retencije (D206).
- Ručno dugme "Napravi backup sada" (radi odmah, u otvorenoj sesiji).
- Status poslednjeg uspešnog backupa (vreme, ime fajla) i poslednjeg pokušaja (ishod, razlog) se čuva u DataStore-u (ne-osetljivo) i uvek je vidljiv u Podešavanjima (PRD F12.5).
- **Neuspeh** (folder nedostupan, dozvola opozvana, nema mesta, verifikacija pala) → baner na "Danas" sa razlogom i dugmetom za popravku + notifikacija kanala `reminders` (bez zdravstvenih podataka).
- **Bez uspešnog backupa duže od 14 dana** (ili backup nikad nije podešen posle onboarding-a) → upozorenje na "Danas" dok se ne napravi novi + notifikacija (PRD F12.5, AT34). Upozorenje je baner iznad glavne akcije, ne menja je (§5.6); trening radi normalno.

### 7.6 Restore
Ulazi: prvi start "Imam backup" (§6.2), ekran `KljucNevazi` kad baza ne može da se otvori (§6.4), Podešavanja → "Vrati iz backupa" (PRD F12.7).
1. `ACTION_OPEN_DOCUMENT` → čitanje header-a (magic, `format`, `schemaVersion`). Noviji `format` ili `schemaVersion` od podržanog → odbija se porukom "Ažuriraj aplikaciju"; lokalni podaci se ne diraju.
2. Lozinka → Argon2id → AES-GCM; pogrešan tag → "Pogrešna lozinka ili oštećen fajl" (bez razlikovanja). Lokalni podaci se ne menjaju.
3. Validacija JSON-a: poznate tabele, tipovi, opsezi i enum vrednosti.
4. Nova privremena SQLCipher baza (novi `dbKey`) se kreira **u šemi verzije backupa** (iz exportovanih Room šema, pakovanih kao asset); svi redovi se upisuju u **jednoj transakciji**, zatim Room primenjuje regularne migracije do tekuće verzije (iste migracije kao pri ažuriranju; stariji format se tako migrira). Zatim `PRAGMA foreign_key_check` i `integrity_check`.
5. Pregled pre potvrde: datum backupa, verzija šeme, broj ciklusa, poslednji trening. Potvrda → zatvaranje tekuće sesije, atomska zamena fajla baze (`rename`; stara se čuva kao `.pre-restore` do uspešnog otvaranja nove, pa se briše), novo umotavanje ključa, novi escrow, audit `restore`.
6. **Sve ili ništa:** dok korak 5 ne uspe, tekuća baza je netaknuta; prekid (ubijen proces, pun disk) ostavlja samo privremeni fajl, koji se briše pri sledećem startu. Efektivno je ceo restore jedna transakcija (PRD F12.7 PK). Posle restore-a "Danas" nastavlja isti korak (AT29).

### 7.7 Migracije i rollback (PRD §22)
- Room migracije su samo unapred, svaka ima test (§10.6); `fallbackToDestructiveMigration` je **zabranjen**.
- Pre pokretanja migracije posle ažuriranja app pravi kopiju šifrovanog fajla baze (`trening.db.pre-v<n>`, čuva se poslednja). Ako migracija padne, kopija se vraća i prikazuje se greška sa ponudom ručnog backupa; ispravka ide novom verzijom APK-a (rollback na stariji APK nije podržan, jer downgrade zahteva deinstalaciju koja briše podatke).
- Backup starije šeme se uvek može vratiti u noviju aplikaciju (§7.6).

---

## 8. Tajmeri i notifikacije

### 8.1 Foreground servis: tip `specialUse`
`TimerService` (`foregroundServiceType="specialUse"`, `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="workout_interval_timer"/>`), pokreće se kad korisnik započne trening (app u prvom planu, dozvoljeno na Android 14+), radi do kraja sesije ili 15 min bez aktivnog tajmera.

| Tip | Zašto ne |
|---|---|
| `shortService` | Limit ~3 min i bez ponovnog pokretanja iz pozadine; EMOM (10–20 min), beep test i trening od 60–90 min ga prelaze |
| `mediaPlayback` | Semantički pogrešan (nema medija ni media sesije), pojavljuje se u media kontrolama, buduća ograničenja |
| `health` | Na Android 14 traži i runtime dozvolu (`ACTIVITY_RECOGNITION`, `BODY_SENSORS`…), koja aplikaciji nije potrebna |
| **`specialUse`** | Bez vremenskog limita, bez dodatnih runtime dozvola; Play review opravdanje nije relevantno (D77) |

### 8.2 Računanje vremena
- Stanje se računa iz monotonog sata, ne iz brojača tikova: `endElapsed = startElapsed + durationMs + pausedMs`, `remaining = endElapsed − SystemClock.elapsedRealtime()`. Logika je port `web/src/components/timer/clock.ts` i `rest.ts` (`afterSet`: TH/BH izdržaj, penalty bez tajmera, kružni EMOM kao rotacija, D70) u `timer/logic/` sa `now` kao parametrom.
- Stanje aktivnog tajmera (vrsta, natpis, `startWall`, `startElapsed`, trajanje, pauze, interval, krugovi) se čuva u DataStore-u; posle ubijenog procesa ili reboot-a (kad se `elapsedRealtime` resetuje) vraća se preko zidnog sata (`startWall`).
- Notifikacija koristi `setUsesChronometer(true)` + `setChronometerCountDown(true)` + `setWhen(endWall)`, pa se odbrojavanje prikazuje bez ažuriranja svake sekunde. Akcije: "+15 s", "Preskoči", "Pauza" (idu u servis, ne otvaraju app).
- Pauza se startuje automatski pri čekiranju serije (PRD F6.1); izmena rezultata ne resetuje tajmer (F22).

### 8.3 Buđenje i tačnost
- `PARTIAL_WAKE_LOCK` samo dok odbrojavanje/interval traje, sa timeout-om = preostalo + 30 s; oslobađa se na kraju i pri pauzi.
- Rezervni alarm za kraj odbrojavanja: `AlarmManager.setExactAndAllowWhileIdle(ELAPSED_REALTIME_WAKEUP, …)` → servis `ACTION_FIRE(eventId)`, idempotentno po `eventId` (ako je zvuk već pušten, ignoriše se). Dozvola **`USE_EXACT_ALARM`** (API 33+, dodeljuje se automatski; tajmer je osnovna funkcija, Play politika nije relevantna). `SCHEDULE_EXACT_ALARM` se ne koristi jer na Android 14 traži ručno odobrenje.
- `FLAG_KEEP_SCREEN_ON` samo na ekranu EMOM-a i beep testa (podešavanje, podrazumevano uključeno); pauza između serija ne drži ekran.

### 8.4 Zvuk i vibracija
- **SoundPool** sa kratkim OGG fajlovima u `res/raw` (`beep_short`, `beep_long`, `beep_triple`): mala latencija, predučitani. `AudioAttributes.USAGE_ALARM` (čuje se i u nečujnom režimu zvona; podešavanje može prebaciti na `USAGE_ASSISTANCE_SONIFICATION`), audio fokus `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` (muzika se utiša, ne prekida). `ToneGenerator` samo kao rezerva ako SoundPool ne učita zvuk (lošiji kvalitet, vezan za stream).
- Signali: 3-2-1 pred kraj pauze, dugi na kraju, kratki na početku svakog EMOM minuta, beep test po protokolu.
- Vibracija: `VibratorManager.defaultVibrator.vibrate(VibrationEffect.createWaveform(…), VibrationAttributes.createForUsage(USAGE_ALARM))`, radi pri zaključanom ekranu. Zvuk i vibracija se uključuju odvojeno (podešavanja).

### 8.5 Kanali notifikacija
| Kanal | Važnost | Sadržaj |
|---|---|---|
| `timer_ongoing` | LOW (tiha, trajna) | FGS notifikacija sa hronometrom i akcijama |
| `timer_alert` | HIGH | Kraj pauze kad je ekran isključen (zvuk ide kroz SoundPool, kanal bez sopstvenog zvuka) |
| `reminders` | DEFAULT | Check-in, jutarnji bol, backup |

### 8.6 Lokalni podsetnici
- Vrste: check-in (vreme po izboru, samo dani treninga), jutarnji unos bola (lakat režim, dan posle treninga), backup koji kasni (§7.5).
- Šta treba podsetiti zavisi od baze, a baza je zaključana u pozadini: pri svakom zaključavanju/zatvaranju sesije app izračuna **plan podsetnika za narednih 7 dana** (samo vrsta + vreme, bez zdravstvenih vrednosti) u DataStore i zakaže `AlarmManager.setWindow(RTC_WAKEUP, t, 10 min)`. `ReminderReceiver` objavljuje notifikaciju sa generičkim tekstom.
- Ponovno zakazivanje na `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED`.
- `POST_NOTIFICATIONS` se traži u onboarding-u uz objašnjenje; ako je odbijeno, podsetnici se prikazuju samo u app-u (Danas).

### 8.7 Dozvole
| Dozvola | Svrha |
|---|---|
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Tajmer servis |
| `POST_NOTIFICATIONS` (runtime) | FGS notifikacija, podsetnici |
| `WAKE_LOCK` | Tačno odbrojavanje pri isključenom ekranu |
| `USE_EXACT_ALARM` | Rezervni alarm kraja pauze, podsetnici |
| `VIBRATE` | Vibracija |
| `RECEIVE_BOOT_COMPLETED` | Ponovno zakazivanje podsetnika |
| `USE_BIOMETRIC` | `BiometricPrompt` |

---

## 9. UI i design system (`:core:designsystem`)

### 9.1 Boje: shadcn tokeni (preset D02, tamna tema) → Compose
Aplikacija je uvek u tamnoj temi (kao web, D03); dynamic color isključen. Hex vrednosti su preračunate iz oklch tokena `web/src/app/globals.css` (`.dark`).

| shadcn token | Hex | M3 `ColorScheme` / prošireno |
|---|---|---|
| `background` / `foreground` | `#0A0A0A` / `#FAFAFA` | `background`, `surface` / `onBackground`, `onSurface` |
| `card` / `card-foreground` | `#171717` / `#FAFAFA` | `surfaceContainer` (+ `surfaceContainerLow`) / `onSurface` |
| `popover` | `#171717` | `surfaceContainerHigh` (sheet, dialog, meni) |
| `primary` / `primary-foreground` | `#016630` / `#F0FDF4` | `primary` / `onPrimary` (dugme, aktivna serija) |
| `sidebar-primary` (preset) | `#00C950` | `Tg.colors.primaryEmphasis`: zelena za **tekst/ikone** na tamnoj pozadini (`#016630` kao tekst nema dovoljan kontrast) |
| `secondary` / `secondary-foreground` | `#27272A` / `#FAFAFA` | `secondaryContainer` / `onSecondaryContainer` |
| `muted` / `muted-foreground` | `#262626` / `#A1A1A1` | `surfaceVariant` / `onSurfaceVariant` |
| `accent` / `accent-foreground` | `#262626` / `#FAFAFA` | `surfaceContainerHighest` (pressed/selected) |
| `destructive` | `#FF6467` | `error` (+ `onError` `#0A0A0A`) |
| `border` / `input` | `#FFFFFF` 10% / 15% alpha | `outlineVariant` / `outline` |
| `ring` | `#737373` | `Tg.colors.ring` (fokus okvir, 50% alpha) |
| amber-400 / amber-200 (web lakat oznake) | `#FFB900` / `#FEE685` | `Tg.colors.warning` / `onWarningContainer` (+ `warningContainer` 10% alpha) |
| `chart-1…5` | `#E5E5E5`… `#404040` (neutral) | `Tg.colors.chart[0..4]` |

Prošireni tokeni su u `TgColors` (`staticCompositionLocalOf`), pristup `TgTheme.colors`.

### 9.2 Oblici i razmaci
`--radius` 0.875rem = **14dp**: `extraSmall` 8dp (sm), `small` 11dp (md), `medium` 14dp (lg: kartica, dugme), `large` 20dp (xl: sheet, dialog), `extraLarge` 25dp. Razmaci po 4dp skali (`TgSpacing`: 4, 8, 12, 16, 24, 32); horizontalni gutter ekrana 16dp.

### 9.3 Tipografija
| Uloga | Font | M3 stil (primer) |
|---|---|---|
| Naslovi | Source Sans 3 (600/700) | `headlineMedium` 28sp, `titleLarge` 22sp, `titleMedium` 18sp |
| Tekst, dugmad, oznake | IBM Plex Sans (400/500/600) | `bodyLarge` 16sp, `bodyMedium` 14sp, `labelLarge` 14sp/500 |
| Brojevi (ponavljanja, tajmer, formule) | Geist Mono (400/500/600), `fontFeatureSettings = "tnum"` | `displayLarge` 64sp (tajmer), `Tg.type.dose` 20sp |

Fontovi su TTF u `res/font` (statičke težine, pune datoteke sa latin-ext), licence (OFL) u `assets/licenses/` i na ekranu "O aplikaciji". Sve veličine u `sp`.

### 9.4 Komponente (u duhu shadcn-a, prefiks `Tg`)
`TgButton` (varijante `default`, `secondary`, `outline`, `ghost`, `destructive`; visina 48dp, `lg` 56dp za glavnu akciju Danas), `TgCard` (header/content/footer), `TgBadge` (`default`, `secondary`, `outline`, `warning`, `destructive`), `TgAlert` (baneri: izmena dana, predlog, upozorenje), `TgSheet` (`ModalBottomSheet`: check-in, formula, prijavi bol), `TgDialog` / `TgConfirmDialog` (nepovratne akcije, kucanje potvrde), `TgTabs` (segmentirano), `TgProgress` (linearni, koraci wizarda), `TgTextField`, `TgNumberStepper` (−/+, za stvarni broj i kaznene serije), `TgSwitch`, `TgSeparator`, `TgListItem`, `TgEmptyState`, `TgSetSquare` (kvadratić serije, grupe za JR/ladder/TH-BH), `TgTimerDisplay`, `TgScaleSelector` (0–4, 1–5, 0–10 kao red dugmadi). Sve su tanke kompozicije nad M3 (`Surface`, `Button`…) sa našim tokenima, bez kopiranja M3 izgleda (bez elevation senki; ivice `outlineVariant` kao u shadcn-u).

### 9.5 Pristupačnost i intuitivnost
- Mete ≥ **48dp** (`Modifier.minimumInteractiveComponentSize()`), glavna akcija 56dp. Najčešći unos jednim tapom (F22).
- Tekst je uvek prisutan: boja/ikona nikad nije jedini nosilac značenja (statusi, lakat oznake, readiness).
- TalkBack: `contentDescription` za ikone, `stateDescription` za kvadratiće ("Serija 2, deo 1, urađeno"), `mergeDescendants` za redove stavki, `liveRegion = Polite` samo za događaje tajmera (ne svake sekunde).
- Skaliranje fonta do 200%: bez fiksnih visina teksta, ekrani sa `verticalScroll`, testovi na `fontScale` 1.5 i 2.0 (§10.7). Kontrast ≥ 4.5:1 za tekst.
- Poštuje se sistemsko smanjenje animacija.

### 9.6 Jezik i format
Srpska latinica, jedini jezik: `values/strings.xml` (bez prevoda). Datumi i brojevi preko `java.time` formatera sa `Locale.forLanguageTag("sr-Latn-RS")` (npr. "pon 16. nov"). Notacija plana (F4.4/F4.5, D40, D70: "3 × (4 + 5s TH + 3 + 5s TH + 2)", "Krug 1–5: 9 / 8 / 8 / 7 / 6") se portuje iz `web/src/lib/format/notation.ts` sa istim testovima.

---

## 10. Testiranje

### 10.1 Slojevi
| Sloj | Gde | Alat |
|---|---|---|
| Engine unit, golden, parity, property | `:engine` `src/test` | JUnit 5, Kotest property |
| Logika tajmera, notacija, reason tekst, ViewModel | `:app` `src/test` | JUnit 5/4, Turbine, lažni `AppClock` |
| Room DAO, migracije, transakcije, use case-ovi | `:data`, `:app` `src/test` | Robolectric (obična SQLite, bez SQLCipher-a), `MigrationTestHelper` |
| Compose UI | `:app` `src/test` (Robolectric) + `src/androidTest` | `createComposeRule` |
| Uređaj | `src/androidTest` na telefonu (Android 14+) ili emulatoru (AVD API 37; za proveru minSdk po potrebi slika API 34) | SQLCipher, Keystore, FGS, SAF |

JUnit tagovi: `golden`, `parity`, `property`, `v2`, `slow`. Golden se izvodi bez v2 overlay-a, safety/periodization testovi zasebno (PRD §22).

### 10.2 Engine golden i unit testovi (preneto iz TECH v1 §9.1)
- **Formula** (Sistem 1.1): Z 45 → 5×60% = 27, 4×70% = 32, 90% = 41. S 86 → 40% = 35, 20% = 18.
- **Silazne odozdo** (1.3): S 58, 50→30% → `30/27/24/21/18`.
- **Piramide i lestvice po volumenu** (4D): Z 43, 3.5×MAX → vrh 17.
- **Primer iz Sistema 10:** Z 20, P 30 → ned. 2: `5×18`, `5×12`; ned. 3: `4×21`, `4×14`.
- **Validacioni primeri** (Sistem 11, "Primeri provere") kao parametrizovani testovi.
- **Golden dani** Letnji, Beast, Zimski (36 dana, uključujući 12 MAXXING, D69): maxevi iz podataka, poređenje sa Sistemom 7; poznati izuzeci (Sistem 11 "Lista izuzetaka", D19/D23/D24/D69) imaju toleranciju ±1 i eksplicitno su u fixture-u.
- **Mapiranje rasporeda:** 6→5 dana, naizmenični slot, izostavljeni dan se ne pojavljuje drugde, pred-teški plafon, penalty van slota 1 → ravne 70% (D69).
- **Lakat:** L0 bez vuče > 60%, bez zabranjenih vežbi, EMOM ≥ 60s; `max(2, round(s × V))`, vrh × √V; tolerisano, rast ≤ 15%; P0–P4 zamene; lakat deload; MAXXING u L0/P0 (bez penalty, bez BH, bez propadanja).
- **Pravilo bola:** tabela 13.4, gori lakat odlučuje, P nazad nikad automatski na P0 iz P2–P4.
- **Determinizam:** isti ulaz → isti `inputsHash` i identičan izlaz.
- Fixture-i: `web/tests/engine/fixtures/*.ts` se izvoze u `engine/src/test/resources/golden/*.json` (§10.3), ne prepisuju se ručno.

### 10.3 Paritet TS ↔ Kotlin
- Skripta `web/scripts/export-parity-fixtures.ts` (opisana ovde, piše se u A1; pokreće se iz `web/`: `pnpm tsx scripts/export-parity-fixtures.ts --out ../android/engine/src/test/resources`). Koristi zamrznuti TS engine 1.1.0 i izvozi:
  - `parity/cycle-*.json`: `{ name, input: CycleInput, inputsHash, output: GeneratedPlan }` za matricu: 3 šablona × lakat isključen/uključen × startne faze (L0/P0, L2/P1, L4/P4) × rasporedi (podrazumevani, 2 upper, 4 upper, sa izostavljenim danom) × maxevi (golden, mali 0–5, veliki);
  - `parity/recompute-*.json` (sa istorijom faza), `parity/testweek-*.json`;
  - `parity/units.json`: vektori za `reps`, `descendingFromBottom`, `pyramidPeakByVolume`, `peakBySumPct`, `scaleSets/scalePeak`, `defaultRest`, `proposePhase`;
  - `parity/canonical.json`: `canonicalJson` + SHA-256 vektori (č/ć/š/ž/đ, emoji, `0.1`, `1e21`, `-0`, ugnežđeni objekti);
  - `golden/{letnji,beast,zimski}.json`: golden fixture-i i liste izuzetaka;
  - `manifest.json`: verzija TS engine-a, git commit, broj slučajeva, SHA-256 svakog fajla.
- Kotlin `LegacyParityTest` deserijalizuje ulaz, pokreće Kotlin engine i poredi JSON stabla: `null` ≡ izostavljeno, brojevi numerički, polje `engineVersion` se preskače; `inputsHash` mora biti identičan. Odstupanje = pad testa, osim stavki u `parity-exceptions.json` (razlog + DECISIONS referenca).
- Pošto je `web/` zamrznut, fixture-i se generišu jednom (A1) i commituju; ponovno generisanje samo ako se TS namerno menja (DECISIONS).

### 10.4 Property-based testovi (PRD F23)
Kotest `checkAll` iz JUnit 5 testova, fiksni seed u CI-u (`PropTestConfig(seed = …)`), 1.000 primera po svojstvu (`slow` tag za 10.000). Generatori: sve L × P kombinacije (25), baze 0–5 i 0–500, svi validni rasporedi (2–4 upper, 1–2 noge), sve vrste blokova, readiness kombinacije, istorija bola. Invarijante:
- nijedna stavka označena kao dozvoljena ne krši restrikcije faze (uključujući ABS/HIIT, active rest, superset, accessories; AT28);
- svaka serija ≤ `floor(cap × base)`; nema negativnih doza; doza 0 je izostavljena, ne prikazana;
- modifikatori (deload, readiness, injury) nikad ne povećavaju dozu; L0 deload ≤ L0 doza (AT06);
- struktura bloka posle zaokruživanja je validna (piramida simetrična, silazne nerastuće);
- determinizam: dva poziva → isti izlaz, heš i redosled `Modification`; revizija ne menja dane `< fromDate` ni čekirane stavke;
- state machine: nijedna sekvenca događaja ne dovodi do stanja van grafa; isti idempotency key ne menja stanje dvaput.

### 10.5 Prihvatni testovi AT01–AT28 → slojevi
| AT | Sloj |
|---|---|
| AT01 | ViewModel + Compose UI (wizard nastavak iz `wizard_draft`) + Room |
| AT02, AT27 | Engine `buildMacrocycle` |
| AT03 | Engine `recommendNextCycle` |
| AT04 | Engine `evaluateInjury` + `:data` transakcija (`ReportProblemUseCase`: prekinute serije, izvršenje sačuvano) |
| AT05, AT06, AT19 | Engine `validatePlan` + property |
| AT07, AT08 | Engine `resolveTests` (+ `validatePlan` za AT08) |
| AT09, AT10 | Engine `evaluateReadiness` |
| AT11 | Engine (hard stop) + Compose UI (nema dugmeta za override) |
| AT12 | Engine `evaluateInjury` + `resolveNextAction` |
| AT13, AT14 | Engine `evaluateRetestReadiness` + `buildMacrocycle` (pomeranje); `:data` (isti `test_observation` je početni test sledećeg ciklusa) |
| AT15, AT16, AT17, AT18 | Engine `applySpecialization` |
| AT20 | Engine `recovery/` (spajanje deloada) |
| AT21 | `:data` integracija (TM revizija → preračun budućih, prošlost netaknuta) |
| AT22 | `:data` + ViewModel Napretka (baseline/adjusted/actual) |
| AT23 | Android je uvek offline: lokalni hard stop odmah + idempotentnost (dupli tap, ubijen proces) u `:data`/`:app` |
| AT24, AT25 | Engine golden + paritet |
| AT26 | Engine determinizam (property) |
| AT28 | Engine `validatePlan` (property) |

### 10.6 Baza
- `MigrationTestHelper` (Robolectric) za svaku migraciju `n → n+1` i za `1 → poslednja`; šeme iz `data/schemas`.
- DAO testovi za jedinstvenost dnevnih logova, CHECK/enum validaciju, `version` konflikt (0 redova → `StaleStateException`), idempotency key.
- Backup: round-trip (izvoz → restore → identične tabele, AT29), pogrešna lozinka i oštećen fajl ne menjaju lokalnu bazu, izmenjen header (AAD), noviji `format`/`schemaVersion` se odbija, backup starije šeme → tekuća, prekid restore-a (izuzetak usred uvoza) ne ostavlja polovične podatke, ime fajla se nikad ne ponavlja i ništa se ne briše.
- Pozadinski backup: zatvorena sesija → `backupDue`, bez pristupa bazi; otključavanje → izvoz pokrenut; upozorenje posle 14 dana i baner neuspeha (AT34) u ViewModel testu "Danas".
- Instrumented (SQLCipher je native, ne radi u Robolectric-u): otvaranje sa ključem, pogrešan ključ pada, fajl ne počinje sa `SQLite format 3`, `rekey`, Keystore umotavanje, `KeyInfo` potvrđuje da ključ nije vezan za upis nove biometrije, invalidacija (simulirana brisanjem aliasa) vodi na `KljucNevazi` bez pada (AT32).

### 10.7 UI i uređaj
- Compose UI testovi (Robolectric): Danas za svako pravilo resolvera, wizard nazad/nastavi/autosave, čekiranje serije jednim tapom, penalty brojač, prijavi bol → stop, `fontScale` 2.0 bez odsecanja glavne akcije, semantika (TalkBack opisi).
- Instrumented na telefonu/emulatoru (pre release-a): `BiometricPrompt` (emulator: `adb -e emu finger touch 1`), auto-lock, FGS tajmer pri zaključanom ekranu (zvuk/vibracija, alarm), SAF izvoz/restore na Drive (ručna provera, zapisnik u DECISIONS), `checkNoInternet`.

### 10.8 Pokrivenost
Kover za `:engine`: linije ≥ **90%** (`koverVerify` ruši build), grane se prate u izveštaju. Ostali moduli bez praga; kritični tokovi (ključ, backup, tranzicije) moraju imati testove.

---

## 11. Build, potpis i instalacija

### 11.1 Build tipovi
| Tip | applicationId | Potpis | R8 | Napomena |
|---|---|---|---|---|
| `debug` | `dev.trening.debug` | debug ključ | ne | Posebna baza i ključevi; može uporedo sa release-om |
| `release` | `dev.trening` | `keystore.properties` | `isMinifyEnabled = true`, `isShrinkResources = true` | Instalira se na telefon |

### 11.2 Potpis
`app/build.gradle.kts` čita `android/keystore.properties` ako postoji (`signingConfigs.create("release")`); ako ne postoji, release build se pravi nepotpisan i zadatak upozorava. Lozinke se ne ispisuju u logu build-a.

R8 pravila: SQLCipher (`-keep class net.zetetic.** { *; }`), kotlinx.serialization (pravila iz biblioteke), Room (iz biblioteke), uklanjanje `Log.v/d/i`.

### 11.3 Verzionisanje
`app.versionName` u `gradle.properties` (semver, npr. `0.1.0`); `versionCode = major × 10000 + minor × 100 + patch`. Svako instaliranje mora imati veći `versionCode` (downgrade nije podržan, §7.7). `ENGINE_VERSION` je nezavisan od verzije app-a.

### 11.4 Instalacija (D77)
```powershell
.\gradlew.bat assembleRelease
adb devices
adb install -r app\build\outputs\apk\release\app-release.apk
```
Telefon: uključeno *USB debugging* (Developer options). Alternativa: prebaciti APK na telefon i instalirati uz dozvolu "Install unknown apps" za file manager. Bez Google Play-a.

---

## 12. Faze implementacije

Redosled prati PRD v2 §25, uz Android osnovu (A0–A2) pre v2 sprintova. Svaka faza završava zelenim `preCommit` zadatkom i commitom.

| Faza | Sadržaj | Gotovo kada |
|---|---|---|
| **A0** Projekat i osnova | Gradle multi-module (§3), version catalog, ktlint/Lint/Kover, `checkNoInternet`; design system (tokeni, fontovi, osnovne `Tg*` komponente, tamna tema); `MainActivity`, lock tok (BiometricPrompt + Keystore + SQLCipher raw ključ), auto-lock, `FLAG_SECURE`, manifest bez backupa; Room skelet (metapodaci, migracioni test), ručni DI; release potpis | Potpisan release APK se instalira preko `adb install -r`, traži biometriju/PIN, otvara šifrovanu bazu (instrumented test: fajl nije čitljiv SQLite), zaključava se posle timeout-a; `preCommit` zelen |
| **A1** Port engine-a i paritet | Svi TS moduli → `:engine` (§4.2), JCS + SHA-256, `export-parity-fixtures.ts`, golden JSON, golden/unit/parity testovi, Kover | Svi parity fixture-i identični (osim dokumentovanih izuzetaka), `inputsHash` jednak TS-u, golden Letnji/Beast/Zimski (+MAXXING) prolaze, Kover ≥ 90% |
| **A2** v1 funkcije na Androidu | Room šema za v1 deo (DB.md), novi ciklus (v1 tok: cilj → raspored → test nedelja; S1 ga kasnije uokviruje makrociklusom), vođena test nedelja, zaključavanje maxeva i upis plana, Danas/Plan (nedelja, dan, formula), čekiranje serija (uključujući MAXXING penalty/TH-BH), statusi dana, tajmeri (FGS, pauza/EMOM/beep, zvuk/vibracija na zaključanom ekranu), lakat režim (L/P, bol log, predlog i potvrda, preračun, lakat deload), ABS/HIIT, istorija, podešavanja, backup/restore (SAF folder i rezervni režim fajl po fajl, Drive, WorkManager + izvoz pri otključavanju, escrow, upozorenje 14 dana, restore iz prvog starta i `KljucNevazi`) | Ceo ciklus se može odraditi na telefonu; tajmer zvoni pri zaključanom ekranu; backup na Drive i restore na čistoj instalaciji vraća identične podatke; Robolectric i instrumented testovi zeleni |
| **S0** Sigurnosni hotfix (v2 Sprint 0) | Observed/estimated/training max; povreda se aktivira bilo kad (F17), pooštravanje odmah; finalni validator + `floor` + ponovna provera strukture (§4.6); tolerisano kao referenca, ne pod; deload nikad ne pojačava; hard stop i `ReportProblemUseCase`; slot konflikt top/myo (slot 2 → submaksimalna varijanta ili izostavljanje); `RuleConfig` v1, `Modification` i reason kodovi u snapshot-u | AT04–AT08, AT11, AT19, AT24–AT26, AT28 i property testovi za L/P zeleni |
| **S1** Macrocycle Builder (v2 Sprint 1) | Entiteti i state machine-i (§5.3) sa idempotency/audit/`version`; vođeni wizard sa autosave-om; prioriteti (largest-remainder); simulacija trajanja i okvirni datumi; `recommendNextCycle`; kontinuirani retest; Danas resolver (§5.6); Plan kao vremenska linija | AT01–AT03, AT14, AT21, AT27 zeleni; od otključavanja do treninga bez odlaska u meni |
| **S2** Recovery, deload, retest (v2 Sprint 2) | Check-in (ručni san, opcioni skriven puls, D78) i post-workout unos; dnevne redukcije; trend i veće revizije uz potvrdu; reaktivni deload/taper i spajanje; retest guard-i i `bridge`; podsetnici (§8.6). Sync iz PRD-a otpada (D71) | AT09, AT10, AT12, AT13, AT20, AT22, AT23 zeleni |
| **S3** Specijalizacija i accessories (v2 Sprint 3) | `decline_sklek`, `odrucenje_bucicama` (PRD `decline_pushup`/`db_lateral_raise`), kalibracija, rebalans incline, double progression (kg/cm/RIR), mišićni tagovi, budžet, prenos napretka između ciklusa | AT15–AT18 zeleni |
| **S4** Analitika i proširenja (kasnije, P2) | Napredak makrociklusa, uporedivi testovi i trendovi, weighted katalog, opcione mere, dublji pregled volumena, kalibracija heuristika (nova `RuleConfig` verzija); Health Connect kao opcija (D78) | Po posebnoj specifikaciji |

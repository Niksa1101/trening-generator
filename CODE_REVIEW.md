# Code review: Android aplikacija (stanje 28. 11. 2026)

Pregled celog repoa (`android/`: `:engine`, `:data`, `:app`, `:core:designsystem`), uključujući necommitovan rad faze 12 koji je trenutno u radnom stablu. `web/` je zamrznut i nije pregledan.

## Opseg i metod

| Modul | Glavni kod | Testovi |
|---|---:|---:|
| `:engine` | 24,6 k linija / 138 fajlova | 21,6 k |
| `:data` | 26,9 k / 143 | 18,3 k |
| `:app` | 33,1 k / 222 | 24,2 k |
| `:core:designsystem` | 3,0 k / 28 | 2,1 k |

Sa ~87 k linija glavnog koda pregled nije bio red po red za sve. Rađen je ovako:

1. **Automatske provere:** `./gradlew preCommit` (ktlint, lint, svi testovi, Kover ≥ 90% za engine, `checkNoInternet`, `checkManifestHardening`) **prolazi**.
2. **Pravila iz CLAUDE.md (grep preko celog koda):** nema `!!`, nema sata ni slučajnosti u engine-u, jedini put za log je `Logx`, manifest bez `INTERNET`, jedina exported komponenta je launcher.
3. **Detaljno čitanje najrizičnijih delova:** kriptografija backup-a i ključa baze, restore zamena fajlova, `TransitionRunner` / `StateReconciler`, `SessionManager` (zaključavanje), podsetnici, tajmer servis, build/R8 konfiguracija i novi ekrani faze 12.

Ostatak engine-a (šabloni, blokovi, budžet) i većina UI ekrana pregledani su samo letimično. Za njih se oslanjam na postojeće golden/parity testove i Kover prag.

## Ukupna ocena

💬 **Odobreno uz komentare.** Kod je iznad proseka: odluke su dokumentovane, bezbednost je promišljena, a stanje se menja idempotentno i uz audit. Nijedan nalaz nije blokirajući. Dva nalaza su prava greška u ponašanju (🟡 1 i 2), a jedan je procesni rizik (🟡 3).

---

## Nalazi

### 🟡 1. Ciklus ostaje u `deload` tokom cele taper nedelje (`taper` je praktično nedostižan)

- `android/engine/src/main/kotlin/dev/trening/engine/periodization/BuildMacrocycle.kt:197-198`: prelaz je uvek `DELOAD`, pa `TAPER` (kad je `transitionWeeks > 1`, što je i podrazumevano: `transitionWeeksDefault = 2`).
- `android/data/src/main/kotlin/dev/trening/data/tx/StateReconciler.kt:254-269` (`cycleStep`): pokriva `TRAINING→DELOAD`, `TRAINING→TAPER` i `DELOAD→TRAINING`, ali **ne i `DELOAD` + nedelja `TAPER`**. To vraća `null`, pa nema prelaza.
- `android/engine/src/main/kotlin/dev/trening/engine/state/TransitionTables.kt:237`: `START_TAPER` je dozvoljen samo iz `TRAINING`, pa ni engine ne dozvoljava `deload → taper`.

**Scenario:** standardni makrociklus ima nedelje razvoj… → deload → taper → retest. Prvog dana taper nedelje ciklus je u `deload`, a nedelja je `taper`, pa reconciler ne radi ništa. "Danas" (`DanasText.kt:33-34`) celu taper nedelju prikazuje fazu **Deload**. U audit/istoriji nema prelaza u taper. Retest i dalje radi jer je `START_RETEST` dozvoljen i iz `DELOAD`, pa se greška ne vidi u testovima toka. Sadržaj taper dana je ispravan, jer se doza računa iz `week_kind`, ne iz statusa.

**Zašto testovi ne hvataju:** `StateReconcilerTest` ("taper nedelja prebacuje trening u taper") polazi od `TRAINING`, a tog stanja u stvarnom redosledu nedelja nikad nema pred taperom.

**Predlog:** dozvoliti `START_TAPER` iz `codes(TRAINING, DELOAD)` u `TransitionTables` i dodati `status == DELOAD && kind == TAPER -> START_TAPER to TAPER` u `cycleStep`. Dodati test koji ide redom kroz `BuildMacrocycle.timeline` (trening → deload → taper → retest). Proveriti da li `TransitionTables` ima TS parity fixture. Ako ima, odstupanje upisati u DECISIONS.

### 🟡 2. `AbortEvaluationRoute`: neuhvaćen izuzetak ruši aplikaciju, a dugme ostaje zaključano

`android/app/src/main/kotlin/dev/trening/app/feature/evaluacija/AbortEvaluationRoute.kt:117-141` (nov, necommitovan fajl, T093)

- `scope.launch { repository.startNext(...) / finishMacrocycle(...) }` nema `try/catch/finally`. `commit` u `AbortContinuationRepository` hvata samo `Rejected` i `StaleStateException`. Svaki drugi izuzetak (`SQLiteException`, `IllegalStateException` kad se sesija zatvori pri zaključavanju, greška u `generate`) ide u `rememberCoroutineScope` bez handlera. Posledica je **pad aplikacije**, a `busy` ostaje `true`.
- Isto važi za `LaunchedEffect` sa `repository.preview(...)` (linije 70-77).
- Susedni `BridgeReviewScreen.kt:80-92` i `TrainingMaxEditSheet.kt:70-82` rade to ispravno (`catch` + `finally { busy = false }`). Ovaj ekran odstupa od obrasca.
- Ceo posao (pomeranje ciklusa, nova baterija ili generisanje plana) je jedna `withTransaction`, pa prekid pri napuštanju ekrana ili rotaciji vraća bazu bez delimičnog stanja. To je dobro. Ipak, korisnik posle rotacije ne zna da li je posao urađen, pa bi bolje mesto bio ViewModel ili scope van kompozicije.

**Predlog:** isti obrazac kao `BridgeReviewScreen`: `catch (CancellationException) { throw }`, `catch (RuntimeException) { failed = true }`, `finally { busy = false }`. Razmotriti premeštanje u ViewModel.

### 🟡 3. Ceo rad faze 12 je necommitovan, a status tiketa to ne pokazuje

- `git status`: 88 izmenjenih fajlova (+2 632 / −683) i oko 25 novih, nepraćenih fajlova (`retest/`, `evaluacija/*`, `RetestRepository`, `CycleEvaluationReader`, `AbortContinuationRepository`, testovi…). Sve to pripada T086, T087, T093 i T088. DECISIONS već ima D221-D224 za njih.
- Svi tiketi faze 12 su i dalje `ready-for-agent`, a `Tickets/status.sh` kaže "In progress: (none)" i nudi T086 kao slobodan. Novi agent bi mogao da krene isti posao ispočetka, a jedan `git checkout`/`stash` bi mogao da izbriše nekoliko dana rada.
- CLAUDE.md traži commit na kraju svakog zadatka.

**Predlog:** proveriti da li je rad završen, pa commitovati po tiketu (lanac T086 → T087 → T093 → T088) i ažurirati statuse. Ako nije završen, bar označiti tikete kao `in-progress`.

### 🟢 4. Receiver-i podsetnika hvataju samo `IOException`

`android/app/src/main/kotlin/dev/trening/app/feature/reminders/ReminderReceivers.kt:48-62`: `CoroutineScope(Dispatchers.IO).launch { … } catch (_: IOException)`. Svaki drugi izuzetak (npr. `SecurityException` iz `AlarmManager`-a ili `IllegalStateException`) ruši proces u pozadini, posle `BOOT_COMPLETED` ili kad podsetnik okine. Verovatnoća je mala jer koordinator ne otvara bazu. Ipak, pad u receiver-u korisnik vidi kao "aplikacija se stalno ruši". **Predlog:** dodati `catch (e: RuntimeException) { Logx.w(..., "reminder_background_work_failed", e) }` (bez `CancellationException`).

### 🟢 5. `SessionManager.accept`: upis stanja van `monitor`-a

`android/app/src/main/kotlin/dev/trening/app/lock/SessionManager.kt:222-226`: kad se u međuvremenu ukloni zaključavanje ekrana, `mutableState.value = idleState()` se upisuje bez `synchronized(monitor)`. KDoc klase kaže da "izmene stanja idu pod [monitor]". Danas je bezopasno jer je `busy` još `true`, pa niko drugi ne otvara. Ipak, to je jedino odstupanje od invarijante klase. **Predlog:** premestiti upis u `synchronized` blok iznad (`else` grana).

### 🟢 6. `REJECTED_STALE` pod istim idempotency ključem odlaže automatski prelaz za ceo dan

`android/data/src/main/kotlin/dev/trening/data/tx/TransitionRunner.kt:79-82`: odbijanje se čuva pod ključem, pa svaki sledeći pokušaj sa istim ključem dobija isto odbijanje. Reconciler ključevi sadrže datum (`auto:cycle:{id}:to_deload:{datum}`). Ako se verzija ciklusa promeni između čitanja i prelaza (retka trka sa korisničkom akcijom), deload prelaz ne može da se desi do sutra. Za korisničke komande ključ sadrži verziju, pa to tamo nije problem. Svesno ili ne, vredi jedna rečenica u DECISIONS, ili ključ za automatske prelaze sa verzijom (kao kod `expire`).

### 🟢 7. Sitnice

- `today = clock.today()` se čita u kompoziciji (`AbortEvaluationRoute.kt:58`). Ako ekran ostane otvoren preko ponoći, provera datuma koristi jučerašnji dan. Isto treba proveriti i na drugim ekranima sa datumskim unosom.
- `androidx.biometric 1.1.0` i `fragment 1.6.2` su stare verzije. Proveriti da li postoji novija stabilna i da li je `fragment` pinovan samo zbog biometric-a.
- 19× `@Suppress("LongParameterList")`: većina je opravdana (repozitorijumi sa `now/today/zone`). Mali `Clock`/`Today` objekat bi skratio potpise, ali to nije hitno.

---

## 🎉 Šta je posebno dobro

- **Kriptografija backup-a** (`BackupContainer`, `GcmStreams`, `BackupCrypto`): Argon2id parametri iz još neautentifikovanog header-a su ograničeni (`KdfParams.isReadable`), pa izmenjen fajl ne može da traži 4 GB memorije. Header je AAD. Tok dešifrovanja vraća payload **tek posle** provere GCM taga. Gzip-bomb limit postoji. Ključevi se brišu (`fill(0)`) u `finally`.
- **Ključ baze** (`KeyManager`): KEK u StrongBox-u (sa TEE kao rezervom), potvrda za svaku upotrebu (timeout 0), `setUnlockedDeviceRequired`, AAD na umotanom ključu, a greške se vraćaju kao vrednosti, ne kao izuzeci.
- **Restore zamena** (`RestoreSwap`): stanje na disku uvek kaže sledeći korak, `settle()` pokriva svaki prekid, a test hook ubacuje pad posle svakog koraka.
- **Prelazi stanja** (`TransitionRunner`): guard, uslovni upis po verziji, idempotency ključ i audit u jednoj transakciji. Svaki repozitorijum koji piše radi u transakciji.
- **Privatnost:** `Logx` loguje samo kodove grešaka, a u release-u samo ime klase izuzetka. R8 briše `v/d/i` zajedno sa argumentima. Postoje `FLAG_SECURE`, `allowBackup=false` i Gradle task koji ruši build ako se `INTERNET` vrati kroz biblioteku.
- **Engine** je čist (datum je ulaz, nema I/O), ima 90% pokrivenosti kao kapiju i parity/golden testove prema TS-u.
- **Zaključavanje** (`SessionManager`): pozajmice za pozadinske poslove sa otkazivanjem posle 60 s, ponovna provera zaključavanja ekrana posle otvaranja i jasna razdvojenost stanja.

## Preporučeni redosled

1. 🟡 3: commitovati ili označiti rad faze 12 (da se ništa ne izgubi).
2. 🟡 2: dodati obradu grešaka u `AbortEvaluationRoute` (mala izmena, sprečava pad).
3. 🟡 1: prelaz `deload → taper` u engine-u i reconciler-u, sa testom kroz pravi redosled nedelja.
4. 🟢 4-6 u sledećem "review fixes" tiketu.

---

## Status popravki (28. 11. 2026)

| # | Stavka | Ishod |
|---|---|---|
| 🟡 1 | `deload → taper` | Popravljeno (`5dcd3ea`, D225): `start_taper` važi iz `training` i `deload`, reconciler pokriva novi prelaz, testovi prolaze kroz redosled nedelja. |
| 🟡 2 | Pad na `AbortEvaluationRoute` | Popravljeno (`6625eb2`): greška se prikazuje na ekranu, a dugme se otključava. Zajednička funkcija `attemptOrNull` ima svoj test. Posao ostaje u opsegu kompozicije, jer je upis jedna transakcija sa idempotency ključem. |
| 🟡 3 | Necommitovan rad faze 12 | Popravljeno (`6d8cf8d`): T086, T087, T093 i T088 su `done`, u jednom commitu jer se izmene prepliću u istim fajlovima. |
| 🟢 4 | Izuzeci u receiver-ima | Popravljeno (`5268919`): `RuntimeException` se loguje kroz `Logx`, otkazivanje prolazi dalje. |
| 🟢 5 | Stanje van `monitor`-a | Popravljeno (`5268919`). |
| 🟢 6 | Ključ automatskog prelaza | Popravljeno (`5268919`, D226): ključ ciklusa i makrociklusa nosi verziju. |
| 🟢 7 | `today` u kompoziciji | Bez izmene: `startNext` pri potvrdi ponovo računa `earliestStart` sa tekućim datumom, pa zastareo datum utiče samo na prikaz. |
| 🟢 7 | `biometric 1.1.0`, `fragment 1.6.2` | Bez izmene: pin je svesna odluka zbog 16-bitnih request kodova (DECISIONS). |
| 🟢 7 | `@Suppress("LongParameterList")` | Bez izmene: refaktor se ne isplati. |

**Uočeno tokom popravki, nije popravljeno:** `TestDanScreenTest` ("rezultat ispod minimuma trazi test sa gumom…") je jednom pao sa `SQLException: connection is closed` iz `RetestRepository.blockedTests`, a u ponovljenom `preCommit`-u je prošao. Upit koji pokreće posmatranje baze u `TestDanViewModel` još radi dok se baza zatvara, a `loadContent` hvata `SQLiteException`, ne i nadređeni `SQLException`.

---

## Drugi krug (28. 11. 2026): lakat i bezbednosni tokovi

Fokus je ono što prvi krug nije čitao: lakat pravilo bola, prijava problema, bezbednosni prekid sesije, check-in, unos posle treninga, reaktivni deload, training max, upis serija i ekran Trening. Šabloni, blokovi i budžet u engine-u i većina UI ekrana i dalje nisu čitani red po red. Ništa nije provereno na uređaju ili emulatoru.

`./gradlew preCommit --rerun-tasks` (bez keša) **prolazi**. Testovi za nalaze A i B bili su privremeni i obrisani su, pa postojeći testovi te slučajeve ne pokrivaju.

**Ocena:** 🔄 potrebne izmene. Nalazi A i B isključuju automatsku zaštitu lakta.

### 🔴 A. Posle prvog automatskog vraćanja faze, sledeći loši treninzi ne vraćaju fazu

- `data/repo/ElbowRepository.kt:249-253, 271-278` (`usedForRegression`), `engine/elbow/PainRule.kt:201, 214`.
- Vraćanje faze dobija `effectiveFrom = today`. Prozor pravila bola počinje od tog datuma **uključivo**, pa trening koji je izazvao vraćanje ostaje u prozoru. Dokaz novog predloga su svi "nazad" treninzi u prozoru, dakle i stari. `usedForRegression` odbacuje predlog čim se **bilo koji** ID poklopi.
- **Provereno privremenim testom** (kroz `ElbowRepository.save`, unos `tokom`): L4/P4, bol 8/10 na treninzima 24, 26, 28. i 30. 11. Faza padne samo prvi put (L3/P3). Sledeća tri unosa daju `regressed=[]`, `failed=false`.
- **Iz koda, nije testirano:** isti stari trening ostaje "najgori" u prozoru, pa za tu vrstu faze nema ni predloga "napred" ili "ponovi" dok se faza ne promeni drugim putem.
- Pogađa osnovni tok (unos istog dana: `tokom` ili posle treninga). Jutarnji unos za jučerašnji trening ne upada u prozor.
- Ekran posle unosa pokazuje samo "sačuvano".
- **Predlog:** trening koji je već iskorišćen za "nazad" izbaciti iz prozora za tu vrstu faze (po danu treninga, ne po ID-ju unosa, da naknadni `sutradan` za isti trening ne vrati fazu drugi put). Dodati test sa dva uzastopna loša treninga.
- **Do popravke:** "Prijavi problem → Imam bol / ograničenje" i dalje ručno vraća fazu jedan korak.

### 🔴 B. Dve promene L ili P faze istog dana kvare prozor procene za ostatak epizode

- `engine/injury/InjuryPolicy.kt:201-214` (`phaseAnchor`).
- `maxByOrNull { it.effectiveFrom }` kod istog datuma vraća **prvi** unos, a istorija je poređana po `decidedAt`, dakle vraća stariju fazu. Ona se razlikuje od trenutne, pa je sidro `on` (današnji dan), i to svakog sledećeg dana.
- Posledica: prozor je samo danas. Jutarnji bol (datiran na juče) se ne vidi, a "napred" i "ponovi" nikad ne skupe 14 dana.
- Kako nastaje: dve prijave problema istog dana, aktivacija pa prijava istog dana, ili automatsko vraćanje pa prijava istog dana.
- **Provereno privremenim testom:** sa dve L odluke 20. 11, jutarnji bol 8/10 za 27. 11. vraća samo P, a L ostaje. Sa jednom odlukom vraća i L i P.
- **Predlog:** `sortedBy { it.effectiveFrom }.lastOrNull()` (stabilno sortiranje čuva redosled po `decidedAt`), uz test. Isto sidro koriste `ElbowExit.kt:66-67` (kriterijum trajanja za isključivanje režima) i `InjuryConstraints.kt:155` (nedelja u fazi), pa po kodu i oni ostaju na nuli.

### 🟡 C. "Značajan gubitak funkcije" u bol logu ne zaustavlja ništa

- `data/repo/ElbowRepository.kt:246-267`, `feature/lakat/PainEntryScreen.kt:387-401`.
- `evaluateInjury` za `functionLoss = SIGNIFICANT` vraća `STOP_AFFECTED`, `SEEK_ASSESSMENT` i `assessmentRequired`, a repozitorijum koristi samo `proposals` i `missingEvidence`. Uz niske ocene bola nema prekida, bezbednosnog događaja ni uputstva za procenu. Uz visoke ocene ograničenja stignu samo uzgredno, kroz `regress`.
- PRD §F17 (hard stop) navodi gubitak funkcije. Check-in i "Prijavi problem" to obrađuju, bol log ne. `REQUIRE_ASSESSMENT` se nigde ne poziva, pa je status `assessment_required` nedostižan.
- Provereno čitanjem koda, nije testirano.
- **Predlog:** kad `outcome.assessmentRequired` dolazi od funkcije, primeniti isti put kao "Prijavi problem" i prikazati poruku na ekranu unosa.

### 🟡 D. Android kod nema CI

`.github/workflows/ci.yml` pokreće samo zamrznuti `web/`. `preCommit` za aktivnu aplikaciju radi samo ako ga neko pokrene lokalno. **Predlog:** posao sa JDK 21 koji u `android/` pokreće `./gradlew preCommit`. `backup.yml` (noćni backup web baze) ugasiti ako web baza više ne postoji.

### 🟢 E. Manje stvari

- `ElbowRepository.kt:230` i `ReminderCoordinator.kt:70` hvataju `IllegalStateException`, a `CancellationException` je njena podklasa, pa se otkazivanje guta. Dodati `catch (e: CancellationException) { throw e }` ispred, kao na ostalim mestima.
- `ProblemViewModel.kt:125-135`: ako se lokalni upis prijave izvrši, a preračun plana baci izuzetak, ponovni pokušaj koristi isti ključ. Ako korisnik u međuvremenu doda simptom, vraća se sačuvan ishod i novi simptom se ne upisuje. Iz koda, redak slučaj.
- `TestDanViewModel.kt:167, 191`: i dalje hvata `SQLiteException`, ne i `android.database.SQLException` (gore opisan pad testa).
- Potvrđen predlog "napred" ne ublažava sačuvane buduće dane (`PhaseRevision.kt` samo pooštrava, D214-injury). Odluka je dokumentovana, ali PRD F7.9 govori o preračunu, a korisnik posle potvrde očekuje drugačiji plan. Vredi to reći na ekranu potvrde ili dodati ponovno generisanje budućih dana.

### Predloženi redosled

A i B zajedno (isti deo koda, sa testovima), zatim C, pa D i E.

---

## Status popravki drugog kruga (28. 11. 2026)

| # | Stavka | Ishod |
|---|---|---|
| 🔴 A | Sledeći loši treninzi ne vraćaju fazu | Popravljeno (`576d41a`, D227): potrošen je dan treninga po vrsti faze, a `usedForRegression` je obrisan. Testovi pokrivaju četiri uzastopna loša treninga, isti trening i predlog "napred" posle vraćanja. |
| 🔴 B | Dve odluke istog dana | Popravljeno (`576d41a`, D228): kod istog datuma sidro je kasnija odluka. |
| 🟡 C | Značajan gubitak funkcije | Popravljeno (`8c61be2`, D229): svež unos ide kroz hard stop, uz upozorenje pre i posle čuvanja. Ključ po datumu je dopunjen generacijama (D231): posle rešenog stopa nov unos pravi nov stop. Status `assessment_required` se i dalje ne postavlja (procenu nosi bezbednosni događaj, D212). |
| 🟡 D | Android bez CI | Dodat `.github/workflows/android.yml` (D230). **Nije proveren**: pokreće se tek posle push-a. `backup.yml` nije diran. |
| 🟢 E | Gutanje otkazivanja | Popravljeno (`8b2b75d`) u `ElbowRepository`, `ReminderCoordinator` i `TrainingSettingsRepository`. |
| 🟢 E | Ključ prijave problema | Popravljeno (`8b2b75d`): ključ zavisi od sadržaja prijave. |
| 🟢 E | `SQLException` na ekranu test dana | Popravljeno (`8b2b75d`). |
| 🟢 E | "Napred" ne menja sačuvane dane | Ekran predloga to sada kaže (`8b2b75d`). D214 ostaje, plan se ne generiše ponovo. |

Ništa od ovoga nije provereno na uređaju ili emulatoru.

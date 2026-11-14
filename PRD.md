# PRD: Generator high-reps kalisteničkih treninga

| | |
|---|---|
| Status | v2 (Android, lokalno), odobreno za implementaciju |
| Datum | 2026-11-14 (v1: 2026-11-11) |
| Platforma | Nativna Android aplikacija (Kotlin, Jetpack Compose), samo na telefonu korisnika, bez servera |
| Izvor pravila | [`Sistem treninga - high reps kalistenika.md`](Sistem%20treninga%20-%20high%20reps%20kalistenika.md) (u daljem tekstu **Sistem**) |
| Povezani dokumenti | [TECH.md](TECH.md) (kako) · [DB.md](DB.md) (podaci) · [DECISIONS.md](DECISIONS.md) (odluke, Android: D71–D81) |
| Referenca | `web/` (Next.js PWA) je zamrznut: služi samo kao referenca i izvor golden fixture-a |

> Ovaj dokument opisuje **šta** aplikacija radi i jedini je PRD. Pokriva **v1** (§1–10: generator challenga, test nedelja, lakat režim, praćenje) i **v2** (§11–27: makrociklus, adaptivna periodizacija, oporavak, training max, specijalizacija). Izmene koje v2 unosi u v1 su već upisane na mestu, a §23 je spisak tih izmena. Pravila računanja se ne kopiraju ovde, nego se referiše na Sistem (npr. "Sistem 1.3"). **Kad se PRD i Sistem razlikuju, važi PRD**; odstupanja su u §4 i §23. Numerički pragovi iz v2 su podesive produktne heuristike, a ne medicinski validirani pragovi.

---

## 1. Pregled

### 1.1 Problem
Imaš tri reverse-engineerovana challenga (Letnji, Beast, Zimski) i kompletan skup pravila za njih. Svaki plan danas moraš ručno da računaš iz maxeva. Uz to imaš povredu laktova (teniski + golferski, obe ruke) koja traži postepeno vraćanje opterećenja, a challenzi sami ne odgovaraju na pitanje šta raditi posle njih i kako uskladiti više ciljeva tokom godine.

### 1.2 Rešenje
Privatna nativna Android aplikacija, samo na tvom telefonu, bez servera i bez naloga, koja:
1. te kroz kratka pitanja vodi do **prioriteta ciljeva** i **makrociklusa** (F13, F14),
2. vodi te kroz **test nedelju** samo sa potrebnim testovima i beleži rezultate (F2, F19),
3. iz rezultata i aktivnog **cilja** generiše **ceo ciklus**: razvojne nedelje, prelaz (deload/taper) i retest (F3, F18),
4. uključuje **režim "Povreda laktova"** u bilo kom trenutku i automatski prilagođava plan (L0–L4, P0–P4) (F7, F17),
5. **čuva plan lokalno**, pa se "Danas" otvara odmah i uvek radi bez mreže (F12),
6. prati serije, dnevni check-in, bol u laktovima, vodi te tajmerima i prilagođava dnevni trening oporavku (F5, F6, F16),
7. pravi **šifrovan backup** u folder koji izabereš (npr. na svom Google Drive-u) i vraća ga na novom telefonu (F12).

### 1.3 Korisnik
Samo jedan korisnik (ti), na jednom telefonu (Android 14+). Nema naloga, registracije ni prijave: pristup štiti zaključavanje telefona (F1). Aplikacija ne ide na Google Play, nego se instalira potpisan APK (DECISIONS D77). Prvo pokretanje kreće od praznih podataka, bez uvoza iz web verzije (DECISIONS D79).

### 1.4 Medicinska napomena
Aplikacija nije medicinski savet (Sistem 13) i ne postavlja dijagnozu. Napomena iz Sistema 13 se prikazuje pri uključivanju lakat režima i na ekranu bol loga: **odmah stani** pri oštrom bolu, utrnulosti ili trncima, otoku ili noćnom bolu. Pun spisak hard stop simptoma je u F17, a Hashimoto je samo kontekst (F13.3).

---

## 2. Ciljevi i uspeh

| Cilj proizvoda | Merilo |
|---|---|
| Plan bez ručnog računanja | 100% brojeva u planu dolazi iz engine-a i proverljivo je (vidi se formula i razlog svake izmene) |
| Tačnost u odnosu na Sistem | Golden testovi iz Sistema 1.1, 1.3, 10, 11 prolaze u Kotlin engine-u, uz paritet sa zamrznutim TS engine-om (TECH.md, testiranje) |
| Vođeno iskustvo | Od otključavanja do treninga nema obaveznog odlaska u meni; "Danas" uvek nudi jednu sledeću akciju (F13.1, F22) |
| Plan uvek dostupan | "Danas" se otvara za < 1 s posle otključavanja, uvek bez mreže |
| Privatno i bezbedno | Podaci šifrovani na telefonu; pristup samo uz biometriju ili PIN telefona; bez mreže i trećih strana (F1, §7) |
| Podaci ne nestaju | Automatski nedeljni šifrovan backup; restore na novom telefonu daje iste podatke (F12) |
| Sigurno za laktove | U lakat režimu nijedna stavka (uključujući ABS/HIIT, active rest i accessories) ne prelazi plafon faze i nijedna zabranjena vežba se ne pojavljuje; plafon uvek pobeđuje tolerisanu dozu (F7, F17) |

---

## 3. Ciljevi treninga → šabloni

| Cilj (`goal`) | Šablon (`template`) | Razvojnih nedelja | Osnova | Merni fokus |
|---|---|---:|---|---|
| Max (`max`) | `zimski` | 6 | Sistem 7.3 (ned. 2–7) | Pravilna ponavljanja u jednoj seriji, standardizovan protokol |
| Izdržljivost (`izdrzljivost`) | `beast` | 7 | Sistem 7.2 (ned. 2–8) | Beep nivoi, standardizovan submaksimalni volumen ili rad u vremenu |
| Izgled (`izgled`) | `letnji` + hipertrofijski overlay (F20) | 6 | Sistem 7.1 (ned. 2–7) | Napredak u radnim serijama i opterećenju; opciono standardizovane mere ili fotografije |

- Challenge je jedan **ciklus u makrociklusu** (F14.2). Korisnik ne bira šablon direktno: daje prioritete ciljeva (F13.2), a engine predlaže naredni challenge (F14.3). Ručni izbor drugog dozvoljenog challenga postoji uz prikaz posledica.
- 6 / 7 / 6 razvojnih nedelja je baseline. Prelaz i retest su adaptivni (F18).
- Mapiranje cilja na šablon je produktna pretpostavka (§11), ne dokaz da je šablon optimalan samo za taj cilj.
- **"Povreda laktova"** (`elbow_mode`) se uključuje u onboardingu ili **bilo kad** kasnije (Danas → Prijavi problem), a restrikcije važe odmah (F7.1, F17).

### 3.1 Struktura ciklusa
```
[Test nedelja 7 d] → [Razvoj 6 / 7 / 6 ned.] → [Prelaz: deload / taper, podrazumevano 2 ned.] → [Retest 7 d]
                         ↑ u lakat režimu: tačka provere / lakat deload posle svake 3 razvojne nedelje (F7.10)
                         ↑ po potrebi: reaktivni deload, bridge ili pauza (F18); indeks šablona tada stoji
```
- **Retest** jednog ciklusa je **test nedelja** sledećeg. Sledeći ciklus ne ponavlja validan test (F19.3 PK).
- Datum početka bira korisnik (podrazumevano: sledeći ponedeljak).
- Odložene ili dodate nedelje pomeraju okvirne datume makrociklusa; oporavak se ne seče da bi se stiglo u rok (F14.2).

### 3.2 Zimski: faza MAXXING (ned. 6–7), *iz podataka*
Podaci za Zimski pokrivaju sve tri faze: Adaptation (ned. 2–3, D8–D21), Endurance (ned. 4–5, D22–D35) i **MAXXING** (ned. 6–7, D36–D49). Recepti, baze i procenti su u **Sistemu 7.3** (deo "MAXXING faza"). Ukratko:
- Dan 1: top serije zgiba od Zs (90 → 105%), EMOM-i 5 × 40–45%, zgib sa izdržajima `4 + 5s TH + 3 + 5s TH + 2` (pa BH).
- Dan 3: JR i **piramide 1-N-N-1** (propadanje, sklek) uz active rest.
- Dan 4: **penalty serije** zgiba iznad maxa (kaznena serija skleka posle svakog sečenja), N + A superset, silazna piramida.
- Dan 6: kružni EMOM sa **opadajućim ponavljanjima po krugu** (5 → 6 krugova).
- Noge: kompleksi od 3–4 vežbe (sa wall sitom), ABS-HIIT 3.

JR/Ladder lestvice: vrh `n` je najveći broj za koji je zbir `n(n+1)/2` ≤ ciljnog procenta maxa (Sistem 4G). Piramida 1-N-N-1: isto, sa zbirom `n(n+1)`. Zaokruživanje je i ovde ceil (D4).

MAXXING iz podataka je **jedina** Zimska verzija u Android aplikaciji. Ranije dizajnirana faza Intenzitet se ne prenosi (F14.1).

---

## 4. Odluke koje menjaju ili dopunjuju Sistem

| # | Odluka | Sistem kaže | Razlog |
|---|---|---|---|
| D1 | Cilj Max → **Zimski** | 10: max → Letnji; 14: max → Zimski | Tvoja odluka (V/I analiza, Sistem 12.3) |
| D2 | Zimski ima 6 trening nedelja: Adaptation, Endurance i MAXXING, sve iz podataka (ranije dizajnirana faza Intenzitet je uklonjena i ne prenosi se) | 7.3: podaci imaju 6 (D8–D48) | Verno podacima |
| D3 | Dužine razvoja su prirodne: Letnji 6, Beast 7, Zimski 6 (baseline; prelaz je adaptivan, F18) | 10: "6–7 nedelja" | Verno podacima |
| D4 | Legacy šablon se zaokružuje **uvek ceil**. Posle sigurnosnih modifikatora (L/P faza, readiness, deload, training max) konačni ceo broj ne sme preći plafon: koristi se floor ili eksplicitna provera; rezultat 0 izostavlja stavku ili nudi odobrenu varijantu (F19.2, F21.1) | 1.2: klasično u kasnijim blokovima | Preporuka Sistema za samostalno računanje; plafon je bezbednosna granica |
| D5 | Lakat režim kreće od **L0/P0** kad nema pouzdane prethodne faze. Poslednja potvrđena faza se prenosi samo kad je bezbedno (F7.2) | 13.2: kreni od L1 | Tvoja odluka (opreznije) |
| D6 | Lakat deload = **dodatna** nedelja posle svake 3 razvojne nedelje, šablon pauzira. Modifikator je najstroži od trenutne faze, tolerisane doze i L1 plafona: L0 nikad ne dobija L1 dozu, a deload ne menja stvarnu fazu. Spaja se sa završnim deloadom kad se preklapaju (F7.10, F18.1) | 13.2: "jedna nedelja na L1 posle svake 3" | Tvoja odluka; rasterećenje nikad ne pojačava |
| D7 | Lakat režim se uključuje ili pooštrava **bilo kad**, restrikcije važe odmah. Isključivanje i prelaz na višu fazu traže potvrdu i ispunjene kriterijume (F17) | — | Povreda ne čeka kraj ciklusa |
| D8 | ABS/HIIT su generisani blokovi (biblioteka u aplikaciji) | 4I: "Video ABS n" | Tvoja odluka |
| D9 | Rehab/prehab su samo tekstualne stavke | 13.7 | Tvoja odluka |
| D10 | Mapiranje na raspored i "pred-teški slot" plafon važe i van lakat režima (F3.4) | 13.7 je u lakat poglavlju | Tvoj raspored je isti u oba režima |
| D11 | Tolerisani volumen je **referentna doza**, ne donja granica; plafon uvek pobeđuje, doza može biti 0 (F7.4) | 13.2, 14: "tolerisano" = donja granica volumena | Prethodna bezbolna doza nije garancija da je ista doza danas bezbedna (F17) |
| D12 | Lakat test vuče: upisuje se `observed` i prijavljeni RIR; `estimated = observed + RIR` je samo procena, a training max je konzervativan (podrazumevano `observed`) (F2.6, F19.2) | 13.3: upiši `rezultat + 2` | Submaksimalni rezultat se ne predstavlja kao izmereni max |
| D13 | U lakat režimu (bilo koja L faza, i L4) penalty serije i jurenje ponavljanja po svaku cenu su zabranjeni; penalty → ravne 70% Zs (F14.1) | 13.2: MAX zabranjen L0–L3 | PRD v2: u režimu povrede nema kaznenih serija |

---

## 5. Tok korisnika

```
Otključavanje (biometrija ili PIN telefona, F1)
  └─ "Danas" iz sačuvanog stanja određuje jednu sledeću akciju (F13.1)

Nema aktivnog makrociklusa → vođeni onboarding (F13), autosave posle svakog koraka
  1. Tri pitanja o ciljevima → predlog prioriteta (potvrdi / izmeni)
  2. Trenutno stanje: ograničenja, povreda laktova (+ disclaimer), oprema, slabe mišićne grupe
  3. (ako lakat) tolerisana doza po vežbi
  4. Raspored (podrazumevani 5-dnevni, može izmena) i horizont (12 / 26 / 52 ned.)
  5. Predlog makrociklusa + prvi challenge → jedna potvrda
  6. Backup: folder i backup lozinka (može "Kasnije", F12)
  → ciklus u statusu `testing/calibrating`

Test nedelja (samo potrebni testovi, F19) → unos rezultata dan po dan → "Zaključaj rezultate"
  → generiše se plan (razvoj + prelaz + retest) → status `training`

Danas: check-in → trening (čekiranje, tajmeri) → kratak post-workout unos → (lakat) bol log
  ├─ dnevna korekcija se prikazuje sa razlogom pre početka (F16.2)
  ├─ "Prijavi problem" → lakat režim ili pooštravanje odmah (F17)
  └─ predlog (L/P faza, reaktivni deload, training max) → jedna potvrda → preračun budućih dana

Prelaz (deload / taper) → spremnost za retest (F18.2) → retest (može parcijalan)
  → evaluacija → preporučeni naredni challenge → "Nastavi" (F14.3)
  → nastavak makrociklusa (retest = test sledećeg ciklusa) ili završna evaluacija

Navigacija: Danas · Plan · Napredak · Podešavanja (F22)
```

---

## 6. Funkcionalni zahtevi

Format: zahtev → **PK** (prihvatni kriterijumi).

### F1. Zaključavanje aplikacije
- F1.1 Nema naloga, registracije, lozinke aplikacije, TOTP-a ni sesija. Pristup podacima štiti sistemsko otključavanje (`BiometricPrompt`): jaka biometrija ili PIN / šablon / lozinka telefona (DECISIONS D74).
- F1.2 Otključavanje se traži pri pokretanju i pri povratku iz pozadine posle podesivog vremena (podrazumevano 5 min; F11).
- F1.3 Lokalna baza je šifrovana, a ključ se otvara tek posle uspešnog otključavanja (DECISIONS D73).
- F1.4 Ako telefon nema podešeno zaključavanje ekrana, aplikacija ne otvara podatke i prikazuje uputstvo kako da se podesi.
- F1.5 Neuspele pokušaje i privremenu blokadu rešava sistem. Aplikacija nema sopstveni rate limit ni lockout.
- F1.6 Ekrani sa zdravstvenim podacima se ne vide u pregledu skorašnjih aplikacija ni na snimku ekrana (`FLAG_SECURE`). Notifikacije na zaključanom ekranu nemaju zdravstvene podatke (samo npr. "Vreme je za check-in").
- **PK:** bez uspešnog otključavanja nijedan ekran ne prikazuje podatke. Posle isteka vremena u pozadini otključavanje se traži ponovo. Pregled skorašnjih aplikacija ne prikazuje sadržaj. Aplikacija nema mrežnu dozvolu.

### F2. Vođena test nedelja
- F2.1 Puna test nedelja ide po **Sistem 2.2** (Dan 1–6 testovi, Dan 7 odmor), sa uputstvima po testu (bez/sa zastajanjem, beep protokol Sistem 2.3). Lista testova je **dinamička**: wizard sastavlja samo potrebne testove (F19.1).
- F2.2 Unos rezultata za svaki test (`observed`, F19.2). Rezultat može da se izmeni dok rezultati nisu zaključani.
- F2.3 **Beep test** ima ugrađen tajmer (F6.3), a rezultat se upisuje automatski kao poslednji završeni nivo (može ručna korekcija).
- F2.4 **Guma i minimumi (Sistem 2.4):** ako je Z, Zs, N ili P < 5, S < 15 ili A < 10, aplikacija traži ponovni test sa gumom i oznaku gume (tekst, npr. "crvena"). Ta guma je deo protokola testa (F19.1), pamti se i prikazuje uz sve vežbe iz te baze kroz ceo ciklus.
- F2.5 **Izvedeni maxevi** za netestirano (Sistem 3): `N = ⌈0.8 × Z⌉`, `Zs = ⌈1.1 × Z⌉`, `Ps = ⌈1.2 × P⌉`. Ns se ne koristi. BUR je potreban samo za Beast (ako nedostaje: Beast EMOM sa burpijem koristi fiksno 5 ponavljanja). AZ < 5 ili prazno znači plan "bez apsolutnog zgiba". Izvedene vrednosti su vidljivo označene i nikad se ne prikazuju kao izmereni rekord.
- F2.6 **Lakat varijanta test nedelje** (ako je `elbow_mode`, F17):
  - vuča (Z, N, A) se testira **submaksimalno**, sa ciljem najmanje 2 RIR (1 RIR samo ako je izričito dozvoljeno i nema simptoma), i prekida se ranije pri pogoršanju, lošoj formi ili neizvesnosti. Upisuju se `observed` i prijavljeni RIR; training max je konzervativan (D12, F19.2). Ovo se ne zove "tehnički otkaz",
  - ne testira se: AZ, Zs, Ns, P, Ps, beep Z, beep P (Zs se izvodi iz Z). P test je `deferred` dok P faza ne dozvoljava,
  - testovi se raspoređuju samo na dozvoljene upper slotove rasporeda, nikad dva dana vuče zaredom,
  - bez maxa P plan radi zamene od S (P faza po F7.6).
- F2.7 "Zaključaj rezultate" pokreće generisanje (F3). Test zapisi (`observed`) se posle toga ne menjaju. Training max se menja samo potvrđenom revizijom (F19.3). Retest može biti parcijalan: pojedinačni test može ostati `deferred` (F18.2).
- **PK:** maxevi Letnjeg iz Sistema 7.1 (AZ 11, Z 45, …) uneti ručno daju plan čiji golden dani odgovaraju Sistemu (TECH.md, testiranje).

### F3. Generisanje plana
- F3.1 **Legacy pipeline** tačno po Sistemu 14: šablon (cilj) → mapiranje na raspored → % iz plana → I plafon → V (serije) → F → pauze → zamene vežbi (13.5) i P faza (13.6) → ceil. U adaptivnom planu ovaj pipeline je jedan korak pipeline-a F21.1, posle kog idu specijalizacija, prelazi, readiness, budžet (F15) i finalni validator.
- F3.2 **Formula** `reps = ⌈p × baza[vežba]⌉` (Sistem 1), baze po Sistemu 3, silazne serije odozdo (1.3), piramide i lestvice po vrhu ili ukupnom volumenu (4D), pauze po Sistemu 5. U adaptivnom planu baza je `training_max` (F19.2); u golden testovima to je zaključani test. Zaokruživanje po D4.
- F3.3 **Deload** (Sistem 9.2–9.3) se računa iz maxeva ciklusa (starih), uz prilagođavanje po šablonu (9.4), i to je baseline prelaza; adaptivna pravila su u F18. **Retest** je po Sistemu 9.5, uz spremnost i parcijalni retest (F18.2). Burpi test se dodaje samo ako je sledeći planirani ciklus u makrociklusu Izdržljivost (F14.2, F19.1).
- F3.4 **Mapiranje na raspored** (Sistem 13.7, uopšteno):
  - Raspored je 7 dana, svaki `upper` / `noge` / `odmor`. Dozvoljeno je 2–4 upper i 1–2 dana nogu. U lakat režimu dva upper dana ne smeju biti zaredom, ni preko granice nedelje (NED → PON).
  - Svaki šablon ima **prioritetnu listu upper dana**. Kad ima više upper dana nego slotova, poslednji slot ih **naizmenično deli po nedeljama** (neparne nedelje prvi, parne drugi), a izostavljeni dan se **ne prebacuje**.

    | Šablon | Slot 1 (posle odmora) | Slot 2 | Slot 3 (naizmenično) |
    |---|---|---|---|
    | Letnji | Teški dan (D1) | Superset/kompleks (D3) | EMOM (D6) / Piramide (D4) |
    | Beast ned. 2–3 | D8-tip (AZ + lestvice) | D10-tip (teški 70–75%) | D12-tip (AZ MAX + volumen) |
    | Beast ned. 4+ | Dan 1 (talas) | Dan 3 (teški 70–75%) | Dan 4 (EMOM + burpi) / Dan 6 (kompleks) |
    | Zimski | Dan 1 (tempo + top; MAXXING: top Zs + TH/BH) | Dan 4 (myo; MAXXING: penalty serije, van slota 1 → ravne 70% Zs) | Dan 6 (EMOM krug) / Dan 3 (active rest; MAXXING: JR + piramide) |

  - Dani nogu se mapiraju redom na slotove nogu. Kad ima više slotova nego dana šablona, višak slotova su odmor.
  - **Najteži hvat** (AZ, top serije ≥ 80% Zs/Ps, MAX, myo, penalty) ide samo na slot 1. Kad dan sa najtežim hvatom padne na drugi slot (npr. Zimski Dan 4 na slotu 2), teški stimulus se na **istom danu** spušta na submaksimalnu varijantu (myo → ravne 70/60/50%, penalty → ravne 70% Zs) ili izostavlja; ne premešta se i ne duplira. Na upper slotu koji je **dan pre** slota 1 važi plafon vuče 75%: AZ ×MAX i lestvice do otkaza postaju 2×70% AZ, a myo postaje ravne serije 70/60/50%.
  - U lakat režimu L0–L2 slot 3 je **samo EMOM** sa intervalom ≥ 60s (Sistem 13.7).
  - Uloge dana (F15.1) su oznake i pravila lokalnog budžeta nad ovim mapiranjem, ne dodatni šabloni.
- F3.5 **Fiksne stavke:** "Rehab podlaktice" (tekst) uveče posle upper slota 1 i 2, "Prehab ramena" (tekst) uz dane nogu. Obe se mogu isključiti u podešavanjima (F11).
- F3.6 **ABS/HIIT** blokovi po F8.
- F3.7 Plan se **čuva u lokalnoj bazi** kao gotov snapshot (dani → blokovi → stavke sa izračunatim brojevima), u tri nivoa: baseline, odobrene revizije budućih dana i stvarno izvršenje (F21.2). Prikaz nikad ne pokreće ponovno generisanje.
- F3.8 **Determinizam:** isti ulaz (rezultati i training max, cilj, raspored, faze, tolerisano, istorija, datum procene, verzija engine-a i pravila) daje identičan plan (F21.3).
- **PK:** za svaku stavku u bazi postoje baza, procenat, rezultat i poreklo svake izmene, i legacy `⌈p × baza⌉` se poklapa. Nijedan izostavljeni blok se ne pojavljuje na drugom danu. Nijedna konačna stavka ne prelazi važeći plafon, a budžet obuhvata sve stimuluse (F15.2).

### F4. Prikaz plana
- F4.1 **Danas** (početni ekran): jedna dominantna akcija (F22), današnji dan sa blokovima i stavkama, tip pauze, dugme za tajmer i eventualna dnevna korekcija sa razlogom ("Danas 2 serije manje zbog umora"). Za dan odmora prikazuje "Odmor", eventualni jutarnji bol log i sledeći trening.
- F4.2 **Nedelja:** 7 dana sa statusom (planiran / prilagođen / završen / delimično / preskočen) i oznakom faze (blok, uloga dana, L/P faza).
- F4.3 **Plan:** makrociklus → ciklus → nedelja, sa stvarnim i okvirnim datumima (test, razvoj, lakat deload, deload/taper, retest, bridge) i napretkom (F22).
- F4.4 Svaka stavka može da se otvori i prikaže formulu, npr. `⌈60% × Z 45⌉ = 27`, plus oznaku gume, zamene ("umesto propadanja: P1 zadržaj na pola puta") i svake izmene (razlog, prethodna i nova doza). Kad je baza training max, formula to kaže ("TM"), a procenat se ne predstavlja kao % stvarnog maksimuma.
- F4.5 Notacija: `5 × 27`, `30 / 27 / 24 / 21 / 18`, piramide `1…14…1`, "/n" = po nozi, pauze "300s", "Do 90s", "min", "EMOM 40s × 15", "5s po pon.", "RIR 2", "2 × 12–20, 4 kg".
- **PK:** "Danas" se učitava iz sačuvanog plana, bez ponovnog generisanja. Prikaz razlikuje `baseline planned`, `adjusted planned` i `actual` (F16.3).

### F5. Praćenje izvršenja
- F5.1 Čekiranje svake serije jednim tapom. Podrazumevani broj je ciljni, a stvarni broj može da se izmeni (izmena ne resetuje tajmer). Za accessories se beleže i kg po bučici, visina oslonca (cm) i varijanta (F20.3).
- F5.2 Status dana: automatski `delimicno` / `zavrsen` po čekiranim serijama, ručno `preskocen`. Preskočene serije i dani imaju obavezan razlog: vreme, oprema, umor, bol, drugo.
- F5.3 Za piramide, lestvice, TH/BH i EMOM se čekira svaki "stepenik", deo ili krug kao serija.
- F5.4 Pregled napretka: ukupan volumen po obrascu (vuča / potisak / noge, Sistem 12.1) po nedeljama, baseline / adjusted / actual. Namerno smanjena sesija nije neuspeh na originalnom planu.
- F5.5 Posle treninga kratak unos po F16.1 (RIR, session RPE, trajanje, bol).
- **PK:** čekiranje radi bez mreže. Dupli tap ili ubijen proces ne pravi duplikat serije (F22.1).

### F6. Tajmeri
- F6.1 **Pauza:** automatski start posle čekiranja serije, sa trajanjem iz plana. "Do Xs" odbrojava do X, "min" meri proteklo vreme, "5s po pon." računa iz broja ponavljanja.
- F6.2 **EMOM:** interval i broj krugova iz plana, prikaz trenutne vežbe ili para, zvuk na početku intervala i 3-2-1 upozorenje.
- F6.3 **Beep test:** intervali Z 60s, S 30s, P 45s. Nivo n traži n ponavljanja. Dugme "nisam stigao" završava test i upisuje poslednji završeni nivo.
- F6.4 Zvuk i vibracija (može se isključiti), ekran ostaje upaljen tokom treninga. Tajmer ostaje tačan i kad je aplikacija u pozadini ili je ekran zaključan: radi kao foreground servis sa notifikacijom koja prikazuje preostalo vreme (DECISIONS D76).
- F6.5 Sigurnosni stop je dostupan i iz ekrana tajmera (F22).

### F7. Režim "Povreda laktova"
- F7.1 Uključuje se u onboardingu ili **bilo kad** (Danas → Prijavi problem), i može se pooštriti bilo kad; restrikcije važe odmah, i za tekući dan (D7). Isključivanje i prelaz na višu fazu traže potvrdu i ispunjene kriterijume (F7.8, F17). Istorija uključivanja i faza se čuva po datumu.
- F7.2 **Početne faze: L0 i P0** kad nema pouzdane prethodne faze (D5). Ako je lakat režim bio aktivan ranije, nastavlja se od **poslednje potvrđene** L i P faze samo kad je to bezbedno (nema pogoršanja, postoji svež bol log); inače konzervativnija faza. L i P faze se prenose između ciklusa i ostaju nezavisne. Ovo se prikazuje pri uključivanju.
- F7.3 **L faze** po Sistemu 13.2: V faktor po obrascu, I plafon, F, faktor pauze i zabrane. Primena po 13.3:
  - serije: `max(2, round(serije × V))` (legacy pravilo); finalni validator može spustiti na 1 ili 0 kad plafon, budžet ili simptomi to traže (F17, F21.1),
  - piramide: vrh × √V,
  - EMOM: broj serija × V, interval × faktor pauze,
  - procenat: `min(%, plafon)`.
- F7.4 **Tolerisana doza** (onboarding, može se menjati u podešavanjima): po vežbi `reps po seriji` i/ili `ukupno po treningu` (npr. zgib 5/seriji, australijski 10/seriji, sklek piramida 170 ukupno).
  - To je **referentna doza** (`tolerated_reference`), uslovljena varijantom, kontekstom i nedavnom reakcijom, a **ne donja granica** (D11). Konačna doza je ≤ najstrožeg važećeg plafona i može biti 0.
  - Nedeljni rast po vežbi je ograničen na +15% u odnosu na prethodnu nedelju; to je gornji plafon, ne cilj (F15.2).
- F7.5 **Zamene vežbi** po Sistemu 13.5 (chin-up → neutralni, široki/nathvat → neutralni ili australijski, skullcrusher → incline sklek, AZ → izbačen do L4, zgib sa max < 8 → zgib sa gumom, BH → TH u L0–L1).
- F7.6 **Propadanje P0–P4** po Sistemu 13.6: svaka vežba iz porodice propadanja (propadanje, propadanje na šipci, bench dips, skullcrusher) se zamenjuje pred-vežbom iz trenutne P faze. Struktura dana ostaje ista. Skullcrusher se vraća tek u P4, a bench dips i propadanje na šipci tek kad je P4 stabilan 2 nedelje.
- F7.7 **Bol log:**
  - unos **posle treninga** i **sutradan ujutru** (podsetnik na "Danas" i lokalna notifikacija ujutru, F11),
  - skala 0–10, posebno **levi/desni** lakat i **spolja (teniski) / unutra (golferski)**, opciono vežba, funkcionalnost/ROM i beleška,
  - odluka se donosi po **gorem laktu**.
- F7.8 **Predlog faze** po Sistemu 13.4, posle minimalnog trajanja (2 nedelje):
  - ≤ 3 tokom i isto ili bolje sutradan → **napred**,
  - 4–5 ili malo gore pa prođe do podne → **ponovi**,
  - > 5 ili gore ceo dan → **nazad**: L faza jednu nazad (ili L0); P faza jednu nazad, nikad automatski na P0 iz P2–P4.

  Za **napred** nije dovoljan jedan rezultat ≤ 3: traže se i stabilna tolerancija tokom i narednog dana, funkcionalnost/ROM, planirana doza izvedena uz tehniku, bez nepovoljnog trenda, i dovoljno potpuni podaci (bez jutarnjeg bol loga nema progresije, AT12). **Nazad** ne čeka minimum: pri pogoršanju se lokalno opterećenje smanjuje odmah, a pokret se može pauzirati (F17). L i P faze se predlažu nezavisno. Predlog prikazuje obrazloženje (koji unosi su ga izazvali). Pragovi bola su operativni signali, ne garancija bezbednosti.
- F7.9 **Potvrda** predloga kreira reviziju i preračunava plan od prvog nezapočetog dana. Prošli dani i čekirane serije ostaju netaknuti. Sigurnosno smanjenje i stop važe odmah, i za buduće serije tekućeg dana, bez potvrde (beleže se kao prekinuto, istorija se ne prepisuje). Stara verzija budućih dana ostaje u istoriji (DB.md).
- F7.10 **Lakat deload** (D6): posle svake 3 razvojne nedelje ubacuje se nedelja koja je sledeća nedelja šablona, računata sa modifikatorom koji je **najstroži** od trenutne L/P faze, tolerisane doze i L1 plafona. Zatim se ta ista nedelja šablona radi normalno (šablon pauzira, ciklus je duži za 1 nedelju). Deload ne menja stvarnu fazu, L0 nikad ne postaje L1 kroz rasterećenje, a lakat i završni deload se ne dupliraju kad se preklapaju (F18.1).
- F7.11 Kad L4 prođe bez bola, plan ide normalno (plafoni 100%), a lakat deload nedelje ostaju dok je `elbow_mode` uključen.
- **PK:** u L0 nijedna vuča nije > 60%, nema AZ/MAX/top/myo/penalty/chin-up/skullcrusher, EMOM interval je ≥ 60s, nema dva dana vuče zaredom. U P0 nema nijednog propadanja. Nijedan zabranjeni pokret ne ostaje u ABS/HIIT, supersetu, active restu ili accessory bloku. Pri konfliktu tolerisane doze i plafona pobeđuje plafon. L0 deload nikad ne koristi L1 dozu.

### F8. ABS / HIIT (dizajnirano, nije iz podataka)
- F8.1 Biblioteka u aplikaciji. Vežbe su bez opreme ili sa šipkom, a brojevi su fiksni (ne računaju se iz maxeva).
  - **ABS nivoi 1–6:** 4–6 vežbi u krugu (npr. crunch, reverse crunch, plank na podlakticama, dead bug, hollow hold, russian twist, podizanje nogu u visu), 2–3 kruga. Nivo podiže ponavljanja/vreme i broj krugova.
  - **HIIT nivoi 1–3:** intervali 30/30 → 40/20 → 45/15 s, 6–10 rundi (jumping jacks, high knees, mountain climbers, skater, burpi).
- F8.2 **Raspored** (Sistem 4I):
  - Letnji: ABS posle svakog upper dana osim piramida, HIIT posle dana nogu.
  - Beast: ABS posle upper slota 1 i 2.
  - Zimski: ABS-HIIT posle dana nogu. Ned. 4–5 i ned. 7 su 2 kruga sa pauzom 2–3 min, ned. 6 jedan krug (po podacima, MAXXING D37/D40).
  - Deload: ABS lagano (nivo 1) na D2, HIIT pola na D9.
- F8.3 Nivo raste na svake 2 nedelje (ABS 1→…, HIIT 1→3) i resetuje se na nivo 1–2 u novom ciklusu.
- F8.4 **Lakat režim:** bez visa (podizanje nogu u visu, toes-to-bar) pre L3. U L0–L1 burpi postaje polu-burpi bez skleka.
- F8.5 ABS/HIIT ulaze u dnevni i nedeljni budžet (F15.2). Žut readiness može izostaviti HIIT (F16.2), deload/taper ih smanjuju (F18.1), a finalni validator proverava zabranjene pokrete i u njima (AT28).

### F9. Rehab / prehab
- Tekstualne stavke "Rehab podlaktice" i "Prehab ramena" (F3.5), bez vežbi i brojeva, dok se ne definiše stručno odobren plan. Tekst je moguće urediti u podešavanjima.
- Ako je doza uneta, beleži se u budžetu; ako nije, ne pretpostavlja se da rehab ima nulto opterećenje (F17).

### F10. Istorija
- Lista završenih ciklusa i makrociklusa: cilj, šablon, datumi, lakat režim, rezultati pre i posle (razlika i %, samo uporedivi protokoli, F19.1), procenat odrađenih serija (baseline / adjusted / actual), prioriteti i broj razvojnih nedelja po cilju.
- Otvaranje starog ciklusa u režimu samo za čitanje.
- Dugoročna analitika je na ekranu Napredak (F22).
- Izvoz svih podataka u čitljiv JSON fajl (kroz sistemski picker), uz potvrdu i upozorenje da fajl **nije šifrovan**. Za čuvanje podataka služi šifrovan backup (F12).

### F11. Podešavanja
- **Trening:** raspored (važi za **sledeći** ciklus; aktivni ciklus ima snapshot), oprema, prioriteti ciljeva, mišićne grupe (F20.1), trenutno stanje i ograničenja, tolerisana doza (u lakat režimu se primenjuje na sledeće preračunavanje), rehab/prehab uključeno ili isključeno i tekst. Promena se primenjuje na buduće stavke uz pregled posledica.
- **Napredno** (sekundarno): pragovi heuristika (F16, F20.2) i prikaz formula.
- **Zvuk i vibracija** tajmera.
- **Podsetnici** (lokalne notifikacije, DECISIONS D76): check-in (vreme, samo trening dani), jutarnji bol log (vreme, posle upper dana u lakat režimu), podsetnik za backup kad nije podešen ili je zastareo. Svaki se može isključiti.
- **Zaključavanje:** vreme posle kog se traži ponovno otključavanje (odmah, 1, 5, 15 min; podrazumevano 5 min) (F1.2).
- **Backup:** folder (sistemski picker), backup lozinka (podešavanje i promena), automatski nedeljni backup (uključeno/isključeno), "Napravi backup sada", "Vrati iz backupa", datum i status poslednjeg backupa (F12).
- **Podaci:** izvoz JSON (F10), brisanje svih podataka (uz potvrdu unosom reči, nepovratno).

### F12. Lokalni rad i backup
- F12.1 **Uvek offline.** Svi podaci su u šifrovanoj lokalnoj bazi (DECISIONS D73). Generisanje, preračun, check-in, tajmeri i podešavanja rade bez mreže. Nema servera, naloga ni sinhronizacije, a aplikacija ne traži mrežnu dozvolu (DECISIONS D71).
- F12.2 **Backup** je jedan šifrovan fajl: sve tabele, verzija šeme i verzija engine-a. Šifruje se **backup lozinkom** (Argon2id → AES-256-GCM), nezavisno od ključa telefona, pa se otvara i na novom telefonu (DECISIONS D75).
- F12.3 **Odredište** bira korisnik sistemskim pickerom (Storage Access Framework), npr. folder na svom Google Drive-u. Aplikacija pamti dozvolu za taj folder; upload na Drive radi Drive aplikacija, ne ova.
- F12.4 **Automatski nedeljni backup** + ručno dugme. Svaki backup je novi fajl sa datumom u imenu; aplikacija ne briše stare fajlove. Ako je backup dospeo dok je baza zaključana, radi se najkasnije odmah posle sledećeg otključavanja.
- F12.5 **Status:** datum poslednjeg uspešnog backupa je uvek vidljiv u Podešavanjima. Neuspeh (folder nedostupan, dozvola opozvana, nema mesta) daje jasnu poruku na "Danas" i notifikaciju. Bez uspešnog backupa duže od 14 dana, "Danas" prikazuje upozorenje dok se ne napravi novi.
- F12.6 **Backup lozinka:** unosi se dvaput, najmanje 12 znakova, uz upozorenje da se **ne može povratiti** (preporuka: menadžer lozinki). Za automatski backup se čuva umotana ključem iz Keystore-a. Promena lozinke važi za sledeće fajlove; stari fajlovi ostaju šifrovani starom.
- F12.7 **Restore:** izbor fajla → unos lozinke → pregled (datum, verzija šeme, broj ciklusa, poslednji trening) → potvrda. Restore zamenjuje sve lokalne podatke u jednoj transakciji. Stariji format se migrira, a fajl novijeg formata od aplikacije se odbija sa porukom. Restore se nudi i u prvom pokretanju ("Imam backup") i kad lokalna baza ne može da se otvori (§9).
- F12.8 Sistemski Android backup je isključen (`allowBackup=false`); jedini backup je ovaj.
- **PK:** backup napravljen na jednom telefonu vraća se na čistoj instalaciji na drugom uz lozinku i daje identične podatke. Pogrešna lozinka ili oštećen fajl ne menjaju lokalne podatke. Prekid restore-a ne ostavlja polovične podatke. Aplikacija radi kompletno u režimu rada u avionu.

---

## 7. Nefunkcionalni zahtevi

| Oblast | Zahtev |
|---|---|
| Platforma | Android 14+ (minSdk 34), jedan telefon, potpisan release APK van Google Play-a (DECISIONS D76, D77) |
| Bezbednost i privatnost | Baza šifrovana SQLCipher-om, ključ zaštićen Android Keystore-om; otključavanje `BiometricPrompt`; `FLAG_SECURE` na ekranima sa zdravstvenim podacima; bez mrežne dozvole; bez analitike, reklama i crash reporting servisa trećih strana; `allowBackup=false`; notifikacije bez zdravstvenih podataka; backup šifrovan lozinkom; validacija svakog ulaza na granici UI → domen |
| Performanse (na telefonu) | "Danas" < 1 s posle otključavanja; generisanje ciklusa < 2 s; preračun posle potvrde < 1 s; tajmer odstupa < 1 s i u pozadini; UI bez zastajkivanja tokom treninga |
| Baterija | Pozadinski rad samo za nedeljni backup i podsetnike; foreground servis samo dok traje tajmer |
| Pouzdanost | Plan je snapshot; promena engine-a ne menja postojeće planove (`engine_version`); svaka potvrda je jedna transakcija; lokalne tranzicije su idempotentne; posle ubijanja procesa stanje se vraća (wizard, aktivan trening, tajmer) |
| Dostupnost i UI | Mobile-first (360dp+), dodirne mete ≥ 48dp, kontrast WCAG AA, tamna tema, tekst uvek uz boju/ikonu, podrška za sistemsku veličinu fonta i TalkBack (F22.2) |
| Jezik | Srpski (latinica) u celom UI-u; datumi `sr-Latn`, vremenska zona telefona (podrazumevano `Europe/Belgrade`) |
| Testabilnost | Engine je čist Kotlin modul bez I/O, pokriven JUnit 5 testovima: golden, paritet sa zamrznutim TS engine-om i property-based testovi (F23) |

---

## 8. Van opsega
- Server, nalog, prijava, sinhronizacija, više uređaja, više korisnika, javna registracija.
- Web verzija (`web/` je zamrznut), iOS, Google Play.
- Health Connect i pametni satovi u MVP (model podataka ima `source` polje za kasniju integraciju, F16.1).
- AI/LLM generisanje i saveti, eksterni servisi kao preduslov za rad.
- Sistem ishrane. Dozvoljena je minimalna evidencija accessory kilograma i opcionih telesnih mera (F19.1, F20.4).
- Video uputstva, deljenje planova, push sa servera (lokalne notifikacije jesu u opsegu, F11).
- Migracija iz web verzije i uvoz legacy planova (DECISIONS D79).
- Kompletan bodybuilding engine i opšti weighted calisthenics katalog (Phase 2, F20.4).

## 9. Rizici i pretpostavke

| Rizik / pretpostavka | Uticaj | Mera |
|---|---|---|
| Gubitak ili kvar telefona bez backupa | Gubitak svih podataka | Backup u onboardingu, automatski nedeljno, upozorenje posle 14 dana bez backupa (F12) |
| Zaboravljena backup lozinka | Backup fajlovi su nepovratni (namerno, nema oporavka) | Upozorenje i dupli unos pri podešavanju; preporuka menadžera lozinki; lokalni podaci ostaju, pa se odmah pravi novi backup novom lozinkom |
| Gubitak Keystore ključa (reset telefona, uklonjeno zaključavanje ekrana, promena biometrije) | Lokalna baza ne može da se otvori | Aplikacija prepoznaje stanje i nudi restore iz backupa; ključ se ne poništava dodavanjem novog otiska (TECH.md) |
| Gubitak keystore-a za potpis APK-a | Update preko postojeće instalacije nije moguć; reinstalacija briše podatke | Keystore se čuva van gita i van telefona; pre reinstalacije backup (DECISIONS D77) |
| Android ubija proces ili kasni tajmer (Doze, optimizacija baterije) | Netačan tajmer, propušten podsetnik | Foreground servis za tajmere, tačni alarmi za podsetnike, uputstvo za izuzeće od optimizacije baterije |
| Drive upload kasni (nema mreže) | Fajl je zapisan, ali još nije na Drive-u | Status kaže "zapisano u folder", ne "na serveru"; više nedeljnih fajlova |
| Kotlin port engine-a odstupa od TS engine-a | Pogrešni brojevi | Golden testovi + paritet JSON fixture-ima iz zamrznutog TS engine-a (DECISIONS D72) |
| ABS/HIIT nisu iz podataka (Zimski MAXXING faza jeste) | Moguća neoptimalnost | Jasno označeno u UI-u; parametri u jednom fajlu šablona |
| v2 heuristike (readiness, deload, deficit, specijalizacija) nisu validirane | Moguća pogrešna doza | Konzervativni default-i, podesivi pragovi, objašnjenje svake odluke, kalibracija na stvarnim sesijama bez povećanja rizika (§25, Sprint 4) |
| Izvedeni maxevi (Zs = 1.1 Z, Ps = 1.2 P) su proseci iz 3 skupa podataka | ±1–3 pon. na top serijama | Preporuka u UI-u da se Zs/Ps testiraju |
| Mapiranje 6→5 dana izostavlja blokove | Manje volumena | Namerno (Sistem 13.7), vidljivo u nedeljnom prikazu |
| Ceil umesto klasičnog zaokruživanja | ±1 pon. naspram originala | Dokumentovano (Sistem 1.2), golden testovi sa tolerancijom samo za izuzetke iz Sistema 11 |

## 10. Rečnik
Vidi Sistem 15. Dodatno:
- **makrociklus** = dugoročni plan sa horizontom (12 / 26 / 52 ned.) i redosledom ciklusa; **ciklus** (mezociklus, challenge) = test + razvoj + prelaz + retest; **mikrociklus** = 7 dana.
- **slot** = dan u tvom rasporedu; **uloga dana** = oznaka slota (F15.1); **pred-teški slot** = upper slot dan pre slota 1 (F3.4).
- **lakat deload** = dodatna nedelja rasterećenja posle 3 razvojne (F7.10); **taper** = smanjenje zamora pred retest; **bridge** = pomoćna faza kontrolisanog rada bez maksimalnih testova (F14.3).
- **observed / estimated / training max** = izmereno, procenjeno i baza za plan (F19.2); **RIR** = ponavljanja u rezervi; **session RPE** = subjektivni napor treninga 1–10.
- **readiness** = dnevna spremnost iz check-in-a (F16); **baseline / adjusted / actual** = originalni plan, odobreni prilagođeni plan i stvarno izvršenje.
- **backup lozinka** = lozinka kojom se šifruje backup fajl, nezavisna od zaključavanja telefona (F12.6).

---

# PRD v2: adaptivna periodizacija i personalizacija

> §11–27 proširuju v1. Gde je zahtev u konfliktu sa v1, važi v2, a v1 delovi su već usklađeni (§23). Originalni šabloni, procenti, test protokoli i golden testovi ostaju verzionisana pravila engine-a.

## 11. Cilj i principi sistema

Aplikacija prelazi iz generatora izolovanih challenga u sistem za planiranje, izvršavanje i adaptaciju treninga. Korisnik kroz jednostavna pitanja definiše šta želi da postigne; engine predlaže prioritete, makrociklus, naredni challenge, potrebne testove i svakodnevni trening. Korisnik ne bira procente, formule ili metode periodizacije da bi započeo trening.

**Model:** hibridna blok-talasasta periodizacija, sa progresijom prema individualnim testovima, sistemskom autoregulacijom i paralelnim rehabilitacionim tokom. Challenge šabloni zadržavaju izvorni karakter high-reps kalistenike; njihovo mapiranje na ciljeve (§3) je produktna pretpostavka.

Hijerarhija:

| Nivo | Funkcija |
|---|---|
| Makrociklus | Dugoročni ciljevi, okvirni rok, redosled i balans razvojnih blokova |
| Mezociklus / challenge ciklus | Jedan dominantan cilj, trening faze, rasterećenje i evaluacija; po potrebi sadrži više kraćih razvojnih blokova |
| Mikrociklus | Sedam dana, raspored stimulusa i oporavka |
| Trenažna jedinica | Konkretne vežbe, ponavljanja, serije, pauze, tempo, RIR i tajmeri |
| Rehabilitacioni tok | Nezavisna L/P progresija kroz sve makrocikluse i mezocikluse |

Prioriteti u konfliktu: bezbednost i medicinska ograničenja > aktivna rehabilitacija > sistemska spremnost > oporavak i tolerisano opterećenje > specifičnost aktivnog cilja > dugoročni balans > preferencije šablona. Nijedan cilj ili korisnički prioritet ne može zaobići hard stop.

Nema AI/LLM servisa. Sve odluke su determinističke, objašnjive i testabilne. Postojeći dnevni planovi se ne menjaju retroaktivno.

## 12. F13: Vođeni onboarding i Macrocycle Builder (MVP)

### F13.1 Jedan sledeći korak

Početni ekran je **Danas**. Aplikacija iz sačuvanog stanja određuje jednu najvažniju akciju, pa korisnik ne traži odgovarajući meni. Ceo tok je u §5.

- Wizard ima autosave, nazad/nastavi, obnovu nedovršenog koraka posle ponovnog otključavanja ili ubijanja procesa i indikator napretka. Svi poznati podaci se prepopunjavaju; korisnik ih ne unosi ponovo.
- Prikazuju se samo pitanja koja utiču na trenutnu odluku. Napredna podešavanja (formule, pragovi, detaljni grafikoni) su sekundarna.
- Kod aktivnog plana korisnik ide direktno na Danas, ne kroz onboarding. Kod dana odmora prikazuje se Odmor, eventualni jutarnji bol log i naredni trening.
- Bez duplih potvrda za istu akciju. Veće promene iz F16/F17 traže jednu potvrdu i objašnjenje; sigurnosni prekid važi odmah.

### F13.2 Ciljevi bez tehničkog žargona

Tri kratka pitanja, sa odgovorima 0–4 (nije bitno → veoma bitno):

1. Koliko želiš da povećaš broj pravilnih zgibova, propadanja i sklekova u jednoj seriji? (`max`)
2. Koliko želiš da poboljšaš sposobnost da uradiš mnogo ponavljanja kroz više serija ili za određeno vreme? (`izdrzljivost`)
3. Koliko ti je bitna mišićna masa i fizički izgled? (`izgled`)

Opcioni nastavak: konkretan rezultat i datum, izbor preferiranih testova, cilj održavanja ili napretka, trenutno najvažniji cilj ako su ocene izjednačene. Ako su sve ocene 0, pita se samo koji je cilj najvažniji ili se nudi balansiran razvoj.

Engine normalizuje ocene u prioritete čiji je zbir 100%, sa largest-remainder za celobrojni prikaz i stabilnim tie-break-om prema odgovoru korisnika. Prikaz je npr. Max 50%, Izgled 30%, Izdržljivost 20%. Korisnik može izmeniti proporcije pre potvrde. Bez preferencije: 34/33/33 uz odabir najvažnijeg cilja ili automatsku procenu na osnovu istorije. Procenti su **prioriteti planiranja**, ne procenti ponavljanja, serija ili mišićnog rasta.

### F13.3 Profil i trajanje

Čuvaju se raspoloživi dani, vreme po treningu, oprema (šipka, razboj, bučice, gume, visina oslonca), aktuelne povrede i poznata ograničenja, tolerisane vežbe i ciljne mišićne grupe. Horizont je 12, 26 ili 52 nedelje, podrazumevano 26. Datum je okvirni horizont, ne obaveza da se sve faze završe do tada. "Imam ograničenja / nije mi dobro" je direktno dostupno, bez ponavljanja celog wizarda.

Podrazumevani raspored: PON upper, UTO noge, SRE odmor, ČET upper, PET noge, SUB upper, NED odmor. Izmena po F3.4 (uključujući pravilo bez uzastopnih upper dana u lakat režimu).

Hashimoto: opcioni podatak služi za kontekst i prikaz upitnika o spremnosti, ne za dijagnozu, izračun hormona, automatski popust na opterećenje ili preporuku terapije. Kod neuređene funkcije štitaste žlezde, novih simptoma ili izričite zabrane treninga, intenzivni trening/test se odlaže i korisnik se upućuje na medicinsku procenu. Kod stabilnog stanja bez tegoba sam naziv dijagnoze ne smanjuje opterećenje.

**PK:** završetak onboarding-a stvara profil, tri prioriteta, makrociklus, predlog prvog ciklusa i tačno jednu narednu akciju. Nastavak prekinutog wizarda ne briše unesene podatke.

## 13. F14: Periodization Engine i izbor challenga (MVP)

### F14.1 Šabloni i faze

Šabloni, razvojne nedelje i merni fokus su u §3.

Zimski ima tri faze iz podataka: Adaptation (D8–21), Endurance (D22–35) i MAXXING (D36–49) (§3.2, Sistem 7.3). MAXXING je rekonstruisan iz podataka i verifikovan golden testovima (DECISIONS D69, D70) i **podrazumevana je i jedina** Zimska verzija. Ranije dizajnirana faza Intenzitet (TS engine 1.0.0) se **ne prenosi** u Android aplikaciju: nema planova koji je koriste (DECISIONS D79), a zapis o njoj ostaje u DECISIONS (D24, D69) i u zamrznutom `web/`. Korisnik ne bira tehničku verziju šablona.

Brojevi drugog vežbača iz podataka se ne prenose kao fiksne vrednosti: sve se računa iz procenata i baza. Penalty serije, rad do otkaza, top serije visokog procenta i izometrija (TH/BH) prolaze bezbednosne filtre (F3.4, F7, F17). U lakat režimu penalty serije i jurenje zadatih ponavljanja po svaku cenu su zabranjeni u svim L fazama (D13): penalty se spušta na ravne 70% Zs, kao van slota 1.

### F14.2 Plan dugoročnog razvoja

Makrociklus sadrži planirane i stvarno izvršene cikluse. Samo prvi aktivirani ciklus dobija kompletan numerički plan iz dostupnih testova; ostali su okvirne faze sa ciljem, očekivanim datumima i statusom `provisional`. Na retestu se generiše naredni plan, ne nagađaju se budući maksimumi.

Inicijalni plan simulira trajanja: početni test 1 nedelja, razvoj 6/7, prelaz 1–2 nedelje (deload/taper), retest 1 nedelja koja je zajednička narednom ciklusu. Računaju se dodatne rasterećujuće nedelje i očekivana odlaganja. Na primer, tri bloka od 6 nedelja + po 1 prelazna nedelja + 4 jedinstvene test nedelje = 25 nedelja, bez dodatnih lakat deload-a; sa po 2 prelazne nedelje = 28. Ako trajanje prelazi horizont, oporavak se ne seče i faze se ne sabijaju: predlaže se manje ciklusa ili produženje. Poslednja evaluacija pripada završnom makrociklusu i može postati početak sledećeg bez novog testiranja.

### F14.3 Deterministički izbor narednog cilja

1. Filtrirati kandidatske šablone prema opremi, rasporedu, L/P fazama, tolerisanoj dozi i mogućnosti ostvarivanja relevantnog stimulusa. Šablon je dozvoljen i uz rehabilitaciju ako postoji bezbedna adaptacija; ako nema, predlaže se premostni blok adaptacije umesto forsiranja challenga.
2. Izračunati koliko je stvarnih razvojnih nedelja svaki cilj do sada imao. Planska alokacija je `priority × (realized_total + prospective_development_weeks)`. Deficit = planska alokacija minus ostvarene razvojne nedelje. Test, deload i odmor ne računaju se kao razvojni rad; maintenance se prikazuje odvojeno, bez lažne preciznosti njegovog efekta.
3. Rangirati po deficitu i potvrđenom prioritetu, uz trend rezultata, pouzdanost merenja, odstupanje od ciljnog roka i odgovor na prethodni blok. Isti cilj se zadržava ako je visok prioritet, napredak pozitivan i oporavak dobar. Cilj se ne menja samo zato što je challenge završen. Kod stagnacije se prvo ispituju oporavak, pridržavanje plana i kvalitet merenja; promena cilja nije automatsko rešenje.
4. Pred ciljni datum testa preferira se specifičan blok, ako je bezbedno i izvodljivo. Nema obavezne sekvence Izgled → Max → Izdržljivost, jer se ove sposobnosti preklapaju. Tie-break pri istom rezultatu: veći prioritet, veći deficit, zatim stabilni redosled kodova.
5. Kandidati koji ne staju u preostalo vreme prikazuju se sa realnim novim datumom. Korisnik potvrđuje samo preporuku i eventualno izmenu ciljeva/roka. Obrazloženje ima najviše 2–3 rečenice, npr. "Max ostaje prioritet i napredovao si uz stabilan oporavak. Sledeći blok zadržava Max i održava izdržljivost."

`bridge/adaptation` je pomoćni režim planiranja, ne četvrti korisnički cilj: 1–2 nedelje kontrolisanog rada, pa ponovna procena; bez maksimalnih testova i bez obaveze povratka u challenge dok kriterijumi nisu ispunjeni.

Promena redosleda, cilja, horizonta i ponavljanje većeg bloka traže potvrdu. Preliminarni budući plan se ažurira bez diranja prošlosti. Ručni izbor drugog dozvoljenog challenga postoji uz prikaz posledica.

### F14.4 Održavanje sekundarnih sposobnosti

Svaki razvojni blok ima dominantan stimulus. Engine zadržava podnošljivu minimalnu dozu za ostale prioritete, prvenstveno kroz preklapajuće blokove šablona, a ne dodavanjem posebnog punog treninga za svaki cilj. Inicijalna struktura:

| Aktivni cilj | Dominantno | Održavanje |
|---|---|---|
| Max | Specifične pravilne duže serije i kvalitet ponavljanja | Submaksimalni volumen, kontrolisana gustina, accessories |
| Izdržljivost | EMOM, kompleks, gustina i ponovljeni napori | Jedan adekvatno odmoren specifičan stimulus, accessories |
| Izgled | Dovoljno zahtevne serije za ciljane mišiće, progresija težine/varijante | Specifične serije skleka/zgiba i podnošljiv rad u vremenu |

Maintenance se ne dodaje ako bi premašio dnevni/nedeljni budžet. U aktivnoj povredi održavanje može biti privremeno nula za konkretan pokret. Aplikacija prikazuje razlog.

**PK:** isti ulaz i verzija pravila daju isti redosled. Tri uzastopna Max ciklusa su dozvoljena. Test/retest ne dupliraju datum. Povreda ne resetuje istoriju. Promena budućeg cilja ne menja odrađene treninge.

## 14. F15: Mikroperiodizacija i budžet opterećenja (MVP)

### F15.1 Uloge dana

| Dan | Uloga | Napomena |
|---|---|---|
| PON Upper 1 | Performance / specifičnost | Najzahtevniji dozvoljeni hvat i serije posle odmora; trening do otkaza nije obavezan |
| UTO Noge 1 | Snaga / kontrola | Bez značajnog zamora hvata; core samo ako je dozvoljen |
| SRE | Odmor | Oporavak, opciona lagana aktivnost |
| ČET Upper 2 | Volumen / hipertrofija | Submaksimalni rad i glavni slot specijalizacije |
| PET Noge 2 | Volumen / izdržljivost | HIIT samo unutar ukupnog budžeta |
| SUB Upper 3 | Gustina / tehnika | Kontrolisani EMOM ili alternativni blok, niži ili umeren lokalni zahtev |
| NED | Odmor | Bez nadoknađivanja propuštenih serija |

Osnova ostaje mapiranje F3.4. Uloge dana su oznake i pravila lokalnog budžeta, ne dodatni šabloni koji dupliraju rad. Pri naizmeničnom EMOM/piramide slotu proverava se stvarni planirani broj ponavljanja, pauze i RIR; mali broj ponavljanja u EMOM-u ne znači mali ukupan napor. Plafon F3.4 za dan pred teški slot ostaje, ali nije jedina kontrola: subota se kontroliše i prema oporavku za ponedeljak.

### F15.2 Budžet i progresija

Za svaki dan i nedelju se odvojeno računa: serije i ponavljanja po vežbi i porodici (vuča/potisak/noge), težina i varijanta, trajanje izometrije, vreme rada/odmora, broj intenzivnih serija, RIR i opciono session RPE × minuti. Izometrija i dodatna težina se ne pretvaraju proizvoljno u ekvivalent ponavljanja. Mišićni budžet je procena direktnih/indirektnih zahtevnih serija; EMOM interval nije isto što i puna hipertrofijska serija. Uračunavaju se active rest, kompleksi, HIIT, dodatne serije, penalty (ako je dozvoljen) i rehabilitacija koja opterećuje iste strukture.

Nedeljni rast u lakat režimu do +15% po vežbi (F7.4) je samo gornji plafon, ne cilj. Dodatno se ograničavaju porodica pokreta i gustina prema stvarno podnetom opterećenju; promena varijante je nova kalibracija. Bez validne baze počinje se konzervativno, bez deljenja nulom. Posle pauze ili propuštene nedelje volumen se ne nadoknađuje.

U istom koraku raste samo jedna glavna dimenzija po vežbi (ponavljanja, serije, težina/težina varijante ili gustina), kad je prethodna doza tolerisana i RIR odgovara planu. Ako izvorni šablon povećava više dimenzija, limiter usporava progresiju uz očuvanje karaktera bloka. Adekvatni odmori između zahtevnih serija imaju prednost nad ciljem gustine.

**PK:** izostavljeni originalni blokovi se ne prebacuju na drugi dan. Sve zamene i accessories ulaze u konačni budžet. Nema automatske nadoknade propuštenog rada.

## 15. F16: Readiness & Recovery Engine (MVP)

### F16.1 Dnevni check-in i post-workout unos

Pre treninga, podrazumevano 15–30 sekundi (DECISIONS D78):
- san: **ručni unos** sati sna i subjektivnog kvaliteta (1–5),
- energija (1–5), umor (1–5), stres (1–5),
- aktuelni bol po relevantnoj regiji (0–10), novi/neuobičajeni simptomi (da/ne).

Jutarnji puls je opciono polje skriveno iza "Više" (ručno merenje, 60 s na zglobu). Poredi se sa ličnom bazom tek kad postoji dovoljno pouzdanih merenja. Nema pametnog sata ni Health Connect integracije u MVP; svaki zapis ima `source` (`manual`, kasnije `health_connect`). Prošireni upitnik se prikazuje samo kad postoji signal problema.

Posle treninga: ostvarene serije i ponavljanja (F5), RIR poslednje relevantne radne serije po glavnoj vežbi, session RPE 1–10, trajanje, bol i sutradan reakcija (F7.7). Kod EMOM-a se beleži da li su intervali završeni bez gubitka tehnike. Kod preskočenih serija razlog je obavezan (F5.2). RIR ranijih serija je opcion; korisnik se ne zatrpava unosima.

### F16.2 Pravila dnevne adaptacije

Za MVP se koriste transparentna pravila, ne fiksni ponderisani medicinski "readiness score". Prvih 7–14 dana se prikuplja lična baza; dok nema dovoljno podataka koriste se konzervativni default-i. Inicijalne heuristike:

| Status | Primer ulaza | Akcija |
|---|---|---|
| Zeleno | Uobičajena energija i oporavak, nema pogoršanja simptoma | Plan ili prethodno odobrena progresija |
| Žuto | Loš san (npr. < 6 h), energija ≤ 2/5, umor ≥ 4/5, stres ≥ 4/5 ili relevantan blag pad performansi | Jedan signal bez pogoršanja: zadržati dozu i proveriti zagrevanje. Više signala ili potvrđen pad: smanjiti planirani volumen okvirno 15–25%, bez otkaza i bez povećanja gustine |
| Crveno | Izražen neuobičajen zamor, akutna bolest/temperatura, značajan gubitak funkcije ili sigurnosni signal | Bez intenzivnog treninga/testa; stop/odmor i uputstvo za procenu |

Lokalni bol je nezavisna kontrola i ne može ga kompenzovati dobar san ili visok readiness signal. Nema prosečnog skora koji sakriva upozorenje. Ako check-in nedostaje, opterećenje se ne povećava; u aktivnom režimu povrede pre provocirajućeg rada traži se bezbednosna provera.

Automatske male izmene: uklanjanje opcionih/accessory serija, smanjenje ciljnih serija ili ponavljanja, produženje pauza, izostavljanje HIIT-a ili zamena unapred odobrenom lakšom vežbom. Razlika i razlog se prikazuju pre početka; korisnik može dodatno smanjiti ili preskočiti, ali ne može prekoračiti sigurnosni plafon. Opterećenje se ne povećava automatski na osnovu jednog dobrog dana.

### F16.3 Trend i eskalacija

Okidač za predlog rasterećenja ili revizije training maxa: najmanje 2 od poslednja 3 relevantna treninga sa lošom tolerancijom, ili više uzastopnih dana jakog zamora, ili pad standardizovanih performansi uz lošiji RIR. Prag performansi je inicijalno 10% ispod uporedivog planiranog učinka, samo pod istim uslovima; ne porede se različiti dani šablona, gume, visine, tempo ili namerno smanjeni treninzi. Nedostatak podataka nije dokaz oporavka. Povreda može tražiti neposrednu regresiju, bez čekanja trenda.

Veće promene (ceo mikrociklus, deload, datum retesta, training max, L/P faza, prekid bloka) traže potvrdu, osim trenutnih sigurnosnih ograničenja koja važe odmah. Ako korisnik odbije predlog, ostaje samo plan koji prolazi hard stop; zabranjeni stimulus se ne vraća. Posle jednog lakšeg treninga raniji veliki volumen se ne vraća automatski, nego kroz postepenu izloženost.

**PK:** dobra energija ne poništava bol; loš san ne menja automatski makrociklus; namerno modifikovana sesija se ne računa kao neuspeh na originalnom planu. Prikaz razlikuje `baseline planned`, `adjusted planned` i `actual`.

## 16. F17: Dynamic Injury & Rehabilitation Engine (MVP, sigurnosni prioritet)

- `elbow_mode` nije zaključan do kraja ciklusa (F7.1). Aktivira se ili pooštrava u bilo kom trenutku (Danas → Prijavi problem). Isključivanje ili prelaz na višu fazu traži potvrdu i ispunjene kriterijume; pri nesigurnosti ostaje konzervativna faza. L i P faze se prenose između ciklusa i ostaju nezavisne. Postoji stanje `paused/assessment_required`.
- Pravila L0–L4/P0–P4 i zabranjene porodice iz Sistema 13 ostaju, ali se svaka zamena, rehab komponenta, decline sklek i lateral raise klasifikuju prema angažovanom tkivu. Isti kriterijumi važe za HIIT, active rest i dodatne vežbe. Nema penalty serija, nasilnog završavanja serija, agresivnog rest-pause/myo ni rada do otkaza u fazama gde nisu bezbedni.
- L/P progresija: vreme (minimum 2 nedelje), stabilna tolerancija tokom i narednog dana, funkcionalnost/ROM, planirana doza uz tehniku, bez nepovoljnog trenda, uz dovoljno potpune podatke (F7.8). Pri pogoršanju se lokalno opterećenje smanjuje odmah i pokret se pauzira, bez čekanja dve nedelje.
- Tolerisana doza je referenca (`tolerated_reference`), ne donja granica (F7.4, D11). Konačna doza ≤ najstroži važeći bezbednosni plafon; može biti nula. Prethodna bezbolna sesija nije trajna potvrda da je ista doza danas bezbedna.
- Lakat test je submaksimalan (F2.6). Test vuče samo na dozvoljenim razdvojenim upper danima, zabrane F2.6 ostaju, P test se odlaže dok nije bezbedan. Potisak i sklek se procenjuju prema P fazi i individualnoj toleranciji; ne pretpostavlja se da je svaki sklek bezbedan.
- **Hard stop:** oštar bol, trnci/utrnulost, nov otok, iznenadna slabost/gubitak funkcije, progresivan ili noćni bol → stop pogođenog rada i preporuka medicinske procene. Bol u grudima, nesvestica, ozbiljno gušenje ili ozbiljne palpitacije sa pratećim simptomima → prekid treninga i hitna medicinska pomoć kad je opravdano. Aplikacija ne postavlja dijagnozu niti zamenjuje fizioterapeuta/endokrinologa.
- Rehabilitacija ostaje tekstualna (F9) dok se ne definiše stručno odobren plan. Plan se može lokalno modifikovati bez prekida bezbednog treninga nogu.

**PK:** prelazak u lakat režim usred ciklusa preračunava samo buduće/neodrađene stavke. Nijedan zabranjeni pokret ne ostaje u ABS/HIIT, supersetu ili accessory bloku. Pri konfliktu tolerisane vrednosti i plafona uvek pobeđuje plafon. L0 rasterećenje nikada ne koristi višu dozu iz L1.

## 17. F18: Adaptive Deload, taper i retest (MVP)

### F18.1 Tipovi prelaznih faza

| Tip | Cilj | Pokretanje |
|---|---|---|
| Planned deload | Rasterećenje posle razvoja, održavanje tehnike | Plan ciklusa |
| Reactive deload | Upravljanje akumuliranim sistemskim zamorom | F16 trend + potvrda |
| Injury deload | Smanjenje lokalnog opterećenja | F17; sigurnosne izmene odmah |
| Pre-test taper | Smanjenje zamora uz očuvanje specifičnosti testa | Pred planirani retest, ako je bezbedan |

Podrazumevana početna struktura su dve nedelje pre retesta (§3.1): prva rasterećenje, druga priprema za test. Posle individualne evaluacije mogu se spojiti u jednu nedelju, produžiti ili podeliti; dve nedelje nisu obavezno optimalne za svaki ciklus. Sistem 9.2–9.5 je baseline (F3.3), a pravila ispod su dodatna ograničenja, ne zamena.

- Planned deload: okvirno 30–50% manje volumena u odnosu na poslednju reprezentativnu, stvarno tolerisanu razvojnu nedelju; bez otkaza, bez agresivnih piramida/penalty/myo, bez progresije gustine. Po potrebi se smanjuje i zahtev varijante/ponavljanja po seriji. Procenat se ne računa od ekstremnog neizvršenog plana.
- Taper: niži ukupan volumen, tolerisani specifični pokreti i kvalitet ostaju, bez treninga do otkaza i napornih intervala. Ako stanje povrede ili oporavka to ne dopušta, prednost ima deload/odlaganje.
- Lakat režim: tačka provere / rasterećenje posle svake tri razvojne nedelje (F7.10). Privremeni modifikator je najstroži od trenutne L/P faze, prethodno tolerisane doze i deload plafona; stvarna L/P faza se ne menja zbog deloada. L0 nikada ne postaje L1 kroz rasterećenje. Lakat i završni deload se ne dupliraju kad se preklapaju, nego se spajaju uz najrestriktivnije pravilo i proveru spremnosti.
- Reaktivna pauza zaustavlja indeks šablona. Na povratku se predlaže ponavljanje prethodne podnošljive ili naredna modifikovana nedelja; propušteni blokovi se ne preskaču i volumen se ne nadoknađuje. Odložene/dodate nedelje produžavaju okvirne datume makrociklusa.

### F18.2 Spremnost za retest

Pre retesta se traži check-in i pregled poslednjih relevantnih sesija. Uslovi: stabilan sistemski oporavak, nema akutne bolesti ni sigurnosnog signala, nema značajnog pogoršanja lokalne funkcije/bola, korisnik je tolerisao odgovarajući specifični pokret. U aktivnom lakat režimu maksimalan test zabranjenih pokreta ostaje zabranjen bez obzira na kalendar. Aplikacija predlaže standardni test, submaksimalni test, delimičan retest ili odlaganje; ne iznuđuje test radi završetka ciklusa.

Ako kriterijumi nisu ispunjeni, predlaže se nastavak rasterećenja i ponovna procena u narednim dostupnim slotovima ili stručna procena. Prelaz u `bridge` bez novog testa je dozvoljen uz konzervativne postojeće training maxeve, ako bezbedna doza postoji. Neizmeren rezultat se nikad ne procenjuje kao lični rekord.

**PK:** retest može biti parcijalan; jedan rezultat može ostati `deferred`. Odloženi test ne blokira ostatak bezbednog plana. Preklopljeni deloadovi ne podižu opterećenje. Retest prvog ciklusa je početni test narednog za iste vežbe/protokole.

## 18. F19: Test Engine i Training Max Management (MVP)

### F19.1 Testiranje prema cilju i stanju

Biblioteka standardnih testova iz F2/Sistema 2 ostaje: zgib, zgib sa zastajanjem, neutralni, australijski, propadanje, sklek, AZ, beep testovi, bugarski i burpi za Beast. Wizard sastavlja samo potrebne testove prema aktivnom i planiranom narednom cilju, učestalosti ponovnog testiranja, dostupnosti pouzdane prethodne vrednosti i F17. Svi testovi se ne traže ako dovoljni ulazi već postoje. Ako nedostaje obavezna baza: bezbedna izvedena vrednost iz Sistema 3 (ako je primenljiva), odlaganje pokreta ili bezbedna kalibracija.

| Cilj | Evaluacija |
|---|---|
| Max | Standardizovani maksimum po prioritetnoj vežbi, ili označen submaksimalni test |
| Izdržljivost | Beep rezultat sa istim intervalom i protokolom; po potrebi standardizovani submaksimalni benchmark |
| Izgled | Kalibracija radnih serija i RIR-a; opciono telesne mere/fotografije pod istim uslovima; izgled se ne meri samo maksimumom |

Test i retest su uporedivi samo uz isti pokret, hvat, tehniku, tempo, gumu, visinu oslonca, pauzu/protokol i tip testiranja. Promena protokola je nova referenca. Telesna masa se prikazuje uz rezultate ako je korisnik dobrovoljno beleži, jer utiče na bodyweight performanse. Izvedene vrednosti (F2.5) ostaju označene kao izvedene.

### F19.2 Tri odvojene vrednosti

| Polje | Značenje |
|---|---|
| `observed_reps` | Broj pravilno izvedenih ponavljanja, neizmenjiv test zapis |
| `estimated_max` | Opciona procena `observed_reps + reported_RIR`; nesigurna, nije PR |
| `training_max` | Konzervativna baza za generisanje plana; verzionisana i promenljiva |

Primer: 10 pravilnih zgibova, procenjeni RIR 2 → observed 10, estimated 12, početni training max 10 u režimu povrede. To ne znači da je izmeren maksimum 12. Test sa 2 RIR nije "tehnički otkaz", nego prekid pre očekivanog otkaza. Bez povrede pouzdan maksimalni test inicijalizuje training max, uz dodatni konzervativni faktor kad je prikladno. Kod beep testa nivo se čuva kao nivo: ne dodaje se RIR i ne tretira se kao broj ponavljanja u jednoj seriji.

Adaptivni plan računa od `training_max[baza]` (F3.2). Legacy generator i golden testovi ostaju netaknuti i koriste `ceil`; kod povrede i sigurnosnih plafona konačna celobrojna vrednost ne sme preći plafon (floor ili eksplicitna provera, D4). Rezultat 0 izostavlja stavku ili nudi odobrenu varijantu; minimum od dve serije/ponavljanja se ne forsira. Kod aktivne povrede procenat šablona se ne označava kao % stvarnog maksimuma ako je baza training max (F4.4).

### F19.3 Ažuriranje tokom ciklusa

Dnevno smanjenje nije promena training maxa. Korekcija se predlaže kad više uporedivih sesija pokazuje da je baza previsoka ili preniska, uz podatke o RIR-u, bolu i spremnosti. Povećanje se ne donosi na osnovu jedne rekordne serije ni posle namernog rasterećenja. Početna maksimalna promena je +5% po odobrenoj reviziji (ili 1 ponavljanje, samo ako ne krši ostale plafone), uz nedeljni budžet; smanjenje prema potrebi. Kod niskih maksimuma bolje je promeniti tempo/varijantu ili zadržati bazu nego menjati zaokruživanje. Promena se potvrđuje i kreira novu reviziju; istorijski test ostaje isti.

**PK:** submaksimalni rezultat i procena nisu predstavljeni kao stvarni PR. Stara test vrednost i snapshot ostaju dostupni. Nema maksimalnog testiranja nedozvoljene vežbe. Novi cilj ne traži ponavljanje validnog testa iz neposredno prethodnog retesta.

## 19. F20: Muscle Group Specialization & Accessories (MVP + proširenje)

### F20.1 Profil specijalizacije

Korisnik može označiti mišićne grupe koje zaostaju i njihov prioritet (održavanje, razvoj, visok prioritet). Podrazumevani profil za ovog korisnika: gornji deo grudi (klavikularni deo velikog grudnog mišića) i srednji deltoid, visok prioritet. Deaktiviranje ne briše istoriju. Katalog mišića je kasnije proširiv, ali se ne generišu proizvoljne vežbe van verifikovane biblioteke.

Dve nove vežbe:

| ID | Vežba | Parametri | Primarna svrha |
|---|---|---|---|
| `decline_pushup` | Sklek sa podignutim stopalima | visina oslonca u cm, varijanta/guma, tempo, serije, reps, RIR | Potisak pod drugim uglom sa većim zahtevom; pokušaj naglaska na gornjim grudima, uz angažovanje ramena/tricepsa |
| `db_lateral_raise` | Odručenje bučicama za srednje rame | kg po bučici, serije, reps, RIR, tempo, ROM | Direktan rad srednjeg deltoida |

ID-jevi u tabeli su opisni; kodovi u katalogu engine-a su `decline_sklek` (postojeći, Letnji) i `odrucenje_bucicama` (DB.md, DECISIONS D95).

`incline_pushup` znači ruke na povišenju, a `decline_pushup` stopala na povišenju. Nisu ekvivalentni po težini i ne dele slepo procenat MAX[S]. Decline sklek je razumna varijacija za cilj, ali ne garantuje izolovanu hipertrofiju gornjih grudi niti je automatski bezbedniji za lakat/rame. Lateral raise nema obavezno maksimalno testiranje i ne računa se procentima zgiba/skleka.

### F20.2 Rebalans incline/decline

Redundantni incline volumen se smanjuje u svim šablonima, ali se incline ne izbacuje potpuno, a postojeći decline u Letnjem se ne duplira. Prvo se štite regularni sklekovi i druge specifične vežbe koje služe aktivnom max/beep cilju; zatim se menja deo pomoćnih incline blokova. Ako je incline zamena za nedozvoljen potisak u P fazi, označava se `rehab_substitution=true` i ne menja se automatski težim decline-om.

Pravila u početnoj implementaciji:

- Najpre se meri postojeći nedeljni broj incline ponavljanja i relevantnih zasebnih serija posle mapiranja rasporeda; kandidati za uklanjanje su pomoćni blokovi, ne zaštićeni test/rehab/maintenance blokovi.
- U normalnom, stabilnom režimu cilj je okvirno 30–50% manje **pomoćnog** incline volumena, kao podesiva preferencija, ne obavezna kvota. U lakat režimu uklanjanje je dozvoljeno, a zamena decline-om tek kad je individualno tolerisan. Bez bezbedne zamene ostaje manje ukupnog rada.
- Decline ide na jedan do dva upper dana: primarno ČET, sekundarno SUB samo ako ne narušava oporavak, ili PON ako je SUB density preopterećen. 1–2 radne serije po izloženosti, 8–15 ponavljanja, 2–4 RIR u stabilnom stanju; kod aktivne povrede konzervativnije ili 0 serija. Ovo je inicijalni kandidatski raspon, ne obavezan minimum.
- Incline se ne menja 1:1 decline-om u piramidama/EMOM-u. U MVP decline je zaseban kontrolisani blok sa normalnim pauzama (npr. 90–150 s), osim ako postoji individualno kalibrisan i bezbedan scenario za kompleks. Kad se uklanja član kompleksa, preračunavaju se ceo blok, intervali, ukupno vreme i active rest; drugom pokretu se ne dodaje "nadoknada".
- Ukupna planirana zahtevna doza potiska i zahtev lakta ne rastu samo radi specijalizacije. Ukupni broj potisaka, zahtevnih serija, RIR, varijanta i reakcija tkiva imaju prednost nad prostim odnosom ponavljanja. Ako nema budžeta, accessory se smanjuje ili izostavlja.

### F20.3 Lateral raise i progresija bučica

Početni kandidat: 2 puta nedeljno, npr. PON i ČET, posle glavnog rada; treća izloženost SUB tek pri dobroj toleranciji. Početak: 1–2 serije od 12–20 pravilnih ponavljanja uz 3–4 RIR i pauzu 60–90 s. Nema obaveze rada sva tri upper dana ni rada do otkaza. Kontrola pokreta i bezbolan/podnošljiv ROM prema rehabilitacionom planu. Ako hvat bučice izaziva simptome, smanjuju se težina/ROM ili se vežba preskače; ne pretpostavlja se da lateral raise ne opterećuje lakat. Alternative sa manjim zahtevom hvata uvode se tek kad su odobrene i dostupne.

Double progression:

1. Wizard ili prvi bezbedni accessory trening utvrđuje težinu/visinu sa kojom korisnik izvodi donju granicu raspona uz ciljani RIR i dobru tehniku. Ne traži se 1RM.
2. Ponavljanja se dodaju unutar raspona tek kad su tehnika, RIR i tolerancija dobri. Kad su sve serije na gornjoj granici u dve uporedive izloženosti i nema nepovoljne reakcije sledećeg dana, predlaže se najmanji raspoloživi skok težine ili visine (ne oba), uz povratak na donju granicu. Ako skok nije mali/tolerisan, zadržava se stara težina ili kontrolisana varijanta.
3. Serija se dodaje tek posle stabilne tolerancije i u okviru budžeta; težina i serije ne rastu istovremeno. U deload/taper fazi se smanjuju i accessories, a kod simptoma se provocirajuća vežba odmah smanjuje ili uklanja.

Za bučice se čuvaju kg po bučici, tačne dostupne težine, jednostrano/obostrano, ostvareni reps/RIR po seriji. Za decline se čuvaju visina u cm i identifikator varijante. Ovi podaci su kontinuirani kroz prelaz Max → Beast → Letnji, osim kad bezbednost ili oprema traže novu kalibraciju.

### F20.4 Uloga u ciljevima i metrike

| Ciklus | Specijalizacija |
|---|---|
| Max | Kratki accessories koji ne umanjuju specifičan rad i retest |
| Izdržljivost | Kontrolisani dodatni blokovi van zahtevnog EMOM-a, po budžetu |
| Izgled | Veći prioritet preraspodele ka ciljanim mišićima, zahtevnije varijante i postepena progresija; ostali pokreti ostaju zastupljeni |

Prate se direktne i procenjene indirektne radne serije, RIR, trend težina/reps i broj podnošljivih izloženosti nedeljno. Opciono širi pregled mišićnih grupa sprečava zanemarivanje leđa, nogu, zadnjeg ramena i drugih grupa. Procenjene "efektivne serije" se ne predstavljaju kao fiziološki izmerena vrednost. Izgled se ne garantuje visokim volumenom; zavisi i od ishrane, telesne kompozicije i drugih faktora. Ishrana je van opsega (§8).

Kasnije (Phase 2): opšti katalog weighted calisthenics, teže varijante, dodatne mišićne grupe, parametri kg/tempo/RIR i opciona evidencija telesne mase/mera. Napredne vežbe tek uz odgovarajuću opremu i toleranciju. MVP nema kompletan bodybuilding engine.

**PK:** postojeći Letnji decline se računa u specijalizaciju; nema dupliranja. Nijedan incline korišćen kao rehabilitaciona zamena nije automatski zamenjen težim pokretom. Decline i lateral raise ne koriste MAX[S] kao slepu bazu. Progresija se prenosi između challenga. Ako nema budžeta ili bezbedne varijante, vežba se izostavlja uz razlog.

## 20. F21: Integracija engine-a (MVP)

### F21.1 Redosled pipeline-a

```text
Cilj/profil + stanje makrociklusa + test zapisi + istorija plana
  → Periodization Planner (cilj / šablon / razvojna faza / raspored)
  → Test & TrainingMax Resolver (validnost baze)
  → Legacy Template Engine (izvorni koeficijenti i blokovi)      ┐
  → Slot Mapper (F3.4 + uloge dana)                              │ legacy pipeline F3.1
  → Injury constraints + selekcija/alternativa vežbi (F7)        ┘ (Sistem 14)
  → Specialization / maintenance (preraspodela, ne dupliranje)
  → Planned / reactive deload / taper modifiers
  → Readiness modifiers + budžet + nedeljni limiti progresije
  → Final safety validator (sve stavke, uključujući accessories i active rest)
  → Zaokruživanje i ponovna provera plafona / strukture bloka
  → Snapshot + razlog / poreklo svake izmene
  → Danas
```

Legacy deo (od Legacy Template Engine do Injury constraints) je pipeline Sistema 14 (F3.1) i daje golden izlaz bez overlay-a. Finalni validator je obavezan posle svih modifikacija (clamp, round, transformacija piramide). Isti faktor se ne primenjuje više puta zato što dve komponente dele signal: po dimenziji važi najstroži plafon, a nezavisne redukcije se kombinuju samo kad je opravdano. Broj ponavljanja je odvojen od relativnog napora i trajanja pauze. Svaka modifikacija ima `reason_code`, `source`, prethodnu i novu dozu. Ako nema validnog bezbednog rešenja, rezultat je `skip / rest / assessment_required`, nikad prekršeno ograničenje.

### F21.2 Stanje i revizije

```text
macrocycle: draft → active → review → completed | archived
cycle: proposed → testing/calibrating → training → deload/taper → retesting → completed
                           ↘ bridge/paused/assessment_required ↗
session: planned → ready/adjusted → in_progress → completed | partial | skipped
```

`bridge/paused/assessment_required` je eksplicitna pauza ili pomoćna faza sa sačuvanim indeksom šablona. Prelazi stanja imaju guard-e, idempotency key (dupli tap, proces ubijen usred transakcije) i audit log u lokalnoj bazi (DECISIONS D71). Ciklus bez potrebnih testova ne prelazi u normalni training, osim uz eksplicitno dozvoljenu bazu ili `bridge`.

Plan se čuva u tri nivoa: originalni baseline, odobrene revizije budućih dana i stvarno izvršenje. Manje dnevne korekcije kreiraju session snapshot; veće kreiraju cycle/macrocycle reviziju. Započete/čekirane stavke se ne menjaju, osim trenutnog zaustavljanja budućih serija zbog bezbednosti (beleži se kao prekinuto, istorija se ne prepisuje). Promena verzije engine-a nema retroaktivan efekat.

### F21.3 Determinizam

`buildMacrocycle`, `recommendNextCycle`, `resolveTests`, `buildWeek`, `evaluateReadiness`, `evaluateInjury`, `applySpecialization`, `evaluateRetestReadiness`, `validatePlan` su čiste funkcije u Kotlin modulu `:engine` (DECISIONS D72), sa eksplicitnim ulazima, verzijom konfiguracije i datumom procene; bez I/O, slučajnosti i implicitnog trenutnog vremena. Isti ulaz, datum i verzija daju isti rezultat. Razlog, ulazi i konfiguracija se čuvaju za reprodukciju. UI ne računa paralelne formule koje se mogu razlikovati od engine-a.

## 21. F22: UX i prikaz napretka (MVP)

Primarna navigacija: **Danas**, **Plan**, **Napredak**, **Podešavanja**. Plan prikazuje makrociklus → ciklus → nedelju, ali korisnik nikada ne mora da računa u kojoj je nedelji. Podrazumevani prikaz je sažet; formule i logovi su na zahtev.

- **Danas:** jedna dominantna akcija (nastavi wizard, test, kratka provera spremnosti, trening, odmor, potvrdi promenu, retest ili evaluacija). Prikaz cilja ciklusa, trenutne faze, očekivanog trajanja i eventualne izmene (npr. "Danas 2 serije manje zbog umora").
- **Trening:** vežbe po redosledu, serije, ponavljanja/težina, ciljni RIR, tajmer, kratko uputstvo, opcije `ne mogu / preskoči / prijavi bol`. Najčešći unos jednim tapom; izmena rezultata ne resetuje tajmer. Bezbednosni stop je uvek odmah dostupan.
- **Plan:** vremenska linija sa stvarnim i okvirnim datumima; planirani i zaključeni cilj su odvojeni. Promena se prikazuje kao revizija, ne kao greška korisnika. L/P faze i oporavak su sekundarni prikaz.
- **Evaluacija ciklusa:** isti protokoli pre/posle, ostvarenost planiranih i prilagođenih treninga, trend oporavka, mišićna specijalizacija; izostavljeni testovi su označeni. Jedna preporuka za sledeći blok + dugme "Nastavi", opciono "Izmeni".
- **Napredak:** max po pokretu i tipu testa, beep nivo po intervalu, training max odvojeno, tolerisano opterećenje i bol, volumen/gustina po porodici, accessory kg/reps/RIR, broj nedelja po prioritetima. Različiti protokoli se ne sabiraju u jedan PR. Stagnacija/napredak se prikazuju samo za uporedive podatke, bez predviđanja datuma izlečenja.
- **Podešavanja:** po F11. Ne traži se ručni unos naučnih termina.

### F22.1 Lokalni rad i sigurnosni subset

- Aplikacija je uvek offline (F12): plan, aktivni sigurnosni profil, dozvoljene zamene i svi logovi su u lokalnoj bazi, pa nema keširanja ni sinhronizacije. Ceo engine radi na telefonu, uključujući generisanje i potvrdu nove L/P faze.
- Sigurnosni stop i dnevna redukcija (deterministički safety subset iz F16.2 i F17) rade odmah, lokalno, bez dodatne potvrde. Ne povećavaju opterećenje.
- Ako nema validnih sigurnosnih podataka (npr. nedostaje check-in u aktivnom lakat režimu), rizična sesija se ne prikazuje kao spremna.
- Lokalni prelazi stanja (čekiranje, zaključavanje rezultata, potvrda revizije, stop) su idempotentni: dupli tap ili ubijen proces usred transakcije ne pravi duplikate ni polovično stanje. Ostvarene serije se nikad ne brišu.
- Zdravstveni podaci su privatni: ostaju na telefonu i u šifrovanom backupu (F12); izvoz i brisanje uz potvrdu; bez eksternog AI servisa.

### F22.2 Principi UI-ja

- **Jedan sledeći korak:** svaki ekran ima jednu primarnu akciju (najistaknutije dugme); sekundarne akcije su manje vidljive. Nema liste opcija posle svakog treninga.
- **Stilski vodič je shadcn/ui**, preveden u Compose: isti tokeni kao web preset (neutralna osnova, zelena primarna boja, radius, fontovi IBM Plex Sans / Source Sans 3 / Geist Mono sa `latin-ext`) u `MaterialTheme` (boje, tipografija, oblici), uz sopstvene komponente u duhu shadcn-a: Card, Button varijante, Badge, Sheet, Dialog, Tabs, Progress (DECISIONS D80).
- **Tamna tema** je podrazumevana.
- **Dodirne mete ≥ 48dp**; kontrole na ekranu treninga su veće (rad sa znojavim rukama, telefon na podu).
- **Tekst je uvek prisutan:** boja i ikona nikad nisu jedini nosilac značenja (zeleno/žuto/crveno uvek ide uz reč, npr. "Žuto: smanjen volumen").
- **Srpski (latinica)**, bez žargona u primarnom toku; formule, pragovi i tehnički nazivi su na zahtev.
- **Potvrde:** jedna za veću promenu, nijedna za sigurnosni stop; nema duplih dijaloga.
- **Stanje se ne gubi:** autosave u wizardu i treningu, nastavak posle ubijanja procesa.
- Podrška za sistemsku veličinu fonta i TalkBack opise; bez horizontalnog skrolovanja na 360dp.

**PK:** od otključavanja do treninga uz aktivan plan nema obaveznog odlaska u meni. Prekid wizarda ili ubijen proces ne gube stanje. Korisnik dobija jednu relevantnu preporuku, a ne novu listu opcija posle svakog treninga. Sigurnosni stop radi odmah i bez mreže, a ponovljena akcija ne pravi duplikate.

## 22. Uticaj na DB.md i TECH.md

Detaljna fizička šema pripada DB.md; sledeći entiteti su minimalni konceptualni zahtevi i mogu se implementirati proširenjem postojećih tabela umesto dupliranja:

| Entitet / proširenje | Minimalni podaci |
|---|---|
| Training profile | raspored, oprema, preferencije ciljeva, ograničenja, aktivna povreda, specijalizacija |
| Macrocycle + revision | horizont, planirani/stvarni datumi, prioriteti, planirani ciklusi, obrazloženje, status, revizija |
| Cycle + revision | macrocycle_id, šablon/verzija, cilj, indeks faze, verzije training maxa, status, izmene plana |
| Test observation | protocol_id/verzija, varijanta vežbe, observed reps/nivo, RIR, estimated max, metod, uporedivost, deferred |
| Training max revision | baza vežbe, vrednost, datum važenja, razlog, izvorni zapis testa |
| Readiness log | datum, sati sna, kvalitet sna, energija, umor, stres, simptomi, opcioni puls, `source`, status, potpunost unosa |
| Injury state / observations | L/P istorija, restrikcije, stvarna doza, bol tokom/posle/sutradan, ROM/funkcija, odluke |
| Exercise catalog / accessory progress | mišićne oznake, oprema, varijanta, kg po bučici, cm, restrikcije, istorija reps/RIR |
| Plan / session adjustment | baseline, adjusted, actual, reason codes, obim, revizija, confirmed_at, verzija engine-a |
| Recovery phase / decision | tip, datumi, pauziran indeks šablona, razlozi, ishod spremnosti |
| App settings | vreme zaključavanja, podsetnici, backup folder (URI), umotana backup lozinka, status poslednjeg backupa |

Obavezno: validacija enum vrednosti, jedinstvenost dnevnih logova, transakcije pri potvrdi revizije, zaštita od dvostruke potvrde (verzija revizije), audit promena i idempotentni lokalni prelazi. Migracije šeme baze su unapred kompatibilne sa backup fajlovima starije verzije (F12.7). Nema uvoza legacy ciklusa iz web verzije ni `macrocycle_id = null` za stare planove (DECISIONS D79); legacy šabloni (Letnji, Beast, Zimski sa MAXXING) i golden testovi ostaju verzionisana pravila engine-a, ne podaci.

TECH.md: Kotlin + Jetpack Compose, Room + SQLCipher, čist Kotlin modul `:engine`, foreground servis za tajmere, WorkManager za backup i podsetnike (DECISIONS D71–D77). Dodati granice modula, verzionisanu konfiguraciju pravila, use case-ove za wizard/check-in/potvrdu odluka, lokalni safety subset, Room migracije i postupak backup/restore. Golden testovi šablona se izvode bez overlay-a, a safety/periodization testovi zasebno; paritet sa TS engine-om ide kroz JSON fixture-e. Nema LLM zavisnosti ni eksternog servisa kao preduslova za rad.

## 23. Izmene postojećih zahteva PRD v1 (spisak)

Sve izmene su upisane na mestu; ova tabela samo kaže gde.

| V1 referenca | Izmena | Gde je sada |
|---|---|---|
| §1.2, §1.3, §2 | Lokalna Android aplikacija, bez naloga; vođeno iskustvo; backup | §1.2, §1.3, §2 |
| §3, §3.1 | Challenge je deo makrociklusa; 6/7/6 razvojnih nedelja je baseline, prelaz i retest su adaptivni; merni fokus | §3, §3.1 |
| §3.2, D2, §9 | MAXXING iz podataka je podrazumevana i jedina Zimska verzija (već implementirano, DECISIONS D69, D70); dizajnirana faza Intenzitet se ne prenosi | §3.2, D2, F14.1, §9 |
| D4, F3.2, F3 PK | Legacy `ceil`; posle sigurnosnih modifikatora provera konačnih celobrojnih vrednosti; baza je training max | D4, F3.2, F3 PK, F19.2 |
| D5, F7.2 | L0/P0 pri aktivaciji bez pouzdane prethodne faze; prenos ranije faze samo kad je bezbedno | D5, F7.2 |
| D6, F7.10–11 | Rasterećenje nikad ne pojačava trenutnu fazu; bez dupliranja prelaza | D6, F7.10, F18.1 |
| D7, F7.1 | Lakat režim se aktivira bilo kad; sigurnosne restrikcije odmah | D7, F7.1, F17 |
| (novo) | Tolerisana doza je referenca (D11); lakat test bez `+2` (D12); bez penalty serija u lakat režimu (D13) | §4 |
| §5 tok | Vođeni makrociklus wizard i stanje "Danas"; otključavanje umesto prijave | §5, F13.1 |
| F1 | Lozinka, TOTP, sesije, rate limit i lockout otpadaju; zaključavanje biometrijom/PIN-om | F1 |
| F2.1–7 | Dinamička lista testova; observed/estimated/training max; submaksimalni test pre otkaza; parcijalan retest | F2, F19 |
| F3.1–4 | Legacy šablon kao deo novog pipeline-a; plafoni i budžet svih stimulusa; teški stimulus van slota 1 se spušta na istom danu | F3.1–F3.4, F15, F21.1 |
| F4, F5 | Plan baseline/adjusted/actual; RIR, razlog preskakanja, accessory kg/varijanta | F4, F5, F16.1 |
| F6.4 | Wake lock i pozadina → foreground servis | F6.4 |
| F7.3–4, F7 PK | Tolerisana doza je referenca, ne donja granica; sigurnosni plafon uvek pobeđuje; dozvoljeno 0 serija | F7.3, F7.4, F7 PK |
| F7.7–9 | Lokalni bol + funkcionalnost + naredni dan, nezavisne faze i revizije, regresija odmah kad treba | F7.7–F7.9 |
| F8 | HIIT/ABS prema readiness, deload i povredi; uračunati u budžet i validator | F8.5 |
| F10–12 | Makrociklus, dugoročna analitika, prioriteti; podešavanja zaključavanja, podsetnika i backupa; offline PWA → uvek lokalno + šifrovan backup | F10, F11, F12, F22.1 |
| §7 | Android 14+, šifrovanje na uređaju, bez mreže | §7 |
| §8 Van opsega | AI ostaje van opsega; minimalna evidencija accessory kilograma i opcionih mera je dozvoljena, bez sistema ishrane; server, sync, Play, Health Connect u MVP van opsega | §8 |
| §9 | Rizici lokalnog rada (gubitak telefona, backup lozinka, Keystore, potpisni ključ) | §9 |

Napomene:
- Sistem 10 i dalje kaže "izgled i max → Letnji"; važi PRD D1 (max → Zimski), kao i Sistem 14.
- Konflikt F3.4 "najteži hvat samo slot 1" naspram Zimskog Dana 4 (myo, MAXXING penalty) na slotu 2 rešen je u F3.4: teški stimulus se spušta na istom danu, bez premeštanja i dupliranja (DECISIONS D30, D69).
- Originalne formule za L/P faze (Sistem 13.2–13.6) i retest (Sistem 9.5) ostaju baseline; F17 i F18 su dodatna ograničenja, a gde se razlikuju, važi PRD (D11, D12, D13).

## 24. F23: Prihvatni testovi / Definition of Done

| ID | Scenario | Očekivano |
|---|---|---|
| AT01 | Prvo pokretanje, nema plana | Wizard vodi od cilja do prvog testa; nastavak sa poslednjeg koraka |
| AT02 | Prioriteti 50/30/20, horizont 26 nedelja | Orijentacioni plan sa realnim trajanjem; ne generiše izmišljene buduće maxeve |
| AT03 | Visok Max prioritet, dobar napredak | Može ponoviti Max; nema prisilnog rotiranja svih challenga |
| AT04 | Povreda se pojavi na aktivnom treningu | Zaustavi pogođene serije; aktivira restrikcije i čuva prethodno izvršenje |
| AT05 | L0, tolerisani volumen iznad plafona | Finalna doza ne prelazi L0, može biti nula |
| AT06 | L0 + planirani lakat deload | Ne primenjuje višu L1 dozu |
| AT07 | Test 10 zgibova sa RIR 2 | Observed 10, estimated 12, konzervativni training max 10; bez lažnog PR |
| AT08 | Aktivna zabrana propadanja | P test odložen; test i sve vežbe prilagođeni, uključujući active rest i accessories |
| AT09 | Jedan loš san, dobar ostatak | Bez automatske promene celog ciklusa; provera i po potrebi mala korekcija |
| AT10 | Dve od tri uporedive sesije loše podnete | Predlog reaktivnog rasterećenja uz razlog i jednu potvrdu |
| AT11 | Dobar readiness, akutni bol/trnci | Hard stop pobeđuje; ne postoji override |
| AT12 | Nedostaje jutarnji bol log | Nema automatske L/P progresije; traži se potreban unos |
| AT13 | Retest nije bezbedan | Odlaganje/parcijalni test/bridge; makrociklus pomeren, bez obaveznog maxa |
| AT14 | Retest validan i kompatibilan | Isti zapis koristi naredni ciklus; bez duple nedelje |
| AT15 | Letnji već sadrži decline | Uračunat u budžet, nema dupliranja |
| AT16 | Incline je P0 zamena | Nije pretvoren u decline; alternativna zaštita ostaje |
| AT17 | DB lateral raise 2 sesije na gornjoj granici uz ciljani RIR | Predlog najmanjeg tolerisanog skoka, serije ne rastu istovremeno |
| AT18 | Nema opreme ili accessory budžeta | Izostavljanje sa razlogom, bez izmišljanja težine ili zamene |
| AT19 | Zaokruživanje prelazi plafon | Finalni validator smanjuje celobrojnu dozu ili uklanja stavku |
| AT20 | Dodatni deload preklapa završni deload | Spojena restriktivna faza; nema automatskog dupliranja |
| AT21 | Korisnik promeni training max | Buduće stavke preračunate; prethodni testovi i izvršeno ostaju isti |
| AT22 | Planirana i prilagođena doza različite | Statistika prikazuje baseline, adjusted i actual; korekcija nije neuspeh |
| AT23 | Bez mreže: check-in i hard stop | Lokalna bezbednosna akcija odmah; ponovljena akcija idempotentna; logovi očuvani |
| AT24 | Legacy šabloni i golden testovi (Letnji, Beast, Zimski sa MAXXING) | Kotlin engine daje iste brojeve kao golden fixture-i i zamrznuti TS engine 1.1.0 (paritet JSON fixture-a); v2 overlay ne menja golden izlaz |
| AT25 | Zimski MAXXING D36–49 | Golden fixture iz podataka (Sistem 7.3, 11) prolazi uz dokumentovane izuzetke; nema izmišljenih procentnih pravila ni dizajnirane faze Intenzitet; u lakat režimu nema penalty serija ni BH u L0–L1 |
| AT26 | Isti ulaz + verzija + datum | Isti rezultat i reason codes (deterministički) |
| AT27 | Nema dovoljno prostora pre završnog roka | Predlog produženja ili manje ciklusa; nema forsiranja retesta ili skraćivanja oporavka |
| AT28 | HIIT/ABS ili active rest skriva zabranjeni pokret | Validator ga identifikuje i bezbedno uklanja/zamenjuje |
| AT29 | Backup na telefonu A, restore na čistoj instalaciji na telefonu B | Uz lozinku identični podaci (ciklusi, logovi, revizije); "Danas" nastavlja isti korak |
| AT30 | Restore sa pogrešnom lozinkom ili oštećenim fajlom | Jasna poruka; lokalni podaci nepromenjeni |
| AT31 | Aplikacija u pozadini duže od podešenog vremena | Pri povratku se traži otključavanje; pre toga nijedan podatak nije vidljiv |
| AT32 | Ključ baze nije dostupan (reset zaključavanja ekrana) | Aplikacija ne pada; nudi restore iz backupa |
| AT33 | Tajmer pauze dok je ekran zaključan ili je app u pozadini | Zvuk/vibracija na vreme (odstupanje < 1 s); notifikacija bez zdravstvenih podataka |
| AT34 | Backup folder nedostupan ili backup stariji od 14 dana | Upozorenje na "Danas" i notifikacija; trening radi normalno |

Uz ove scenarije idu property-based testovi za sve L/P kombinacije, male/nulte baze, piramide/lestvice, različite rasporede, zaokruživanje i determinističke revizije. Invarijanta: nijedna realizovana/generisana stavka koju aplikacija označava kao dozvoljenu ne krši poznate restrikcije; to nije garancija da je trening medicinski bezbedan.

## 25. Redosled implementacije

### Sprint 0: Android osnova, paritet engine-a i sigurnosni hotfix (P0)

- Android projekat (`android/`), zaključavanje (F1), šifrovana baza, backup i restore (F12), pre prvih stvarnih podataka.
- Port legacy engine-a u `:engine` (Letnji, Beast, Zimski sa MAXXING, lakat L/P) uz golden testove i paritet sa zamrznutim TS engine-om (AT24, AT25). MAXXING je već rekonstruisan iz podataka (DECISIONS D69), pa se samo prenosi.
- v1 tok na Androidu: test nedelja, generisanje, Danas, čekiranje, tajmeri (foreground servis), bol log, podsetnici.
- Sigurnosne ispravke D4/D6/D7/D11–D13/F7.4: aktivacija povrede bilo kad, plafon posle svih modifikacija, tolerisana doza kao referenca, rasterećenje bez pojačanja. Odvojiti observed/estimated/training max. Definisati hard stop i lokalni safety subset.

### Sprint 1: Macrocycle Builder i planiranje (P1)

- Entiteti i state machine; vođeni wizard; prioriteti sva tri cilja; okvirni datumi i simulacija trajanja; deterministički izbor prvog i sledećeg challenga; kontinuirani retest.
- Danas kao jedinstveni ulaz, autosave, pregled makrociklusa.

### Sprint 2: Recovery, adaptive deload i retest (P1)

- Readiness/post-workout log, dnevne redukcije, trend i veće odobrene revizije, dinamički deload/taper, retest guards, bridge. Usklađen poseban L/P tok.

### Sprint 3: Specijalizacija i accessories (P1)

- Decline i lateral raise, kalibracija, rebalans incline volumena, RIR/progresija težine, mišićne oznake, budžet i prenos accessory napretka između ciklusa.

### Sprint 4: Analitika i proširenja (P2)

- Napredak makrociklusa, uporedivi testovi, istorijski trendovi, dodatni weighted calisthenics katalog, opcione mere/fotografije i dublji pregled mišićnog volumena. Kalibracija heuristika na stvarnim sesijama bez automatskog povećanja rizika.

## 26. Primer krajnjeg iskustva

Korisnik otključa aplikaciju, odgovori na tri pitanja, potvrdi prioritete (npr. Max 50%, Izgled 30%, Izdržljivost 20%), označi gornje grudi i srednje rame, potvrdi raspored i postojeće restrikcije laktova i izabere folder za backup. Aplikacija predlaže, recimo, Max → Izgled → Izdržljivost u okviru realnog horizonta, ili manje ciklusa ako rasterećenja produže plan. Prvi ciklus je jedini potpuno generisan; sledeći su okvirni. Aplikacija vodi korisnika kroz dozvoljene testove i kalibraciju. Iz dana u dan korisnik samo radi check-in, prati trening i beleži rezultat. Ako je oporavak loš, dnevni trening se smanjuje; ako se trend pogorša, aplikacija nudi rasterećenje. Pri kraju ciklusa prikazuje spremnost za retest, napredak i jedan preporučeni naredni korak. Ako je Max i dalje prioritet i na njemu se napreduje, može se ponoviti. Specijalizacija i rehabilitacija se nastavljaju nezavisno od imena challenga, a podaci su svake nedelje u šifrovanom backupu.

**Konačni kriterijum proizvoda:** od korisnika se očekuje da zna šta želi i da iskreno beleži stanje i rezultate, ne da poznaje formule, bira metode periodizacije, ručno planira nedelje ili računa ponavljanja.

## 27. Pretpostavke, ograničenja i stručna osnova

- Izvori: PRD v1 (posebno §3, §4, F2–F8, F10–F12), Sistem, `Podaci/Letnji trening.md`, `Podaci/Trening izmedju leta i zime.md`, `Podaci/Zimski trening.md` (sa MAXXING fazom), `Podaci/Zbirni testovi.md`, DECISIONS (posebno D69–D81) i potvrđene odluke korisnika.
- Koeficijenti legacy šablona su validirani golden testovima nad podacima (Sistem 11). Numerički default-i v2 (readiness, deload, deficit, specijalizacija, progresija accessories), izbor ciljeva i model deficita su projektne odluke za kalibraciju, ne dokazano optimalan individualni režim.
- Naučna osnova za RIR, autoregulaciju i praćenje: [Larsen et al., 2021, systematic review](https://pubmed.ncbi.nlm.nih.gov/33520457/), [Methods for Regulating and Monitoring Resistance Training](https://pubmed.ncbi.nlm.nih.gov/33312273/), [ACSM Position Stand, 2026](https://pmc.ncbi.nlm.nih.gov/articles/PMC12965823/). Studije uglavnom obuhvataju zdrave odrasle osobe i ne validiraju konkretne pragove ovog engine-a za high-reps kalisteniku, Hashimoto ili obostranu tendinopatiju. Nema tvrdnje da predložene vežbe leče povredu ili da se iz logova aplikacije može proceniti funkcija štitaste žlezde.

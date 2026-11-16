# Sistem high-reps kalisteničkih challenga (reverse engineering)

Izvor: `Podaci/Letnji trening.md`, `Podaci/Trening izmedju leta i zime.md`, `Podaci/Zimski trening.md`, `Podaci/Zbirni testovi.md`.
Metod: za svaki broj ponavljanja iz sva 3 challenga (ukupno **340 brojeva**, plus **158** iz Zimske MAXXING faze dodate kasnije) skriptom je traženo koji procenat od kog maxa i koje zaokruživanje ga daje. Rezultati validacije su u poglavlju 11.

---

## 0. Ukratko

```
PONAVLJANJA = ⌈ PROCENAT × MAX_BAZE ⌉        (⌈ ⌉ = zaokruži NAGORE)
```

- **Procenti su uvek u koracima od 5%** (20%, 25%, 30%… 90%, 105%).
- **Svaka vežba ima svoju bazu**, odnosno test iz kog se računa (poglavlje 3). Vežbe bez testa se računaju iz najsrodnijeg testa.
- **Pauze ne zavise od maxa.** Određuje ih tip bloka (poglavlje 5).
- **Progresija ide u 2-nedeljnim blokovima.** Prvo raste procenat, zatim broj serija, zatim se skraćuju pauze i EMOM intervali. Na kraju dolaze "top" serije blizu ili preko maxa (poglavlje 6).
- **Noge** se sve računaju iz testa *Bugarski čučanj, MAX za 60s* (po nozi).
- **Beep test se ne koristi u formulama.** Služi samo za merenje kapaciteta pre i posle.
- **Volumen, intenzitet i frekvencija** po challengu su u poglavlju 12. **Lakat režim** (postepeno vraćanje posle teniskog/golferskog lakta) je u poglavlju 13. **Parametri za web generator** su u poglavlju 14.

---

## 1. Osnovna formula i zaokruživanje

### 1.1 Formula
`reps = ⌈ p × MAX ⌉`, gde je `p` ∈ {0.05, 0.10, …, 1.05}.

Primeri (Letnji, Z = 45, P = 60, S = 86):
| Šta | Računica | Rezultat u planu |
|---|---|---|
| Zgib 5 × 60% | ⌈0.60 × 45⌉ = ⌈27⌉ | **27** ✓ |
| Zgib 4 × 70% | ⌈0.70 × 45⌉ = ⌈31.5⌉ | **32** ✓ |
| Sklek 40% (superset) | ⌈0.40 × 86⌉ = ⌈34.4⌉ | **35** ✓ |
| Sklek 20% (EMOM) | ⌈0.20 × 86⌉ = ⌈17.2⌉ | **18** ✓ |
| Zgib 90% | ⌈0.90 × 45⌉ = ⌈40.5⌉ | **41** ✓ |

### 1.2 Zaokruživanje: pravilo i izuzeci
- **Glavno pravilo: uvek nagore (ceil).** Važi za ceo "Trening između leta i zime", za nedelje 2–3 Letnjeg i za Adaptation fazu Zimskog.
- **Izuzetak:** u kasnijim blokovima generator je koristio **klasično zaokruživanje** (≥ .5 nagore, < .5 nadole). To se odnosi na nedelje 4–7 Letnjeg i na ENDURANCE fazu Zimskog. Zato tamo 0.20 × 86 = 17.2 daje **17**, a ne 18.
- Razlika je uvek **±1 ponavljanje**. **Kad sam računaš, koristi ceil.**

### 1.3 Silazne serije se grade odozdo
Kod serija tipa `20 / 18 / 16 / 14 / 12` (Zimski) računa se **najmanja serija**, pa se dodaje korak:
```
poslednja serija = ⌈ p_dno × MAX ⌉
korak            = ⌈ 0.05 × MAX ⌉
serije (od kraja): dno, dno+korak, dno+2·korak, …
```
Primer, Zimski sklek (S = 58): dno = ⌈0.30 × 58⌉ = 18, korak = ⌈2.9⌉ = 3, pa izlazi **30 / 27 / 24 / 21 / 18** ✓.
Ovo objašnjava i "30" na Danu 8, koje direktnim računanjem 50% daje 29.

---

## 2. Test nedelja (Dan 1–7)

### 2.1 Testovi (oznake koje se koriste u celom fajlu)
| Oznaka | Test | Napomena |
|---|---|---|
| **AZ** | Apsolutni zgib – 1 × MAX | ako je < ~5 ili ne želiš, upiši 0 i plan je "bez apsolutnog zgiba" |
| **Z** | Zgib – 1 × MAX bez zastajanja | glavna baza za vuču |
| **Zs** | Zgib – 1 × MAX sa zastajanjem (dozvoljeno višenje) | baza za top serije ≥ 80% i myo setove |
| **N** | Neutralni zgib – 1 × MAX bez zastajanja | ako nema testa: računaj iz Z |
| **Ns** | Neutralni zgib – 1 × MAX sa zastajanjem | u formulama se praktično ne koristi |
| **A** | Australijski zgib – 1 × MAX bez zastajanja | |
| **P** | Propadanje – 1 × MAX bez zastajanja | |
| **Ps** | Propadanje – 1 × MAX sa zastajanjem | baza za top serije i teške serije propadanja (Beast) |
| **S** | Sklek – 1 × MAX bez zastajanja | baza za SVE push varijante |
| **B** | Bugarski čučanj – MAX za 60s (po nozi) | baza za SVE vežbe za noge |
| **BUR** | Burpi – MAX za 60s | samo Beastmode |
| beep Z / S / P | Beep test | Z: EMOM 60s, S: EMOM 30s, P: EMOM 45s |

### 2.2 Redosled testova (preporuka, kao u Letnjem i Zimskom)
| Dan | Testovi |
|---|---|
| 1 | AZ, P bez zastajanja, A |
| 2 | Z bez zastajanja, P sa zastajanjem |
| 3 | Zs (sa zastajanjem), Bugarski L/D |
| 4 | Ns, S |
| 5 | N bez zastajanja, beep P |
| 6 | beep Z, beep S |
| 7 | odmor (provera i "zaključavanje" rezultata) |

Logika redosleda: isti tip vuče se ne testira dva dana zaredom bez izmene (bez zastajanja, pa sa zastajanjem), a beep testovi dolaze na kraj nedelje.

### 2.3 Beep test protokol
Uključi se beep aplikacija sa zadatim intervalom (Z 60s, S 30s, P 45s). U 1. intervalu radiš 1 ponavljanje, u 2. intervalu 2, u 3. intervalu 3 i tako dalje. Svaki interval ide **jedno ponavljanje više**, dok ne propustiš seriju. **Rezultat = poslednji nivo koji si uspešno završio.**

### 2.4 Minimumi i guma (Zimski, važi kao opšte pravilo)
- Ako je Z, Zs, N ili P < 5 → testiraj sa otpornom gumom i **koristi istu gumu kroz ceo challenge** (i na beep testu).
- Ako je S < 15 → isto, guma na skleku.
- Minimumi obrasca: P ≥ 5, A ≥ 10, Zs ≥ 5, N ≥ 5, S ≥ 15, AZ može 0.

---

## 3. Mapa baza: koja vežba se računa od kog maxa

| Vežba u planu | Baza | Napomena / dokaz |
|---|---|---|
| Zgib (obični serije) | **Z** | svuda |
| Zgib – top serija ≥ 80%, myo setovi, opadajuće "17, 15, 13" | **Zs** | Letnji D36/D43, Zimski D22/D25/D29/D32 |
| Zgib u kompleksima Letnjeg od nedelje 4 | **Zs** | D24 (40%), D31 (50%), D38 (35%) |
| Neutralni zgib | **N** (ako nema testa: **Z**) | "Između" nema N test: N = 60–65% od Z, gde obični zgib ide na 70–75% |
| Široki neutralni zgib | **N** (Letnji, Zimski) / **Z** (Između) | obično isti ili +5–10% u odnosu na N |
| Chin-up (podhvat) | **N** | 20% EMOM, 35–40% superset |
| Australijski zgib / australijski chin-up | **A** | |
| Apsolutni zgib | **AZ** | |
| Propadanje | **P** (teške serije u "Između", top serije i kompleksi Letnjeg od ned. 4: **Ps**) | |
| Propadanje na šipci | **P** | talas 20 / 30 / 40 / 50 / 60% (Između D22) |
| Skullcrusher | **P** | 25–30% P (triceps = baza propadanja) |
| Sklek, incline, decline, pike sklek | **S** | |
| Bench dips (propadanje na klupi) | **S** | ponaša se kao sklek varijanta, ne kao propadanje |
| Burpi, burpi sa sklekom, polu-burpi | **BUR** | 20–25% |
| Bugarski, čučanj, skok čučanj, zakorak, iskorak, skok iskorak, glute bridge, glute lever, hamstring lever (i jednonožne) | **B** | 100% poklapanje sa ⌈p × B⌉ |
| Wall sit | **fiksno vreme** | 30–100s, raste kroz nedelje |

**Ako nemaš test za vežbu** (npr. ne testiraš N), koristi: `N ≈ 0.8 × Z`. Iz podataka: Letnji 35/45 = 0.78, Zimski 15/16 = 0.94, a "Između" programira N kao 85% od procenta za Z.

---

## 4. Gradivni blokovi (tipovi treninga)

Svaki challenge je složen od istih "kockica". Za svaku je dato koliki je procenat, koliko serija, kolika pauza i kako napreduje.

### A) TEŠKI / MAX DAN (glavno sredstvo za max u jednoj seriji)
Ravne serije zgiba i propadanja. Ukupan volumen je uvek oko **3 × MAX** po vežbi, a raste procenat.

| Nedelja (Letnji) | Propadanje | Zgib | Pauza |
|---|---|---|---|
| 2 | 5 × 60% P | 5 × 60% Z | 300s |
| 3 | 4 × 70% P | 4 × 70% Z | 300s |
| 4 | 5 × 70% P | 5 × 80% Z | 300s |
| 5 | 4 × 80% P | 4 × 90% Z | 300s / **360s** |
| 6 | **90% Ps**, 80%, 70%, 65% P | **90% Zs**, 80%, ~70%, 65% Z | 300s / 360s |
| 7 | **105% Ps**, 70%, 60%, 55% P | **100% Zs**, 75%, 65%, 55% Z | 300s / 360s |

- Pravilo: **+10% nedeljno** za zgib (propadanje kasni jednu nedelju). Zatim dolazi **top serija** od 90–105% maxa **sa zastajanjem**, praćena "back-off" serijama.
- Varijanta "Između": ravne serije **70–75%** (Z, S, P od Ps, N = 60–65% od Z, incline 75–80% S). Ide talasasto 70 → 75 → 70 → 75%, a broj serija raste (3–4 → 4–6). Pauza 300s.

**Apsolutni zgib na teškom danu (Letnji):** 2 × MAX → 3 × MAX → serije 70/60/50/50% → 80/70/60/50% → 90/80/70/60% AZ. Pauza 120–150s (150–180s na 90%).

### B) SUPERSETOVI i KOMPLEKSI (volumen, izgled)
2–3 vežbe zaredom bez pauze, pa pauza.

| Faza | Procenat po vežbi | Serije | Pauza |
|---|---|---|---|
| 2 vežbe, 1. nedelja | 40% (vuča i potisak) | 6 | 180s |
| 2 vežbe, 2. nedelja | 45% (zgib 50%) | 5 | 180–240s |
| 3 vežbe, srednja faza | vuča 40–50%, propadanje 30–35% Ps, incline/decline 25%, sklek/bench 30–35% | 7 | 120–180s |
| 3 vežbe, gustina | vuča 35–40%, propadanje 25%, incline/sklek 20%, bench 25–30% | 9–10 | 60–120s |
| Beast (30% kompleks) | 30% (AZ 40%) | 6–7 | 120–180s |
| Beast (35% kompleks) | 35% (AZ 40%, bench 40%) | 6 | 150–180s / 180–240s |

Pravilo: kad se doda **treća vežba** ili **više serija**, procenat **pada** (40–50% → 20–35%), a pauza se skraćuje.

### C) SILAZNE SERIJE sa minimalnom pauzom (Zimski)
5 serija, od 50% do 30% (ili 25%) u koracima od 5%. Gradi se odozdo (videti 1.3). Pauza je minimalna. Kombinuje se sa ravnim serijama od 60–75% sa pauzom 120–180s.

### D) PIRAMIDE i LESTVICE
| Tip | Pravilo za vrh | Progresija | Pauza |
|---|---|---|---|
| Silazna `N…3,2,1` (Letnji D11) | vrh = 40% N (široki neutralni), 35% N (neutralni), 30% A (aus. chin-up) | **+1 na vrhu** nedeljno | Do 60s |
| Puna `1,2…N…2,1` (Letnji) | vrh = **40% N**, isti broj za obe vežbe kompleksa | +1 nedeljno, ili se vrh ponovi 2× kao "pola koraka" | minimalna |
| Lestvica `1,2,3…` (Između D8/D15) | po **ukupnom volumenu**: zbir ≈ **3.5 × MAX**, pa **4 × MAX** | +0.5 × MAX ukupno | Do 90s |
| Lestvica `2,4,6…` (propadanje) | zbir = 3.5 × P → vrh 28; 4 × P → vrh 30 (kod P = 60 tačno) | | Do 90s |
| Lestvica sa burpijem (Između D46) | vrh = **35%** Z / P, 25% S za incline | +1 nedeljno | minimalna |
| Lestvica do otkaza | AZ: 1, 2, 3… dok ne staneš | | Do 150s |
| Puna sa ponovljenim vrhom `1-N-N-1`, više serija (Zimski MAXXING) | po **zbiru**: N(N+1) ≤ ⌈75% × MAX⌉, 4s izdržaj gore između stepenika | +1 serija (ne vrh) | active rest |

Kako se iz volumena dobija vrh: za `1..n` važi zbir = n(n+1)/2. Uzmi n čiji je zbir najbliži ciljnom volumenu.
Primer: Z = 43, cilj 3.5 × 43 = 150.5, pa n = 17 (zbir 153) ✓.

### E) EMOM
Serija + odmor moraju stati u interval. Ako je interval "na 30s", jedna serija + pauza = 30s.

| Kontekst | Procenat | Primer |
|---|---|---|
| Jedna vežba, interval 30s (Letnji ned. 2–3) | **20%** | Z 9, P 12, S 18 |
| Par vežbi, interval 35–45s (Letnji ned. 4–7) | **20%** svaka (incline/bench 20–25% S) | Z 9 + P 12 |
| Vežba + burpi, ~60s (Između) | **25%** + burpi **20–25% BUR** | Z 11 + 5 |
| Jedna vežba, 60s, veliki broj (Zimski) | **35–40%** | P 14, S 20 |
| AZ EMOM 120s | **35% AZ** | 4 |
| Kružni, opadajuće po krugu, 60s (Zimski MAXXING) | krug 1: **55%** (Z, P, N, S), 50% A, 45% (šir. N, incline, bench); **−5% po krugu** | Z 9, 8, 7, 6, 6 |

Progresija ide preko **broja serija i kraćeg intervala**, a broj ponavljanja ostaje isti: 12 → 14 serija na 30s; pa parovi 15 serija na 45s → 40s → 16 serija na 40s → 14 serija na 35s. Beast: 8 → 9 → 10 krugova. Zimski kružni: 5 → 6 krugova (MAXXING: šesti krug nastaje ponavljanjem kruga 3).

### F) TALAS "AZ + propadanje na šipci" (Između)
Kompleks: 1 apsolutni zgib + propadanje na šipci (+ zgib u kasnijoj fazi).
| Serija-grupa | Propadanje na šipci | Zgib (od ned. 7) | Pauza (max) |
|---|---|---|---|
| 1 | 20% P | 20% Z | Do 60s (90s sa zgibom) |
| 2 | 30% P | 30% Z | Do 90s (120s) |
| 3 | 40% P | 40% Z | Do 120s (180s) |
| 4 | 50% P | 50% Z | Do 150s (210s) |
| 5 | 60% P | 60% Z | Do 180s (240s) |

Broj serija po grupi ide 5-4-3-2-1 → 4-4-3-2-2 → 3-3-3-3-3, pa ukupni volumen raste sa **5 × P na 6 × P**.
**Pauza = 5s po ponavljanju propadanja** (12 → 60s, 36 → 180s).

### G) Specijalne tehnike (Zimski)
- **Tempo 30X0 / 20X0:** 3s (2s) spuštanje, eksplozivno gore. 35–40% Z u adaptaciji, 50% Z u endurance fazi. Pauza 120–180s.
- **Myo setovi:** `(80/70/60/50% Zs) + 3 + 2`, sa 10–15s između delova. Sledeće nedelje +5% (85/75/65/55%).
- **JR propadanje / sklek:** lestvica 1→N, u kojoj se pre svakog "koraka" drži 4s gore i 4s dole. **Ladder** je isto, ali bez zadržaja dole. Ukupno ≈ 50–60% maxa po seriji (1–6 = 21, 1–7 = 28, 1–8 = 36).
- **Active rest:** pauza se popunjava zadatom laganom vežbom (npr. čučanj 6, 5, 4, 3, 2, 1 u 120s, ili neutralni zgib 5, 4, 3, 2, 1 "dovoljno").
- **TH / BH (MAXXING):** serija iz delova sa izdržajem između (`4 + 5s TH + 3 + 5s TH + 2`). Delovi silazno, odozdo (1.3): dno 10% Z, korak 5% Z. Izdržaj 5s, gore (TH) ili dole (BH). Pauza 180s.
- **Penalty serije (MAXXING):** silazne serije iznad maxa od Zs, odozdo (1.3): dno 70% → 80% Zs (+10% nedeljno), korak 15% Zs (27/23/19/15 → 29/25/21/17 kod Zs 21). Svako sečenje = kaznena serija (sklek 40% S) odmah, pa nastavak. Pauza 120s.

### H) NOGE (sve iz B)
| Vežba | Tipični % od B |
|---|---|
| Bugarski čučanj (po nozi) | 30–50% (u kružnom 35–45%) |
| Čučanj | 30–70% |
| Skok čučanj | 30–60% |
| Zakorak / iskorak (po nozi) | 25–50% |
| Skok iskorak | 30–40% po nozi, ili 35–50% "ukupno" |
| Glute bridge | 30–50% (jednonožni 25–30%) |
| Hamstring lever | 20–40% (jednonožni 20–25%) |
| Glute lever | 25–40% |
| Wall sit | fiksno: 30s → 100s |

Pauza je 60s (glute bridge 45s). U gustoj fazi pada na 30s, a u kružnom treningu je minimalna. Progresija: +1 serija nedeljno, zatim prelaz na parove i trojke, zatim 30s pauze i 8–10 serija.
Zimski MAXXING: kompleksi od 3–4 vežbe (i wall sit 60s kao deo kompleksa) sa pauzom 60–90s ili 45–60s, superset glute bridge 30–60s; progresija +1 serija (5 → 6), procenti isti.

### I) STOMAK / HIIT (opisno)
- **Letnji:** "Video ABS n" posle svakog gornjeg dana (osim dana sa piramidom), "HIIT n" posle svakog dana za noge. Video se menja na svake 1–2 nedelje (ABS 1 → 6, HIIT 1 → 3).
- **Između:** ABS posle 1–2 gornja dana nedeljno.
- **Zimski:** "ABS-HIIT n" posle dana za noge, kasnije 2 kruga sa pauzom 2–3 min.

---

## 5. Pauze: pravila po tipu i progresija

| Tip serije | Pauza |
|---|---|
| Ravne serije ≥ 60% (zgib, propadanje), teški dan | **300s**; zgib ≥ 90% → **360s** |
| Ravne serije 70–75% (Beast) | 300s |
| AZ serije (procenti) | 120–150s; na 90% → 150–180s |
| AZ × MAX | 150s (Letnji) / 240s (Beast) |
| Ravne serije 60–75% (Zimski) | 120s |
| 3 serije od 40–70% / top serije Zs (Zimski) | 180s |
| Superset 2 vežbe 40–50% | 180s → 180–240s |
| Kompleks 3 vežbe, 7 serija | 120–180s |
| Kompleks 3 vežbe, 9–10 serija | 60–120s |
| Kompleks sa AZ + 3 vežbe (Beast) | 150–180s → 180–240+s |
| Ravne 40% sklek, 8 serija (Beast) | 90s |
| Talas AZ + propadanje na šipci | **5s po ponavljanju** (+30–60s kad se doda zgib) |
| Silazna piramida | Do 60s |
| Lestvice (Beast) | Do 90s |
| Puna piramida, silazne serije, kružni | minimalna |
| EMOM | ostatak intervala |
| Noge | 60s → 30s |
| TH/BH serije (Zimski MAXXING) | 180s |
| Penalty serije (Zimski MAXXING) | 120s, bez rada (kaznene serije su u seriji, ne u pauzi) |
| Kompleksi nogu 3–4 vežbe (Zimski MAXXING) | 60–90s / 45–60s; GB superset 30–60s |

**Definicija minimalne pauze** (iz napomena): cilj je da sve serije budu gotove za što kraće vreme. Ne treba krenuti prebrzo pa "preživljavati", jer je tada ukupno vreme duže.

**Kako se pauze menjaju kroz challenge:** dok raste procenat, pauza ostaje ista ili raste (180 → 180–240s, 300 → 360s). Kad se pređe na fazu gustine (više serija, niži procenat), pauza pada (180 → 120–180 → 60–120s; noge 60 → 30s; EMOM 45 → 40 → 35s).

---

## 6. Univerzalni obrazac progresije

1. **2-nedeljni blokovi:** isti šablon se radi 2 nedelje (2. nedelja = +5–10% ili +1 serija ili +1 na vrhu piramide). Novi blok menja strukturu: pojedinačne vežbe → parovi → trojke.
2. **Redosled opterećenja:** prvo **intenzitet** (procenat ↑), zatim **volumen** (serije ↑), zatim **gustina** (pauza i interval ↓). Na kraju dolazi **vrh** (top serija ≥ 90% Zs/Ps i MAX pokušaji).
   Zimski to radi po fazama od 2 nedelje: Adaptation (ravne i silazne, % raste) → Endurance (EMOM, myo, JR, kružni) → **MAXXING** (vrh: top 90 → 105% Zs, penalty serije iznad maxa, izdržaji TH/BH, EMOM sa opadajućim brojevima). U vršnoj fazi 2. nedelja diže top i penalty seriju (+10–15% Zs) i dodaje seriju ili krug, a ostali procenti ostaju isti.
3. **Koraci:** ravne teške serije **+10%/ned.**; superseti i pomoćne vežbe **+5%/ned.**; piramide **+1 na vrhu/ned.**; EMOM, krugovi i noge **+1–2 serije/ned.**
4. **Ukupan volumen po glavnoj vežbi na teškom danu ≈ 3 × MAX**, a na danu sa lestvicom 3.5–4 × MAX.
5. **Nedelja:** 6 dana treninga + 1 odmor (u prvim nedeljama Beasta 5 + 2).

### Šablon nedelje (opšti)
| Dan | Letnji | Između (Beast) | Zimski |
|---|---|---|---|
| 1 | Teški dan (AZ + P + Z) | AZ/talas + lestvice / superset | Vuča/potisak: tempo + ravne + silazne |
| 2 | Noge + HIIT | Noge – kružni | Noge + ABS-HIIT |
| 3 | Superset / kompleks | Teški dan 70–75% | Vuča sa active rest |
| 4 | Piramide | AZ MAX + volumen 30–40% / EMOM + burpi | Potisak sa active rest / JR-ladder |
| 5 | Noge + HIIT | Noge – plyo | Noge + ABS-HIIT |
| 6 | EMOM | Kompleks 3 vežbe (od ned. 4) | Mešano tempo + silazne / EMOM krug |
| 7 | Odmor | Odmor | Odmor |

---

## 7. Challenge po challenge: pune tabele procenata

Oznake: `40% Z` = ⌈0.40 × Z⌉. "/n" = po nozi.

### 7.1 LETNJI ("Summer Shred")
Maxevi u podacima: AZ 11, Z 45, Zs 51, N 35, A 50, P 60, Ps 70, S 86, B 20.

**Nedelja 2 (D8–D13)**
| Dan | Blok | Recept | Pauza |
|---|---|---|---|
| 8 | Teški | AZ 2×MAX · P 5×60% · Z 5×60% | 150s / 300s |
| 9 | Noge | Bugarski 5×40%B/n · Čučanj 5×60%B · Glute bridge 5×50%B | 60 / 60 / 45s |
| 10 | Superset ×6 | (Z 40% + P 40%) · (N 40% + S 40%) · (Chin-up 35% N + Bench 40% S) | 180s |
| 11 | Silazne piramide | Šir. neutr. + pike: vrh 40% N · Neutr. + decline: vrh 35% N · Aus. chin-up + skullcrusher: vrh 30% A · Aus. zgib + incline: vrh 14 (≈28% A) | Do 60s |
| 12 | Noge | Zakorak 5×40%/n · Skok čučanj 5×50% · Hamstring lever 5×40% | 60s |
| 13 | EMOM 30s ×12 | Z, P, Chin-up (N), S, N, Incline (S), A, Bench (S), sve **20%** | EMOM |

**Nedelja 3 (D15–D20):** D15: AZ 3×MAX, P 4×70%, Z 4×70%. D16: Bugarski 6×40%, Čučanj 5×**70%**, GB 6×50%. D17 ×5: (Z **50%** + P 45%), (N 45% + S 45%), (Chin-up 40% N + Bench 45%), pauza 180–240s. D18: vrhovi **+1**. D19: Zakorak 6×40%, Skok čučanj 5×**60%**, HL 6×40%. D20: EMOM 30s × **14**.

**Nedelja 4 (D22–D27)**, od ovde klasično zaokruživanje
| Dan | Recept | Pauza |
|---|---|---|
| 22 | AZ 70/60/50/50% · P 5×70% · Z 5×80% · Chin-up + sklek puna piramida, vrh 40% N (14) | 120–150 / 300 / 300 / min |
| 23 | (Bugarski 30% + Zakorak 30%)×6 · (Skok čučanj 35% + Čučanj 45%)×6 · (HL 30% + GB 40%)×5 | 60s |
| 24 | ×7: (Z 40% **Zs** + P 30% **Ps** + Incline 25% S) · (N 45% + Decline 25% + S 30%) · (Chin-up 40% N + Skullcrusher 30% **P** + Bench 30% S) | 120–180s |
| 25 | Pune piramide (3 vežbe): vrh 14 / 14 / 15 (40% N, 40% N, 30% A) | min |
| 26 | (Skok iskorak 30%/n + Skok čučanj 40%)×6 · (Bugarski 40% + Wall sit 60s)×5 · (Glute lever 35% + GB 35%)×6 | 60s |
| 27 | EMOM **45s** × 15 parova: (Z 20% + P 20%) · (Chin-up 20% N + S 20%) · (N 20% + Incline 25%) · (A 20% + Bench 25%) | EMOM |

**Nedelja 5 (D29–D34):** D29: AZ isto, P 4×**80%**, Z 4×**90%** (360s), piramida vrh 15. D30: (Bugarski 35% + Zakorak 30%)×7, (Skok čučanj 40% + Čučanj 45%)×6, (HL 30% + GB 40%)×6. D31 ×7: (Z 50% Zs + P 35% Ps + Incline 25%), (N 50% + Decline 30% + S 30%), (Chin-up 40% + Skull 30% + Bench 35%). D32: vrhovi 15/15/16. D33: (Skok iskorak 35% + Skok čučanj 40%)×6, (Bugarski **50%** + Wall sit 60s)×5, (GL 35% + GB 40%)×6. D34: EMOM **40s** × 15.

**Nedelja 6 (D36–D41), vrh intenziteta + gustina**
| Dan | Recept | Pauza |
|---|---|---|
| 36 | AZ 80/70/60/50% · P: **90% Ps**, 80, 70, 65% P · Z: **90% Zs**, 80, ~70, 65% Z · (AZ 1 + Prop. na šipci ~17% P + Z 10%)×5 · Chin-up + sklek piramida vrh 16 | 120–150 / 300 / 360 / 90–120 / min |
| 37 | (Bugarski 30% + Zakorak 25%)×8 · (Skok čučanj 30% + Čučanj 35% + Wall 30s)×8 · (1L HL 20% + 1L GB 25%)×6 | **30s** |
| 38 | ×**9**: (Z 35% Zs + P 25% Ps + Incline 20%) · (N 40% + Decline 25% + S 20%) · (Chin-up 30% N + Skull 25% P + Bench 25%) | **60–120s** |
| 39 | Pune piramide: vrh 15 (2×), 15 (2×), 16 | min |
| 40 | (Skok iskorak 30% + Skok čučanj 35%)×7 · (Bugarski 50% + 1L HL 25%)×7 · (GL 25% + GB 30%)×7 | 30 / 45 / 30s |
| 41 | AZ EMOM 120s 8×35% · EMOM 40s × **16** parova (kao D34) | EMOM |

**Nedelja 7 (D43–D48), "test" nedelja**
| Dan | Recept | Pauza |
|---|---|---|
| 43 | AZ 90/80/70/60% · P: **105% Ps**, 70, 60, 55% P · Z: **100% Zs**, 75, 65, 55% Z · (AZ 1 + Prop. na šipci 20% P + Z 6)×5 · piramida vrh 16 | 150–180 / 300 / 360 |
| 44 | (Bugarski 35% + Zakorak 30%)×**10** · (Skok čučanj 35% + Čučanj 35% + Wall 40s)×10 · (1L HL 25% + 1L GB 30%)×6 | 30s |
| 45 | Kao D38, ×**10**, incline 25%, bench 30% | 60–120s |
| 46 | Pune piramide vrh 16 / 16 / 16 | min |
| 47 | Kao D40, ×8 | 30–45s |
| 48 | AZ EMOM 120s 10×35% · EMOM **35s** × 14 parova | EMOM |

### 7.2 IZMEĐU LETA I ZIME ("GO Beast / Beastmode")
Maxevi u podacima: AZ 7, Z 43, Zs 46, A 60, P 60, Ps 75, S 83, B 30, BUR 22. **Nema N testa**, pa se N i široki N računaju iz **Z**.

**Nedelje 2–3 (5 dana treninga, D11/D14/D18/D21 odmor)**
| Dan | Recept | Pauza |
|---|---|---|
| 8 / 15 | AZ lestvica do otkaza · Z lestvica 1…n, zbir **3.5×Z** (ned. 3: **4×Z**) · P lestvica 2,4,6…, zbir 3.5×P (4×P) · A 5×30% · Incline 5×30% S | Do 150 / Do 90 / Do 90 / 90 / 60s |
| 9 / 16 | Kružni ×4 (×5): Bugarski 35%/n + Glute lever 30% + Čučanj 40% + Zakorak 30%/n + Wall 45s | min |
| 10 / 17 | Z 3×70% (75%) · S 4×70% (75%) · N 4×60% Z (65%) · Incline 4×75% S (80%) | 300s |
| 12 / 19 | AZ 3×MAX (4×) · S 8×40% · (Z 30% + A 30%)×8 (×10) · (Incline + Bench)×6 na 30% (ned. 3: 40%) | 240 / 90 / 180 / 180 (240)s |
| 13 / 20 | (Skok iskorak 50% ukupno + Skok čučanj 50%)×8 (×10) · (HL 40% + Zakorak 40%/n)×5 (×6) | 60–90 / 60s |

**Nedelje 4–6 (6 dana treninga)**
| Dan u nedelji | Recept (ned. 4 → 5 → 6) | Pauza |
|---|---|---|
| 1 (D22/29/36) | Talas AZ 1 + Prop. na šipci 20/30/40/50/60% P (serije 5-4-3-2-1 → 4-4-3-2-2 → 3-3-3-3-3) · (Šir. N 50% Z + S 50%)×5 · (N 35% Z + Bench 35% S)×5 → ×7 → ×8 | 5s/pon. / 180 / 120s |
| 2 (D23/30/37) | Kružni ×5/5/6: Bugarski 45%/n + Glute lever 35% + Skok čučanj 40% + Zakorak 35%/n + Wall 60s | min |
| 3 (D24/31/38) | Z 4×75/70/75% · P 4–5×70% **Ps** · N 5–6×65/60/65% Z · S 5×70% | 300s |
| 4 (D25/32/39) | EMOM ×8/9/10: (Z 25% + Burpi sa sklekom 20% BUR) · (P 25% + Burpi 25%) · (N 25% Z + Burpi sa sklekom 20%) · (Incline 25% S + Polu-burpi 25%) | EMOM |
| 5 (D26/33/40) | (Skok iskorak 35% ukupno + Skok čučanj 45% + Čučanj 30%)×8/9/10 · (HL 35% + Zakorak 40%/n + GB 45%)×5/6/7 | 60–120 / 60s |
| 6 (D27/34/41) | (AZ 40% + P 40%)×6/6/7 · (N ~30% + Šir. N 30% Z + A 30%)×6/7/7 · (S 30% + Incline 25% + Bench 35%)×6 | 150–180 / 120–180s |

**Nedelje 7–8 (D43–D55)**
| Dan u nedelji | Recept (ned. 7 → 8) | Pauza |
|---|---|---|
| 1 (D43/50) | Talas AZ 1 + Prop. na šipci 20–60% P + **Z 20–60% Z** (5-4-3-2-1 → 3×5) · Šir. N + sklek lestvica: S 2,4,6… do 40% S, Šir. N = pola (17/34 → 18/36) | Do 90–240 / Do 90s |
| 2 (D44/51) | Kružni ×5/6: Bugarski 45% + Skok čučanj 35% + HL 40% + Zakorak 40% + Glute lever 40% + Wall 90s | min |
| 3 (D45/52) | (Z 75% + P 70% Ps)×4/5 · (N 65% Z + S 70%)×5/6 | 300s |
| 4 (D46/53) | Lestvice sa burpijem (isti broj burpija): Z 1…35% Z (16) · P 1…35% P (21) · N silazno od 16 · Incline + polu-burpi silazno od 25% S (21); ned. 8: vrhovi **+1** | min |
| 5 (D47/54) | (Skok iskorak 40% ukupno + Skok čučanj 50% + Čučanj 35% + Wall 45s)×8/10 · (HL 40% + Zakorak 50%/n + GL 35% + GB 40%)×6/7 | 60–120 / 60s |
| 6 (D48/55) | (AZ 40% + P 45% Ps + Z 30% Zs)×6 · (N 35% Zs + Šir. N 35% Z + A 35%)×6 · (S 35% + Incline 30% + Bench 40%)×6 | 180–240+ / 150–180s |

### 7.3 ZIMSKI ("Beyond Limits", BW TEŽI = teža verzija)
Maxevi u podacima: AZ 3, Z 16, Zs 21, N 15, A 38, P 40, Ps 47, S 58, B 30. Plan je "bez apsolutnog zgiba" (AZ = 3, verovatno ispod praga).

**ADAPTATION faza (D8–D21, ceil)**
| Dan (ned. 2 / 3) | Recept | Pauza |
|---|---|---|
| 8 / 15 | Z tempo 30X0 4×35% (20X0, 40%) · P silazno 50→30% · Z 4×60% (75%) · S silazno 50→30% · A 3×60% (70%) · Incline silazno 50→30% S | 120 / min / 120 / min / 120 / min |
| 9 / 16 | Skok čučanj 6×50% B · Iskorak 8×30%/n · GB 6×50% · Wall 4×60s (3×90s) | 60s |
| 10 / 17 | Šir. N 5×60% N (65%) · N 6×50% (55%) · A 5×50% (55%) · active rest: čučanj 6-5-4-3-2-1 u 120s | active rest |
| 11 / 18 | P 5×60% (65%) · S 5×50% (55%) · Incline 4×60% S (65%) · Bench 4×50% S (55%) · active rest: aus. zgib 5-4-3-2-1 u 180s | active rest |
| 12 / 19 | Bugarski 6×40%/n (45%) · Čučanj 6×50% · HL 5×30% (35%) · Wall 4×60s (3×75s) | 60s |
| 13 / 20 | P tempo 3×40% (45%) · Z silazno 50→25% (8…4) · P 3×60% (70%) · N silazno 50→25% · S 3×60% (70%) · A silazno 45→25% (18…10) | 180 / min / 180 / min / 180 / min |

**ENDURANCE faza (D22–D35, klasično zaokruživanje)**
| Dan (ned. 4 / 5) | Recept | Pauza |
|---|---|---|
| 22 / 29 | Z tempo 4×50% · P EMOM 8×35% · Z opadajuće **80/70/60% Zs** (85/75/65/55%) · S EMOM 8×35% · A 80/70/60% (85/75/65/55%) · Incline EMOM 8×35% S | 180 / EMOM / 180 / EMOM / 180 / EMOM |
| 23 / 30 | (Skok čučanj 40% + Čučanj 30%)×5 (×6) · (Skok iskorak 20%/n + Iskorak 15%/n)×5 · 1L GB 5×30% (×6) · Wall 4×90s (3×100s) | 60–90 / 30 / 60s |
| 24 / 31 | JR propadanje 3×(1–6) (4×) · Ladder propadanje 3×(1–7) · JR sklek 3×(1–8) · Ladder sklek 3×(1–8) · active rest: N 5-4-3-2-1 "dovoljno" | active rest |
| 25 / 32 | Z myo (80/70/60/50% Zs)+3+2 → (85/75/65/55%)+3+2 · (N 45% + A 40%)×5 → (N 60% + A 50%)×4 · (Z + Incline) silazno 7…1 → 8…1 · active rest: incline 6…1 | active rest / min |
| 26 / 33 | (Bugarski 30%/n + Čučanj 40%)×5 (×6) · Zakorak 5×40%/n · 1L HL 4×20% (25%) | 60–90 / 60s |
| 27 / 34 | EMOM kružni ×5 (×6): Z 35–40%, P 40%, N 40%, S 40%, Šir. N 40% N, Incline 35% S, A 40%, Bench 35% S | EMOM (1–2 min posle kruga po potrebi) |

**MAXXING faza (D36–D49, "Beyond Limits BW (teži)", klasično zaokruživanje)**
Treća faza Zimskog: vrh. Top serije do 105% Zs, penalty serije iznad maxa, zgib sa izdržajima (TH/BH), piramide 1-N-N-1 i kružni EMOM sa opadajućim brojevima. Ned. 7 ponavlja ned. 6, uz +1 seriju na nogama, +1 seriju piramide skleka, jaču top seriju i penalty seriju (+10% Zs) i jedan krug više u EMOM-u. D49 je odmor ("kraj izazova, odmor i evaluacija").
| Dan (ned. 6 / 7) | Recept | Pauza |
|---|---|---|
| 36 / 43 | Z top **90% Zs**, 85, 75% Zs (**105% Zs**, 80, 70%) · P EMOM 5×40% · Z 3×(4 + 5s **TH** + 3 + 5s TH + 2) · S EMOM 5×40% · Z 3×(4 + 5s **BH** + 3 + 5s BH + 2) · Incline EMOM 5×45% S | 180 / EMOM / 180 / EMOM / 180 / EMOM |
| 37 / 44 | (Bugarski 35%/n + Skok čučanj 40% + Čučanj 40% + Wall 60s)×5 (×6) · (1L GB 35%/n + GB 50%)×5 (×6) | 60–90 / 30–60s |
| 38 / 45 | JR propadanje 4×(1–6) · **Piramida** propadanje 3×(1-5-5-1) · JR sklek 3×(1–8) · Piramida sklek 3×(1-6-6-1) (4×) · active rest: N 5-4-3-2-1 "dovoljno" | active rest |
| 39 / 46 | Z **penalty serije** 27/23/19/15 (29/25/21/17), penalty set: sklek 23 (40% S) · (N 60% + A 50%)×4 · (Šir. N + Incline) silazno 8…1 (vrh 50% N) · active rest: incline 6…1 | 120 / active rest / min |
| 40 / 47 | (Bugarski 30%/n + Zakorak 35%/n + 1L GB 40%/n)×5 (×6) · (Iskorak 40%/n + Čučanj 50% + 1L HL 30%/n)×5 (×6) | 60–90 / 45–60s |
| 41 / 48 | EMOM kružni ×5 (×6), ponavljanja opadaju po krugu (−5% po krugu; ned. 7 krug 3 ponovljen): Z 55→35%, P 55→35%, N 55→35%, S 55→35%, Šir. N 45→25% N, Incline 45→25% S, A 50→30%, Bench 45→25% S | EMOM |

ABS-HIIT 3 posle dana nogu; u ned. 7 (D44/D47) 2 kruga sa pauzom 2–3 min, u ned. 6 (D37/D40) 1 krug.

**Nove konstrukcije (MAXXING):**
- **TH / BH** (top hold / bottom hold): serija iz delova sa izdržajem između, npr. `4 + 5s TH + 3 + 5s TH + 2` (9 pon. po seriji). Delovi su silazni i grade se odozdo kao u 1.3: dno = ⌈10% × Z⌉ = 2, korak = ⌈5% × Z⌉ = 1 → 4/3/2. Izdržaj je fiksan (5s). TH = izdržaj gore (brada iznad šipke), BH = izdržaj dole (vis).
- **Penalty serije**: silazne serije **iznad maxa**, građene odozdo (1.3) od **Zs**: dno ⌈70% × Zs⌉ = 15 (ned. 7: 80% → 17), korak ⌈15% × Zs⌉ = 4. Svako sečenje serije zgiba = odmah jedna kaznena serija (sklek 40% S), pa nastavak serije; posle serije pauza 120s bez rada. Cilj je što manje kaznenih serija.
- **Piramida 1-N-N-1**: puna piramida sa ponovljenim vrhom (1…N, N…1), sve u jednoj seriji, 4s izdržaj gore između stepenika (kao ladder, ali sa spuštanjem). Vrh po zbiru, kao JR/ladder: najveći N za koji je N(N+1) ≤ ⌈**75%** × MAX⌉ (P 40 → 30 → N = 5; S 58 → 44 → N = 6).
- **Kružni EMOM sa opadajućim ponavljanjima**: krug 1 je najjači, svaki sledeći krug −5% (ista baza). Šest krugova (D48) = pet krugova D41 sa ponovljenim krugom 3.
- **Kompleksi nogu sa 3–4 vežbe** (uključujući wall sit 60s u kompleksu) i opsezi pauza 30–60s i 45–60s.

**Validacija MAXXING (baza, %, rezultat; maxevi Z 16, Zs 21, N 15, A 38, P 40, S 58, B 30)**
| Dan | Vežba (podatak) | Baza, % | ceil | Poklapanje |
|---|---|---|---|---|
| 36 | Zgib 19, 18, 16 | 90 / 85 / 75% **Zs** | 19, 18, 16 | ✓ (Z bi tražio 115/110/100%) |
| 43 | Zgib 23, 17, 15 | **105%** / 80 / 70% Zs | 23, 17, 15 | ✓ (klasično bi bilo 110%) |
| 36/43 | Propadanje EMOM 16 | 40% P | 16 | ✓ |
| 36/43 | Sklek EMOM 23 | 40% S | 24 | ±1 (23.2, klasično) |
| 36/43 | Incline EMOM 26 | 45% S | 27 | ±1 (26.1, klasično) |
| 36/43 | Zgib TH/BH 4 + 3 + 2 | odozdo: dno 10% Z, korak 5% Z (1.3) | 4, 3, 2 | ✓ (klasično 25/20/15% Z) |
| 37/44 | Bugarski 11, Skok č. 12, Čučanj 12 | 35 / 40 / 40% B | 11, 12, 12 | ✓ |
| 37/44 | 1L GB 11, GB 15 | 35 / 50% B | 11, 15 | ✓ |
| 38/45 | JR P 1–6, JR S 1–8 | zbir ≤ 60% P, 65% S (kao Endurance) | 6, 8 | ✓ |
| 38/45 | Piramida P 1-5-5-1, S 1-6-6-1 | N(N+1) ≤ ⌈75% × MAX⌉ | 5, 6 | ✓ (vrh po % ne pogađa P: 5/40 = 12.5%) |
| 39 | Zgib penalty 27/23/19/15 | odozdo: dno 70% Zs, korak 15% Zs (1.3) | 27, 23, 19, 15 | ✓ (klasično: 130/110/90/70% Zs) |
| 46 | Zgib penalty 29/25/21/17 | odozdo: dno 80% Zs, korak 15% Zs | 29, 25, 21, 17 | ✓ (klasično: 140/120/100/80% Zs) |
| 39/46 | Penalty sklek 23 | 40% S | 24 | ±1 (23.2, klasično) |
| 39/46 | N 9 + A 19 | 60% N + 50% A | 9, 19 | ✓ (kao D32) |
| 39/46 | Šir. N + Incline 8…1 | vrh 50% N | 8 | ✓ (bez +1 u ned. 7) |
| 40/47 | Bugarski 9, Zakorak 11, 1L GB 12 | 30 / 35 / 40% B | 9, 11, 12 | ✓ |
| 40/47 | Iskorak 12, Čučanj 15, 1L HL 9 | 40 / 50 / 30% B | 12, 15, 9 | ✓ |
| 41 | Zgib 9, 8, 7, 6, 6 | 55→35% Z | 9, 8, 8, 7, 6 | krugovi 3–4 ±1 (klasično 7.2 → 7, 6.4 → 6) |
| 41 | Propadanje 22, 20, 18, 16, 14 | 55→35% P | isto | ✓ |
| 41 | Neutralni 9, 8, 7, 6, 6 | 55→35% **N** | isto | ✓ (klasično bi trebalo od Z) |
| 41 | Sklek 32, 29, 26, 23, 20 | 55→35% S | 32, 29, 27, 24, 21 | krugovi 3–5 ±1 |
| 41 | Šir. N 7, 6, 6, 5, 4 | 45→25% N | isto | ✓ |
| 41 | Incline / Bench 26, 23, 20, 17, 15 | 45→25% S | 27, 24, 21, 18, 15 | krugovi 1–4 ±1 |
| 41 | Australijski 19, 17, 15, 13, 11 | 50→30% A | 19, 18, 16, 14, 12 | krugovi 2–5 ±1 |
| 48 | isto kao 41, krug 4 = krug 3 | procenti 0, −5, −10, −10, −15, −20% | | 22 brojeva ±1 |

Zaključak: MAXXING podaci, kao ENDURANCE, koriste **klasično zaokruživanje** (sklek 23 = 40% × 58 = 23.2, incline 26 = 45% × 58 = 26.1). Brojevi sa konstantnim korakom (penalty serije, TH/BH delovi) se sa ceil tačno dobijaju gradnjom odozdo (1.3), a pojedinačna top serija sa 105% Zs. Ostaje 45 brojeva ±1 (sve klasično zaokruživanje, poglavlje 11).

---

## 8. Namena svakog challenga

| | Letnji (Summer Shred) | Između (Beastmode) | Zimski (Beyond Limits) |
|---|---|---|---|
| **Izgled / sagorevanje** | ★★★★★ | ★★★ | ★★★ |
| **Izdržljivost / kapacitet** | ★★★★ | ★★★★★ | ★★★★ |
| **Max u jednoj seriji** | ★★★★★ | ★★★ | ★★★★ |
| **Snaga (AZ, tempo)** | ★★★★ | ★★★ | ★★★ |
| Nivo | srednji–napredni | napredni | početni–srednji (guma, minimumi) |

**Letnji = izgled (+ max u jednoj seriji).** Ima 2 dana nogu sa HIIT-om i ABS posle skoro svakog gornjeg dana. Volumen je visok, a pauze se kasnije skraćuju (noge 30s, kompleksi 60–120s). To je obrazac za sagorevanje i definiciju. Ujedno ima **najčistiju max progresiju** u podacima: teški dan ide 60 → 70 → 80 → 90%, pa dolazi top serija 90–105% maxa sa zastajanjem. Taj šablon je specifično sredstvo za "više ponavljanja u jednoj seriji".

**Između = izdržljivost.** Burpiji su u EMOM-u i lestvicama, noge se rade kao kružni trening sa minimalnom pauzom, lestvice imaju ukupni volumen 3.5–4 × MAX, a talas na propadanju raste sa 5 × P na 6 × P. Teški dan stoji na 70–75% (rad sa mnogo ponavljanja pod umorom), a ne ide prema 100%. Fokus je radni kapacitet, a ne vrh.

**Zimski = baza i kvalitet, uz rast maxa kod slabijeg nivoa.** Plan je pravljen za niže maxeve: minimumi, guma, plan bez AZ. Tempo serije, myo setovi i JR zadržaji grade kvalitet ponavljanja i hipertrofiju. Top serije idu do 80–85% **Zs**, a u fazi MAXXING do 105% Zs. Faze su "Adaptation", "Endurance" i "MAXXING".
**Napomena:** prve 4 nedelje treninga plan zove "Endurance". Treća faza, **MAXXING** (ned. 6–7, 7.3), je u podacima i potvrđuje pretpostavku o fazi za max: top serije 90 → 105% Zs, penalty serije iznad maxa, izdržaji TH/BH i EMOM sa opadajućim brojevima. MAXXING iz podataka je **jedina** Zimska verzija; ranije dizajnirana faza Intenzitet se ne koristi (PRD D2, D83).
**Dopuna (poglavlje 12):** po raspodeli V/I, Zimski ima najviši prosečni intenzitet (~48% po seriji naspram ~25% u Letnjem) uz najmanji volumen. To ide u prilog tvojoj tezi da je Zimski za maxeve.

---

## 9. Deload (2 nedelje) + Retest nedelja

Podaci ne sadrže deload, pa je dizajniran po istoj logici: iste formule, manji procenti, manje serija, bez otkaza.

### 9.1 Principi
- **Volumen:** ned. D1 ≈ 35–40%, ned. D2 ≈ 45–50% nedeljnog volumena poslednje nedelje challenga.
- **Intenzitet:** D1 na 40–50%, D2 na 60–70% (podsećanje nervnog sistema pred test).
- **Bez:** MAX serija, lestvica do otkaza, minimalnih pauza, EMOM-a ispod 60s i burpija u D1.
- **4 dana treninga nedeljno**, a pre test nedelje 2 dana potpunog odmora.
- Računa se iz **starih maxeva** (iz test nedelje pre challenga).

### 9.2 Deload nedelja 1
| Dan | Recept | Pauza |
|---|---|---|
| D1 | AZ 2×50% (ako AZ ≥ 5) · Z 3×50% Z · P 3×50% P | 150 / 180 / 180s |
| D2 | Bugarski 3×30% B/n · Čučanj 3×40% B · Glute bridge 3×40% B · ABS lagano | 60s |
| D3 | Odmor | |
| D4 | (N 30% + S 30%)×3 · (A 30% + Incline 30% S)×3 | 120s |
| D5 | Odmor (šetnja, mobilnost) | |
| D6 | EMOM 60s, 2 kruga: Z 20% / S 20% / P 20% / A 20% (8 min) | EMOM 60s |
| D7 | Odmor | |

### 9.3 Deload nedelja 2
| Dan | Recept | Pauza |
|---|---|---|
| D8 | AZ 2×60% · Z 3×60% · P 3×60% · S 2×50% | 150 / 240 / 240 / 180s |
| D9 | Bugarski 3×40%/n · Skok čučanj 3×40% · Glute bridge 3×45% · kratki HIIT (½ videa) | 60s |
| D10 | Odmor | |
| D11 | **Otvarač:** Z 2×70% · P 2×70% · S 2×60% · A 2×60% · proba beep ritma: zgib EMOM 60s nivoi 1→5 | 240–300s |
| D12 | Lagano: 2×30% od Z, P, S, A + mobilnost | 90s |
| D13 | Odmor | |
| D14 | Odmor | |

### 9.4 Prilagođavanje po challengu
- **Posle Beastmode** (najveći volumen i gustina): D1 sve vežbe po 2 serije, D6 samo 1 krug. Burpi se vraća tek u D2 (1 krug EMOM-a sa 20% BUR).
- **Posle Letnjeg** (vrh intenziteta na kraju): standardno. AZ ostaje u oba dana jer je AZ progresivno rađen do 90%.
- **Posle Zimskog** (niži apsolutni volumen): standardno. U D8 može 1 serija više na 60%, a guma ostaje ista kao u challengu.

### 9.5 Retest nedelja (T1–T7)
Isti testovi i redosled kao u poglavlju 2.2. Burpi 60s dodaj samo ako je sledeći challenge Beastmode.
| T | Testovi |
|---|---|
| 1 | AZ, P bez zastajanja, A |
| 2 | Z bez zastajanja, P sa zastajanjem |
| 3 | Zs, Bugarski L/D |
| 4 | Ns, S |
| 5 | N, beep P (EMOM 45s) |
| 6 | beep Z (EMOM 60s), beep S (EMOM 30s) |
| 7 | Odmor → **novi maxevi** → sledeći challenge (izbor po cilju, poglavlje 8) |

---

## 10. Generator: kako da napraviš svoj challenge

1. **Test nedelja** (poglavlje 2). Zapiši sve maxeve. Za vežbe bez testa koristi mapu iz poglavlja 3.
2. **Izaberi cilj:** izgled → šablon Letnjeg; izdržljivost → Beast; max, baza, kvalitet i niži nivo → Zimski (PRD D1).
3. **Nedelja = 6 dana treninga + 1 odmor** (šablon iz poglavlja 6), u **2-nedeljnim blokovima**:
   - **Blok 1 (ned. 2–3):** pojedinačne vežbe i parovi. Teški dan 60 → 70%, superseti 40 → 45%, EMOM 20% na 30s, noge 40–60% B.
   - **Blok 2 (ned. 4–5):** trojke i pune piramide. Teški dan 70–80 → 80–90%, kompleksi 25–50%, EMOM parovi 45 → 40s, noge u parovima 30–45%.
   - **Blok 3 (ned. 6–7):** gustina + vrh. Top serija 90 → 105% Zs/Ps + back-off 80–55%, kompleksi 9–10 serija na 20–40% sa 60–120s, noge 8–10 serija sa 30s, EMOM 40 → 35s.
4. **Računaj** `⌈p × MAX⌉`, uvek nagore. Silazne serije gradi odozdo (1.3). Piramide postavljaj po vrhu (40% N) ili po ukupnom volumenu (3.5–4 × MAX).
5. **Pauze** uzmi iz tabele u poglavlju 5.
6. **Progresija:** +10% teške serije, +5% superseti i pomoćne vežbe, +1 na vrhu piramide, +1–2 serije za EMOM, krugove i noge.
7. **Posle 6–7 nedelja:** 2 nedelje deloada + retest (poglavlje 9), pa novi ciklus sa novim maxevima.

### Primer: blok 1, dan 1 za maxeve Z = 20, P = 30, AZ = 5
| Vežba | Ned. 2 | Ned. 3 |
|---|---|---|
| AZ | 2 × MAX (150s) | 3 × MAX |
| Propadanje | 5 × ⌈0.6 × 30⌉ = **5 × 18** (300s) | 4 × ⌈0.7 × 30⌉ = **4 × 21** |
| Zgib | 5 × ⌈0.6 × 20⌉ = **5 × 12** (300s) | 4 × ⌈0.7 × 20⌉ = **4 × 14** |

---

## 11. Validacija na sva 3 seta podataka

Za svaki broj iz planova traženi su baza, procenat (korak 5%) i zaokruživanje koji ga daju.

| Challenge | Brojeva | Tačno `⌈p × primarna baza⌉` | Objašnjeno alternativom (Zs/Ps ili klasično zaokruživanje) | Bez objašnjenja |
|---|---|---|---|---|
| Letnji | 152 | 134 (88%) | 16 | 2 |
| Između | 88 | 81 (92%) | 6 | 1 → objašnjen pravilom "+1 na vrhu lestvice" |
| Zimski | 100 | 91 (91%) | 8 | 1 → objašnjen gradnjom silaznih serija odozdo |
| Zimski MAXXING (D36–D48, dodato kasnije) | 158 | 118 (75%) | 40 (klasično zaokruživanje) | 0 |
| **Ukupno** | **498** | **424 (85%)** | **70 (14%)** | **2 (0.4%)** |

MAXXING: "tačno" uključuje brojeve koje ceil daje sa nekim procentom u koraku 5% (penalty serije i TH/BH delovi preko gradnje odozdo, 1.3). Generator za kružni EMOM drži pravilo −5% po krugu, pa kod zgiba 5 brojeva (krugovi sa 45% i 40% Z) ostaje ±1 iako bi ih nepravilni procenti pogodili. Ukupno je u MAXXING-u 45 brojeva ±1 u odnosu na ceil generator.

Noge (B): **100%** poklapanje u sva 3 challenga.

### Primeri provere
| Challenge | Dan | Plan | Formula | ✓ |
|---|---|---|---|---|
| Letnji | 10 | Zgib 18 + Propadanje 24 | 40% × 45 = 18, 40% × 60 = 24 | ✓ |
| Letnji | 13 | Australijski 10 | 20% × 50 = 10 | ✓ |
| Letnji | 29 | Zgib 4 × 41 | ⌈90% × 45⌉ = ⌈40.5⌉ = 41 | ✓ |
| Letnji | 36 | Propadanje 63 | 90% × Ps 70 = 63 | ✓ |
| Između | 10 | Zgib 3 × 31 | ⌈70% × 43⌉ = ⌈30.1⌉ = 31 | ✓ |
| Između | 10 | Neutralni 26 | ⌈60% × Z 43⌉ = ⌈25.8⌉ = 26 | ✓ |
| Između | 22 | Prop. na šipci 12/18/24/30/36 | 20/30/40/50/60% × 60 | ✓ |
| Između | 43 | Zgib 9/13/18/22/26 | ⌈20/30/40/50/60% × 43⌉ | ✓ |
| Između | 25 | Burpi 6 / burpi sa sklekom 5 | ⌈25% × 22⌉ = 6, ⌈20% × 22⌉ = 5 | ✓ |
| Zimski | 8 | Propadanje 20/18/16/14/12 | 50→30% × 40 | ✓ |
| Zimski | 22 | Zgib 17/15/13 | ⌈80/70/60% × Zs 21⌉ | ✓ |
| Zimski | 18 | Incline 38 | ⌈65% × 58⌉ = ⌈37.7⌉ = 38 | ✓ |

### Lista izuzetaka (gde ceil sa primarnom bazom ne daje tačan broj)
| Challenge / dan | Plan | Najbolje objašnjenje |
|---|---|---|
| Letnji D24 | Zgib 20 | 40% Zs = 20.4 (klasično zaokruživanje) |
| Letnji D31 | Zgib 26, Propadanje 25 | 50% Zs, 35% Ps |
| Letnji D27/D34/D38 | Sklek/Incline/Bench 17 | 20% × 86 = 17.2 (klasično) |
| Letnji D31 | Bench 30 | 35% × 86 = 30.1 (klasično) |
| Letnji D36 | Zgib 46 / 31 / 29 | 90% Zs / ~70% Z (31.5 → 31) / 65% Z (klasično) |
| Letnji D43 | Propadanje 74, Zgib 51 / 29 | 105% Ps, 100% Zs / 65% Z (klasično) |
| Letnji D43 | Zgib 6 u kompleksu | 10% Zs ili ≈12–13% Z (kompleks D36 × 1.2) |
| Letnji D36 | Propadanje na šipci 10 | nema čist procenat (≈17% P); D43 = 12 = 20% P |
| Letnji D11 | Aus. zgib + incline, vrh 14 | ≈28% A; verovatno postavljeno ručno ("aus. chin-up vrh − 1") |
| Između D24/31/38/45/52 | Propadanje 53 | 70% **Ps** (75) |
| Između D27 | Neutralni 14 | 30% Zs (ostali u tom kompleksu idu od Z) |
| Između D48 | P 34, Z 14, N 17 | 45% Ps, 30% Zs, 35% Zs |
| Između D53 | Lestvice 17 / 22 | prethodna nedelja +1 |
| Zimski D8 | Sklek 30 | silazne serije građene odozdo (18 + 4 × 3) |
| Zimski D22/D29/D25/D27 | Sklek 20/23, Incline/Bench 20, A 30/32/15 | ENDURANCE faza koristi klasično zaokruživanje |
| Zimski D36/D43 | Sklek EMOM 23, Incline EMOM 26 | 40% / 45% S, klasično (23.2, 26.1) |
| Zimski D39/D46 | Penalty sklek 23 | 40% S, klasično (23.2) |
| Zimski D41/D48 | Sklek 26/23/20, Incline i Bench 26/23/20/17, A 17/15/13/11, Zgib 7/6 | krugovi −5%, klasično (npr. 45% × 58 = 26.1, 45% × 16 = 7.2) |
| Zimski D43 | Zgib 23 | 105% Zs (klasično bi bilo 110% = 23.1) |
| Zimski D39/D46 | Penalty zgib 27/23 (29/25) | gradnja odozdo 70% (80%) Zs + 15% Zs; klasično 130/110% (140/120%) Zs |
| Zimski D41 | Neutralni 9/8/7/6/6 | 55→35% **N** sa ceil; klasično bi tražilo bazu Z |

---

## 12. Volumen, intenzitet i frekvencija (V / I / F)

### 12.1 Šta je šta
| Poluga | Značenje | Kako se meri u ovom sistemu |
|---|---|---|
| **Volumen (V)** | koliko ukupno rada uradiš | **Σ (serije × %)**, u "max jedinicama". 5 × 60% = 3.0 = tri maxa ukupno. Tako se mogu porediti ljudi sa različitim maxevima. |
| **Intenzitet (I)** | koliko je jedna serija teška | **% maxa** (prosečan po seriji i vršni = najteža serija) + koliko si blizu otkaza |
| **Frekvencija (F)** | koliko često opteretiš isti obrazac pokreta | **dana nedeljno** sa vučom / potiskom / nogama |
| *Gustina (D)* | koliko kratko odmaraš | pauza i EMOM interval. Nije deo "velike trojke", ali je za tetive skoro isto bitna kao volumen. |

Obrasci pokreta: **vuča** = zgib, neutralni, široki, chin-up, AZ, australijski (sve sa hvatom za šipku). **Potisak** = propadanje, sklek i varijante, bench dips, skullcrusher. **Noge** = sve iz B.

### 12.2 Raspodela u podacima (izračunato po nedeljama)
Serije uključuju i svaki "stepenik" piramide/lestvice, zato su brojevi kod Letnjeg veliki.

| Challenge / ned. | Vuča V | Vuča I prosek / vrh | Vuča F | Potisak V | Potisak I prosek / vrh | Potisak F | Noge V / F |
|---|---|---|---|---|---|---|---|
| Letnji ned. 2 | 32 | 25% / 100% (AZ MAX) | 4 | 25 | 20% / 60% | 4 | 14 / 2 |
| Letnji ned. 4 | 49 | 24% / 80% | 4 | 47 | 16% / 70% | 4 | 22 / 2 |
| Letnji ned. 6 | 59 | 25% / 102% | 4 | 51 | 15% / 105% | 4 | 26 / 2 |
| Beast ned. 2 | 19 | 36% / 100% (AZ MAX) | 3 | 18 | 38% / 76% | 3 | 18 / 2 |
| Beast ned. 4 | 25 | 34% / 77% | 4 | 28 | 38% / 88% | 4 | 23 / 2 |
| Beast ned. 7 | 35 | 29% / 77% | 4 | 32 | 30% / 88% | 4 | 30 / 2 |
| Zimski ned. 2 | 20 | **48%** / 62% | 3 | 21 | **50%** / 60% | 3 | 15 / 2 |
| Zimski ned. 4 | 27 | **47%** / 119% (myo) | 4 | 24 | 38% / 70% | 4 | 13 / 2 |

### 12.3 Šta to govori o svakom challengu
- **Letnji = visok V, nizak prosečni I, visok vršni I.** Vuča skoro duplira volumen za 4 nedelje (32 → 59), a prosečna serija ostaje oko 25%. Ogromna količina lakog rada (izgled, sagorevanje) plus jedan teški dan koji raste do 100%+ (max u jednoj seriji). **Za laktove je ovo najrizičniji profil**: vuča 4× nedeljno, ~240 "serija" sa šipkom, minimalne pauze.
- **Beast = umeren V koji stalno raste, srednji I, bez vrha.** Volumen raste ravnomerno (+85% od ned. 2 do ned. 7), I je 30–38%, vrh ne prelazi ~88% (osim AZ MAX). Klasičan profil za izdržljivost.
- **Zimski = najniži V, najviši prosečni I.** Prosečna serija je ~48% maxa, skoro duplo teža nego u Letnjem, a volumen je najmanji. Ovo **podržava tvoju tezu da je Zimski za maxeve**: manje ponavljanja, ali svako bliže maxu, uz tempo i myo. Takođe je najblaži profil za tetive po volumenu, ali ne i po intenzitetu.
- **F je kod svih isti:** vuča i potisak 3–4×, noge 2×. Razlika između challenga je skoro sasvim u V i I.

---

## 13. Lakat režim (teniski + golferski lakat)

> Ovo nije medicinski savet. Uskladi ga sa fizioterapeutom sa kojim si radio rehab. **Odmah stani** i javi se lekaru ako se pojavi oštar bol, utrnulost ili trnci u prstima, otok ili bol noću.

### 13.1 Zašto ne sve tri poluge odjednom
Tetive se adaptiraju sporije od mišića (nedelje do meseci). Najčešći okidač povratka bolova nije sam teret, nego **nagli skok ukupnog opterećenja**. Kod oba lakta to je pre svega **hvat i vuča**: teniski lakat ne voli stisak sa izvijenim zglobom (nathvat), a golferski ne voli podhvat (chin-up) i jak stisak pri vuči. Ako odmah vratiš i V, i I, i F, ne znaš koja je poluga izazvala problem, a rizik se množi.

**Moje mišljenje o redosledu:** kreni sa **umerenom F** (opterećenje raspoređeno na više dana je lakše za tetivu nego isti volumen u jednom danu), **niskim V** i **niskim I**. Zatim podiži **jednu polugu po koraku**, ovim redom:
1. **F** (vrati punu frekvenciju sa malim volumenom)
2. **V** (dodaj serije)
3. **D** (skrati pauze, uvedi EMOM i minimalne pauze)
4. **I** poslednji (top serije, MAX, AZ, myo)

Intenzitet ide poslednji zato što serije blizu otkaza najviše opterećuju tetivu po ponavljanju, a mogu se izbeći a da challenge i dalje radi svoj posao.

### 13.2 Polazne vrednosti i faze (procenat od normalnog plana)
**Tvoje stanje:** lakat najviše oseća **propadanje**. Zgib, sklek i australijski zgib radiš ~2 meseca bez problema (zgib 5 po seriji, australijski 10, piramida sklekova ~170 ukupno). Zato:
- **Propadanje i sve njegove varijante** idu svojim tokom **P0–P4** (13.6) i ne računaju se u tabeli ispod.
- Generator kreće od **L0/P0** kad nema pouzdane prethodne faze (PRD D5, F7.2). Poslednja potvrđena faza (kod tebe L1 za zgib, sklek i australijski) prenosi se samo kad je bezbedno: nema pogoršanja i postoji svež bol log. Polazni volumen je **referentna doza**: ono što već radiš bez bola. To nije donja granica: plafon trenutne faze uvek pobeđuje, a doza sme biti i 0 (PRD D11). Odatle raste najviše ~10–15% nedeljno.

| Faza (min. trajanje) | V vuča | V sklek varijante | V noge | I – plafon vuče | I – plafon skleka | F vuča | Pauze | Zabranjeno |
|---|---|---|---|---|---|---|---|---|
| **L0 Uvod** (2 ned.) | **50%** | 70% | 100% | **60%**, bez otkaza (2–3 pon. u rezervi) | 70% | **2–3× ned.**, nikad 2 dana zaredom | ×1.5 | AZ, MAX, top serije, myo, chin-up, skullcrusher, EMOM < 60s, minimalne pauze na vuči |
| **L1 Frekvencija** (2 ned.) | 60% | 80% | 100% | 60% | 75% | **pun plan** (3–4×) | ×1.5 | isto |
| **L2 Volumen** (2 ned.) | **80%** | 90% | 100% | 65–70% | 80% | pun plan | ×1.25 | AZ, MAX, top serije, myo |
| **L3 Gustina** (2 ned.) | 90% | 100% | 100% | 70–75% | 90% | pun plan | **normalne**, EMOM dozvoljen | MAX, top serije ≥ 90% |
| **L4 Intenzitet** (2 ned.) | 100% | 100% | 100% | **85% → 100%** (+5%/ned.) | 100% | pun plan | normalne | penalty serije i jurenje ponavljanja (PRD D13; važi u svakoj L fazi); AZ tek kad L4 prođe bez bola |

Posle L4 radiš normalan plan. Kao **deload** u lakat režimu uzmi jednu nedelju na **L1 nivou posle svake 3 nedelje** (normalni deload iz poglavlja 9 je i dalje na kraju challenga).

### 13.3 Kako se smanjenja primenjuju na formulu
- **V** smanjuješ **brojem serija**, a ne ponavljanjima: `serije_nove = max(2, round(serije × V))` (legacy pravilo; kad plafon ili tolerisana doza traže manje, pobeđuje plafon i 0 serija je dozvoljeno, PRD D11). Piramide: vrh × √V (zadržava oblik). EMOM: broj serija × V.
- **I plafon:** `% = min(% iz plana, plafon)`. Ako je plan 80% a plafon 60%, radiš ⌈0.60 × MAX⌉.
- **Pauze:** `pauza × faktor` (EMOM interval se produžava za isti faktor, npr. 30s → 45s).
- **Max za računanje:** u L0–L2 nemoj testirati vuču do otkaza. Testiraj do **tehničkog otkaza sa 2 ponavljanja u rezervi** i upiši `observed` (urađeno) i prijavljeni RIR. `estimated = observed + RIR` je samo procena; training max je konzervativan (podrazumevano `observed`), bez "+2" (PRD D12). Ako ni to ne ide, upiši `stari max × 0.8`.

### 13.4 Pravilo bola (kada sme dalje)
Skala 0–10 (0 = ništa, 10 = najgore):
| Tokom treninga | Sutradan ujutru | Odluka |
|---|---|---|
| ≤ 3/10 | isto ili bolje nego pre | ✅ posle min. trajanja faze → **sledeća faza** |
| 4–5/10 | malo gore, prođe do podne | ⏸ **ponovi** istu fazu |
| > 5/10 | gore ceo dan | ⏪ **vrati se fazu nazad** (ili L0) |

Prati bol posebno za levu i desnu ruku i za oba mesta (spolja = teniski, unutra = golferski). Faza se menja po gorem laktu.

### 13.5 Zamene vežbi (za laktove)
| Umesto | Koristi u L0–L2 | Zašto |
|---|---|---|
| Chin-up (podhvat) | neutralni zgib | podhvat jače opterećuje unutrašnju stranu (golferski) |
| Široki zgib / nathvat do otkaza | neutralni ili australijski zgib | nathvat + jak stisak opterećuje spoljnu stranu (teniski) |
| Skullcrusher | incline sklek ili bench dips | direktno opterećuje lakat u krajnjem pregibu |
| Apsolutni zgib | izbaciti do L4 | najveći intenzitet po ponavljanju |
| Propadanje, propadanje na šipci, bench dips | tok P0–P4 (13.6) | najviše opterećuje tvoj lakat (duboki pregib + veliki teret na triceps) |
| Zgib bez pomoći, ako je max < 8 | zgib sa gumom (pravilo iz Zimskog) | spušta I bez promene šeme |
| Penalty serije (iznad maxa) | ravne serije 70% Zs, bez kaznenih serija, u svakoj L fazi dok je lakat režim aktivan, uključujući L4 (PRD D13) | rad do otkaza i iznad maxa je najteži za tetivu |
| Bottom hold (BH) u visu | top hold (TH) u L0–L1 | vis sa opruženim laktom pod celom težinom + stisak; TH je izometrija u pregibu (zadržaj, kao JR) |

**Zadrži i pojačaj:** tempo serije (30X0) i izometrijske zadržaje (JR stil). Sporo spuštanje i zadržaji su "prijatni" za tetive i deo su većine rehab protokola. Pre svakog dana sa vučom uradi svoj rehab zagrevanje (npr. izometrija ekstenzora i fleksora ručnog zgloba). Hvat drži opušten koliko može ("ne gnječi šipku").

### 13.6 Tok za propadanje (P0–P4): pred-vežbe → povratak
U lakat režimu generator **svaku vežbu iz porodice propadanja** zamenjuje pred-vežbom iz trenutne P faze. To važi za propadanje, propadanje na šipci, bench dips i skullcrusher. Struktura dana ostaje ista (broj serija, pauza, mesto u supersetu/EMOM-u), menja se samo vežba i način računanja.

| Faza (min. 2 ned.) | Šta radiš umesto propadanja | Doziranje | Pauza |
|---|---|---|---|
| **P0 – bez propadanja** | **zadržaj u gornjoj poziciji** (ruke opružene, ramena dole) + **ekstenzija tricepsa sa gumom** + **uski incline sklek** | zadržaj 3–4 × 20–30s · guma 3 × 15–20, lagano · uski incline sklek = isti % iz plana, ali od **S** i × 0.8 | 60–90s |
| **P1 – izometrija pod uglom** | zadržaj gore 30–45s + **zadržaj na pola puta** (lakat ~30–45° pregiba) 3–4 × 10–20s + uski sklek | zadržaji u vremenu, uski sklek % od S × 0.8 | 90s |
| **P2 – negativi, kratak opseg** | **sporo spuštanje** 3–4s do ~60–90° u laktu, gore uz pomoć nogu/gume | 3–5 × 3–5 pon. | 120s |
| **P3 – pun pokret sa gumom** | propadanje sa gumom, tempo 30X0, do 90° u laktu | od testa sa gumom: ⌈% × P_guma⌉, plafon **50%** | ×1.25 |
| **P4 – propadanje bez gume** | normalno propadanje | P testiraš sa 2 ponavljanja u rezervi (13.3). Plafon raste 60 → 70 → 80% → pun plan po L pravilima | normalne |

- Prelaz u sledeću fazu ide **po pravilu bola iz 13.4**, posle najmanje 2 nedelje.
- **Skullcrusher se ne vraća pre P4.** Bench dips i propadanje na šipci se vraćaju tek kada je P4 stabilan 2 nedelje.
- Ako u P2–P4 bol skoči preko 5/10, vraćaš se **jednu P fazu nazad**, a ne na P0.

### 13.7 Tvoj nedeljni raspored
| Dan | Ujutru | Uveče |
|---|---|---|
| Ponedeljak | **Upper A**: teški dan (zgib + zamena za propadanje + AZ kad dođe L4) | rehab podlaktice |
| Utorak | **Noge** + prehab ramena | |
| Sreda | odmor | |
| Četvrtak | **Upper B**: superset / kompleks (vuča + sklek varijante) | rehab podlaktice |
| Petak | **Noge** + prehab ramena | |
| Subota | **Upper C**: EMOM (L0–L2) ili piramida (od L3), naizmenično po nedeljama | |
| Nedelja | odmor | |

Kako generator spušta challenge od 6 dana na ovaj raspored od 5 dana:
- Challenge ima 4 gornja dana (teški, superset, piramida, EMOM), a ti imaš 3. **Piramida i EMOM dele subotu** (naizmenično po nedeljama). U L0–L2 subota je samo EMOM sa intervalom ≥ 60s, jer piramide sa minimalnom pauzom nose najviše hvata u najkraćem vremenu.
- Vuča je 3× nedeljno i **nikad dva dana zaredom** (pon / čet / sub). To se već poklapa sa pravilom za F iz 13.2.
- **Rehab podlaktice** je uveče posle Upper A i Upper B, pa ti dani nose dvostruko opterećenje za podlakticu. Najteži hvat (AZ, top serije, MAX) zato ide **samo na ponedeljak**, posle odmora u nedelju. Subota je samo 1 dan pre ponedeljka, pa tamo nikad ne ide ništa blizu otkaza.
- **Prehab ramena** ide uz noge (uto / pet). Generator ga ne dira, samo ga upisuje u plan kao fiksnu stavku.
- Blok koji subotom ne dođe na red (piramida ili EMOM) **se te nedelje izostavlja**, a ne prebacuje na druge dane. Prebacivanje bi povećalo volumen vuče po danu, a to je gore za laktove od jednog bloka manje.

---

## 14. Parametri za aplikaciju (generator)

Sve iz ovog fajla se svodi na nekoliko ulaza i pravila:

```
ULAZ
  maxevi:         AZ, Z, Zs, N, Ns, A, P, Ps, S, B, BUR, beep Z/S/P
  cilj:           "izgled" | "izdrzljivost" | "max"   → šablon Letnji | Beast | Zimski
  režim:          "normal" | "lakat"
  faza_lakat:     L0..L4 (samo u režimu lakat, menja se po pravilu bola)
  faza_propadanje: P0..P4 (13.6), nezavisna od L faze
  tolerisano:     { vežba: trenutni bezbolni volumen }   → referentna doza, ne donja granica (13.2, PRD D11)
  raspored:       dani u nedelji + tip dana (npr. pon/čet/sub upper, uto/pet noge, sre/ned odmor)
  fiksne_stavke:  rehab podlaktice (pon, čet uveče), prehab ramena (uz noge)
  bol_log:        [ {datum, ruka, strana, vežba, tokom, sutradan} ]   (za automatsku odluku 13.4)

PRAVILA
  reps          = ceil(p × MAX[baza(vezba)])                    (pogl. 1, 3)
  silazne       = gradi odozdo, korak = ceil(0.05 × MAX)           (1.3)
  piramide      = vrh 35–40% ili zbir 3.5–4 × MAX                  (4D)
  pauza         = tabela po tipu bloka × faktor_pauze              (pogl. 5)
  progresija    = 2-ned. blokovi: I → V → D → vrh                  (pogl. 6)
  deload        = posle challenga: 2 ned. (9.2–9.3) + retest (9.5)

MODIFIKATORI (po obrascu: vuča / potisak / noge)
  V_faktor      → broj serija
  I_plafon      → max % po seriji
  F_vuča        → najviše dana sa vučom nedeljno, bez dva zaredom
  faktor_pauze  → pauze i EMOM interval
  zabrane       → lista vežbi/blokova koji se izbacuju ili menjaju (13.5)

  normal: sve = 1.0, bez plafona
  lakat:  vrednosti iz tabele 13.2 za trenutnu fazu
```

Redosled koji generator primenjuje: **šablon (cilj) → spajanje na tvoj raspored (13.7) → % iz plana → I plafon → V (serije; "tolerisano" je referentna doza, plafon pobeđuje i doza sme biti 0, PRD D11) → F (raspored dana) → pauze → zamene vežbi (13.5) i propadanja po P fazi (13.6) → ⌈⌉ zaokruživanje.**

---

## 15. Rečnik
- **EMOM na Xs:** na svakih X sekundi počinje nova serija. Odmor je ono što ostane od intervala.
- **Minimalna pauza:** što kraće ukupno vreme svih serija, ali bez sprinta na početku.
- **Do Xs:** pauza najviše X sekundi.
- **Active rest:** pauza ispunjena zadatom laganom vežbom, u zadatom vremenu ili "dovoljno" (dok ne budeš spreman za kvalitetnu seriju).
- **Myo set:** `a + b + c` sa 10–15s između delova, sve se računa kao 1 serija.
- **JR:** lestvica sa zadržajima od 4s gore i 4s dole pre svakog koraka. **Ladder** je isto, bez zadržaja dole.
- **Tempo 30X0:** 3s dole, 0s pauza, eksplozivno gore, 0s gore.

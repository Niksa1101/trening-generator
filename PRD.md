# PRD: Generator high-reps kalisteničkih treninga

| | |
|---|---|
| Status | Odobreno za implementaciju (v1) |
| Datum | 2026-11-11 |
| Izvor pravila | [`Sistem treninga - high reps kalistenika.md`](Sistem%20treninga%20-%20high%20reps%20kalistenika.md) (u daljem tekstu **Sistem**) |
| Povezani dokumenti | [TECH.md](TECH.md) (kako) · [DB.md](DB.md) (podaci) |

> Ovaj dokument opisuje **šta** aplikacija radi. Pravila računanja se ne kopiraju ovde. Referiše se na poglavlja Sistema (npr. "Sistem 1.3"). Kad se PRD i Sistem razlikuju, važi PRD, a sva odstupanja su navedena u odeljku 4.

---

## 1. Pregled

### 1.1 Problem
Imaš tri reverse-engineerovana challenga (Letnji, Beast, Zimski) i kompletan skup pravila za njih. Svaki plan danas moraš ručno da računaš iz maxeva, a uz to imaš i povredu laktova (teniski + golferski, obe ruke) koja traži postepeno vraćanje opterećenja.

### 1.2 Rešenje
Privatna web aplikacija (PWA za telefon) koja:
1. te vodi kroz **test nedelju** i beleži maxeve,
2. iz maxeva i izabranog **cilja** generiše **ceo ciklus**: trening nedelje, deload i retest,
3. opciono uključuje **režim "Povreda laktova"**, koji automatski prilagođava plan (L0–L4, P0–P4),
4. **čuva plan**, pa ga otvaraš bilo kad i sa bilo kog uređaja bez ponovnog generisanja,
5. prati odrađene serije, bol u laktovima i vodi te tajmerima kroz trening.

### 1.3 Korisnik
Samo jedan korisnik (ti). Nema javne registracije. Nalog se pravi seed skriptom.

### 1.4 Medicinska napomena
Aplikacija nije medicinski savet (Sistem 13). Napomena iz Sistema 13 se prikazuje pri uključivanju lakat režima i na ekranu bol loga: **odmah stani** pri oštrom bolu, utrnulosti ili trncima, otoku ili noćnom bolu.

---

## 2. Ciljevi i uspeh

| Cilj proizvoda | Merilo |
|---|---|
| Plan bez ručnog računanja | 100% brojeva u planu dolazi iz engine-a i proverljivo je (vidi se formula) |
| Tačnost u odnosu na Sistem | Golden testovi iz Sistema 1.1, 1.3, 10, 11 prolaze (vidi TECH.md §9) |
| Plan uvek dostupan | "Danas" se otvara za < 1s na 4G mreži; radi i offline |
| Bezbedno | Pristup samo uz lozinku + TOTP; brute-force zaustavljen rate limitom i lockout-om |
| Sigurno za laktove | U lakat režimu nijedna stavka ne prelazi plafon faze i nijedna zabranjena vežba se ne pojavljuje |

---

## 3. Ciljevi treninga → šabloni

| Izbor u aplikaciji | Kod (`goal`) | Šablon (`template`) | Trening nedelja | Osnova |
|---|---|---|---|---|
| Povećanje maxa u seriji | `max` | `zimski` | 6 | Sistem 7.3 (ned. 2–5) + **faza Intenzitet** (ned. 6–7, dizajnirana) |
| Poboljšanje izdržljivosti | `izdrzljivost` | `beast` | 7 | Sistem 7.2 (ned. 2–8) |
| Izgled | `izgled` | `letnji` | 6 | Sistem 7.1 (ned. 2–7) |

Uz bilo koji cilj može se uključiti **"Povreda laktova"** (`elbow_mode`), **samo pre generisanja** (u čarobnjaku za novi ciklus).

### 3.1 Struktura ciklusa
```
[Test nedelja 7 d] → [Trening nedelje 6 / 7 / 6] → [Deload 2 ned.] → [Retest 7 d]
                         ↑ u lakat režimu: + 1 "lakat deload" nedelja posle svake 3 trening nedelje
```
- **Retest** jednog ciklusa je **test nedelja** sledećeg. Sledeći ciklus ne ponavlja test.
- Datum početka bira korisnik (podrazumevano: sledeći ponedeljak).

### 3.2 Zimski: faza "Intenzitet" (ned. 6–7), *dizajnirano, nije iz podataka*
Podaci za Zimski pokrivaju samo Adaptation (ned. 2–3) i Endurance (ned. 4–5). Treća faza je dizajnirana po pravilima iz Sistema 6: prvo raste intenzitet, zatim dolazi vrh. Struktura dana je ista kao u Endurance fazi.

| Dan | Ned. 6 | Ned. 7 | Pauza |
|---|---|---|---|
| 1 | Z tempo 20X0 4×55% · P EMOM 8×40% · Z top **90% Zs**, 80, 70% Zs · S EMOM 8×40% · A 90/80/70% · Incline EMOM 8×40% S | Z tempo 4×55% · Z top **95% Zs**, 85, 75, 65% Zs · A 95/85/75/65% · EMOM-i isto | 180s (240s za ≥ 90%) / EMOM 60s |
| 2 (noge) | (Skok čučanj 45% + Čučanj 35%)×6 · (Skok iskorak 25%/n + Iskorak 20%/n)×5 · 1L GB 6×35% · Wall 3×100s | ×7 · ×6 · 1L GB 6×40% · Wall 2×120s | 60–90 / 30 / 60s |
| 3 | JR propadanje 4×(lestvica do ~60% P) · Ladder propadanje 3× · JR sklek 4× · Ladder sklek 3× · active rest N 5-4-3-2-1 | vrhovi lestvica +1 | active rest |
| 4 | Z myo **(90/80/70/60% Zs)+3+2** · (N 60% + A 55%)×4 · (Z + Incline) silazno 9…1 | myo (95/85/75/65% Zs)+3+2 · (N 65% + A 60%)×4 · silazno 10…1 | active rest / min |
| 5 (noge) | (Bugarski 35%/n + Čučanj 45%)×6 · Zakorak 6×45%/n · 1L HL 4×25% | ×7 · 6×50% · 4×30% | 60–90 / 60s |
| 6 | EMOM kružni ×7: Z 40–45%, P 45%, N 45%, S 45%, Šir. N 45% N, Incline 40% S, A 45%, Bench 40% S | ×7, svi +5% | EMOM 60s |

JR/Ladder lestvice: vrh `n` je najveći broj za koji je zbir `n(n+1)/2` ≤ ciljnog procenta maxa (Sistem 4G). Zaokruživanje je i ovde ceil.

---

## 4. Odluke koje menjaju ili dopunjuju Sistem

| # | Odluka | Sistem kaže | Razlog |
|---|---|---|---|
| D1 | Cilj Max → **Zimski** | 10: max → Letnji; 14: max → Zimski | Tvoja odluka (V/I analiza, Sistem 12.3) |
| D2 | Zimski ima 6 trening nedelja (dodata faza Intenzitet) | podaci imaju 4 | Ravnopravna dužina ciklusa |
| D3 | Dužine su prirodne: Letnji 6, Beast 7, Zimski 6 | 10: "6–7 nedelja" | Verno podacima |
| D4 | Zaokruživanje je **uvek ceil** | 1.2: klasično u kasnijim blokovima | Preporuka Sistema za samostalno računanje |
| D5 | Lakat režim **uvek kreće od L0/P0** | 13.2: kreni od L1 | Tvoja odluka (opreznije) |
| D6 | Lakat deload = **dodatna** nedelja na L1 posle svake 3 trening nedelje, šablon pauzira | 13.2: "jedna nedelja na L1 posle svake 3" | Tvoja odluka |
| D7 | Lakat režim se bira samo pre generisanja | — | Tvoja odluka |
| D8 | ABS/HIIT su generisani blokovi (biblioteka u aplikaciji) | 4I: "Video ABS n" | Tvoja odluka |
| D9 | Rehab/prehab su samo tekstualne stavke | 13.7 | Tvoja odluka |
| D10 | Mapiranje na raspored i "pred-teški slot" plafon važe i van lakat režima (F3.4) | 13.7 je u lakat poglavlju | Tvoj raspored je isti u oba režima |

---

## 5. Tok korisnika

```
Login (username + lozinka) → TOTP kod
  └─ prvi login: obavezno podešavanje TOTP-a + backup kodovi
Početna = "Danas"
  ├─ nema aktivnog ciklusa → "Novi ciklus" (čarobnjak)
  │     1. Cilj (Max / Izdržljivost / Izgled)
  │     2. Povreda laktova (da/ne) + disclaimer
  │     3. (ako da) Tolerisani volumen po vežbi
  │     4. Raspored (default 5-dnevni, može izmena)
  │     5. Datum početka
  │   → kreira ciklus u statusu `testiranje`
  ├─ Test nedelja (vođena) → unos rezultata dan po dan → "Zaključaj maxeve"
  │   → generiše se plan (trening + deload + retest) → status `trening`
  ├─ Danas: današnji trening, čekiranje serija, tajmeri, (lakat) bol log
  ├─ Lakat: predlog promene faze → potvrda → preračun ostatka plana
  ├─ Deload → Retest → "Zaključaj nove maxeve" → ciklus `zavrsen` → čarobnjak za sledeći (preskače test)
  └─ Istorija · Podešavanja
```

---

## 6. Funkcionalni zahtevi

Format: zahtev → **PK** (prihvatni kriterijumi).

### F1. Autentifikacija i nalog
- F1.1 Prijava korisničkim imenom i lozinkom. Registracija ne postoji, a nalog pravi `db:seed` skripta.
- F1.2 **TOTP je obavezan.** Dok 2FA nije podešen, jedina dostupna stranica je podešavanje 2FA (QR + ručni ključ + potvrda kodom). Posle podešavanja se prikazuje 10 backup kodova (jednokratni prikaz).
- F1.3 Prijava sa uključenim 2FA: lozinka → kod (TOTP ili backup kod). Sesija nastaje tek posle koda.
- F1.4 Sesija traje 30 dana i produžava se pri korišćenju (klizno).
- F1.5 Podešavanja: promena lozinke (traži staru + TOTP), nova grupa backup kodova, lista aktivnih sesija (uređaj, IP, poslednja aktivnost), odjava jedne ili svih sesija.
- F1.6 Rate limit i lockout (detalji u TECH.md §6). Poruke greške su uvek generičke ("Pogrešni podaci za prijavu").
- **PK:** bez ispravnog TOTP-a nijedna app ruta ni API ne vraća podatke. Posle 5 pogrešnih pokušaja za isti username nalog je zaključan (15 min, pa duže). Zaključan nalog prikazuje generičku poruku. Svaki pokušaj se upisuje u audit log.

### F2. Vođena test nedelja
- F2.1 Raspored testova po **Sistem 2.2** (Dan 1–6 testovi, Dan 7 odmor), sa uputstvima po testu (bez/sa zastajanjem, beep protokol Sistem 2.3).
- F2.2 Unos rezultata za svaki test. Rezultat može da se izmeni dok maxevi nisu zaključani.
- F2.3 **Beep test** ima ugrađen tajmer (F6.3), a rezultat se upisuje automatski kao poslednji završeni nivo (može ručna korekcija).
- F2.4 **Guma i minimumi (Sistem 2.4):** ako je Z, Zs, N ili P < 5, S < 15 ili A < 10, aplikacija traži ponovni test sa gumom i oznaku gume (tekst, npr. "crvena"). Ta guma se pamti i prikazuje uz sve vežbe iz te baze kroz ceo ciklus.
- F2.5 **Izvedeni maxevi** za netestirano (Sistem 3): `N = ⌈0.8 × Z⌉`, `Zs = ⌈1.1 × Z⌉`, `Ps = ⌈1.2 × P⌉`. Ns se ne koristi. BUR je potreban samo za Beast (ako nedostaje: Beast EMOM sa burpijem koristi fiksno 5 ponavljanja). AZ < 5 ili prazno znači plan "bez apsolutnog zgiba". Izvedene vrednosti su vidljivo označene.
- F2.6 **Lakat varijanta test nedelje** (ako je `elbow_mode`):
  - vuča (Z, N, A) se testira do tehničkog otkaza sa 2 ponavljanja u rezervi, a upisuje se `rezultat + 2` (Sistem 13.3),
  - ne testira se: AZ, Zs, Ns, P, Ps, beep Z, beep P (Zs se izvodi iz Z),
  - testovi se raspoređuju samo na upper slotove rasporeda, nikad dva dana vuče zaredom,
  - bez maxa P plan i tako radi P0 (zamene se računaju od S).
- F2.7 "Zaključaj maxeve" pokreće generisanje (F3). Posle toga se maxevi ne menjaju (novi maxevi = sledeći ciklus).
- **PK:** maxevi Letnjeg iz Sistema 7.1 (AZ 11, Z 45, …) uneti ručno daju plan čiji golden dani odgovaraju Sistemu (TECH.md §9).

### F3. Generisanje plana
- F3.1 **Pipeline** tačno po Sistemu 14: šablon (cilj) → mapiranje na raspored → % iz plana → I plafon → V (serije, ne ispod tolerisanog) → F → pauze → zamene vežbi (13.5) i P faza (13.6) → ceil.
- F3.2 **Formula** `reps = ⌈p × MAX[baza(vežba)]⌉` (Sistem 1), baze po Sistemu 3, silazne serije odozdo (1.3), piramide i lestvice po vrhu ili ukupnom volumenu (4D), pauze po Sistemu 5.
- F3.3 **Deload** (Sistem 9.2–9.3) se računa iz maxeva ciklusa (starih), uz prilagođavanje po šablonu (9.4). **Retest** je po Sistemu 9.5. Burpi test se dodaje samo ako je sledeći planirani cilj Izdržljivost (korisnik bira na kraju deloada, podrazumevano "isti cilj").
- F3.4 **Mapiranje na raspored** (Sistem 13.7, uopšteno):
  - Raspored je 7 dana, svaki `upper` / `noge` / `odmor`. Dozvoljeno je 2–4 upper i 1–2 dana nogu. U lakat režimu dva upper dana ne smeju biti zaredom.
  - Svaki šablon ima **prioritetnu listu upper dana**. Kad ima više upper dana nego slotova, poslednji slot ih **naizmenično deli po nedeljama** (neparne nedelje prvi, parne drugi), a izostavljeni dan se **ne prebacuje**.

    | Šablon | Slot 1 (posle odmora) | Slot 2 | Slot 3 (naizmenično) |
    |---|---|---|---|
    | Letnji | Teški dan (D1) | Superset/kompleks (D3) | EMOM (D6) / Piramide (D4) |
    | Beast ned. 2–3 | D8-tip (AZ + lestvice) | D10-tip (teški 70–75%) | D12-tip (AZ MAX + volumen) |
    | Beast ned. 4+ | Dan 1 (talas) | Dan 3 (teški 70–75%) | Dan 4 (EMOM + burpi) / Dan 6 (kompleks) |
    | Zimski | Dan 1 (tempo + top) | Dan 4 (myo) | Dan 6 (EMOM krug) / Dan 3 (active rest) |

  - Dani nogu se mapiraju redom na slotove nogu. Kad ima više slotova nego dana šablona, višak slotova su odmor.
  - **Najteži hvat** (AZ, top serije ≥ 80% Zs/Ps, MAX, myo) ide samo na slot 1. Na upper slotu koji je **dan pre** slota 1 važi plafon vuče 75%: AZ ×MAX i lestvice do otkaza postaju 2×70% AZ, a myo postaje ravne serije 70/60/50%.
  - U lakat režimu L0–L2 slot 3 je **samo EMOM** sa intervalom ≥ 60s (Sistem 13.7).
- F3.5 **Fiksne stavke:** "Rehab podlaktice" (tekst) uveče posle upper slota 1 i 2, "Prehab ramena" (tekst) uz dane nogu. Obe se mogu isključiti u podešavanjima (F11).
- F3.6 **ABS/HIIT** blokovi po F8.
- F3.7 Plan se **čuva u bazi** kao gotov snapshot (dani → blokovi → stavke sa izračunatim brojevima). Prikaz nikad ne pokreće ponovno generisanje.
- F3.8 **Determinizam:** isti ulaz (maxevi, cilj, raspored, faze, tolerisano, verzija engine-a) daje identičan plan.
- **PK:** za svaku stavku u bazi postoje baza, procenat i rezultat, i `⌈p × MAX⌉` se poklapa. Nijedan izostavljeni blok se ne pojavljuje na drugom danu.

### F4. Prikaz plana
- F4.1 **Danas** (početni ekran): današnji dan sa blokovima i stavkama, tip pauze, dugme za tajmer. Za dan odmora prikazuje "Odmor" + sledeći trening.
- F4.2 **Nedelja:** 7 dana sa statusom (planiran / završen / delimično / preskočen) i oznakom faze (blok, L/P faza).
- F4.3 **Ciklus:** pregled svih nedelja (test, trening, lakat deload, deload, retest) sa napretkom.
- F4.4 Svaka stavka može da se otvori i prikaže formulu, npr. `⌈60% × Z 45⌉ = 27`, plus oznaku gume i zamene ("umesto propadanja: P1 zadržaj na pola puta").
- F4.5 Notacija: `5 × 27`, `30 / 27 / 24 / 21 / 18`, piramide `1…14…1`, "/n" = po nozi, pauze "300s", "Do 90s", "min", "EMOM 40s × 15", "5s po pon.".
- **PK:** "Danas" se učitava iz sačuvanog plana, bez računanja na serveru.

### F5. Praćenje izvršenja
- F5.1 Čekiranje svake serije. Podrazumevani broj je ciljni, a stvarni broj može da se izmeni.
- F5.2 Status dana: automatski `delimicno` / `zavrsen` po čekiranim serijama, ručno `preskocen`.
- F5.3 Za piramide, lestvice i EMOM se čekira svaki "stepenik" ili krug kao serija.
- F5.4 Pregled napretka: ukupan volumen po obrascu (vuča / potisak / noge, Sistem 12.1) po nedeljama, plan naspram stvarnog.
- **PK:** čekiranje radi offline i sinhronizuje se bez duplikata (F12).

### F6. Tajmeri
- F6.1 **Pauza:** automatski start posle čekiranja serije, sa trajanjem iz plana. "Do Xs" odbrojava do X, "min" meri proteklo vreme, "5s po pon." računa iz broja ponavljanja.
- F6.2 **EMOM:** interval i broj krugova iz plana, prikaz trenutne vežbe ili para, zvuk na početku intervala i 3-2-1 upozorenje.
- F6.3 **Beep test:** intervali Z 60s, S 30s, P 45s. Nivo n traži n ponavljanja. Dugme "nisam stigao" završava test i upisuje poslednji završeni nivo.
- F6.4 Zvuk i vibracija (može se isključiti), ekran ostaje upaljen (wake lock), tajmer ostaje tačan kad je aplikacija u pozadini.

### F7. Režim "Povreda laktova"
- F7.1 Uključuje se samo u čarobnjaku (D7). Ciklus pamti `elbow_mode` i ne može se menjati.
- F7.2 **Početne faze: L0 i P0** (D5). Ako je prethodni ciklus bio u lakat režimu, novi ciklus nastavlja od **poslednje potvrđene** L i P faze (da se ne vraćaš na L0 svakih 10 nedelja). Ovo se prikazuje u čarobnjaku.
- F7.3 **L faze** po Sistemu 13.2: V faktor po obrascu, I plafon, F, faktor pauze i zabrane. Primena po 13.3:
  - serije: `max(2, round(serije × V))`,
  - piramide: vrh × √V,
  - EMOM: broj serija × V, interval × faktor pauze,
  - procenat: `min(%, plafon)`.
- F7.4 **Tolerisani volumen** (čarobnjak, može se menjati u podešavanjima): po vežbi `reps po seriji` i/ili `ukupno po treningu` (npr. zgib 5/seriji, australijski 10/seriji, sklek piramida 170 ukupno).
  - Generator ne ide ispod te granice. Granica pobeđuje i plafon, jer je dokazano bezbolna.
  - Nedeljni rast po vežbi je ograničen na +15% u odnosu na prethodnu nedelju.
- F7.5 **Zamene vežbi** po Sistemu 13.5 (chin-up → neutralni, široki/nathvat → neutralni ili australijski, skullcrusher → incline sklek, AZ → izbačen do L4, zgib sa max < 8 → zgib sa gumom).
- F7.6 **Propadanje P0–P4** po Sistemu 13.6: svaka vežba iz porodice propadanja (propadanje, propadanje na šipci, bench dips, skullcrusher) se zamenjuje pred-vežbom iz trenutne P faze. Struktura dana ostaje ista. Skullcrusher se vraća tek u P4, a bench dips i propadanje na šipci tek kad je P4 stabilan 2 nedelje.
- F7.7 **Bol log:**
  - unos **posle treninga** i **sutradan ujutru** (podsetnik na "Danas"),
  - skala 0–10, posebno **levi/desni** lakat i **spolja (teniski) / unutra (golferski)**, opciono vežba i beleška,
  - odluka se donosi po **gorem laktu**.
- F7.8 **Predlog faze** po Sistemu 13.4, posle minimalnog trajanja (2 nedelje):
  - ≤ 3 tokom i isto ili bolje sutradan → **napred**,
  - 4–5 ili malo gore pa prođe do podne → **ponovi**,
  - > 5 ili gore ceo dan → **nazad**: L faza jednu nazad (ili L0); P faza jednu nazad, nikad automatski na P0 iz P2–P4.

  L i P faze se predlažu nezavisno. Predlog prikazuje obrazloženje (koji unosi su ga izazvali).
- F7.9 **Potvrda** predloga preračunava plan od prvog nezapočetog dana. Pre toga je sve netaknuto (prošli dani, čekirane serije). Stara verzija budućih dana ostaje u istoriji (DB.md §5).
- F7.10 **Lakat deload** (D6): posle svake 3 trening nedelje ubacuje se nedelja koja je sledeća nedelja šablona računata sa **L1** modifikatorima. Zatim se ta ista nedelja šablona radi normalno (šablon pauzira, ciklus je duži za 1 nedelju).
- F7.11 Kad L4 prođe bez bola, plan ide normalno (plafoni 100%), a lakat deload nedelje ostaju dok je `elbow_mode` uključen.
- **PK:** u L0 nijedna vuča nije > 60%, nema AZ/MAX/top/myo/chin-up/skullcrusher, EMOM interval je ≥ 60s, nema dva dana vuče zaredom. U P0 nema nijednog propadanja.

### F8. ABS / HIIT (dizajnirano, nije iz podataka)
- F8.1 Biblioteka u aplikaciji. Vežbe su bez opreme ili sa šipkom, a brojevi su fiksni (ne računaju se iz maxeva).
  - **ABS nivoi 1–6:** 4–6 vežbi u krugu (npr. crunch, reverse crunch, plank na podlakticama, dead bug, hollow hold, russian twist, podizanje nogu u visu), 2–3 kruga. Nivo podiže ponavljanja/vreme i broj krugova.
  - **HIIT nivoi 1–3:** intervali 30/30 → 40/20 → 45/15 s, 6–10 rundi (jumping jacks, high knees, mountain climbers, skater, burpi).
- F8.2 **Raspored** (Sistem 4I):
  - Letnji: ABS posle svakog upper dana osim piramida, HIIT posle dana nogu.
  - Beast: ABS posle upper slota 1 i 2.
  - Zimski: ABS-HIIT posle dana nogu. Od nedelje 4 su 2 kruga sa pauzom 2–3 min.
  - Deload: ABS lagano (nivo 1) na D2, HIIT pola na D9.
- F8.3 Nivo raste na svake 2 nedelje (ABS 1→…, HIIT 1→3) i resetuje se na nivo 1–2 u novom ciklusu.
- F8.4 **Lakat režim:** bez visa (podizanje nogu u visu, toes-to-bar) pre L3. U L0–L1 burpi postaje polu-burpi bez skleka.

### F9. Rehab / prehab
- Tekstualne stavke "Rehab podlaktice" i "Prehab ramena" (F3.5), bez vežbi i brojeva. Tekst je moguće urediti u podešavanjima.

### F10. Istorija
- Lista završenih ciklusa: cilj, šablon, datumi, lakat režim, maxevi pre i posle (razlika i %), procenat odrađenih serija.
- Otvaranje starog ciklusa u režimu samo za čitanje.
- Izvoz svih podataka (JSON).

### F11. Podešavanja
- Raspored (važi za **sledeći** ciklus; aktivni ciklus ima snapshot).
- Rehab/prehab uključeno ili isključeno i tekst.
- Tolerisani volumen (u lakat ciklusu primenjuje se na sledeće preračunavanje).
- Zvuk, vibracija.
- Nalog i bezbednost (F1.5).

### F12. Offline (PWA)
- Instalacija na početni ekran.
- Današnji i sutrašnji dan su keširani i prikazuju se bez mreže.
- Čekiranje serija, stvarni broj i bol log rade offline i šalju se kad se veza vrati (bez duplikata). Indikator "nije sinhronizovano".
- Generisanje, preračun i podešavanja zahtevaju mrežu.
- Odjava briše lokalni keš.

---

## 7. Nefunkcionalni zahtevi

| Oblast | Zahtev |
|---|---|
| Bezbednost | Lozinka (Argon2id) + obavezan TOTP; rate limit; lockout; CSP i security headeri; CSRF zaštita; Zod validacija svakog ulaza; provera sesije u svakoj server akciji; audit log; backup (TECH.md §6) |
| Performanse | "Danas" < 1s (4G), generisanje ciklusa < 2s |
| Dostupnost | Mobile-first (360px+), dodirne mete ≥ 44px, kontrast WCAG AA, tamna tema |
| Jezik | Srpski (latinica) u celom UI-u; datumi `sr-Latn`, vremenska zona `Europe/Belgrade` |
| Pouzdanost | Plan je snapshot u bazi; promena engine-a ne menja postojeće planove (`engine_version`) |
| Testabilnost | Engine je čist TypeScript bez I/O i pokriven je Vitest testovima |

---

## 8. Van opsega (v1)
Javna registracija i više korisnika, AI generisanje i saveti, native aplikacije, ishrana i telesna težina, video uputstva, deljenje planova, notifikacije van aplikacije (push).

## 9. Rizici i pretpostavke

| Rizik / pretpostavka | Uticaj | Mera |
|---|---|---|
| Faza Intenzitet (Zimski) i ABS/HIIT nisu iz podataka | Moguća neoptimalnost | Jasno označeno u UI-u; parametri u jednom fajlu šablona |
| Izvedeni maxevi (Zs = 1.1 Z, Ps = 1.2 P) su proseci iz 3 skupa podataka | ±1–3 pon. na top serijama | Preporuka u UI-u da se Zs/Ps testiraju |
| Mapiranje 6→5 dana izostavlja blokove | Manje volumena | Namerno (Sistem 13.7), vidljivo u nedeljnom prikazu |
| Ceil umesto klasičnog zaokruživanja | ±1 pon. naspram originala | Dokumentovano (Sistem 1.2), golden testovi sa tolerancijom samo za izuzetke iz Sistema 11 |
| Single-user | Gubitak pristupa = gubitak naloga | Backup kodovi + seed skripta može resetovati 2FA uz pristup bazi |

## 10. Rečnik
Vidi Sistem 15. Dodatno: **ciklus** = test + trening + deload + retest; **slot** = dan u tvom rasporedu; **lakat deload** = dodatna L1 nedelja (F7.10); **pred-teški slot** = upper slot dan pre slota 1 (F3.4).

# T058 — Elbow modifiers, substitutions & policy

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T015, T022, T037, T046
**Covers:** PRD F7.3, F7.5, F7.6, F7.10, F7.11, F7 PK, F8.4; Sistem 13.2–13.7; TECH §4.2 (`elbow/{modifiers,substitutions,policy}.ts`); D69, D70; AT25 (elbow part)

## What to build
The rest of the elbow port in `elbow/`:
- **Modifiers** (`modifiers.ts`):
  - sets: `max(2, round(sets × V))` (legacy rule);
  - pyramid peak × √V;
  - EMOM: sets × V and interval × the rest factor;
  - percentage: `min(%, cap)`.
- **Substitutions** (`substitutions.ts`):
  - chin-up → neutral grip;
  - wide or overhand grip → neutral or Australian;
  - skullcrusher → incline push-up;
  - AZ removed until L4;
  - pull-up with max < 8 → band-assisted pull-up;
  - BH → TH in L0–L1;
  - the P0–P4 pre-exercises replacing the whole dips family (back in P4, or after P4 has been stable for 2 weeks for bench and bar dips);
  - ABS/HIIT hanging and burpee rules.
- **Policy** (`policy.ts`), the orchestration:
  - projection over the cycle's weeks;
  - elbow deload weeks after every 3 development weeks (the template pauses);
  - MAXXING in L0/P0: no penalty, no BH, no dips;
  - L0–L2: slot 3 is EMOM only.

## Context for the agent
- This is the **legacy** elbow behaviour: reproduce TS 1.1.0 exactly (parity). Where PRD v2 is stricter (D11 tolerated dose as a reference, D13 penalty in L4, a final dose of 0), the v2 injury engine (T038) and validator (T039) enforce it inside `buildWeek` (T074). Don't change legacy output here; note any such case in completion notes.

## Acceptance criteria
- [x] Every modifier, substitution and policy vector in `parity/elbow.json` passes; the ported `elbow.test.ts` passes.
- [x] F7 PK checks on generated L0 days:
  - no pull above 60%;
  - no AZ, MAX, top, myo, penalty, chin-up or skullcrusher;
  - EMOM interval ≥ 60 s;
  - no two pull days in a row;
  - P0 has no dips.
- [x] Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T058-elbow-modifiers-substitutions-policy

**Built (`android/engine/src/main/kotlin/dev/trening/engine/elbow/`):**
- `ElbowModifiers.kt` (`modifiers.ts`): `ElbowModifierEnv`, V po obrascu (`exerciseVolume`, `blockVolumeFactor`, `queryVolumeFactor`), I plafoni (`capFor`, `elbowCapPct` + donja granica tolerisanog `floorPct`), `elbowRestFactor`, `elbowBlockModifiers(env, factor?)` kao `PartialModifiers`, kontrola volumena (`itemVolume`, `dayVolumes`, `controlVolume`: rast do 15% i tolerisano ukupno). `scaleSets` / `scalePeak` ostaju u `formula/` (već portovani ranije).
- `ElbowSubstitutions.kt` (`substitutions.ts`): `substituteItem/Block/Day`, hvatovi (chin-up, široki, australijski), skullcrusher, burpi (`fullBurpiAllowed` iz `abshiit`), zgib max < 8 uz gumu, P0-P4 pred-vežbe umesto cele porodice propadanja (samostalni blokovi i kombinacije, P4 stabilan 2 nedelje za bench i šipku), vrh piramide/lestvice/JR prati zamenu.
- `ElbowPolicyContracts.kt` + `ElbowPolicy.kt` (`elbow-policy.ts`, `policy.ts`): `ElbowPolicy` interfejs i konteksti, `NO_ELBOW_POLICY`, `elbowPolicyFactory` (projekcija faza po nedeljama ciklusa, lakat deload = `min(faza, L1)`, slot 3 samo EMOM u L0-L2 preko `scheduleOptions`, `transformDay` = zabrane + zamene + "Do 60s" na vuči, `expandDay` = V/I/pauze + tolerisano + rast do 15%), `prohibitBlock`, `noMinimalPullRest`, `basicElbowPolicy`, `defaultElbowPolicyFactory`.
- Test `blocks/ElbowModifiersSupport` povezan na `elbowBlockModifiers`; `BlocksParityTest` više nema preskočenih vektora (1212 od 1212).

**Extension points:**
- T068 (legacy generator): `val policy = defaultElbowPolicyFactory(ElbowPolicyInput(...), history)`, pa po danu `policy.phasesFor` -> `scheduleOptions` (u `MapWeekOptions.elbowSlot3EmomOnly`) -> `transformDay` -> `minEmomIntervalSec` -> `policy.expandDay(ctx, specs, expand) ?: expand { _, _ -> policy.modifiers(ctx) }`. Referenca je `android/engine/src/test/kotlin/dev/trening/engine/elbow/ElbowDayHarness.kt` (test-only port `trainingWeekDays` iz `generate.ts`, već prolazi 87 TS golden ciklusa); T068 ga može preuzeti u main kod ili zameniti. Politika ima stanje, pa se pravi nova za svako generisanje i dani se zovu hronološki.
- T074 (`buildWeek`): bira između ovog legacy ponašanja i v2 injury engine-a (T038/T039); ovde se v2 pravila ne primenjuju.

**Decisions:** D183 (engine: lakat modifikatori, zamene i politika, T058). Razlike od TS-a (nullable `expandDay`, `Boolean?` opcija rasporeda, `NO_ELBOW_POLICY` kao `val`, `rest == null` u `noMinimalPullRest`, `Locale.ROOT`) su u odluci.

**Deviations:** Nema odstupanja u izlazu od TS 1.1.0 (nema parity izuzetaka). Legacy ponašanje je namerno blaže od PRD v2 u slučajevima koje v2 validator (T039) i `buildWeek` (T074) moraju da isprave: tolerisana doza pobeđuje plafon i rast do 15% (D11 kao referenca, ne kao pod), penalty u L4 se ne zabranjuje nego ga seku plafoni (D13), konačna doza 0 nije posebno obrađena. Ovde ništa od toga nije menjano.

**Follow-ups:** (a) T068 treba da preuzme ili koristi `ElbowDayHarness`; skelet radi samo trening, lakat deload i deload nedelje (test/retest nedelje i hash ostaju za T068). (b) Nema novog tiketa.

**How to verify (from `android/`):** `./gradlew :engine:test --tests 'dev.trening.engine.elbow.*' --tests 'dev.trening.engine.blocks.*'` i `./gradlew preCommit` (zeleno). Klase: `ElbowModifiersTest` (vektori `exerciseVolume`, `capFor`, `floorPct`, `elbowCapPct`, `elbowRestFactor` + svojstva), `ElbowSubstitutionsTest` (`substituteItem`, `substituteBlock`, `prohibitBlock`, `noMinimalPullRest` + svojstva 13.5/13.6), `ElbowPolicyTest` (162 `policy` vektora, ugovor, F7 PK na generisanim L0 danima: vuča do 60%, bez AZ/MAX/top/myo/chin-up/skullcrusher, EMOM najmanje 60 s, nema dva dana vuče zaredom, P0 bez propadanja, MAXXING u L0/P0 bez penalty i BH, slot 3 samo EMOM, lakat deload), `ElbowCycleParityTest` (87 golden ciklusa), `BlocksParityTest`. Kover linije paketa `elbow`: 98.4%.

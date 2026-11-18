# T042 — Recommend next cycle

**Phase:** 05 — Safety engine & schema freeze
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T027
**Covers:** PRD F14.3, F14.4; TECH §4.4 (`recommendNextCycle`); AT03

## What to build
`periodization/` `recommendNextCycle`, replacing T009's stub. Steps (F14.3):
1. **Filter** candidate templates by equipment, schedule, L/P phases, tolerated dose and whether the stimulus is achievable. When nothing is safe, propose a 1–2 week `bridge` / adaptation block.
2. **Deficit:** planned allocation = `priority × (realized_total + prospective_development_weeks)`; deficit = planned allocation − realized development weeks. Test, deload and rest weeks don't count; maintenance is shown separately.
3. **Rank** by deficit and confirmed priority, adjusted by result trend, measurement reliability, distance to a target date and the response to the previous block. Keep the same goal when its priority is high, progress is positive and recovery is good; with stagnation, check recovery, adherence and measurement quality before switching.
4. **Tie-break:** higher priority, then larger deficit, then a stable code order.
5. **Output:**
   - candidates that don't fit, with their realistic new date;
   - one recommendation, with explanation codes (2–3 sentences of text in the app);
   - allowed alternatives with their consequences;
   - the maintenance structure per goal (F14.4).

## Context for the agent
- There is no fixed sequence of goals. Three Max cycles in a row are allowed (AT03).
- The explanation is codes and arguments; text is in T036.

## Acceptance criteria
- [x] AT03: high Max priority with good progress → Max can repeat; three consecutive Max cycles are allowed.
- [x] Deficit math tests, including test/deload weeks excluded.
- [x] Tie-break tests; deterministic order for identical inputs.
- [x] No safe template → a bridge recommendation.
- [x] Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-18, branch ticket/T042-recommend-next-cycle

- Implementirano `:engine` `periodization/RecommendNextCycle.kt` i prosiren `NextCycleModels.kt`: filter opreme, rasporeda, L/P faza, tolerisane doze i oporavka; deficit iz stvarnih razvojnih nedelja; rang uz trend, pouzdanost i ciljni datum; stabilan tie-break; bezbedan `bridge` kada nema kandidata. Max moze da se ponavlja bez fiksnog redosleda. Izlaz nosi sve kandidate, dozvoljene alternative, realne datume, strukturu odrzavanja i reason kodove za tekst u aplikaciji.
- T027 `Priorities`, `TemplateMeta` i `CycleDurations` su ponovo upotrebljeni. Odluka `D??-engine` (broj posle rebase-a). Opcionim ulaznim poljima stari ugovor ostaje kompatibilan. Za sigurni osnovni stimulans traze se vuca i potisak; pojedinacne zamene detaljnije radi T058. Maintenance je predlog strukture, a T041/T074 proveravaju budzet pre dodavanja doze.
- Provera iz `android/`: `./gradlew :engine:test --tests dev.trening.engine.periodization.RecommendNextCycleTest`, `./gradlew preCommit`, `./gradlew :engine:koverXmlReport` (zeleno); `RecommendNextCycle.kt` pokriven 101/103 linija (98,06%). Testovi pokrivaju AT03, deficit bez test/deload nedelja, tie-break, bridge, L/P, datum, deterministickost. Koordinator ponavlja `preCommit` posle rebase-a.

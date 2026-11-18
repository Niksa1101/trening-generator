# T040 — Recovery: deloads, taper & merge

**Phase:** 05 — Safety engine & schema freeze
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T022
**Covers:** PRD F18.1, F7.10, F7.11, §4 D6, F3.3; TECH §4.5 step 7; DB §5.7; AT06, AT20

## What to build
`recovery/`, the modifiers for transition and recovery weeks:
- **Planned deload:** 30–50% less volume than the last representative week the user actually tolerated (never computed from an extreme unexecuted plan). No failure, penalty, myo or aggressive pyramids, and no density progression.
- **Taper:** lower total volume; tolerated specific movements and quality stay; no failure or hard intervals. Deload or postponement wins when injury or recovery don't allow a taper.
- **Elbow deload** (D6, F7.10):
  - an extra week after every 3 development weeks;
  - the modifier is the strictest of the current L/P phase, the tolerated dose and the L1 cap; L0 never gets the L1 dose;
  - the real phase doesn't change; the template pauses.
- **Reactive deload and pause:** the template index stops; on return, repeat the previous tolerable week or a modified next week; no make-up volume.
- **Merging overlapping phases:** one phase, with the strictest cap per dimension (DB §5.7).

## Context for the agent
- Sistem 9.2–9.5 deload and retest values from the legacy templates are the baseline. These rules are extra limits on top, not a replacement (F18.1).
- When a reactive deload starts is decided by readiness trends (T047) and the app (T076). This ticket only shapes the week.

## Acceptance criteria
- [x] AT06: L0 + planned elbow deload never applies the L1 dose.
- [x] AT20: an extra deload overlapping the final deload → one merged restrictive phase, no doubling.
- [x] A merged or deload phase never raises the load (property test).
- [x] Template index pause and resume are correct; no make-up after a pause.
- [x] Deterministic; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T040-recovery-deloads-taper-merge

- Izgradjeno u `:engine` `recovery/{RecoveryModels,RecoveryPhases,ShapeRecoveryWeek}.kt`: nezavisni plafoni i spajanje faza, kursorski pause/resume bez preskakanja, oblikovanje prelazne nedelje iz poslednje reprezentativne stvarno tolerisane nedelje. Doze po vezbi i jedinici se smanjuju u okviru budzeta; penaltiji, myo, top-backoff, agresivne piramide i lestvice se uklanjaju. Taper izostavlja HIIT. Poznati metapodaci seme i EMOM krugova ostaju uskladjeni. Sve izmene nose `Modification` sa korakom `RECOVERY`.
- U lakat deloadu se spajaju trenutni L/P plafoni iz T038, stvarna tolerisana doza i L1 plafon iz T022; stvarne faze na danu ostaju iste. T027 vec rasporedjuje dodatne nedelje posle tri razvojne i ne dodaje duplikat uz zavrsni deload; ovaj paket oblikuje i spaja ogranicenja, bez ponovnog rasporedjivanja. T074 poziva korak 7 pre T039 validatora. T047/T076 odlucuju kada pocinje reaktivni deload, a app/data integracija cuva `merged_into_id` i jednu `plan_version` (DB 5.7).
- Odluka `D??-engine` (broj dodeliti posle rebase-a). Kada nema pouzdanog stvarnog oslonca, ili taper nije bezbedan, `RecoveryOutcome.week` je `null` uz jasan status; pozivalac ne objavljuje nedelju. Za planirani deload cilj je 40% manje, a celobrojna doza ili strozi plafon mogu smanjiti vise od 50%, nikad povecati. Jedinice ponavljanja i sekundi se ne sabiraju.
- Provera iz `android/`: `./gradlew :engine:test --tests dev.trening.engine.recovery.RecoveryTest` (12/12), `./gradlew :engine:koverVerify :engine:ktlintCheck`, `./gradlew preCommit` (zeleno u worktree-u); recovery linije 398/429 = 92.77%. Koordinator ponavlja `preCommit` posle rebase-a. Property test je Kotest `checkAll`, fiksni seed 40_2026, 1.000 slucajeva preko svih vrsta bloka.

# T066 — Napredak (progress)

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T052, T054
**Covers:** PRD F22 (Napredak), F5.4, F16.3, F19.1, F20.4; AT22

## What to build
The Napredak tab, filling T016's placeholder:
- test results by movement and protocol; beep level by interval;
- training max shown separately from test results;
- pain and tolerated-load trend;
- weekly volume and density per family (pull / push / legs), shown as baseline, adjusted and actual;
- accessory kg / reps / RIR trends;
- weeks per priority.

## Context for the agent
- Different protocols are never summed into one PR, and an estimate is never shown as a record.
- An intentionally reduced session isn't shown as a failure (F5.4, F16.3).
- Progress and stagnation are shown only for comparable data; no predicted healing dates.

## Acceptance criteria
- [x] AT22: planned and adjusted doses differ → the stats show baseline, adjusted and actual, and the correction isn't counted as a failure.
- [x] No PR is derived from an estimated value (test).
- [x] Fixture-based tests; works at `fontScale` 2.0; colours always come with text.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T066-napredak

- Built: `:data` `ProgressDao` + `repo/ProgressReader` (one read transaction, `observe(today)`), pure logic in `:data` `progress/` (`TestProgress`, `BodyProgress`, `VolumeProgress`, `AccessoryProgress`, `PriorityProgress`, `ProgressModels`); `:app` `feature/napredak/` (`NapredakScreen`, `NapredakViewModel`, `NapredakText`, `strings_napredak.xml`), `SessionContainer.progressReader`. Entry "Istorija ciklusa" opens `Istorija` (T065).
- Extension points: add a section by extending `ProgressSnapshot` + a `build*` function + a card in `NapredakScreens.kt`. Pass `today` through `NapredakDependencies` (test override).
- Decisions: D190 (series grouping, PR rule, three volume layers, density, accessories, priorities).
- Deviations: none from the docs. Density is the planned average rest per set (actual rest is not stored). Stomak/HIIT are excluded from the three families. No new Room tables (schema unchanged, only a new DAO).
- AT22 covered by `ProgressReaderTest` (baseline 7 / adjusted 6 / actual 6 sets, 100% of adjusted, 85% of baseline) and `NapredakScreenTest`. "No PR from estimate": `ProgressReaderTest` (`rekord je najbolja posmatrana vrednost...`, `procena veca od posmatrane...`) and the screen test.
- Follow-ups: charts/sparklines were not built (text trends only); muscle-group volume view (PRD F20.4) not included; instrumented/emulator run not needed for this ticket.
- Verify: `cd android && ./gradlew :data:testDebugUnitTest --tests '*ProgressReaderTest*' :app:testDebugUnitTest --tests '*NapredakScreenTest*' && ./gradlew preCommit`.

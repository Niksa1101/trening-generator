# T025 — Session set count & day status

**Phase:** 04 — Engine logic, data areas & lock
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009
**Covers:** PRD F5.2, F5.3; TECH §3.3 (`web/src/lib/plan/set-count.ts` → `:engine` `session/`); DB §5.3; D44

## What to build
`session/`, the port of `web/src/lib/plan/set-count.ts`:
- `itemSetCount` per block kind: each pyramid or ladder step, each TH/BH part and each EMOM round counts as a set;
- the day status: `completed` or `partial` from checked sets, `skipped` only with a reason;
- `cancelled_from_set` for safety stops: cancelled sets don't count as missing and don't turn the day into a failure.

## Context for the agent
- The Kotlin input is the session snapshot model (plan item + set logs). Keep it independent of Room; mapping is in `:data`.
- Port the tests from `web/tests/plan/`.

## Acceptance criteria
- [x] The ported `web/tests/plan` tests pass.
- [x] Tests for TH/BH parts, JR/ladder steps, EMOM rounds and penalty counters.
- [x] Safety-cancelled sets are excluded from the "missing" count (test).
- [x] `skipped` without a reason is rejected.
- [x] Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-17, branch ticket/T025-session-set-count-day-status

**Built** (`:engine` paket `dev.trening.engine.session`, bez izmene fasade `Engine.kt`):
- `SetCount.kt`: snapshot model (`SessionDay`, `SessionBlock`, `SessionItem` sa `cancelledFromSet`), `itemSetCount`, `statusSetCount`, `isOptionalItem`, `setTarget`, `blockSetCount`, `daySetCount`, `setGroups`, `setSquareLabel` (1:1 port `set-count.ts`).
- `DayStatus.kt`: `SetMark`, `DayProgress` (`total`/`done`/`cancelled`, `required`, `missing`), `dayProgress`, `autoDayStatus`, `resolveDayStatus` (`DayStatusResult.Resolved` / `Rejected(SKIP_REASON_REQUIRED)`).
- Ekstenzione tacke za sledece tikete: T032/T034 (`:data`, lock/sesija) mapiraju `plan_item`/`set_log` u `SessionItem`/`SetMark` i koriste `itemSetCount` + `cancelledFromSet` kao guard upisa serije (DB 5.3) i `resolveDayStatus` pri zavrsetku; T024/T023 ne zavise od ovoga.

**Odluke:** D150, kratko: prekinute serije nisu propustene, cekirana serija posle granice ostaje cekirana, sve prekinuto bez uradjenog = `skipped`/`safety`, `skipped` bez razloga je `Rejected`.

**Odstupanja:** nema parity fixture-a za `set-count` (TS test je port u Kotlin unit testove, ne JSON vektori). `setSquareLabel` je u engine-u kao u TS; T036 ga moze preseliti u `:app` `format/`.

**Follow-up:** nema novih tiketa. T036 odlucuje da li `setSquareLabel` ostaje u engine-u.

**Provera:** `cd android && ./gradlew :engine:test --tests 'dev.trening.engine.session.*'` (`SetCountTest`, `DayStatusTest`), pa `./gradlew preCommit`.

# T082 — Test week flow: lock results → plan

**Phase:** 11 — Test week, training max, reminders, accessories
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T063, T078
**Covers:** PRD F2.2, F2.7, F2 PK, §5 (test week); DB §5.9 (`testing → training`); D102; AT07 (app)

## What to build
"Zaključaj rezultate", with one confirmation:
1. Lock the battery with key `lock:test_battery:{id}:v{version}`; observations become immutable.
2. Create the TM initial revisions.
3. Generate the plan (T078).
4. Move the cycle `testing → training` through the runner.

If anything fails, the battery stays unlocked and nothing is half-written. Afterwards, Danas switches to the training flow.

## Acceptance criteria
- [x] Locking is idempotent; observations can't be changed after the lock (DB trigger and UI).
- [x] AT07 in the app: 10 reps at RIR 2 in elbow mode → TM 10; the UI shows no PR.
- [x] F2 PK: entering the Sistem 7.1 Letnji maxes (AZ 11, Z 45, …) gives a stored plan whose days match the golden days (no overlays active).
- [x] A failure during generation leaves the battery unlocked and the cycle in `testing` (test).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-25, branch ticket/T082-test-week-lock-results-plan

- `LockInitialTestBatteryRepository` spaja zaključavanje, T078 baseline sa početnim TM revizijama i prelaz ciklusa u jednu Room transakciju. Ponovljena potvrda vraća isti baseline.
- Ekran testa traži jednu potvrdu i posle uspeha vraća korisnika na Danas. Pregled cele test nedelje je dostupan od poslednjeg dana baterije. Odluka D217-data.
- `LockInitialTestBatteryFlowTest` poredi 42 sačuvana dana Letnjeg plana sa legacy referencom iz Sistem maxeva i proverava paralelne potvrde, DB trigger, rollback i povratak na Danas. `TestDanScreenTest` proverava AT07 na 360 dp i `fontScale` 2.
- Prošli su testovi paketa `dev.trening.app.feature.test`, `GenerateCyclePlanUseCaseTest`, `LegacyGoldenTest`, `BuildWeekTest`, `ValidatePlanTest` i ktlint za izmenjene module. Objedinjeni `preCommit` nakon integracije vodi glavni agent.
- Integrated preCommit passed on 2026-11-26 with the existing local changes. Five instrumentation checks passed on Pixel_9_Pro_XL. Cycle plan generation measured 812 ms for Beast and 1,257 ms for winter elbow mode.

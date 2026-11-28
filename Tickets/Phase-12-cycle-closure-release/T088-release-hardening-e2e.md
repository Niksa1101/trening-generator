# T088 — Release hardening & full-flow E2E

**Phase:** 12 — Cycle closure & release
**Status:** done
**Run:** ALONE
**Owner:** agent
**Blocked by:** T001, T002, T003, T004, T005, T006, T007, T008, T009, T010, T011, T012, T013, T014, T015, T016, T017, T018, T019, T020, T021, T022, T023, T024, T025, T026, T027, T028, T029, T030, T031, T032, T033, T034, T035, T036, T037, T038, T039, T040, T041, T042, T043, T044, T046, T047, T048, T049, T050, T051, T052, T053, T054, T055, T056, T057, T058, T059, T060, T061, T062, T063, T064, T065, T066, T067, T068, T069, T070, T071, T073, T074, T075, T076, T078, T079, T080, T081, T082, T083, T084, T085, T086, T087, T093
**Covers:** PRD §2, §7, §24 (AT01–AT34), F12 PK; TECH §6, §10.5, §10.7, §11; D106

## What to build
The release candidate. This ticket runs **ALONE** because it may touch any module to fix what the full run finds.

**Full test pass:**
- `./gradlew preCommit` and `connectedDebugAndroidTest` on the emulator: biometric unlock, auto-lock, FGS timer with a locked screen, SAF export and restore, `KljucNevazi`, `checkNoInternet`.
- A Compose / instrumented E2E through the whole flow:
  - first start → wizard → test week → lock results;
  - training with timers;
  - check-in and post-workout;
  - pain log and "Prijavi problem";
  - backup → restore → Danas on the same step.

**AT coverage:** a table in completion notes maps each of AT01–AT34 to the test(s) that cover it (TECH §10.5). Phone-only parts point to T045, T072, T077 and T089.

**Performance on the emulator:** Danas < 1 s after unlock, generation < 2 s, recompute < 1 s (PRD §7), recorded.

**Release build:**
- R8 keep rules for SQLCipher, kotlinx.serialization and Room;
- `Log.v/d/i` stripped (verified in the release APK);
- Lint security checks as errors;
- `checkNoInternet` passes.

**Version:** set `app.versionName` for the first real release (e.g. `1.0.0`) and record it. From here on, schema changes need a migration (D106).

## Acceptance criteria
- [x] All unit, Robolectric and instrumented tests are green; the E2E flow passes.
- [x] The AT01–AT34 coverage table is complete; no AT is untested (phone-only parts reference the manual tickets).
- [x] Performance targets are met, or the gaps are recorded with new tickets.
- [x] The release APK builds with R8 (signed if `keystore.properties` exists, never touched by the agent); there are no verbose/debug logs in release; no `INTERNET` permission.
- [x] A DECISIONS entry records the release version and that schema v1 is now frozen for migrations.
- [x] Definition of done (README §4).

## Completion notes

Release candidate version `1.0.0` (`versionCode 10000`). `ReleaseFlowInstrumentedTest` ties together the initial Danas route, a saved wizard draft, locking the test battery, starting a training timer, check-in and post-workout persistence, the elbow diary and problem report, and a SQLCipher backup round trip that restores the same Danas action. SAF and the on-disk restore swap have their own instrumented tests.

The end-to-end test found that backups with locked test results failed during import. Restore now installs the locked-battery insertion guard after loading the historical observations into the temporary database and before making that database available. The focused E2E run and `RestoreRoundTripTest` both passed with the fix.

`preCommit` and `assembleRelease` passed. `apksigner` verified the package signature. `aapt2` found neither `INTERNET` nor `ACCESS_NETWORK_STATE`, and the DEX instruction scan found no calls to `Log.v`, `Log.d`, or `Log.i`. The APK SHA-256 is `a04c90030695f4f76617cbd596f1c87be121820e273c57184762a7f984448ad9`.

`connectedDebugAndroidTest` passed on Pixel 9 Pro XL with 46 passes and four skips. The skips cover real biometric first start and re-unlock, production Keystore metadata on a secured device, and the two-stage ADB timer process-recovery test. Auto-lock, locked-screen foreground timer, SAF export, key invalidation, restore swap and release E2E passed. T089 remains the physical-phone acceptance run.

Phase 12 was integrated and verified in the existing working tree alongside earlier local changes. T086, T087, T093 and T088 were committed to `main` in a single commit, because their changes overlap in the same files; there were no ticket branches to fast-forward. Before that commit (2026-11-28), `preCommit`, `ReleaseFlowInstrumentedTest`, `CyclePlanPerformanceInstrumentedTest` and `ReminderDeliveryInstrumentedTest` passed again (5 instrumented tests, no failures or skips).

### Performance on Pixel 9 Pro XL

| Scenario | Observed | Target |
|---|---:|---:|
| SQLCipher open and first Danas action after simulated unlock | 366–369 ms | <1,000 ms |
| Beast plan generation | 792–835 ms | <2,000 ms |
| Zimski elbow-mode plan generation | 1,130–1,237 ms | <2,000 ms |
| Elbow limitation report through confirmed recompute | 1,785–2,617 ms | <1,000 ms |

T096 tracks the recompute gap.

### Acceptance test coverage

| AT | Automated tests and phone checks |
|---|---|
| AT01 | `WizardScreenTest`, `WizardCompletionTest`, `ReleaseFlowInstrumentedTest` |
| AT02 | `BuildMacrocycleTest` |
| AT03 | `RecommendNextCycleTest`, `CycleEvaluationReaderTest`, `EvaluacijaScreenTest` |
| AT04 | `ReportProblemRepositoryTest`, `ProblemScreenTest` |
| AT05 | `ValidatePlanTest` |
| AT06 | `RecoveryTest`, `ValidatePlanTest` |
| AT07 | `ResolveTestsTest` |
| AT08 | `ResolveTestsTest`, `LockInitialTestBatteryFlowTest`, `BuildWeekTest` |
| AT09 | `ReadinessTest`, `CheckInRepositoryTest` |
| AT10 | `ReadinessTest`, `ReactiveDeloadTest` |
| AT11 | `EvaluateInjuryTest`, `ProblemScreenTest`, `ReportProblemRepositoryTest` |
| AT12 | `EvaluateInjuryTest`, `ResolveNextActionTest`, `ElbowRepositoryTest` |
| AT13 | `RetestReadinessTest`, `RetestRepositoryTest` |
| AT14 | `CyclePlanRepositoryTest`, `MacrocycleDataTest`, `ResolveTestsTest` |
| AT15 | `InclineRebalanceTest` |
| AT16 | `InclineRebalanceTest` |
| AT17 | `AccessoryProgressionTest` |
| AT18 | `InclineRebalanceTest`, `AccessoryProgressionTest` |
| AT19 | `ValidatePlanTest` |
| AT20 | `RecoveryTest` |
| AT21 | `TrainingMaxRevisionRepositoryTest` |
| AT22 | `ProgressReaderTest`, `NapredakScreenTest` |
| AT23 | `CheckInRepositoryTest`, `ReportProblemRepositoryTest`, `ProblemScreenTest`, `checkNoInternet`, T089 airplane mode |
| AT24 | `BuildWeekTest`, `LegacyGoldenTest`, `LegacyParityTest` |
| AT25 | `LegacyGoldenTest`, `ElbowPolicyTest` |
| AT26 | `BuildWeekTest`, `EngineStampsTest` |
| AT27 | `BuildMacrocycleTest` |
| AT28 | `ValidatePlanTest`, `BuildWeekTest` |
| AT29 | `RestoreRoundTripTest`, `RestoreSwapInstrumentedTest`, `ReleaseFlowInstrumentedTest`, T077 on phone |
| AT30 | `RestoreBackupUseCaseTest`, T077 on phone |
| AT31 | `AutoLockInstrumentedTest`, `LockGateTest`, `SessionManagerTest`, T045 on phone |
| AT32 | `KljucNevaziInstrumentedTest`, T077 on phone |
| AT33 | `TimerServiceInstrumentedTest`, `TreningTimerInstrumentedTest`, T072 and T089 on phone |
| AT34 | `BackupJobsTest`, `BackupNotifierTest`, `DanasScreenTest`, T077 and T089 on phone |

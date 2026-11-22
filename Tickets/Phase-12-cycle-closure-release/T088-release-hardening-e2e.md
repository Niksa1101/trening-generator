# T088 — Release hardening & full-flow E2E

**Phase:** 12 — Cycle closure & release
**Status:** ready-for-agent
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
- [ ] All unit, Robolectric and instrumented tests are green; the E2E flow passes.
- [ ] The AT01–AT34 coverage table is complete; no AT is untested (phone-only parts reference the manual tickets).
- [ ] Performance targets are met, or the gaps are recorded with new tickets.
- [ ] The release APK builds with R8 (signed if `keystore.properties` exists, never touched by the agent); there are no verbose/debug logs in release; no `INTERNET` permission.
- [ ] A DECISIONS entry records the release version and that schema v1 is now frozen for migrations.
- [ ] Definition of done (README §4).

## Completion notes
_(filled in by the agent when done)_

# Phases

**12 phases, 96 tickets** (92 for agents, 4 manual checks on the phone for the user). Protocol for agents: [README.md](README.md). Live status: `bash Tickets/status.sh`.

## How the order works

- Phases run in order 1 → 12. T092 follows the other Phase 7 tickets. Phase 12 runs as one chain (T086 → T087 → T093 → T088 → T089).
- Inside a phase, eligible tickets can run at the same time, up to 4 agents at once.
- The real gate is each ticket's `Blocked by` line. A ticket may start as soon as its blockers are merged, even if earlier phases still have open tickets. So phases overlap in practice.
- Only **T088** runs **ALONE** (no other ticket in progress). Every other ticket is PARALLEL, because the setup tickets T001, T004, T006, T009 and T016 create the shared places up front (D105).
- Manual tickets (👤, Owner: user) never block agent tickets.

## Overview

| Phase | Name | Tickets | IDs | TECH milestone |
|---:|---|---:|---|---|
| 1 | Kickoff | 3 | T001–T003 | A0, A1 |
| 2 | Foundations | 6 | T004–T008, T090 | A0, A1, A2 |
| 3 | Contracts, catalog & shells | 12 | T009–T019, T091 | A0, A1, S0 |
| 4 | Engine logic, data areas & lock | 17 | T020–T036 | A0, A1, A2, S0, S1 |
| 5 | Safety engine & schema freeze | 9 | T037–T045 | A1, A2, S0, S1 |
| 6 | Adaptation engine & app plumbing | 12 | T046–T057 | A1, A2, S1, S2, S3 |
| 7 | Elbow policy & daily screens | 11 | T058–T067, T092 | A1, A2, S1 |
| 8 | Legacy generator & resilience | 6 | T068–T072, T094 | A1, A2, S2 |
| 9 | Week builder & onboarding | 6 | T073–T077, T095 | A1, S0, S1, S2 |
| 10 | Plan generation & injury flows | 4 | T078–T081 | A2, S0, S1 |
| 11 | Test week, training max, reminders, accessories | 4 | T082–T085 | A2, S2, S3 |
| 12 | Cycle closure & release | 6 | T086–T089, T093, T096 | S1, S2, release |
| | **Total** | **96** | | |

## Phase by phase

### Phase 1: Kickoff (3)
T001 Android project skeleton & quality gates · T002 Parity & golden fixture export (web/) · T003 Align Sistem with PRD.
All three are independent; start them together.

### Phase 2: Foundations (6)
T004 Engine core model, block contracts & formula · T005 Canonical JSON, SHA-256 & parity harness · T006 Data skeleton · T007 Design system theme · T008 Backup container & crypto · T090 Review fixes for phases 1–2.

### Phase 3: Contracts, catalog & shells (12)
T009 Engine v2 contracts & facade stubs · T010 Exercise catalog, calendar & rest · T011 Bases · T012 Templates Letnji & deload · T013 Template Beast · T014 Template Zimski MAXXING · T015 Legacy schedule mapping · T016 App shell & navigation extension points · T017 Design system components I · T018 Design system components II · T019 Keystore key manager & SQLCipher opening · T091 Review fixes for phase 3.

### Phase 4: Engine logic, data areas & lock (17)
T020 Blocks I · T021 Legacy test week generation · T022 Elbow tables, projection & pain rule · T023 State machines & guards · T024 Today resolver · T025 Session set count & day status · T026 Engine catalog v2 · T027 Priorities & macrocycle builder · T028 Test resolution & training max · T029 Slot mapper v2 · T030–T033 Data areas (profile/audit, macrocycle/cycle/tests, plan/session, injury/recovery/specialization) · T034 Lock flow & session lifecycle · T035 Timer logic port · T036 Notation, labels & reason text.

### Phase 5: Safety engine & schema freeze (9)
T037 Blocks II · T038 Injury engine & hard stop · T039 Final validator & rounding · T040 Recovery: deloads, taper & merge · T041 Load budget & progression limits · T042 Recommend next cycle · T043 Freeze Room schema v1 · T044 Timer foreground service · 👤 T045 Phone: signed release install & unlock.

### Phase 6: Adaptation engine & app plumbing (12)
T046 ABS/HIIT library · T047 Readiness engine · T048 Retest readiness · T049 Incline/decline rebalance · T050 Accessories engine · T051 Transition runner · T052 Plan browsing UI · T053 Backup export & escrow · T054 Training execution screen · T055 Timer screens, sound & vibration · T056 Settings hub · T057 Wizard I.

### Phase 7: Elbow policy & daily screens (11)
T058 Elbow modifiers, substitutions & policy · T059 Revision proposal & confirmation · T060 Danas screen & state reconciler · T061 Restore pipeline · T062 Training ↔ timer integration · T063 Test day UI · T064 Wizard II · T065 History · T066 Progress · T067 Plan timeline & cycle abort · T092 Review fixes for phase 7.

### Phase 8: Legacy generator & resilience (6)
T068 Legacy generator & cycle parity · T069 Backup scheduling, settings & banners · T070 Key invalidation, first-start restore & delete all · T071 Check-in & session snapshot · 👤 T072 Phone: rest timer on locked screen · T094 Review fixes for phase 8.

### Phase 9: Week builder & onboarding (6)
T073 Golden & Sistem tests, Kover gate · T074 Week builder pipeline (buildWeek) · T075 Wizard III: proposal, completion & backup step · T076 Post-workout entry & reactive deload · 👤 T077 Phone: Drive backup & restore · T095 Review fixes for phase 9.

### Phase 10: Plan generation & injury flows (4)
T078 Cycle plan generation · T079 Report problem & hard stop flow · T080 Pain log, elbow screen & phase decisions · T081 Training settings with consequence preview.

### Phase 11: Test week, training max, reminders, accessories (4)
T082 Test week flow: lock results → plan · T083 Training max revisions · T084 Reminders · T085 Accessories & specialization in the app.

### Phase 12: Cycle closure & release (5 in sequence, 1 follow-up)
T086 Retest & continuation → T087 Cycle evaluation & next-cycle recommendation → T093 Next cycle after abort → T088 ⛔ Release hardening & full E2E (**ALONE**) → 👤 T089 Phone: full cycle walkthrough.

T096 follows T088 and tracks safety plan recompute performance on the emulator.

## Critical path

T001 → T004 → T010/T011 → T020 → T037 → T046 → T058 → T068 → T074 → T078 → T082 → T086 → T087 → T093 → T088 → T089.

Engine tickets on this path should be picked first when the frontier offers a choice. The Android app track (T006 → T019 → T034 …, T007 → T016 …) runs alongside it and fills the waiting time.

## Milestones reached

- **A0 (Android base):** T001, T006, T007, T016–T019, T034 + 👤 T045.
- **A1 (engine port + parity):** T002, T004, T005, T010–T015, T020–T022, T037, T046, T058, T068, T073.
- **A2 (v1 features), merged with S1 per D105:** the cycle is usable on the phone after T082 (wizard → test week → plan → training with timers); backup/restore after T069–T070 + 👤 T077.
- **S0 (safety):** T009, T028, T038–T040, T074, T079 (AT04–AT08, AT11, AT19, AT24–AT26, AT28).
- **S1 (macrocycle):** T023, T024, T027, T042, T051, T057, T060, T064, T067, T075, T087.
- **S2 (recovery, deload, retest):** T047, T048, T071, T076, T080, T084, T086.
- **S3 (specialization):** T026, T041, T049, T050, T085.

# T085 — Accessories & specialization in the app

**Phase:** 11 — Test week, training max, reminders, accessories
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T049, T050, T054, T081
**Covers:** PRD F5.1 (accessories), F20.1–F20.4, F11 (mišićne grupe); DB §3.9; AT15–AT18 (app)

## What to build
**`MišićneGrupe` settings:** targets and their priority (maintain / develop / high). Deactivating a target keeps its history. A change creates a revision proposal.

**In Trening**, accessory items record:
- kg per dumbbell, from the available weights (stored in grams);
- support height in cm;
- variant;
- reps and RIR per set.

**Accessory calibration:** a flow to find the starting weight or height, without a 1RM (F20.3).

**Proposals and display:**
- `accessory_progress` proposals (double progression) appear through "Potvrdi promenu";
- an omitted accessory shows its reason ("nema opreme", "nema budžeta");
- Plan and Napredak show accessory trends.

## Acceptance criteria
- [ ] AT17 in the app: two sessions at the top of the range at the target RIR → a proposal for the smallest step, and confirming it updates future items.
- [ ] AT18: the omission reason is visible on the day.
- [ ] Weight is saved in grams and shown in kg; only available weights can be selected.
- [ ] A specialization priority change → revision proposal; history is kept.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-25, branch ticket/T085-accessories-specialization-ui

# T063 — Test day UI & result entry

**Phase:** 07 — Elbow policy & daily screens
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T028, T043, T055
**Covers:** PRD F2.1–F2.6, F19.1, F19.2; TECH §5.5 (`TestDan`); DB §3.4

## What to build
`TestDan(date)`, filling T016's placeholder.
- **Tests and instructions:** the day's tests from the battery (the `resolveTests` list), each with its instructions (without or with pause, the beep protocol).
- **Result entry:**
  - the observed result (`observed`);
  - in the elbow variant, also the reported RIR, worded as "submaximal, stopped before failure", never "technical failure";
  - the beep test uses the T055 timer and records the level automatically, with manual correction allowed.
- **Band retest prompt** when a result is below the minimum (Z, Zs, N or P < 5, S < 15, A < 10). The band label is entered as text and saved.
- **Display:** derived values are shown as derived; deferred tests are marked.
- **Editing:** results can be edited until the battery is locked.
- **Optional body mass** entry (`body_metric`).
- **Battery transitions:** `planned → in_progress` through the runner.

## Context for the agent
- "Zaključaj rezultate" (lock and generate the plan) is T082.

## Acceptance criteria
- [ ] Below-minimum results trigger the band retest prompt, and the band label is saved.
- [ ] The elbow variant shows only allowed tests and the RIR field; the wording never says "tehnički otkaz".
- [ ] The beep timer records the last completed level automatically.
- [ ] Edits are possible until locked and blocked afterwards.
- [ ] Derived values are never shown as measured.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T063-test-day-ui-results

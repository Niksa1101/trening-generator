# T092 — Review fixes for phase 7 (T058–T067)

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T058, T059, T060, T061, T062, T063, T064, T065, T066, T067
**Covers:** phase 7 review, PRD F4.3, F6, F12, TECH §7.6, DB §5.9, D193–D195

## What to build

### A. Close in-progress training when aborting a cycle

In the abort transaction, transition every `in_progress` session of that cycle to `partial` with `ended_at = now`, `end_reason = user_stop`, and a `session_closed_by_cycle_abort` audit row. Keep planned, ready and adjusted sessions as they are. Return closed plan day IDs in `CycleActionResult.Applied` and end a matching plan-day timer. Add a warning about the partial session to the abort dialog when the timeline reports one in progress.

### B. Distinguish timer owners

Add `TimerOwner` to the serialized active timer variants with a `PLAN_DAY` default for saved records. TestDan starts a `TEST_BATTERY` beep timer. Match timers on both owner and ID in the timer UI and when closing a plan day.

### C. Stop the timer during restore

End the timer once inside `replaceDatabase`, after the old session closes and before swapping files. Leave the timer running when the prompt is cancelled or the session gate is busy.

### D. Recover escrow and the backup password with the database key

Stage escrow and the wrapped backup password beside `db_key.bin.new` before replacement. Escrow write failure returns `STORAGE` and discards staging. A password wrapping failure logs its code and permits restore. Promote staged secrets after the pending key and finish promotion on startup if only pending secrets remain. Rollback and discard remove pending secrets before the pending key. Apply restored preferences after the swap and record the remaining crash window in D195.

### E. Stabilize UI waits

Share a 30-second Compose timeout and helpers for text and tag. Update `ZvukTest`, `BezbednostTest`, `OAplikacijiTest`, `PlanTimelineScreenTest`, `TreningScreenTest` and `WizardScreenTest`.

### F. Release an abandoned restore

Clear the tracked preparation when discarding it. On ViewModel clearance, discard an existing or still-running preparation unless commit owns it.

## Context for the agent

- Implement A–F together on `ticket/T092-review-fixes-phase-7`. T069 and T070 depend on this ticket. The post-abort flow is covered by T093.
- Use the existing transition runner, escrow store and password store. Keep Room schema v1.

## Acceptance criteria

- [x] Aborting closes and audits each in-progress session once, preserves other sessions, and stops only the matching timer. The dialog explains partial closure.
- [x] Legacy timer records still load. A TestDan beep timer stays separate from a plan day with the same ID and survives that day's closure.
- [x] Restore stops the timer exactly once when replacement starts. Escrow staging failure preserves the old local data. Clearing the ViewModel abandons unused preparation.
- [x] Crash recovery after every swap step, including `SECRETS_PROMOTED`, recovers the correct files. After `KEY_PROMOTED`, the backup password opens escrow for the new key. Startup also discards an unstarted replacement with staged key and secrets.
- [x] Run `CycleLifecycleRepositoryTest`, `RestoreSwapTest`, `RestoreBackupUseCaseTest`, `TreningTimerTest`, `TestDanScreenTest` and `PlanTimelineScreenTest`. Run the four formerly unstable classes three times while a separate `gradlew test --rerun-tasks` is running.
- [x] Extend and run `RestoreSwapInstrumentedTest` on `Pixel_9_Pro_XL`.
- [x] Definition of done (README §4), including `./gradlew preCommit`.

## Completion notes
Claimed 2026-11-22, branch ticket/T092-review-fixes-phase-7

- Cycle abort closes and audits each running training session in the same transaction. The timeline warns about partial closure, and the app stops the matching plan-day timer.
- Timer ownership separates TestDan from Trening. Saved records without an owner still load. Restore clears the timer before swapping databases and releases unused staging when the screen closes.
- Restore stages escrow and the wrapped backup password beside the pending key. Startup completes secret promotion after key promotion. D195 records the remaining preferences crash window.
- Decisions D193–D195 cover cycle abort, timer ownership, and secret promotion. T093 tracks the follow-up flow after abort.

**Verification (from `android/`)**

- `./gradlew preCommit` passed.
- The targeted data and app test classes passed, including the legacy timer persistence check in `TimerStopAndBeepTest`.
- `ZvukTest`, `BezbednostTest`, `OAplikacijiTest` and `PlanTimelineScreenTest` passed three forced reruns while `./gradlew test --rerun-tasks` ran from the main checkout. The parallel full test also passed.
- `RestoreSwapInstrumentedTest` passed all three tests on `Pixel_9_Pro_XL`, including simulated process stops at every swap step.

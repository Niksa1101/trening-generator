# T059 — Revision proposal & confirmation

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T018, T036, T051
**Covers:** TECH §5.4; DB §5.4 (all steps), §1.9; PRD F7.9, F13.1, F16.3, F21.2, F22.2 (one confirmation); D91, D102

## What to build
The generic plan-revision machinery that every change flow uses (TM, L/P phase, deload, settings, safety).

**`ProposeRevisionUseCase`** (DB §5.4 "Predlog"):
- takes an engine result and writes a new `plan_version` in status `proposed`, with `revision_no = max + 1`, `based_on_version`, `inputs_json`, hashes and `rule_config_id`;
- writes its weeks, days, blocks and items for days `>= effective_from`, plus `plan_version_training_max` and an adjustments summary;
- marks the previous open proposal of the same cycle `obsolete`.

**`ConfirmRevisionUseCase`** runs DB §5.4 steps 1–10 in **one transaction** (key `confirm:plan_version:{id}:v{version}`):
- supersedes the old current days `>= from` and makes the new days current;
- resets not-yet-started session snapshots;
- updates cycle and macrocycle dates;
- confirms the cause entity (phase decision, recovery phase, TM revision) in the same transaction;
- writes the audit log and state transition.

**Reject path:** the proposal becomes `rejected` and the plan stays; only a plan that passes the hard stop remains.

**Safety path:** confirmed immediately with `source = 'safety'`, no user step (used by T079).

**`effective_from`:** the first valid day `>= today` with no session in progress, completed, partial or skipped (DB §5.4).

**UI:** a "Potvrdi promenu" sheet with one confirmation, the reason text (T036) and a before → after summary. No double dialogs. A stale proposal shows "Stanje se promenilo" and the engine recomputes.

## Acceptance criteria
- [x] Confirmation is all-or-nothing: an exception mid-way leaves the old plan intact (test).
- [x] Started or checked items and past days are never changed; with a session in progress today, `effective_from` is tomorrow (tests).
- [x] A double confirm is idempotent; a stale `based_on_version` → `rejected_stale` and a recompute prompt.
- [x] Rejecting keeps the current plan.
- [x] The sheet shows the reason and before → after with exactly one confirm action (Compose test).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-21, branch ticket/T059-revision-proposal-confirmation

**Built:**
- `:data` `repo/PlanRevisionRepository` (propose / confirm / reject / preview / effectiveFrom), `revision/` (`RevisionDraft`, `RevisionCause`, `RevisionInputs`, `ProposeResult`, `RevisionDecision`, `RevisionPreview`, `RevisionDiff(s)`, `RevisionDates`). Confirm runs DB 5.4 steps 1-10 in one `TransitionRunner` transaction (key `confirm:plan_version:{id}:v{version}`); safety source confirms immediately inside the propose transaction.
- `:app` `domain/revision/` use cases (`ProposeRevisionUseCase`, `ConfirmRevisionUseCase`, `RejectRevisionUseCase`, `RevisionPreviewUseCase`, `RevisionRecomputer`) and `feature/revision/` (`RevisionSheetHost`, `RevisionSheet`, `RevisionViewModel`, `RevisionText`, `strings_revision.xml`).

**Extension points (for T076, T078-T081, T083, T086):**
- Build a `RevisionDraft` (full recomputed `GeneratedPlan`; `plan.endDate` = new planned cycle end; `basedOnVersion` = `cycle.version` used for the computation; pass every base used as TM in `trainingMaxes`; link causes with `causes`) and call `ProposeRevisionUseCase`. `source = SAFETY` is confirmed at once (T079). The cycle needs a baseline (T078 writes it, never T059).
- Show an open proposal with `RevisionSheetHost(dependencies, planVersionId, onDismiss, recomputer, onDecide)`; `RevisionDependencies(app, session)`. Pass a `RevisionRecomputer` to get the "Izračunaj ponovo" button after "Stanje se promenilo".
- `RevisionDraft.reasonArgs` feed `ReasonText.of(reason, args)`; `explanation` (<= 600) is shown under it (e.g. `PhaseProposalText.reason`).

**Decisions:** D184-data (see DECISIONS.md).

**Deviations / notes:**
- Step order inside the transaction is 2, 6, 4, 5, then 7-9 (equivalent; unique `(cycle_id, date, marker)` needs 4 before 5).
- `rejected_guard` for step 3 reuses `GUARD_STALE_BASIS` through the engine guard `basedOnCurrent`; no new `ReasonCode`. Both stale outcomes are `RevisionDecision.Stale` for the UI.
- A proposal whose `effective_from` is before today is stale at confirm (past days are never changed). Open sessions that already have set logs count as started.
- Rejecting a revision also rejects its causes; stale also obsoletes them.
- Room entities and schema are unchanged (`1.json` not regenerated). Instrumented tests were not needed; the sheet is covered by Robolectric Compose tests. Real-device TalkBack/sheet behaviour is not verified.

**Follow-ups:** T060 maps `CONFIRM_PROPOSAL` to `RevisionSheetHost` (priority per DB 5.1); T080/T081/T076/T083 build drafts and a `RevisionRecomputer`; retention (DB 7.1) of rejected/obsolete versions' days is not part of T059.

**How to verify (from `android/`):** `./gradlew :data:testDebugUnitTest --tests 'dev.trening.data.repo.PlanRevision*' --tests 'dev.trening.data.revision.*'`, `./gradlew :app:testDebugUnitTest --tests 'dev.trening.app.feature.revision.*'`, then `./gradlew preCommit`.

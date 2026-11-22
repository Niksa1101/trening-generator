# T067 — Plan timeline (macrocycle) & cycle abort

**Phase:** 07 — Elbow policy & daily screens
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T027, T051, T052
**Covers:** PRD F4.3, F14.2, F22 (Plan); DB §5.9 (`aborted`, `discarded`); TECH §5.5 (`Plan`)

## What to build
The Plan tab root becomes a macrocycle timeline:
- actual and provisional dates for test, development, elbow deload, deload / taper, retest and bridge;
- the planned goal shown separately from the locked one;
- the current position, so the user never has to work out which week it is;
- tapping a cycle opens T052's cycle screen.

**Actions:**
- **Abort the current cycle:** one confirmation, a transition through the runner, and an audit entry.
- **Discard a provisional cycle:** through a macrocycle revision.

## Acceptance criteria
- [x] Provisional cycles are clearly labelled as provisional (text, not only colour).
- [x] Abort needs exactly one confirmation and records the transition (test).
- [x] The timeline updates when dates move (fixture with a deferred retest).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-22, branch ticket/T067-plan-timeline

**Built**
- `:data` `repo/MacrocycleTimelineRepository` (read-only flow: macrocycle, current revision, non-discarded cycles with planned shape and plan weeks) and `repo/CycleLifecycleRepository` (`abort`, `discardProvisional`, result type `CycleActionResult`); `TransitionKeys.abortCycle` / `discardProvisionalCycle` (append-only).
- `:app` `feature/plan/`: `PlanTimeline.kt` (pure `PlanTimelineBuilder`), `PlanTimelineViewModel`, `PlanTimelineScreen` (Plan tab root: "Istorija ciklusa" button from T065, position card, macrocycle summary, one card per cycle, actions in `PlanPage(editActions)`), `PlanDependencies` now takes `(app, session)`; `domain/plan/CycleActionUseCases.kt` (`AbortCycleUseCase`, `DiscardProvisionalCycleUseCase`); `SessionContainer.macrocycleTimelineRepository` / `cycleLifecycleRepository`; strings in `strings_plan.xml`.
- Tapping a cycle card opens T052 `PlanCycle(id)`. Provisional cycles carry the text "Okvirni ciklus" and "Okvirni datumi ... Mogu se pomeriti"; planned goal is shown separately from the locked one. Dates of provisional cycles chain onto the real end of the previous cycle, so a deferred retest moves them (builder test and UI test).
- Abort: one `TgConfirmDialog`, one `TransitionRunner` command (`cycle` `ABORT`), one audit row, open plan/recovery proposals of that cycle closed. Discard: new confirmed macrocycle revision (`user_choice`) without the discarded cycle and every later provisional one.

**Decisions:** D192 (see DECISIONS.md).

**Deviations**
- Discard removes the chosen provisional cycle and all provisional cycles after it (no gaps), not one cycle in the middle; the ticket did not say. Elbow-deload weeks of provisional cycles are shown inside the development phase ("od toga lakat deload N") because neither the revision nor the cycle row stores their position; started cycles show real elbow-deload phases from `plan_week`.
- Abort/discard actions live only on the Plan root (timeline), not on the `PlanCycle` screen. They use the `PlanPage(editActions)` slot, so cycles opened from Istorija (`readOnly`) never show them.
- `PlanBrowseTest` first test now starts at `PlanCycle(cycleId)` because the Plan root is the timeline.

**Follow-ups**
- After an abort the macrocycle becomes `review` only when Danas is next loaded (`StateReconciler`, D187); a flow for choosing the next cycle after abort/review belongs to T075/T042-based tickets (new ticket needed if not covered).
- Aborting a cycle with a session in progress leaves that session open (can still be finished); a guard may be wanted later.
- Abort / discard on the `PlanCycle` screen itself (only via the timeline now).

**How to verify (from `android/`):** `./gradlew preCommit`; tests `CycleLifecycleRepositoryTest` (`:data`), `PlanTimelineBuilderTest`, `PlanTimelineScreenTest`, `PlanBrowseTest` (`:app`).

# T076 — Post-workout entry & reactive deload proposal

**Phase:** 09 — Week builder & onboarding
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T040, T059, T071
**Covers:** PRD F5.5, F16.1 (post-workout), F16.3, F18.1; TECH §5.5 (`PostWorkout`); AT10 (app)

## What to build
**`PostWorkout` sheet:**
- RIR of the last relevant work set for each main exercise (RIR of earlier sets optional);
- session RPE 1–10 and duration;
- pain after training, by side and location (elbow);
- whether EMOM intervals were finished without losing technique;
- skip reasons where missing.

Values are saved on the session and set logs.

**After saving**, the trend is evaluated (T047). If it triggers, a reactive deload or pause proposal is created through the revision machinery (T059), with its reason and one confirmation:
- confirming adds the deload weeks and pauses the template index (T040);
- rejecting keeps a plan that passes the hard stop;
- after one easier session, the previous high volume isn't restored automatically.

## Acceptance criteria
- [ ] AT10: with a fixture history of 2 of 3 comparable sessions poorly tolerated → a reactive deload proposal on Danas ("Potvrdi promenu") with its reason.
- [ ] Confirm → a revision with deload weeks and a paused template index; reject → the plan stays.
- [ ] Saving post-workout data twice is idempotent.
- [ ] Main fields need one tap each; works at `fontScale` 2.0.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-24, branch ticket/T076-post-workout-reactive-deload

_(filled in by the agent when done)_

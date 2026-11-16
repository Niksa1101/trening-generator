# T018 — Design system components II: overlays & training controls

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T007
**Covers:** TECH §9.4–9.5; PRD F5.1, F5.3, F6, F22, F22.2; D80

## What to build
The overlay and training-specific components in `:core:designsystem`:
- `TgSheet` (`ModalBottomSheet`, used for check-in, formula, report pain);
- `TgDialog` and `TgConfirmDialog`, including a typed-confirmation mode where the confirm button stays disabled until the exact word (e.g. "OBRIŠI") is typed;
- `TgNumberStepper` (− / + for the actual count and penalty sets);
- `TgScaleSelector`: a row of buttons for 0–4, 1–5 and 0–10 scales;
- `TgSetSquare`: one set square, with groups for JR, ladder and TH/BH parts;
- `TgTimerDisplay`: Geist Mono 64sp; live region `Polite` for timer events only, never every second.

## Context for the agent
- Training controls are bigger than the 48dp minimum (sweaty hands, phone on the floor, F22.2). Use ≥ 56dp for set squares and the stepper.
- TalkBack: set squares expose `stateDescription` such as "Serija 2, deo 1, urađeno"; scale buttons announce value and label.
- Each component goes in its own file (T017 runs in parallel in the same package).

## Acceptance criteria
- [ ] Compose tests:
  - the typed confirmation enables only on the exact word;
  - the stepper stays within its bounds;
  - the scale selector gives one tap per value;
  - set square state descriptions;
  - the timer display updates its live region only on events.
- [ ] Training controls are ≥ 56dp; everything works at `fontScale` 2.0.
- [ ] Every component appears in the T007 gallery.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T018-design-components-overlays-training

_(filled in by the agent when done)_

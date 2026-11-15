# T007 — Design system theme: tokens, typography, fonts & icons

**Phase:** 02 — Foundations
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T001
**Covers:** TECH §9.1–9.3, §9.5–9.6; PRD F22.2, §7 (accessibility); D02, D03, D80, D88

## What to build
`:core:designsystem` provides the visual base every screen uses:
- `TgTheme`: always dark, dynamic color off; the M3 `ColorScheme` comes from the shadcn tokens in TECH §9.1;
- extended `TgColors` (`primaryEmphasis`, warning tokens, `ring`, chart colours), exposed through `TgTheme.colors`;
- shapes (14dp radius scale) and `TgSpacing`;
- typography with bundled fonts: Source Sans 3 for headings, IBM Plex Sans for body text, Geist Mono with `tnum` for numbers (timer display 64sp, `dose` 20sp);
- Phosphor icons as vector drawables;
- font and icon licenses under `assets/licenses/`;
- a gallery composable for visual inspection.

## Context for the agent
- Hex values, roles and sizes are in TECH §9.1–9.3. `#016630` is not used as text on dark backgrounds; use `primaryEmphasis` `#00C950` (D88).
- Fonts: official upstream static TTFs that include latin-ext (č ć š ž đ), in `res/font`. Record the source URL and OFL license per family. No downloadable fonts.
- Icons: convert only what's needed now:
  - bottom navigation (Danas, Plan, Napredak, Podešavanja);
  - check, x, warning, info, timer, play, pause, plus, minus, chevrons, lock, settings.

  Later tickets add their own icon files. Phosphor is MIT-licensed; record it.
- No new dependencies beyond TECH §1.

## Acceptance criteria
- [ ] A unit test asserts the key tokens (colours, radius, type sizes) against TECH §9.1–9.3.
- [ ] A contrast test confirms text/background pairs ≥ 4.5:1 (`onBackground`, `onSurfaceVariant` on `surface`, `primaryEmphasis` on `background`, `onPrimary` on `primary`).
- [ ] The font files contain latin-ext glyphs (method noted in completion notes), and all weights in TECH §9.3 are present.
- [ ] License files exist for every font and the icon set.
- [ ] The gallery composable renders all tokens in a Robolectric Compose test without errors.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T007-design-system

_(filled in by the agent when done)_

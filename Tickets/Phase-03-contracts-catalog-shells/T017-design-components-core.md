# T017 — Design system components I: core

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T007
**Covers:** TECH §9.4–9.5; PRD F22.2, §7; D80

## What to build
The basic shadcn-style components in `:core:designsystem` `component/`:
- `TgButton`: variants `default`, `secondary`, `outline`, `ghost`, `destructive`; height 48dp, `lg` 56dp for the main action on Danas;
- `TgCard` (header / content / footer);
- `TgBadge`: `default`, `secondary`, `outline`, `warning`, `destructive`;
- `TgAlert`: banners for a day change, a proposal, a warning;
- `TgSeparator`, `TgListItem`, `TgEmptyState`, `TgTextField`, `TgSwitch`;
- `TgTabs` (segmented);
- `TgProgress` (linear, for wizard steps).

## Context for the agent
- Thin compositions over M3 with T007 tokens. No elevation shadows; borders use `outlineVariant`, as in shadcn.
- Meaning is never carried by colour or icon alone (F22.2); badges and alerts always contain text.
- Each component goes in its own file. T018 works in parallel on other files in the same package.

## Acceptance criteria
- [x] Compose tests per component: semantics (role, `contentDescription` for icons), minimum touch size 48dp (56dp for `lg`), and enabled/disabled states.
- [x] Every component renders without clipping at `fontScale` 2.0.
- [x] Every variant appears in the T007 gallery.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T017-design-components-core

**Built (all in `android/core/designsystem`, package `dev.trening.designsystem.component`, one file each):** `TgButton` (`TgButtonVariant` default/secondary/outline/ghost/destructive, `TgButtonSize` Default 48dp / Large 56dp, optional decorative icon), `TgCard` + `TgCardHeader` (header/content/footer slots, optional `onClick` with `Role.Button`), `TgBadge` (`TgBadgeVariant` default/secondary/outline/warning/destructive), `TgAlert` (`TgAlertVariant` default/warning/destructive, `action` slot, `onDismiss` with a 48dp close button described for TalkBack), `TgSeparator` (horizontal or `vertical = true`), `TgListItem`, `TgEmptyState`, `TgTextField` (label required, error as text + `semantics.error`), `TgSwitch` (whole row is the target, check icon in the thumb), `TgTabs` (segmented, `Role.Tab`, selection not by colour alone), `TgProgress` + `TgStepProgress` ("Korak X od Y" text above the bar). New strings: `res/values/strings_core_components.xml`.

**Extension points:** gallery section `gallery/TgCoreComponentsGallery.kt` (`TgCoreComponentsGallery()`), called by one line at the end of `TgThemeGallery`; T018 should add its own gallery file and call under it. Test helpers in `src/test/.../component/TgCoreTestSupport.kt` (`setCoreContent(fontScale)`, `assertCoreNoClipping()`, `hasRole`, `CORE_QUALIFIERS`) are `internal` to the test source set and reusable by T018 tests.

**Decisions added:** `D136-ui: osnovne Tg* komponente, testovi i galerija (T017)` (API shape, Robolectric NATIVE graphics, clipping check, strings and gallery layout).

**Deviations / notes:**
- Component tests need `@GraphicsMode(GraphicsMode.Mode.NATIVE)`; legacy mode gives fake text metrics (heights and wrapping at fontScale 2.0 were wrong). The no-clipping check is custom (see the decision), not `hasVisualOverflow`.
- M3 `Surface(onClick)` does not set a role, so `TgCard` sets `Role.Button` itself.
- Unfocused `TgTextField` border is `outline` (white 15%), faithful to shadcn `input` but low contrast as a non-text border; the label is always visible text. If a stronger border is wanted, change it in `TgTextField.kt` only.
- No emulator was used: every criterion is covered by Robolectric Compose tests (touch size, semantics, enabled/disabled, fontScale 2.0, gallery).

**Follow-ups:** none blocking. Real-device TalkBack and visual check of the gallery can be added to a manual ticket (T045-style) if wanted.

**How to verify (from `android/`):** `./gradlew preCommit` (green); `./gradlew :core:designsystem:testDebugUnitTest` (56 tests: `TgButtonTest`, `TgCardAndBadgeTest`, `TgAlertTest`, `TgListAndEmptyTest`, `TgInputsTest` (text field, switch, tabs, progress), `TgCoreComponentsGalleryTest` plus the T007 tests).

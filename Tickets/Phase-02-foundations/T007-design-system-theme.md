# T007 — Design system theme: tokens, typography, fonts & icons

**Phase:** 02 — Foundations
**Status:** done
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
- [x] A unit test asserts the key tokens (colours, radius, type sizes) against TECH §9.1–9.3.
- [x] A contrast test confirms text/background pairs ≥ 4.5:1 (`onBackground`, `onSurfaceVariant` on `surface`, `primaryEmphasis` on `background`, `onPrimary` on `primary`).
- [x] The font files contain latin-ext glyphs (method noted in completion notes), and all weights in TECH §9.3 are present.
- [x] License files exist for every font and the icon set.
- [x] The gallery composable renders all tokens in a Robolectric Compose test without errors.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T007-design-system

**Built (all in `android/core/designsystem`, package `dev.trening.designsystem`):**
- `theme/TgTheme.kt`: `TgTheme { }` (always dark, no dynamic color) and `object TgTheme` / `typealias Tg` with `colors`, `spacing`, `type`. `TreningTheme` (T001) is kept as a thin alias for `MainActivity`.
- `theme/TgColors.kt` (`TgPalette` hex tokens, `TgColors` extended tokens, `tgDarkColorScheme()` M3 mapping per TECH 9.1), `TgShapes.kt` (`TgRadius` 8/11/14/20/25, M3 `Shapes`), `TgSpacing.kt` (4..32, gutter 16, touchTarget 48, primaryAction 56), `TgTypography.kt` (`TgFonts.heading/body/mono`, M3 `Typography`, `TgTypeScale` with `timer` 64sp, `dose` 20sp, `number` 16sp, `tnum`), `TgIcons.kt` (`TgIcons` drawable ids + `TgIcon` composable).
- Resources: 8 TTF in `src/main/res/font`, 22 Phosphor vector drawables `ic_ph_*.xml` in `src/main/res/drawable`, licenses and `SOURCES.txt` (URL, commit, license per family) in `src/main/assets/licenses/`.
- `gallery/TgThemeGallery.kt`: scrollable gallery of colours (name + hex as text), shapes, spacing, typography and all icons.

**Extension points:**
- T016 and later UI tickets: wrap everything in `TgTheme { }`; read colours from `MaterialTheme.colorScheme`, extended tokens via `TgTheme.colors` (`primaryEmphasis` for green text/icons, never `primary`), sizes from `TgTheme.spacing` and `TgTheme.type`. Replace `TreningTheme` in `MainActivity` with `TgTheme` and delete the alias.
- T017/T018 (`Tg*` components): use `TgTheme.spacing.touchTarget` / `primaryAction` for heights, `TgRadius` or `MaterialTheme.shapes`, `outlineVariant` for borders, `TgTheme.colors.ringFocus` for focus rings.
- New icons: drop `ic_ph_<name>.xml` into `res/drawable` (same SVG to vector conversion, `fillColor` black, tint at use site) and add a `@DrawableRes val` to `TgIcons`.
- About screen (T056): read `context.assets.open("licenses/<file>")` (`SourceSans3-OFL.txt`, `IBMPlexSans-OFL.txt`, `GeistMono-OFL.txt`, `Phosphor-MIT.txt`, `SOURCES.txt`).
- `TgThemeGallery()` can be hooked to a debug screen or `@Preview`.

**Decisions added:** D112 (tokeni, imena i odstupanja od TECH 9.1-9.3) and D113 (fontovi, ikone, licence), both in `DECISIONS.md`.

**Deviations from the docs/ticket:**
- `chart[0..4]` are `#E5E5E5 #A3A3A3 #737373 #525252 #404040` (ends from TECH; the exact oklch conversion `#D4D4D4..#262626` is nearly invisible on the background).
- `TgColors.ring` is the solid colour and `ringFocus` the 50% alpha one; roles shadcn lacks (`errorContainer` `#2F1818`, `tertiary`, `inversePrimary`, `surfaceTint` transparent) were chosen by me.
- `android/.editorconfig` (shared build config) got `compose_allowed_composition_locals = LocalTgColors,LocalTgSpacing,LocalTgType`; compose-rules otherwise rejects the three locals. Only these names are allowed.
- Only the TECH 9.3 weights are bundled (no italics or other weights). Icon ids are `@DrawableRes val`, not `const val` (non-final R ids).
- Licenses live in the module's Android `assets` (`core/designsystem/src/main/assets/licenses/`), which is how TECH's `assets/licenses/` is realised and makes them readable in the About screen.
- Downloads (permission granted by the user for this ticket): only the 8 TTFs, 4 licence files and 22 SVGs from the official upstream GitHub repos (exact URLs and commit SHAs in `SOURCES.txt`), downloaded into a scratch directory and not executed. The SVG to vector drawable conversion script was run from a scratch dir and is not committed.

**Follow-ups:** none blocking. The Geist Mono `tnum` setting is applied per TECH, the font is already monospaced so it is a no-op if the font lacks the feature (not asserted). Remaining `Tg*` components (TECH 9.4) are T017/T018.

**How to verify (from `android/`):**
- `./gradlew preCommit` is green (ktlintCheck, lintDebug, all unit tests, `:engine:koverVerify`, `:app:checkNoInternet`).
- `./gradlew :core:designsystem:testDebugUnitTest` (19 tests in 6 classes).
- Latin-ext glyph method: `TgFontsTest` reads each TTF, parses `cmap` formats 4 and 12 and asserts č ć š ž đ Č Ć Š Ž Đ, digits and the notation symbols x en-dash minus middle-dot ellipsis exist, and that `OS/2.usWeightClass` equals the TECH 9.3 weight (Source Sans 3 600/700, IBM Plex Sans 400/500/600, Geist Mono 400/500/600).
- Contrast results (ratio): onBackground/background 18.97, onSurfaceVariant/surface 7.66, primaryEmphasis/background 8.93, onPrimary/primary 6.81; `primary` as text on background is 2.78 (the test asserts it stays below 4.5, documenting D88).

**Test classes** (`core/designsystem/src/test/kotlin/dev/trening/designsystem/`): `theme/TgTokensTest`, `theme/TgContrastTest`, `theme/TgFontsTest`, `theme/TgLicensesTest` (JUnit 5), `gallery/TgThemeGalleryTest` (Robolectric Compose, JUnit 4 via vintage: sections, every icon, `fontScale` 2.0), existing `TreningThemeTest`.

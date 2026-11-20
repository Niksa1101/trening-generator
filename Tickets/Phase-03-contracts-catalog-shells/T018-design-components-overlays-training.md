# T018 — Design system components II: overlays & training controls

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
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
- [x] Compose tests:
  - the typed confirmation enables only on the exact word;
  - the stepper stays within its bounds;
  - the scale selector gives one tap per value;
  - set square state descriptions;
  - the timer display updates its live region only on events.
- [x] Training controls are ≥ 56dp; everything works at `fontScale` 2.0.
- [x] Every component appears in the T007 gallery.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T018-design-components-overlays-training

**Built (all in `android/core/designsystem`, package `dev.trening.designsystem.component`, one file per component):**
- `TgSheet` (`ModalBottomSheet`, naslov kao heading, dugme "Zatvori"; `SheetState` nije u API-ju), `TgDialog` (slotovi dugmadi, `BasicAlertDialog`), `TgConfirmDialog` (+ `typedConfirmation`, `destructive`, `matchesTypedConfirmation`), `TgNumberStepper` (56dp, granice), `TgScaleSelector` (+ `TgScales.ZeroToFour/OneToFive/ZeroToTen`), `TgSetSquare` + `TgSetSquareGroup` (`TgSetState`), `TgTimerDisplay` (vreme + `event` red kao jedina `LiveRegion.Polite`), interni `TgControlSurface` (zajednicka dodirna povrsina sa fokus okvirom).
- Tekstovi u `src/main/res/values/strings_overlays.xml` (prefiks `tg_`). Test tagovi su javne konstante (`TG_STEPPER_PLUS_TAG`, `tgScaleTag(v)`, `TG_TIMER_EVENT_TAG`...).
- Galerija: `gallery/TgOverlayControlsGallery.kt` (`TgOverlayControlsGallery()`, `TgOverlayGallerySections`), jedan poziv dodat na kraj `TgThemeGallery` (append-only; pri rebase-u zadrzati obe strane ako T017 doda svoj poziv na isto mesto).

**Extension points:** feature tiketi (trening ekran, check-in, bol) koriste ove komponente direktno; `TgControlSurface` je `internal` pa novi trening kontroli u istom modulu mogu da ga koriste. `TgSetSquare` ima `onLongClick` za izmenu stvarnog broja (F5.1).

**Decisions added:** `D135-ui` "overlay i trening kontrole design systema (T018)" u `DECISIONS.md` (glavni agent renumerise).

**Deviations / notes:**
- Kod bloker tiketa T007 se poklapa sa completion notes; nema razlike.
- Komponente ne koriste T017 (npr. dijalog dugmad su M3 `Button`/`OutlinedButton` sa tokenima); kad T017 sleti, `TgConfirmDialog` moze da pređe na `TgButton` (follow-up, nije blokirajuce).
- `TgSheet` ne prima `SheetState` (eksperimentalni tip bi forsirao `@OptIn` kod svih poziva).
- Nema instrumentovanih testova: sve je JVM/Robolectric. Stvarno ponasanje TalkBack-a (izgovor živih regija, redosled fokusa), prikaz `ModalBottomSheet` na uredjaju i ime fonta/dimenzije na telefonu treba proveriti rucno na uredjaju (T045-stil provera).

**Follow-ups:** T017 `TgButton` u dijalogu (vidi gore); `timeDescription` za tajmer (srpska mnozina "1 minut i 30 sekundi") gradi feature tiket tajmera.

**How to verify (iz `android/`):** `./gradlew preCommit` (zelen); `./gradlew :core:designsystem:testDebugUnitTest`. Testovi (`core/designsystem/src/test/kotlin/dev/trening/designsystem/`): `component/TgConfirmDialogTest` (kucanje potvrde, fontScale 2.0), `TgNumberStepperTest` (granice, 56dp), `TgScaleSelectorTest` (jedan tap po vrednosti na svim skalama, 48x56dp, lom 0-10 na 328dp pri fontScale 2.0), `TgSetSquareTest` (stateDescription, 56dp, dugi pritisak), `TgTimerDisplayTest` (zivi region samo na dogadjaje), `TgSheetAndDialogTest`, `gallery/TgOverlayControlsGalleryTest` (sve komponente u `TgThemeGallery` pri fontScale 2.0).

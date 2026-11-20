# T016 — App shell & navigation extension points

**Phase:** 03 — Contracts, catalog & shells
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T006, T007
**Covers:** TECH §3.2, §5.1, §5.2, §5.5, §6.5, §6.6, §8.5, §9.6; PRD F1.6, F22, F22.2; D80, D84, D86, D105

## What to build
A running app shell with every place later feature tickets plug into (prefactor, D105):
- `TreningApp` and an `AppContainer` holding:
  - `AppClock`: system zone, falling back to Europe/Belgrade when the zone is invalid or bare UTC; plus a fake clock for tests;
  - the DataStore preferences from T006;
  - the notification channels registry (`timer_ongoing` LOW, `timer_alert` HIGH, `reminders` DEFAULT);
  - empty slots for `KeyManager`, `SessionManager`, `TimerController` and `AlarmScheduler`;
- a placeholder `SessionContainer`, filled by T034;
- `MainActivity` (a `FragmentActivity`) with a gate slot **above** the NavHost, where T034 puts the lock screen;
- type-safe routes for **every** route in TECH §5.5, each showing a placeholder screen in its own `feature/<x>/` package:
  - the bottom bar (Danas, Plan, Napredak, Podešavanja, always with text);
  - a nested Wizard graph without the bottom bar;
  - placeholder routes for CheckIn/PostWorkout sheets, Trening, TestDan, Lakat, PrijaviProblem, Evaluacija and KljucNevazi;
- per-feature `strings_<feature>.xml` files plus `strings_common.xml`;
- a per-feature dependency factory pattern: each feature builds its own use cases from `SessionContainer`;
- `Logx`: a logging wrapper; in release builds R8 strips `Log.v/d/i`;
- `FLAG_SECURE` on the window and `setRecentsScreenshotEnabled(false)`, with a debug-only toggle `BuildConfig.SECURE_SCREENS`;
- a hardened manifest:
  - `allowBackup="false"`, `fullBackupContent="false"`;
  - `dataExtractionRules` excluding everything;
  - only `MainActivity` exported;
  - `INTERNET` removed.

## Context for the agent
- After this ticket, feature tickets replace their own placeholder screens and add files only in their own `feature/<x>/` package and `strings_<x>.xml` (README §5).
- If you know a route will need arguments (`PlanDay(date)`, `Trening(dayDate)`, `Evaluacija(cycleId)`…), declare them now so features don't have to edit the nav graph.
- No health data is ever logged (CLAUDE.md, TECH §6.6).

## Acceptance criteria
- [x] A Robolectric navigation test reaches every TECH §5.5 route and finds its placeholder; bottom bar labels are always visible, including at `fontScale` 2.0.
- [x] The window has `FLAG_SECURE` and recents screenshots are disabled (Robolectric check); the debug toggle is documented.
- [x] Merged manifest: backup off, extraction rules exclude cloud and device transfer, no `INTERNET` / `ACCESS_NETWORK_STATE`, only `MainActivity` exported (`checkNoInternet` and Lint pass).
- [x] `AppClock` tests with the fake clock, covering the Europe/Belgrade fallback.
- [x] Notification channels are created idempotently on start with the TECH §8.5 importance levels.
- [x] Each feature package has its route, placeholder screen, strings file and dependency factory stub; the pattern is documented in completion notes.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T016-app-shell-navigation

**Built (all in `android/app`, package `dev.trening.app`):**
- `TreningApp` (holds `container: AppContainer`, creates notification channels in `onCreate`), `MainActivity` (`FragmentActivity`, `FLAG_SECURE` + `setRecentsScreenshotEnabled(false)` when `BuildConfig.SECURE_SCREENS`, content = `TgTheme { LockGate(app) { session -> AppShell(app, session) } }`).
- `di/AppContainer` (`clock: AppClock`, lazy `preferences: AppPreferences` from T006, `notificationChannels`, commented slots for `keyManager` T019, `sessionManager` T034, `timerController` T044, `alarmScheduler` T084), `di/SessionContainer` (empty placeholder for T034/T043).
- `time/AppClock` (`now/zone/today`, `SystemAppClock`, `AppClock.resolveZone`, `DEFAULT_ZONE` Europe/Belgrade); `FakeAppClock` in `src/test/.../time/`.
- `notification/NotificationChannels` (`timer_ongoing` LOW, `timer_alert` HIGH silent, `reminders` DEFAULT, all `VISIBILITY_PRIVATE`).
- `log/Logx` (`v/d/i` stripped by R8 in release, `w/e(tag, code, error?)` with only the exception class name in release).
- `lock/LockGate` (gate slot above the NavHost; T034 replaces its body).
- `nav/`: `AppRoute` marker, `AppNavigator` (`navigate`, `back`, `openTab`), `FeatureContext(app, session, navigator)`, `TopLevelTab` + tab graph objects (`DanasGraph`, `PlanGraph`, `NapredakGraph`, `PodesavanjaGraph`, `WizardGraph`), `AppShell` (Scaffold, bar only inside tab graphs, graph built once in `buildAppGraph`), `AppBottomBar` (own bar, icon + one-line auto-size label).
- `ui/PlaceholderScreen` (+ `placeholderTag(routeName)`), shown by every route until its feature ticket replaces it.
- `feature/<x>/` for `danas`, `plan`, `napredak`, `podesavanja`, `backup`, `wizard`, `checkin`, `trening`, `test`, `lakat`, `evaluacija`, `kljuc`: each has `<X>Navigation.kt` (routes + `<x>Destinations`), `<X>Screens.kt` (placeholders, owner ticket in the KDoc) and `<X>Dependencies.kt`.
- Strings: `strings_common.xml` (back, placeholder text, tab labels, channel names) and `strings_<feature>.xml` per feature (keys prefixed by feature). `strings.xml` keeps only `app_name`.
- Manifest: `DiagnosticsReceiver` and `ProfileInstallReceiver` forced to `exported="false"`; new `:app:checkManifestHardening` task (in `check` and root `preCommit`); `Logx` R8 rule in `proguard-rules.pro`.
- Removed the `TreningTheme` alias and its test (as T007's notes asked).

**Routes (TECH 5.5):** `Danas`; `Plan`, `PlanCycle(id: Long)`, `PlanWeek(cycleId: Long, index: Int)`, `PlanDay(date: String)`; `Napredak`; `Podesavanja`, `Bezbednost`, `ZvukIVibracija`, `Raspored`, `Oprema`, `Prioriteti`, `MisicneGrupe`, `Podsetnici`, `Napredno`, `Podaci`, `OAplikaciji`, `Backup`, `Restore`; `WizardGraph` / `Wizard(step: String)` (start `goals`); `CheckIn`, `PostWorkout(dayDate: String)` (dialog destinations); `Trening(dayDate: String)`; `TestDan(date: String)`; `Lakat`, `PrijaviProblem`; `Evaluacija(cycleId: Long)`; `KljucNevazi`. Date routes also take a `LocalDate` (secondary constructor) and expose `localDate`.

**Feature pattern (extension points):**
- A feature ticket edits only its `feature/<x>/` files and `strings_<x>.xml`: replace `<Name>Screen` placeholders, add use cases as fields of `<X>Dependencies` (built once per session from `session` + `app`), and get a ViewModel with `viewModel { XViewModel(dependencies.useCase) }` inside its `composable<Route>` in `<x>Destinations`. New routes of the feature go into its own `<x>Destinations`; `buildAppGraph` (`nav/AppShell.kt`) only changes if a route must live in another graph.
- Cross-feature navigation: `context.navigator.navigate(OtherRoute(...))`; tabs via `openTab(TopLevelTab.X)`.
- T034: replace the body of `lock/LockGate.kt` (lock screen, `SessionManager`, `KljucNevazi` on open failure), fill `SessionContainer`, add `sessionManager` in the `AppContainer` slot. T019/T044/T084 add their field in the matching slot (append-only, README 5).
- T044/T084/T069: post on `NotificationChannels.Channel.X.id`.
- Logging anywhere in `:app`: `Logx`, never health data.
- Tests: `FakeAppClock`, `AppContainer(context, clock = FakeAppClock())`, `AppShell(app, SessionContainer(), navController = ...)` in a Robolectric Compose test (see `AppNavigationTest`).

**Debug toggle:** `./gradlew installDebug -Papp.debugSecureScreens=false` turns off `FLAG_SECURE` and the recents block in debug only (for screenshots); release is always secure (D111).

**Decisions added:** D129-ui (routes, graphs and feature pattern), D130-security (hardened manifest, `FLAG_SECURE`, `Logx`), D131-app (`AppClock`, notification channels), all at the end of `DECISIONS.md`. `AndroidManifest.xml` has one comment referencing `D130` (the security entry).

**Deviations / notes:**
- `MainActivity` extends `androidx.fragment.app.FragmentActivity` from the fragment version pulled in by `biometric` 1.1.0 (no new dependency); worked without changes to the version catalog.
- Root `build.gradle.kts` (shared build file) got `:app:checkManifestHardening` in `preCommit`.
- `SystemJobService` stays exported (guarded by `BIND_JOB_SERVICE`); the check allows exactly that exception (D130-security).
- Extra settings routes `ZvukIVibracija`, `Napredno`, `Podaci` (from T056) and route package `feature/kljuc` (not in TECH 3.2) were added.
- The bottom bar is a custom component, not M3 `NavigationBar` (fixed height clips text at `fontScale` 2.0).
- Robolectric text measurement needs `@GraphicsMode(NATIVE)`; the label test fails without the auto-size (checked by mutation).
- `androidTest/MainActivityTest` was updated to look for the Danas placeholder; it was not run (no emulator in this ticket).

**Follow-ups:**
- T034: the instrumented `MainActivityTest` should run with the lock flow; LockGate currently opens without unlock (no data exists yet).
- T017/T018: the placeholder back button uses plain M3 `OutlinedButton`; feature screens should use `TgButton`.
- T056: Settings hub links to the routes already declared (no graph change needed).

**How to verify (from `android/`):**
- `./gradlew preCommit` is green (ktlintCheck, lintDebug, all unit tests, `:engine:koverVerify`, `:app:checkNoInternet`, `:app:checkManifestHardening`).
- `./gradlew :app:testDebugUnitTest`: `nav/AppNavigationTest` (8: every route reaches its placeholder and bar visibility, route args, dialogs keep the bar of the screen below, back button, tab switching with saved state, labels whole at fontScale 1.0 and 2.0 at 360dp), `MainActivitySecurityTest` (FLAG_SECURE, recents, start screen), `ManifestHardeningTest` (backup flag, no network permissions, extraction rules), `time/AppClockTest` (15), `notification/NotificationChannelsTest` (5), `log/LogxTest` (3).

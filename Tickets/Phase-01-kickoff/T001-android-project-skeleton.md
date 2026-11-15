# T001 — Android project skeleton & quality gates

**Phase:** 01 — Kickoff
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** None — can start immediately
**Covers:** TECH §1, §2.1–2.4, §3.1–3.2, §4.1 (Gradle rule), §6.5 (no INTERNET), §11.1–11.3; D82, D84, D105

## What to build
A buildable multi-module Android project in `android/` (`:app`, `:engine`, `:data`, `:core:designsystem`). The debug build installs on the emulator and shows one empty screen. All quality gates from TECH §2.4 exist and pass, so every later ticket only adds code.

## Context for the agent
- Agents can't use the Android Studio GUI. Create the project by hand (Kotlin DSL, version catalog `gradle/libs.versions.toml`, package `dev.trening`, minSdk 34, compile/target 36). Gradle is not installed globally (D82): generate the wrapper from an official Gradle distribution, verify its checksum, and record the source in DECISIONS.
- **Prefactor (D105):** the version catalog contains every library and plugin from TECH §1, and each module's build file already declares the dependencies TECH §3.1 assigns to it, including test dependencies (JUnit 5 via `de.mannodermaus.android-junit5`, vintage engine where Compose/Robolectric need JUnit 4, Kotest property, Turbine, Robolectric, Compose ui-test, Room testing). Later tickets should not need to touch build files.
- If a TECH §1 version doesn't resolve or isn't compatible, take the closest stable compatible one (no alpha/beta/RC) and record it in DECISIONS (TECH §1 allows this).
- `:engine` is `kotlin("jvm")`, `jvmTarget 17`, `allWarningsAsErrors`; add a Gradle check that fails the build if `:engine` gets an `android*`/`androidx*` dependency.
- `:data`: KSP + Room plugin with `room { schemaDirectory("$projectDir/schemas") }`. Per D106, schema JSON is committed only from T043, so add nothing under `schemas/` now.
- Root `build.gradle.kts`: aggregate task `preCommit` = `ktlintCheck lintDebug test :engine:koverVerify`. Kover rule: `:engine` line coverage ≥ 90%. An almost-empty module must not fail it (e.g. a trivial tested `EngineVersion` constant: `ENGINE_VERSION = "2.0.0"`, `LEGACY_RULES_VERSION = "1.1.0"`).
- ktlint (`ktlint_official`, max line 120, Compose rules) via `.editorconfig`. Android Lint: `warningsAsErrors` for security checks (TECH §2.4).
- `:app:checkNoInternet` reads the merged release manifest and fails on `INTERNET` or `ACCESS_NETWORK_STATE`. The manifest removes `INTERNET` with `tools:node="remove"`.
- Build types per TECH §11.1: debug `applicationIdSuffix ".debug"`, release with R8 + shrink resources. Signing reads `android/keystore.properties` only if it exists; otherwise build unsigned and print a warning. Never create, read or print the keystore (CLAUDE.md). versionCode from `app.versionName` (TECH §11.3).
- `gradle.properties`, `.gitignore` entries and committed files exactly as TECH §2.2–2.3.

## Acceptance criteria
- [x] From `android/`: `./gradlew assembleDebug assembleRelease` succeed; release prints a clear warning when `keystore.properties` is missing.
- [x] `./gradlew preCommit` is green.
- [x] `:app:checkNoInternet` passes, and fails when `INTERNET` is added (verified once, then reverted; noted in completion notes).
- [x] Adding an `androidx` dependency to `:engine` fails the build (verified once, then reverted).
- [x] Debug app (`dev.trening.debug`) installs and starts on emulator `Pixel_9_Pro_XL` (emulator lock, README §7).
- [x] Version catalog lists every TECH §1 library and plugin; final versions that differ from TECH §1 are in DECISIONS.
- [x] Each module's build file declares its TECH §3.1 dependencies; the wrapper jar is committed; `.gitignore` has the TECH §2.3 lines.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T001-android-project-skeleton

**Built (all under `android/`):**
- Gradle 8.14.3 wrapper (jar committed, `distributionSha256Sum` set), `settings.gradle.kts` (`:app`, `:engine`, `:data`, `:core:designsystem`), `gradle.properties` and `.editorconfig` as in TECH §2.2, version catalog `gradle/libs.versions.toml` with every TECH §1 library and plugin (exact TECH versions, all resolved unchanged).
- `:engine` (`kotlin("jvm")`, jvmTarget 17, `-Xjdk-release=17`, `allWarningsAsErrors`, `api(kotlinx-serialization-json)`, JUnit 5 + Kotest property), `EngineVersion.kt` (`ENGINE_VERSION = "2.0.0"`, `LEGACY_RULES_VERSION = "1.1.0"`) with `EngineVersionTest` (incl. one Kotest property test). Kover `minBound(90)`. `checkNoAndroidDeps` task is wired into `compileKotlin` and `check`.
- `:data` (Android library, KSP + Room plugin with `schemaDirectory`, no `schemas/` yet per D106, SQLCipher, DataStore, Bouncy Castle, test deps incl. Robolectric, Turbine, Room testing, vintage engine). Only a `DataModule` marker class.
- `:core:designsystem` (Compose + M3, `TreningTheme` dark placeholder, Robolectric Compose smoke test running JUnit 4 through the vintage engine).
- `:app` (`dev.trening`, debug `dev.trening.debug`, R8 + shrinkResources in release, optional signing from `keystore.properties`, versionCode from `app.versionName`, `BuildConfig.SECURE_SCREENS`, manifest per TECH §6.5, empty `MainActivity` + `TreningApp`, `checkNoInternet`). Dependencies from TECH §3.1 (navigation, lifecycle, WorkManager, biometric, DataStore, serialization, coroutines) are declared.
- Root `build.gradle.kts`: `preCommit`, ktlint (+ Compose rules) on all modules, shared `securityLintChecks`, `jvmTarget 17`, release unit tests disabled.

**Extension points for later tickets:** add code only; build files should not need edits. `Engine.kt`, `SessionContainer` etc. do not exist yet (T009 / T016). Tests: put JUnit 5 tests in `src/test`; Compose/Robolectric tests may use JUnit 4 (`org.junit.Test`) and run through the vintage engine. Instrumented tests use `androidTest` with JUnit 4 (`MainActivityTest` is a template).

**Decisions:** D110-infra (wrapper + versions, Espresso 3.7.0), D111-build (quality gates and build details).

**Deviations from the docs/ticket:**
- `preCommit` additionally runs `:app:checkNoInternet`.
- Manifest also removes `ACCESS_NETWORK_STATE` (WorkManager adds it); WorkManager workers must not use network constraints.
- Espresso 3.7.0 added explicitly (3.6.x from Compose ui-test crashes on API 37).
- Unit tests run for `debug` only; unsigned release APK is named `app-release-unsigned.apk` without a keystore.
- Added `androidx.sqlite:sqlite-framework`, `activity-compose`, `core-ktx`, JUnit BOM, `androidx.test` artifacts to the catalog (not listed in TECH §1).

**Follow-ups:** none blocking. T016 should replace the temporary `Theme.Trening`/`MainActivity` content; the design system ticket should replace the placeholder `TreningTheme` palette. The Gradle build prints a harmless merger warning ("INTERNET tagged to remove but no other declaration present").

**How to verify (from `android/`):**
- `./gradlew assembleDebug assembleRelease`: both succeed; release prints the `WARNING: android/keystore.properties ne postoji...` line.
- `./gradlew preCommit`: green (ktlintCheck, lintDebug, test, `:engine:koverVerify`, `:app:checkNoInternet`).
- Negative check 1: removed the `INTERNET` remove marker and added a plain `INTERNET` permission to the app manifest, `./gradlew :app:checkNoInternet` failed with `Release manifest ima zabranjene dozvole (TECH 6.5): android.permission.INTERNET`; reverted.
- Negative check 2: added `androidx.annotation:annotation-jvm` to `:engine`, `./gradlew assembleDebug` failed in `:engine:checkNoAndroidDeps` ("nadjeno: androidx.annotation:annotation-jvm"); reverted.
- ktlint also verified to fail on a deliberately badly formatted file (removed).
- Emulator `Pixel_9_Pro_XL` (API 37, lock taken and released): `./gradlew installDebug` installed `dev.trening.debug`, `am start` showed `MainActivity` as the resumed activity, and `./gradlew connectedDebugAndroidTest` passed (1 test, `MainActivityTest`).
- Tests: `:engine:test` (3), `:app:testDebugUnitTest` (2), `:core:designsystem:testDebugUnitTest` (1).

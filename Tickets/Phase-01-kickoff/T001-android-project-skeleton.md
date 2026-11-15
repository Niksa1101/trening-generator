# T001 — Android project skeleton & quality gates

**Phase:** 01 — Kickoff
**Status:** in-progress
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
- [ ] From `android/`: `./gradlew assembleDebug assembleRelease` succeed; release prints a clear warning when `keystore.properties` is missing.
- [ ] `./gradlew preCommit` is green.
- [ ] `:app:checkNoInternet` passes, and fails when `INTERNET` is added (verified once, then reverted; noted in completion notes).
- [ ] Adding an `androidx` dependency to `:engine` fails the build (verified once, then reverted).
- [ ] Debug app (`dev.trening.debug`) installs and starts on emulator `Pixel_9_Pro_XL` (emulator lock, README §7).
- [ ] Version catalog lists every TECH §1 library and plugin; final versions that differ from TECH §1 are in DECISIONS.
- [ ] Each module's build file declares its TECH §3.1 dependencies; the wrapper jar is committed; `.gitignore` has the TECH §2.3 lines.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-15, branch ticket/T001-android-project-skeleton

_(filled in by the agent when done)_

# T096 — Safety plan recompute performance

**Phase:** 12 — Cycle closure & release
**Status:** ready-for-agent
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T088
**Covers:** PRD §7, F17, TECH §10.7

## What to build

Reduce the time from confirming an elbow limitation in “Prijavi problem” to committing the new plan. Preserve the immediate local stop, all safety constraints, and the current audit and retry behavior. Measure the input load, engine work and transaction separately to find the bottleneck.

## Acceptance criteria

- [ ] On `Pixel_9_Pro_XL`, the `ReleaseFlowInstrumentedTest` scenario commits the new plan in under one second.
- [ ] Repeated measurements record the device, scenario and timings for the full operation.
- [ ] `ReportProblemRepositoryTest` and release end-to-end coverage pass.
- [ ] Definition of done (README §4).

## Completion notes

T088 measured 1,785 ms and 1,950 ms in full emulator runs and 2,617 ms in the focused end-to-end run. The measurement includes the local report and the confirmed plan revision.

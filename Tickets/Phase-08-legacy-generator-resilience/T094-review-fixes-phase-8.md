# T094 — Review fixes for phase 8 (T068–T071)

**Phase:** 08 — Legacy generator & resilience
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T068, T069, T070, T071
**Covers:** phase 8 review, PRD F12.5 and AT34, TECH §7.4–7.5, D205–D206

## What to build

### A. Handle the save notification once

On creation, handle the save action only on a fresh launch. Ignore launches from Recents and continue handling new intents from notification taps.

### B. Consume document requests before opening the picker

Use a `Picking` state on Danas while waiting for the picker result. Consume the Backup settings screen's document request before launch.

### C. Keep weekly maintenance and stale-backup notifications scheduled

Keep the unique weekly job with WorkManager's `KEEP` policy. The automatic-backup setting controls automatic export. Record this decision in D206 and TECH.

### D. Reference the check-in decision

Reference D205 in `CheckInRepository` KDoc.

### E. Release each persisted SAF permission independently

Release the read and write flags held for each URI. Continue after a `SecurityException` and log only the step code.

## Context for the agent

- Implement on `ticket/T094-review-fixes-phase-8`.
- Reuse the existing backup job policy and picker result handlers.

## Acceptance criteria

- [ ] Recreating MainActivity or launching from Recents does not replay the save notification action. A new notification intent still works.
- [ ] Danas transitions from `Choosing` to `Picking` before launch. A second save is ignored while busy. Choosing a document exports it and cancelling returns to `Idle`.
- [ ] Backup settings clears the pending document request when the picker launches.
- [ ] The weekly job stays scheduled when automatic export is off. With no successful backup in 15 days, the weekly job notifies without exporting.
- [ ] Check-in KDoc references D205. A failed SAF release leaves the remaining permissions eligible for release with their own flags.
- [ ] Run the targeted Android app and check-in repository tests and `./gradlew preCommit`.
- [ ] If the emulator is available, rotate `Pixel_9_Pro_XL` with the Danas picker open and verify that one picker produces one file.
- [ ] Definition of done (README §4).

## Completion notes

Claimed 2026-11-24, branch ticket/T094-review-fixes-phase-8

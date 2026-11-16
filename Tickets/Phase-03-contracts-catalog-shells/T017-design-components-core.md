# T017 — Design system components I: core

**Phase:** 03 — Contracts, catalog & shells
**Status:** in-progress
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
- [ ] Compose tests per component: semantics (role, `contentDescription` for icons), minimum touch size 48dp (56dp for `lg`), and enabled/disabled states.
- [ ] Every component renders without clipping at `fontScale` 2.0.
- [ ] Every variant appears in the T007 gallery.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-16, branch ticket/T017-design-components-core

_(filled in by the agent when done)_

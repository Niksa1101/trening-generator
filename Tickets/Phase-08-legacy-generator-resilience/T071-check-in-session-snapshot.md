# T071 — Check-in & session snapshot

**Phase:** 08 — Legacy generator & resilience
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T047, T054, T060
**Covers:** PRD F16.1, F16.2, F13.3 (Hashimoto context), F22.1; DB §5.2; TECH §5.5 (`CheckIn`); D78; AT09, AT23 (offline)

## What to build
**`CheckIn` bottom sheet**, about 15–30 seconds:
- sleep hours (entered by hand) and sleep quality 1–5;
- energy, fatigue and stress 1–5;
- pain per region 0–10;
- new or unusual symptoms yes/no. "Yes" leads to the safety questions and the hard-stop path (link to `PrijaviProblem`, T079).

Morning heart rate is optional, hidden under "Više". The extended questionnaire appears only when there's a problem signal (Hashimoto context guidance shown when relevant).

**`SubmitCheckInUseCase`** (DB §5.2):
1. Upsert `readiness_log` and the `pre_treninga` `pain_log`.
2. Run `evaluateReadiness` (T047).
3. Upsert the session. If it isn't started, replace its snapshot, write `plan_adjustment` rows, and set the status to `ready` or `adjusted`. Write the audit entry.

**Danas** shows the adjustment and its reason before the start. The user can reduce further or skip, but never go above the cap. "Počni trening" without a check-in keeps the `missing` path from T054, with no load increase.

## Acceptance criteria
- [ ] AT09: one bad night with everything else good → no cycle change; at most a small, explained correction.
- [ ] A duplicate submit is idempotent; resubmitting before the start replaces the snapshot; after the start it can't change it.
- [ ] The change and its reason text are visible before the start; extra reduction works; nothing can exceed the cap.
- [ ] HR is hidden behind "Više"; the extended questionnaire only appears on a signal.
- [ ] Works offline (no network code at all) at `fontScale` 2.0; one tap per scale answer.
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T071-check-in-session-snapshot

# T003 — Align Sistem with PRD

**Phase:** 01 — Kickoff
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** None — can start immediately
**Covers:** D83 ("Otvoreno"), PRD §4 (D1, D11, D12, D13), §23 notes

## What to build
The Sistem document (`Sistem treninga - high reps kalistenika.md`) no longer contradicts the PRD on the points D83 left open. Agents reading Sistem get the same rules as the PRD.

## Context for the agent
- Docs only, in Serbian, in the style of the document.
- Points to fix (PRD wins, §4/§23):
  - Sistem 10: "max → Letnji" becomes Zimski (D1, as Sistem 14 already says).
  - Sistem 13.2 / 14: tolerated volume is a **reference dose**, not a lower bound; the cap always wins and the dose may be 0 (D11).
  - Sistem 13.3: the elbow pull test records `observed` + RIR; `estimated = observed + RIR`; training max is conservative (no "+2") (D12).
  - Penalty sets in elbow mode: forbidden in every L phase, lowered to flat 70% Zs (D13).
  - Any wording that presents the designed Zimski "Intenzitet" phase as current: MAXXING from data is the only Zimski version (D83, PRD §3.2).
- Mark each change with a short reference, e.g. "(PRD D11)".
- Don't change numbers, percentages or recipes that golden tests use (Sistem 1.1, 1.3, 7, 10 example numbers, 11).

## Acceptance criteria
- [ ] Each point above is updated; the diff touches only those passages.
- [ ] No golden-relevant number or recipe changed (checked by reading the diff; noted in completion notes).
- [ ] A new DECISIONS entry (`D??`) says the D83 open item is closed by this ticket and lists the changed sections.
- [ ] Definition of done (README §4); this doc-only ticket needs no Gradle run.

## Completion notes
Claimed 2026-11-15, branch ticket/T003-align-sistem-with-prd

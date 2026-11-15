# T003 — Align Sistem with PRD

**Phase:** 01 — Kickoff
**Status:** done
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
- [x] Each point above is updated; the diff touches only those passages.
- [x] No golden-relevant number or recipe changed (checked by reading the diff; noted in completion notes).
- [x] A new DECISIONS entry (`D108`) says the D83 open item is closed by this ticket and lists the changed sections.
- [x] Definition of done (README §4); this doc-only ticket needs no Gradle run.

## Completion notes
Claimed 2026-11-15, branch ticket/T003-align-sistem-with-prd

Sistem je usklađen sa PRD-om na mestima koja je ticket naveo: 10 (cilj max → Zimski, D1), 13.2 i 14 (tolerisano = referentna doza, plafon pobeđuje, doza sme biti 0, D11), 13.3 (`observed` + RIR, `estimated = observed + RIR`, training max konzervativan, bez "+2", D12), 13.2 L4 i 13.5 (penalty serije zabranjene u svim L fazama, ravne 70% Zs, D13). Svaka izmena nosi oznaku "(PRD Dxx)".

- **Decisions added:** D108 (docs: Sistem usklađen sa PRD-om, zatvara otvoreno iz D83).
- **Verified by reading the diff** (`git diff`: 9 linija izmenjeno, 1 fajl): nijedan golden-relevantan broj ni recept nije promenjen (Sistem 1.1, 1.3, 7, brojevi u primerima u 10, 11). Formula `max(2, round(serije × V))` u 13.3 ostaje kao legacy pravilo, dodata je samo napomena.
- **Deviations:** U Sistemu nije bilo teksta koji dizajniranu Zimsku fazu Intenzitet prikazuje kao aktuelnu (7.3, 8 i 11 već opisuju samo MAXXING). Zato je dodata samo jedna pojašnjavajuća rečenica u napomeni u poglavlju 8. Ticket nije tražio da se menja "kreni od L1" u 13.2 (PRD D5 kaže L0/P0 bez pouzdane prethodne faze); ostavljeno nepromenjeno.
- **Follow-ups:** Sistem 13.2 "kreni od L1" naspram PRD D5 i dalje nije eksplicitno označen; novi tiket ako treba.
- **How to verify:** `git diff dc93093..HEAD -- "Sistem treninga - high reps kalistenika.md"`; doc-only, bez Gradle-a.

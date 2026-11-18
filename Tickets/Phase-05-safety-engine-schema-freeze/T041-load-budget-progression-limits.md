# T041 — Load budget & progression limits

**Phase:** 05 — Safety engine & schema freeze
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T009, T026
**Covers:** PRD F15.2, F7.4, F14.4, F8.5, F9; TECH §4.5 step 8 (budget); D11, D97

## What to build
`week/Budget.kt`.

**Daily and weekly budgets**, each counted separately:
- sets and reps per exercise and per family (pull / push / legs);
- weight and variant;
- isometric duration, kept separate and never converted into reps;
- work and rest time;
- intense sets;
- RIR;
- optional session RPE × minutes;
- a muscle budget estimate from the T026 muscle tags (direct and indirect hard sets).

**What counts:** active rest, complexes, HIIT, extra sets, penalty (when allowed), and rehab that loads the same structures (only if a dose was entered, F9).

**Limits:**
- In elbow mode, weekly growth is at most +15% per exercise. It is a cap, not a target (D11).
- Family and density are also limited by what was actually tolerated.
- Only one main dimension progresses per step (reps, sets, load/variant or density).
- No make-up after a missed week.
- Without a valid base, start conservatively, with no division by zero.

**Reason codes:** `budget_cap`, `weekly_growth_cap`, `progression_one_dimension`.

## Context for the agent
- Budget history isn't stored in the DB (D97); this is pure computation inside the pipeline.
- Maintenance doses (F14.4) are not added when they would exceed the budget.

## Acceptance criteria
- [x] One test per rule: the +15% cap, one dimension per step, no make-up, conservative start without a base.
- [x] Every substitution, accessory, HIIT and active-rest block is counted.
- [x] Isometrics and added weight are never converted into reps (test).
- [x] Deterministic; Kover ≥ 90%.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-18, branch ticket/T041-load-budget-progression-limits

- Implementirano `:engine` `week/Budget.kt`: `countBudget` po danu i nedelji, po vezbi i obrascu, sa odvojenim serijama, ponavljanjima, izometrijom, radom, pauzom, intenzivnim serijama, RIR, tegovima, varijantama i opcionim session RPE × minutima. Procena direktnih/indirektnih zahtevnih serija koristi T026 misicne tagove; EMOM/HIIT serija nosi pola hard-set procene. Broje se svi blokovi sa upisanom dozom, ukljucujuci zamene, dodatke, active rest, kompleks, HIIT, penalty i rehab; prazni tekstualni placeholderi nemaju izmisljenu dozu.
- `limitBudget` za T074/T047 koristi prethodnu stvarno tolerisanu nedelju kao ulaz, daje dnevni i nedeljni porodicni plafon, najvise +15% po vezbi u lakat rezimu, konzervativan pocetak bez baze i bez nadoknade posle propustene nedelje. Jednovremeni rast serija/ponavljanja/tereta/varijante/gustine se svodi na jednu dimenziju; pauza se ne skracuje ispod tolerisane. Maintenance nije dodat ako prekoracuje budzet. Izmene imaju `Modification` sa odgovarajucim reason kodom. T039 finalni validator ostaje poslednji korak.
- Odluka `D??-engine` (broj dodeliti posle rebase-a). Odstupanje: vreme rada iz samih ponavljanja nije poznato pa se ne izmisljaju sekunde; koristi se uneto trajanje ili `workSec` metapodatak. Bez uporedive baze pocetna granica je pet ponavljanja ili 30 sekundi po vezbi i nema progresije tereta/varijante. Dnevni porodicni plafon poredi isti redni dan prethodne nedelje. Budzet je prolazni izracun, ne nova DB tabela (D97).
- Provera iz `android/`: `./gradlew :engine:test --tests dev.trening.engine.week.BudgetTest`, `./gradlew :engine:koverXmlReport`, `./gradlew :engine:ktlintCheck`, `./gradlew preCommit`. `BudgetTest` ima 10 testova, a Kover za `Budget.kt` 176/185 linija = 95,1% pre dodatnog testa gustine. Koordinator ponavlja `preCommit` posle rebase-a.

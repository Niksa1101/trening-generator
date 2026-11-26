# T085 — Accessories & specialization in the app

**Phase:** 11 — Test week, training max, reminders, accessories
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T049, T050, T054, T081
**Covers:** PRD F5.1 (accessories), F20.1–F20.4, F11 (mišićne grupe); DB §3.9; AT15–AT18 (app)

## What to build
**`MišićneGrupe` settings:** targets and their priority (maintain / develop / high). Deactivating a target keeps its history. A change creates a revision proposal.

**In Trening**, accessory items record:
- kg per dumbbell, from the available weights (stored in grams);
- support height in cm;
- variant;
- reps and RIR per set.

**Accessory calibration:** a flow to find the starting weight or height, without a 1RM (F20.3).

**Proposals and display:**
- `accessory_progress` proposals (double progression) appear through "Potvrdi promenu";
- an omitted accessory shows its reason ("nema opreme", "nema budžeta");
- Plan and Napredak show accessory trends.

## Acceptance criteria
- [x] AT17 in the app: two sessions at the top of the range at the target RIR → a proposal for the smallest step, and confirming it updates future items.
- [x] AT18: the omission reason is visible on the day.
- [x] Weight is saved in grams and shown in kg; only available weights can be selected.
- [x] A specialization priority change → revision proposal; history is kept.
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-25, branch ticket/T085-accessories-specialization-ui

- Mišićne grupe čuvaju istoriju prioriteta i iz važećih dana grade predlog revizije. Postojeći otvoreni predlozi imaju prvenstvo.
- Trening koristi submaksimalnu probu uz izabranu dostupnu opremu, stvarna ponavljanja, RIR i kontrolu pokreta. Upis u gramima ili centimetrima proverava opremu u istoj transakciji kao seriju. Varijanta se čuva u snapshot-u stavke.
- Danas proverava prethodne izloženosti posle bezbednosne revizije. T059 potvrđuje i budući plan i preskripciju u istoj transakciji. Plan prikazuje razloge izostavljanja i zabeležene trendove, a Napredak koristi isti obračun trendova.
- Odluka D220-accessory opisuje izvore dokaza, granice i vezu predloga sa planom. Room šema v1 ostaje ista.
- Prošle su ciljane Android JVM provere `AccessoryRepositoryTest`, `AccessorySetSheetTest`, `PodesavanjaHubTest`, `AppNavigationTest` i `AccessoryProgressionTest`, kao i ktlint izmenjenih modula.
- Integrated preCommit passed on 2026-11-26 with the existing local changes. Five instrumentation checks passed on Pixel_9_Pro_XL.

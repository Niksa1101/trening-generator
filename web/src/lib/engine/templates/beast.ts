// Beast ("Između leta i zime"), nedelje 2–8 (Sistem 7.2; PRD F3.4, F8.2).
// Beast nema N test: neutralni i široki neutralni zgib se računaju od Z (Sistem 3),
// osim gde Sistem 7.2/11 kaže Zs. Burpi bez BUR testa: fiksno 5 (blocks.ts, PRD F2.5).
// `day` = dan u nedelji (D8 → 1, D12 → 5); prioriteti upper dana po PRD F3.4.

import type {
  BlockSpec,
  ItemSpec,
  Pct,
  TemplateDay,
  TemplateWeek,
} from "../types"
import { absPlaceholder, MIN_REST, sec, upTo } from "./common"
import { templateDay, withoutAZ } from "./helpers"

/**
 * ABS posle upper slota 1 i 2 (PRD F8.2). Nivo iz podataka ("Video ABS n" ≈ nedelja − 1,
 * najviše 6), kao Letnji; konačan nivo bira biblioteka (F8.3).
 */
const abs = (week: number): BlockSpec =>
  absPlaceholder(Math.min(6, week - 1), {
    template: "beast",
    templateWeek: week,
  })

const WAVE_PCTS: Pct[] = [0.2, 0.3, 0.4, 0.5, 0.6]
const EMOM_SEC = 60
/** Skok iskorak "ukupno" (obe noge zajedno), ne po nozi (Sistem 7.2). */
const UKUPNO = { perLeg: false, note: "ukupno" } as const

// ---------------------------------------------------------------------------
// Nedelje 2–3 (5 dana: D8, D9, D10, D12, D13; D11 i D14 odmor)
// ---------------------------------------------------------------------------

function weeks2to3(w: 0 | 1): TemplateDay[] {
  const wk = 2 + w
  const d8: BlockSpec[] = [
    {
      kind: "lestvica",
      target: { toFailure: true },
      items: [{ exercise: "apsolutni_zgib" }],
      rest: upTo(150),
    },
    {
      kind: "lestvica",
      target: { volumeX: [3.5, 4][w] },
      items: [{ exercise: "zgib" }],
      rest: upTo(90),
    },
    {
      kind: "lestvica",
      target: { volumeX: [3.5, 4][w] },
      step: 2,
      items: [{ exercise: "propadanje" }],
      rest: upTo(90),
    },
    {
      kind: "ravne",
      sets: 5,
      item: { exercise: "australijski_zgib", pct: 0.3 },
      rest: sec(90),
    },
    {
      kind: "ravne",
      sets: 5,
      item: { exercise: "incline_sklek", pct: 0.3 },
      rest: sec(60),
    },
    abs(wk),
  ]
  const d9: BlockSpec[] = [
    {
      kind: "kruzni",
      rounds: [4, 5][w],
      items: [
        { exercise: "bugarski_cucanj", pct: 0.35 },
        { exercise: "glute_lever", pct: 0.3 },
        { exercise: "cucanj", pct: 0.4 },
        { exercise: "zakorak", pct: 0.3 },
        { exercise: "wall_sit", durationSec: 45 },
      ],
      rest: MIN_REST,
    },
  ]
  const d10: BlockSpec[] = [
    {
      kind: "ravne",
      sets: 3,
      item: { exercise: "zgib", pct: [0.7, 0.75][w] },
      rest: sec(300),
    },
    {
      kind: "ravne",
      sets: 4,
      item: { exercise: "sklek", pct: [0.7, 0.75][w] },
      rest: sec(300),
    },
    {
      kind: "ravne",
      sets: 4,
      item: { exercise: "neutralni_zgib", base: "Z", pct: [0.6, 0.65][w] },
      rest: sec(300),
    },
    {
      kind: "ravne",
      sets: 4,
      item: { exercise: "incline_sklek", pct: [0.75, 0.8][w] },
      rest: sec(300),
    },
    abs(wk),
  ]
  const d12: BlockSpec[] = [
    {
      kind: "ravne",
      sets: [3, 4][w],
      item: { exercise: "apsolutni_zgib", max: true },
      rest: sec(240),
    },
    {
      kind: "ravne",
      sets: 8,
      item: { exercise: "sklek", pct: 0.4 },
      rest: sec(90),
    },
    {
      kind: "superset",
      sets: [8, 10][w],
      items: [
        { exercise: "zgib", pct: 0.3 },
        { exercise: "australijski_zgib", pct: 0.3 },
      ],
      rest: sec(180),
    },
    {
      kind: "superset",
      sets: 6,
      items: [
        { exercise: "incline_sklek", pct: [0.3, 0.4][w] },
        { exercise: "bench_dips", pct: [0.3, 0.4][w] },
      ],
      rest: sec([180, 240][w]),
    },
  ]
  const d13: BlockSpec[] = [
    {
      kind: "superset",
      sets: [8, 10][w],
      items: [
        { exercise: "skok_iskorak", pct: 0.5, ...UKUPNO },
        { exercise: "skok_cucanj", pct: 0.5 },
      ],
      rest: sec(60, 90),
    },
    {
      kind: "superset",
      sets: [5, 6][w],
      items: [
        { exercise: "hamstring_lever", pct: 0.4 },
        { exercise: "zakorak", pct: 0.4 },
      ],
      rest: sec(60),
    },
  ]
  return [
    templateDay("upper", 1, 1, "AZ lestvica + lestvice", d8),
    templateDay("noge", 1, 2, "Noge: kružni", d9),
    templateDay("upper", 2, 3, "Teški dan 70–75%", d10),
    templateDay("upper", 3, 5, "AZ MAX + volumen", d12),
    templateDay("noge", 2, 6, "Noge: plyo", d13),
  ]
}

// ---------------------------------------------------------------------------
// Nedelje 4–6 (6 dana)
// ---------------------------------------------------------------------------

function weeks4to6(w: 0 | 1 | 2): TemplateDay[] {
  const wk = 4 + w
  const d1: BlockSpec[] = [
    {
      kind: "talas",
      groups: [
        [5, 4, 3, 2, 1],
        [4, 4, 3, 2, 2],
        [3, 3, 3, 3, 3],
      ][w],
      pcts: WAVE_PCTS,
      items: [
        { exercise: "apsolutni_zgib", fixedReps: 1 },
        { exercise: "propadanje_na_sipci" },
      ],
      rest: { perRepSec: 5 },
    },
    {
      kind: "superset",
      sets: 5,
      items: [
        { exercise: "siroki_neutralni_zgib", base: "Z", pct: 0.5 },
        { exercise: "sklek", pct: 0.5 },
      ],
      rest: sec(180),
    },
    {
      kind: "superset",
      sets: [5, 7, 8][w],
      items: [
        { exercise: "neutralni_zgib", base: "Z", pct: 0.35 },
        { exercise: "bench_dips", pct: 0.35 },
      ],
      rest: sec(120),
    },
    abs(wk),
  ]
  const d2: BlockSpec[] = [
    {
      kind: "kruzni",
      rounds: [5, 5, 6][w],
      items: [
        { exercise: "bugarski_cucanj", pct: 0.45 },
        { exercise: "glute_lever", pct: 0.35 },
        { exercise: "skok_cucanj", pct: 0.4 },
        { exercise: "zakorak", pct: 0.35 },
        { exercise: "wall_sit", durationSec: 60 },
      ],
      rest: MIN_REST,
    },
  ]
  const d3: BlockSpec[] = [
    {
      kind: "ravne",
      sets: 4,
      item: { exercise: "zgib", pct: [0.75, 0.7, 0.75][w] },
      rest: sec(300),
    },
    {
      kind: "ravne",
      sets: [4, 4, 5][w],
      item: { exercise: "propadanje", base: "Ps", pct: 0.7 },
      rest: sec(300),
    },
    {
      kind: "ravne",
      sets: [5, 5, 6][w],
      item: {
        exercise: "neutralni_zgib",
        base: "Z",
        pct: [0.65, 0.6, 0.65][w],
      },
      rest: sec(300),
    },
    {
      kind: "ravne",
      sets: 5,
      item: { exercise: "sklek", pct: 0.7 },
      rest: sec(300),
    },
    abs(wk),
  ]
  const rounds = [8, 9, 10][w]
  const emom = (items: ItemSpec[]): BlockSpec => ({
    kind: "emom",
    intervalSec: EMOM_SEC,
    rounds,
    items,
  })
  const d4: BlockSpec[] = [
    emom([
      { exercise: "zgib", pct: 0.25 },
      { exercise: "burpi_sa_sklekom", pct: 0.2 },
    ]),
    emom([
      { exercise: "propadanje", pct: 0.25 },
      { exercise: "burpi", pct: 0.25 },
    ]),
    emom([
      { exercise: "neutralni_zgib", base: "Z", pct: 0.25 },
      { exercise: "burpi_sa_sklekom", pct: 0.2 },
    ]),
    emom([
      { exercise: "incline_sklek", pct: 0.25 },
      { exercise: "polu_burpi", pct: 0.25 },
    ]),
  ]
  const d5: BlockSpec[] = [
    {
      kind: "kompleks",
      sets: [8, 9, 10][w],
      items: [
        { exercise: "skok_iskorak", pct: 0.35, ...UKUPNO },
        { exercise: "skok_cucanj", pct: 0.45 },
        { exercise: "cucanj", pct: 0.3 },
      ],
      rest: sec(60, 120),
    },
    {
      kind: "kompleks",
      sets: [5, 6, 7][w],
      items: [
        { exercise: "hamstring_lever", pct: 0.35 },
        { exercise: "zakorak", pct: 0.4 },
        { exercise: "glute_bridge", pct: 0.45 },
      ],
      rest: sec(60),
    },
  ]
  const d6: BlockSpec[] = [
    {
      kind: "superset",
      sets: [6, 6, 7][w],
      items: [
        { exercise: "apsolutni_zgib", pct: 0.4 },
        { exercise: "propadanje", pct: 0.4 },
      ],
      rest: sec(150, 180),
    },
    {
      // N 14 = 30% Zs (Sistem 11, D27); široki N od Z.
      kind: "kompleks",
      sets: [6, 7, 7][w],
      items: [
        { exercise: "neutralni_zgib", base: "Zs", pct: 0.3 },
        { exercise: "siroki_neutralni_zgib", base: "Z", pct: 0.3 },
        { exercise: "australijski_zgib", pct: 0.3 },
      ],
      rest: sec(120, 180),
    },
    {
      kind: "kompleks",
      sets: 6,
      items: [
        { exercise: "sklek", pct: 0.3 },
        { exercise: "incline_sklek", pct: 0.25 },
        { exercise: "bench_dips", pct: 0.35 },
      ],
      rest: sec(120, 180),
    },
  ]
  return [
    templateDay("upper", 1, 1, "Talas AZ + propadanje na šipci", d1),
    templateDay("noge", 1, 2, "Noge: kružni", d2),
    templateDay("upper", 2, 3, "Teški dan 70–75%", d3),
    templateDay("upper", 3, 4, "EMOM + burpi", d4),
    templateDay("noge", 2, 5, "Noge: plyo kompleksi", d5),
    templateDay("upper", 4, 6, "Kompleksi 3 vežbe", d6),
  ]
}

// ---------------------------------------------------------------------------
// Nedelje 7–8 (6 dana)
// ---------------------------------------------------------------------------

function weeks7to8(w: 0 | 1): TemplateDay[] {
  const wk = 7 + w
  const d1: BlockSpec[] = [
    {
      kind: "talas",
      groups: [
        [5, 4, 3, 2, 1],
        [3, 3, 3, 3, 3],
      ][w],
      pcts: WAVE_PCTS,
      items: [
        { exercise: "apsolutni_zgib", fixedReps: 1 },
        { exercise: "propadanje_na_sipci" },
        { exercise: "zgib" },
      ],
      // Do 90/120/180/210/240s: 5s po pon. propadanja + 30/30/60/60/60s za zgib.
      rest: { perRepSec: 5, extraSec: [30, 30, 60, 60, 60] },
    },
    {
      // Sklek 2, 4, 6… do 40% S; široki N = pola (17/34 → 18/36).
      kind: "lestvica",
      target: { pct: 0.4, base: "S", plus: w },
      step: 2,
      items: [
        { exercise: "siroki_neutralni_zgib", base: "Z", schemeFactor: 0.5 },
        { exercise: "sklek" },
      ],
      rest: upTo(90),
    },
    abs(wk),
  ]
  const d2: BlockSpec[] = [
    {
      kind: "kruzni",
      rounds: [5, 6][w],
      items: [
        { exercise: "bugarski_cucanj", pct: 0.45 },
        { exercise: "skok_cucanj", pct: 0.35 },
        { exercise: "hamstring_lever", pct: 0.4 },
        { exercise: "zakorak", pct: 0.4 },
        { exercise: "glute_lever", pct: 0.4 },
        { exercise: "wall_sit", durationSec: 90 },
      ],
      rest: MIN_REST,
    },
  ]
  const d3: BlockSpec[] = [
    {
      kind: "superset",
      sets: [4, 5][w],
      items: [
        { exercise: "zgib", pct: 0.75 },
        { exercise: "propadanje", base: "Ps", pct: 0.7 },
      ],
      rest: sec(300),
    },
    {
      kind: "superset",
      sets: [5, 6][w],
      items: [
        { exercise: "neutralni_zgib", base: "Z", pct: 0.65 },
        { exercise: "sklek", pct: 0.7 },
      ],
      rest: sec(300),
    },
    abs(wk),
  ]
  // Lestvice sa burpijem: isti broj burpija; ned. 8 vrhovi +1 (Sistem 11, D53).
  const d4: BlockSpec[] = [
    {
      kind: "lestvica",
      target: { pct: 0.35, base: "Z", plus: w },
      items: [{ exercise: "zgib" }, { exercise: "burpi_sa_sklekom" }],
      rest: MIN_REST,
    },
    {
      kind: "lestvica",
      target: { pct: 0.35, base: "P", plus: w },
      items: [{ exercise: "propadanje" }, { exercise: "burpi" }],
      rest: MIN_REST,
    },
    {
      kind: "piramida_silazna",
      peak: { pct: 0.35, base: "Z", plus: w },
      items: [
        { exercise: "neutralni_zgib", base: "Z" },
        { exercise: "burpi_sa_sklekom" },
      ],
      rest: MIN_REST,
    },
    {
      kind: "piramida_silazna",
      peak: { pct: 0.25, base: "S", plus: w },
      items: [{ exercise: "incline_sklek" }, { exercise: "polu_burpi" }],
      rest: MIN_REST,
    },
  ]
  const d5: BlockSpec[] = [
    {
      kind: "kompleks",
      sets: [8, 10][w],
      items: [
        { exercise: "skok_iskorak", pct: 0.4, ...UKUPNO },
        { exercise: "skok_cucanj", pct: 0.5 },
        { exercise: "cucanj", pct: 0.35 },
        { exercise: "wall_sit", durationSec: 45 },
      ],
      rest: sec(60, 120),
    },
    {
      kind: "kompleks",
      sets: [6, 7][w],
      items: [
        { exercise: "hamstring_lever", pct: 0.4 },
        { exercise: "zakorak", pct: 0.5 },
        { exercise: "glute_lever", pct: 0.35 },
        { exercise: "glute_bridge", pct: 0.4 },
      ],
      rest: sec(60),
    },
  ]
  const d6: BlockSpec[] = [
    {
      // P 34 = 45% Ps, Z 14 = 30% Zs (Sistem 11, D48).
      kind: "kompleks",
      sets: 6,
      items: [
        { exercise: "apsolutni_zgib", pct: 0.4 },
        { exercise: "propadanje", base: "Ps", pct: 0.45 },
        { exercise: "zgib", base: "Zs", pct: 0.3 },
      ],
      rest: sec(180, 240),
      meta: { restNote: "180–240+s" },
    },
    {
      kind: "kompleks",
      sets: 6,
      items: [
        { exercise: "neutralni_zgib", base: "Zs", pct: 0.35 },
        { exercise: "siroki_neutralni_zgib", base: "Z", pct: 0.35 },
        { exercise: "australijski_zgib", pct: 0.35 },
      ],
      rest: sec(150, 180),
    },
    {
      kind: "kompleks",
      sets: 6,
      items: [
        { exercise: "sklek", pct: 0.35 },
        { exercise: "incline_sklek", pct: 0.3 },
        { exercise: "bench_dips", pct: 0.4 },
      ],
      rest: sec(150, 180),
    },
  ]
  return [
    templateDay("upper", 1, 1, "Talas AZ + propadanje + zgib, lestvica", d1),
    templateDay("noge", 1, 2, "Noge: kružni", d2),
    templateDay("upper", 2, 3, "Teški superseti", d3),
    templateDay("upper", 3, 4, "Lestvice sa burpijem", d4),
    templateDay("noge", 2, 5, "Noge: kompleksi", d5),
    templateDay("upper", 4, 6, "Kompleksi 3 vežbe", d6),
  ]
}

function week(index: number, phase: string, days: TemplateDay[]): TemplateWeek {
  return { index, phase, rounding: "ceil", days }
}

/** Beast nedelje 2–8 (`index` = nedelja ciklusa po Sistemu, test nedelja je 1). */
export const BEAST_WEEKS: readonly TemplateWeek[] = Object.freeze([
  week(2, "lestvice", weeks2to3(0)),
  week(3, "lestvice", weeks2to3(1)),
  week(4, "talas", weeks4to6(0)),
  week(5, "talas", weeks4to6(1)),
  week(6, "talas", weeks4to6(2)),
  week(7, "vrh", weeks7to8(0)),
  week(8, "vrh", weeks7to8(1)),
])

/** Beast bez apsolutnog zgiba (PRD F2.5: AZ < 5, prazno ili lakat režim). */
export const BEAST_WEEKS_BEZ_AZ: readonly TemplateWeek[] = Object.freeze(
  withoutAZ(BEAST_WEEKS)
)

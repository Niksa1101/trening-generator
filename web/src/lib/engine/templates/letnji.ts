// Letnji ("Summer Shred"), nedelje 2–7 (Sistem 7.1; podaci D8–D48).
// Brojevi iz podataka se dobijaju sa ceil (PRD D4); poznati ±1 izuzeci su u Sistemu 11 i D19-engine.

import type {
  BlockSpec,
  ExerciseCode,
  ItemSpec,
  Pct,
  RestSpec,
  TemplateDay,
  TemplateWeek,
} from "../types"
import {
  absPlaceholder,
  at,
  hiitPlaceholder,
  MIN_REST,
  sec,
  upTo,
} from "./common"

const T = "letnji" as const

// ---------------------------------------------------------------------------
// Pomoćne
// ---------------------------------------------------------------------------

const straight = (sets: number, item: ItemSpec, rest: RestSpec): BlockSpec => ({
  kind: "ravne",
  sets,
  item,
  rest,
})

const pair = (sets: number, items: ItemSpec[], rest: RestSpec): BlockSpec => ({
  kind: items.length > 2 ? "kompleks" : "superset",
  sets,
  items,
  rest,
})

const emom = (
  intervalSec: number,
  rounds: number,
  items: ItemSpec[]
): BlockSpec => ({ kind: "emom", intervalSec, rounds, items })

/** ABS posle upper dana: "Video ABS n" = nedelja − 1 (ABS 1…6). */
const abs = (week: number) =>
  absPlaceholder(week - 1, { template: T, templateWeek: week })

/** HIIT posle dana nogu: 1, 1, 2, 2, 3, 3. */
const hiit = (week: number) =>
  hiitPlaceholder(Math.ceil((week - 1) / 2), {
    template: T,
    templateWeek: week,
  })

const AZ: ExerciseCode = "apsolutni_zgib"

// ---------------------------------------------------------------------------
// D1: teški dan (AZ + P + Z), od ned. 4 i puna piramida chin-up + sklek
// ---------------------------------------------------------------------------

/** AZ procenti po seriji (Sistem 4A): 70/60/50/50 → 80/70/60/50 → 90/80/70/60. */
const azSets = (pcts: Pct[], rest: RestSpec): BlockSpec => ({
  kind: "top_backoff",
  label: "Apsolutni zgib",
  top: at(AZ, pcts[0]),
  backoff: pcts.slice(1),
  rest,
})

/** Puna piramida chin-up + sklek, vrh 40% N (+1 nedeljno od ned. 5, ned. 7 kao ned. 6). */
const chinPushPyramid = (plus: number): BlockSpec => ({
  kind: "piramida_puna",
  peak: { pct: 0.4, base: "N", ...(plus ? { plus } : {}) },
  items: [{ exercise: "chin_up" }, { exercise: "sklek" }],
  rest: MIN_REST,
})

/** Kompleks AZ 1 + propadanje na šipci + zgib (ned. 6–7), 5 serija, 90–120s. */
const azDipsPull = (dipsPct: Pct, pullBase: "Z" | "Zs"): BlockSpec => ({
  kind: "kompleks",
  sets: 5,
  items: [
    { exercise: AZ, fixedReps: 1 },
    // Ned. 6: "~17% P" (D19-engine: 0.16 → 10 kod P 60), ned. 7: 20% P.
    at("propadanje_na_sipci", dipsPct),
    // "Z 10%": D36 5 = 10% Z, D43 6 = 10% Zs (Sistem 11; D19-engine).
    at("zgib", 0.1, pullBase),
  ],
  rest: sec(90, 120),
})

function heavyDay(week: number): BlockSpec[] {
  switch (week) {
    case 2:
      return [
        straight(2, { exercise: AZ, max: true }, sec(150)),
        straight(5, at("propadanje", 0.6), sec(300)),
        straight(5, at("zgib", 0.6), sec(300)),
        abs(week),
      ]
    case 3:
      return [
        straight(3, { exercise: AZ, max: true }, sec(150)),
        straight(4, at("propadanje", 0.7), sec(300)),
        straight(4, at("zgib", 0.7), sec(300)),
        abs(week),
      ]
    case 4:
    case 5:
      return [
        azSets([0.7, 0.6, 0.5, 0.5], sec(120, 150)),
        week === 4
          ? straight(5, at("propadanje", 0.7), sec(300))
          : straight(4, at("propadanje", 0.8), sec(300)),
        week === 4
          ? straight(5, at("zgib", 0.8), sec(300))
          : straight(4, at("zgib", 0.9), sec(360)),
        chinPushPyramid(week - 4),
        abs(week),
      ]
    case 6:
      return [
        azSets([0.8, 0.7, 0.6, 0.5], sec(120, 150)),
        {
          kind: "top_backoff",
          top: at("propadanje", 0.9, "Ps"),
          backoff: [0.8, 0.7, 0.65],
          rest: sec(300),
        },
        {
          kind: "top_backoff",
          top: at("zgib", 0.9, "Zs"),
          // "~70%": podaci 31 (ceil daje 32), Sistem 11.
          backoff: [0.8, 0.7, 0.65],
          rest: sec(360),
        },
        azDipsPull(0.16, "Z"),
        chinPushPyramid(2),
        abs(week),
      ]
    default:
      return [
        azSets([0.9, 0.8, 0.7, 0.6], sec(150, 180)),
        {
          kind: "top_backoff",
          top: at("propadanje", 1.05, "Ps"),
          backoff: [0.7, 0.6, 0.55],
          rest: sec(300),
        },
        {
          kind: "top_backoff",
          top: at("zgib", 1, "Zs"),
          backoff: [0.75, 0.65, 0.55],
          rest: sec(360),
        },
        azDipsPull(0.2, "Zs"),
        chinPushPyramid(2),
        abs(week),
      ]
  }
}

// ---------------------------------------------------------------------------
// D2 i D5: noge + HIIT (sve iz B)
// ---------------------------------------------------------------------------

function legsDayA(week: number): BlockSpec[] {
  const blocks: Record<number, BlockSpec[]> = {
    2: [
      straight(5, at("bugarski_cucanj", 0.4), sec(60)),
      straight(5, at("cucanj", 0.6), sec(60)),
      straight(5, at("glute_bridge", 0.5), sec(45)),
    ],
    3: [
      straight(6, at("bugarski_cucanj", 0.4), sec(60)),
      straight(5, at("cucanj", 0.7), sec(60)),
      straight(6, at("glute_bridge", 0.5), sec(45)),
    ],
    4: [
      pair(6, [at("bugarski_cucanj", 0.3), at("zakorak", 0.3)], sec(60)),
      pair(6, [at("skok_cucanj", 0.35), at("cucanj", 0.45)], sec(60)),
      pair(5, [at("hamstring_lever", 0.3), at("glute_bridge", 0.4)], sec(60)),
    ],
    5: [
      pair(7, [at("bugarski_cucanj", 0.35), at("zakorak", 0.3)], sec(60)),
      pair(6, [at("skok_cucanj", 0.4), at("cucanj", 0.45)], sec(60)),
      pair(6, [at("hamstring_lever", 0.3), at("glute_bridge", 0.4)], sec(60)),
    ],
    6: [
      pair(8, [at("bugarski_cucanj", 0.3), at("zakorak", 0.25)], sec(30)),
      pair(
        8,
        [
          at("skok_cucanj", 0.3),
          at("cucanj", 0.35),
          { exercise: "wall_sit", durationSec: 30 },
        ],
        sec(30)
      ),
      pair(
        6,
        [at("hamstring_lever_1n", 0.2), at("glute_bridge_1n", 0.25)],
        sec(30)
      ),
    ],
    7: [
      pair(10, [at("bugarski_cucanj", 0.35), at("zakorak", 0.3)], sec(30)),
      pair(
        10,
        [
          at("skok_cucanj", 0.35),
          at("cucanj", 0.35),
          { exercise: "wall_sit", durationSec: 40 },
        ],
        sec(30)
      ),
      pair(
        6,
        [at("hamstring_lever_1n", 0.25), at("glute_bridge_1n", 0.3)],
        sec(30)
      ),
    ],
  }
  return [...blocks[week], hiit(week)]
}

function legsDayB(week: number): BlockSpec[] {
  const late = (sets: number): BlockSpec[] => [
    pair(sets, [at("skok_iskorak", 0.3), at("skok_cucanj", 0.35)], sec(30)),
    pair(
      sets,
      [at("bugarski_cucanj", 0.5), at("hamstring_lever_1n", 0.25)],
      sec(45)
    ),
    pair(sets, [at("glute_lever", 0.25), at("glute_bridge", 0.3)], sec(30)),
  ]
  const blocks: Record<number, BlockSpec[]> = {
    2: [
      straight(5, at("zakorak", 0.4), sec(60)),
      straight(5, at("skok_cucanj", 0.5), sec(60)),
      straight(5, at("hamstring_lever", 0.4), sec(60)),
    ],
    3: [
      straight(6, at("zakorak", 0.4), sec(60)),
      straight(5, at("skok_cucanj", 0.6), sec(60)),
      straight(6, at("hamstring_lever", 0.4), sec(60)),
    ],
    4: [
      pair(6, [at("skok_iskorak", 0.3), at("skok_cucanj", 0.4)], sec(60)),
      pair(
        5,
        [at("bugarski_cucanj", 0.4), { exercise: "wall_sit", durationSec: 60 }],
        sec(60)
      ),
      pair(6, [at("glute_lever", 0.35), at("glute_bridge", 0.35)], sec(60)),
    ],
    5: [
      pair(6, [at("skok_iskorak", 0.35), at("skok_cucanj", 0.4)], sec(60)),
      pair(
        5,
        [at("bugarski_cucanj", 0.5), { exercise: "wall_sit", durationSec: 60 }],
        sec(60)
      ),
      pair(6, [at("glute_lever", 0.35), at("glute_bridge", 0.4)], sec(60)),
    ],
    6: late(7),
    7: late(8),
  }
  return [...blocks[week], hiit(week)]
}

// ---------------------------------------------------------------------------
// D3: superset (ned. 2–3) / kompleks 3 vežbe (ned. 4–7)
// ---------------------------------------------------------------------------

function supersetDay(week: number): BlockSpec[] {
  if (week <= 3) {
    const w2 = week === 2
    const rest = w2 ? sec(180) : sec(180, 240)
    const n = w2 ? 6 : 5
    return [
      pair(
        n,
        [at("zgib", w2 ? 0.4 : 0.5), at("propadanje", w2 ? 0.4 : 0.45)],
        rest
      ),
      pair(
        n,
        [at("neutralni_zgib", w2 ? 0.4 : 0.45), at("sklek", w2 ? 0.4 : 0.45)],
        rest
      ),
      pair(
        n,
        [at("chin_up", w2 ? 0.35 : 0.4), at("bench_dips", w2 ? 0.4 : 0.45)],
        rest
      ),
      abs(week),
    ]
  }
  // [zgib Zs, propadanje Ps, incline, neutralni, decline, sklek, chin-up, skullcrusher, bench]
  const P: Record<number, Pct[]> = {
    4: [0.4, 0.3, 0.25, 0.45, 0.25, 0.3, 0.4, 0.3, 0.3],
    5: [0.5, 0.35, 0.25, 0.5, 0.3, 0.3, 0.4, 0.3, 0.35],
    6: [0.35, 0.25, 0.2, 0.4, 0.25, 0.2, 0.3, 0.25, 0.25],
    7: [0.35, 0.25, 0.25, 0.4, 0.25, 0.2, 0.3, 0.25, 0.3],
  }
  const p = P[week]
  const sets = { 4: 7, 5: 7, 6: 9, 7: 10 }[week] ?? 7
  const rest = week <= 5 ? sec(120, 180) : sec(60, 120)
  return [
    pair(
      sets,
      [
        at("zgib", p[0], "Zs"),
        at("propadanje", p[1], "Ps"),
        at("incline_sklek", p[2]),
      ],
      rest
    ),
    pair(
      sets,
      [
        at("neutralni_zgib", p[3]),
        at("decline_sklek", p[4]),
        at("sklek", p[5]),
      ],
      rest
    ),
    pair(
      sets,
      [at("chin_up", p[6]), at("skullcrusher", p[7]), at("bench_dips", p[8])],
      rest
    ),
    abs(week),
  ]
}

// ---------------------------------------------------------------------------
// D4: silazne piramide (ned. 2–3) / pune piramide 3 vežbe (ned. 4–7); bez ABS-a
// ---------------------------------------------------------------------------

function pyramidDay(week: number): BlockSpec[] {
  if (week <= 3) {
    const plus = week - 2
    const desc = (
      items: ExerciseCode[],
      pct: Pct,
      extraPlus = 0
    ): BlockSpec => {
      const p = plus + extraPlus
      return {
        kind: "piramida_silazna",
        peak: { pct, ...(p ? { plus: p } : {}) },
        items: items.map((exercise) => ({ exercise })),
        rest: upTo(60),
      }
    }
    return [
      desc(["siroki_neutralni_zgib", "pike_sklek"], 0.4),
      desc(["neutralni_zgib", "decline_sklek"], 0.35),
      desc(["australijski_chin_up", "skullcrusher"], 0.3),
      // Vrh 14 ≈ 28% A, "aus. chin-up vrh − 1" (Sistem 11, D19-engine).
      desc(["australijski_zgib", "incline_sklek"], 0.3, -1),
    ]
  }
  // Vrh: 40% N / 40% N / 30% A, +1 nedeljno; ned. 6 = "pola koraka" (vrh 2×) za prve dve.
  const plusNA: Record<number, [number, boolean, number]> = {
    4: [0, false, 0],
    5: [1, false, 1],
    6: [1, true, 1],
    7: [2, false, 1],
  }
  const [plusN, repeat, plusA] = plusNA[week]
  const full = (
    items: ExerciseCode[],
    pct: Pct,
    plus: number,
    repeatPeak: boolean
  ): BlockSpec => ({
    kind: "piramida_puna",
    peak: {
      pct,
      ...(plus ? { plus } : {}),
      ...(repeatPeak ? { repeatPeak } : {}),
    },
    items: items.map((exercise) => ({ exercise })),
    rest: MIN_REST,
  })
  return [
    full(
      ["siroki_neutralni_zgib", "pike_sklek", "incline_sklek"],
      0.4,
      plusN,
      repeat
    ),
    full(["neutralni_zgib", "decline_sklek", "sklek"], 0.4, plusN, repeat),
    full(
      ["australijski_chin_up", "skullcrusher", "bench_dips"],
      0.3,
      plusA,
      false
    ),
  ]
}

// ---------------------------------------------------------------------------
// D6: EMOM (ned. 2–3 pojedinačno na 30s, od ned. 4 parovi; ned. 6–7 i AZ EMOM 120s)
// ---------------------------------------------------------------------------

function emomDay(week: number): BlockSpec[] {
  if (week <= 3) {
    const rounds = week === 2 ? 12 : 14
    const order: ExerciseCode[] = [
      "zgib",
      "propadanje",
      "chin_up",
      "sklek",
      "neutralni_zgib",
      "incline_sklek",
      "australijski_zgib",
      "bench_dips",
    ]
    return [...order.map((e) => emom(30, rounds, [at(e, 0.2)])), abs(week)]
  }
  const interval = { 4: 45, 5: 40, 6: 40, 7: 35 }[week] ?? 40
  const rounds = { 4: 15, 5: 15, 6: 16, 7: 14 }[week] ?? 15
  // Ned. 4: incline i bench 25%; od ned. 5: 20% (podaci 17 = klasično zaokruživanje, Sistem 11).
  const accessory: Pct = week === 4 ? 0.25 : 0.2
  const pairs: ItemSpec[][] = [
    [at("zgib", 0.2), at("propadanje", 0.2)],
    [at("chin_up", 0.2), at("sklek", 0.2)],
    [at("neutralni_zgib", 0.2), at("incline_sklek", accessory)],
    [at("australijski_zgib", 0.2), at("bench_dips", accessory)],
  ]
  const azEmom: BlockSpec[] =
    week >= 6 ? [emom(120, week === 6 ? 8 : 10, [at(AZ, 0.35)])] : []
  return [
    ...azEmom,
    ...pairs.map((items) => emom(interval, rounds, items)),
    abs(week),
  ]
}

// ---------------------------------------------------------------------------
// Nedelje
// ---------------------------------------------------------------------------

const PHASES: Record<number, string> = {
  2: "Blok 1: pojedinačne vežbe i parovi",
  3: "Blok 1: pojedinačne vežbe i parovi",
  4: "Blok 2: trojke i pune piramide",
  5: "Blok 2: trojke i pune piramide",
  6: "Blok 3: gustina + vrh",
  7: "Blok 3: gustina + vrh",
}

function week(index: number): TemplateWeek {
  const days: TemplateDay[] = [
    {
      day: 1,
      role: "upper",
      priority: 1,
      heavyGrip: true,
      title: "Teški dan",
      blocks: heavyDay(index),
    },
    {
      day: 2,
      role: "noge",
      priority: 1,
      heavyGrip: false,
      title: "Noge + HIIT",
      blocks: legsDayA(index),
    },
    {
      day: 3,
      role: "upper",
      priority: 2,
      heavyGrip: false,
      title: index <= 3 ? "Superset" : "Kompleks",
      blocks: supersetDay(index),
    },
    {
      day: 4,
      role: "upper",
      priority: 4,
      heavyGrip: false,
      title: index <= 3 ? "Silazne piramide" : "Pune piramide",
      blocks: pyramidDay(index),
    },
    {
      day: 5,
      role: "noge",
      priority: 2,
      heavyGrip: false,
      title: "Noge + HIIT",
      blocks: legsDayB(index),
    },
    {
      day: 6,
      role: "upper",
      priority: 3,
      heavyGrip: false,
      title: "EMOM",
      blocks: emomDay(index),
    },
  ]
  return { index, phase: PHASES[index], rounding: "ceil", days }
}

/** Letnji, nedelje 2–7 (Sistem 7.1). Prioritet upper dana: D1, D3, D6 / D4 (PRD F3.4). */
export const LETNJI_WEEKS: readonly TemplateWeek[] = Object.freeze(
  [2, 3, 4, 5, 6, 7].map(week)
)

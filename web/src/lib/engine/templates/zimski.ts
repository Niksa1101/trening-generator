// Zimski ("Beyond Limits", BW teži), nedelje 2–7: Adaptation 2–3, Endurance 4–5 i MAXXING 6–7
// (Sistem 7.3, sve iz podataka; D24-engine, D69-engine). Plan je bez AZ.
// Zaokruživanje je uvek ceil (PRD D4); Endurance i MAXXING podaci koriste klasično (Sistem 11).
// `day` = dan u nedelji (D8 → 1 … D13 → 6); prioriteti upper dana po PRD F3.4:
// Dan 1 (tempo/top + TH/BH), Dan 4 (myo / penalty), pa naizmenično Dan 6 (EMOM krug) / Dan 3.

import type {
  BlockSpec,
  ItemSpec,
  Pct,
  RestSpec,
  TemplateDay,
  TemplateWeek,
  TempoCode,
} from "../types"
import { hiitPlaceholder, MIN_REST, sec } from "./common"
import { ACTIVE_REST, templateDay } from "./helpers"

const EMOM_SEC = 60
const DOWN = [6, 5, 4, 3, 2, 1]
const DOWN5 = [5, 4, 3, 2, 1]

// ---------------------------------------------------------------------------
// Kratki zapisi
// ---------------------------------------------------------------------------

const ravne = (sets: number, item: ItemSpec, rest: RestSpec): BlockSpec => ({
  kind: "ravne",
  sets,
  item,
  rest,
})

const silazne = (
  item: ItemSpec,
  from: Pct,
  to: Pct,
  sets?: number
): BlockSpec => ({
  kind: "silazne",
  from,
  to,
  ...(sets !== undefined ? { sets } : {}),
  item,
  rest: MIN_REST,
})

const tempo = (
  code: TempoCode,
  sets: number,
  item: ItemSpec,
  restSec: number
): BlockSpec => ({ kind: "tempo", tempo: code, sets, item, rest: sec(restSec) })

const emom = (rounds: number, item: ItemSpec): BlockSpec => ({
  kind: "emom",
  intervalSec: EMOM_SEC,
  rounds,
  items: [item],
})

/** Top serija + back-off (Sistem 4A/7.3): zgib od Zs, A od A. */
const top = (
  exercise: "zgib" | "australijski_zgib",
  pcts: Pct[],
  restSec: number
): BlockSpec => {
  const base = exercise === "zgib" ? ("Zs" as const) : undefined
  return {
    kind: "top_backoff",
    top: { exercise, pct: pcts[0], ...(base ? { base } : {}) },
    backoff: pcts.slice(1),
    ...(base ? { backoffBase: base } : {}),
    rest: sec(restSec),
  }
}

/** Active rest kao zaseban blok (vežba i šema u pauzama, Sistem 4G). */
const activeRest = (
  exercise: "cucanj" | "australijski_zgib" | "neutralni_zgib" | "incline_sklek",
  scheme: number[],
  windowSec?: number
): BlockSpec => ({
  kind: "active_rest",
  text:
    windowSec === undefined
      ? "Active rest: dovoljno dugo da sledeća serija bude bez sečenja"
      : `Active rest: sve serije u ${windowSec}s`,
  exercise,
  scheme,
  ...(windowSec !== undefined ? { windowSec } : {}),
})

/**
 * EMOM kružni: svaka vežba na svoj minut, krug za krugom (D27/D34).
 * `meta.circuit` razlikuje ga od Beast EMOM-a (par vežbi u istom minutu).
 */
const emomCircuit = (
  rounds: number,
  items: ItemSpec[],
  roundOffsets?: Pct[]
): BlockSpec => ({
  kind: "emom",
  label: `EMOM kružni ×${rounds}`,
  intervalSec: EMOM_SEC,
  rounds,
  items,
  ...(roundOffsets ? { roundOffsets } : {}),
  // D27/D34: "pauza 1–2 min posle kruga po potrebi"; MAXXING (D41/D48) to ne navodi.
  meta: roundOffsets
    ? { circuit: true }
    : {
        circuit: true,
        circuitRestText: "posle kruga pauza 1–2 min po potrebi",
      },
})

/**
 * ABS-HIIT posle dana nogu (PRD F8.2): kombinovani `hiit` placeholder (`combo`), nivo iz
 * podataka (1, 1, 2, 2, 3, 3: raste na 2 nedelje, F8.3). 2 kruga sa pauzom 2–3 min u ned. 4–5
 * (PRD F8.2, D24-engine) i u ned. 7 (D44/D47); MAXXING ned. 6 (D37/D40) je 1 krug (D69-engine).
 */
const absHiit = (week: number): BlockSpec => {
  const block = hiitPlaceholder(Math.ceil((week - 1) / 2), {
    template: "zimski",
    templateWeek: week,
  })
  const twoCircuits = week >= 4 && week !== 6
  return {
    ...block,
    meta: {
      ...block.meta,
      combo: true,
      ...(twoCircuits
        ? { circuits: 2, circuitRestSec: 120, circuitRestMaxSec: 180 }
        : {}),
    },
  }
}

/** JR/ladder: vrh po zbiru ≤ ⌈p × MAX⌉ (D24-engine). */
const jr = (
  kind: "jr" | "ladder",
  sets: number,
  exercise: "propadanje" | "sklek",
  sumPct: Pct
): BlockSpec => ({
  kind,
  sets,
  peak: { sumPct },
  item: { exercise },
  rest: ACTIVE_REST,
})

// JR/ladder procenti (iz podataka: P 40 → 1–6 / 1–7, S 58 → 1–8 / 1–8; "~60% P").
const JR_P: Pct = 0.6
const LADDER_P: Pct = 0.7
const JR_S: Pct = 0.65
const LADDER_S: Pct = 0.65

// ---------------------------------------------------------------------------
// ADAPTATION (ned. 2–3, D8–D20)
// ---------------------------------------------------------------------------

function adaptation(w: 0 | 1): TemplateDay[] {
  const weekIndex = 2 + w
  const tempoCode: TempoCode = w === 0 ? "30X0" : "20X0"
  const d1: BlockSpec[] = [
    tempo(tempoCode, 4, { exercise: "zgib", pct: [0.35, 0.4][w] }, 120),
    silazne({ exercise: "propadanje" }, 0.5, 0.3),
    ravne(4, { exercise: "zgib", pct: [0.6, 0.75][w] }, sec(120)),
    silazne({ exercise: "sklek" }, 0.5, 0.3),
    ravne(3, { exercise: "australijski_zgib", pct: [0.6, 0.7][w] }, sec(120)),
    silazne({ exercise: "incline_sklek" }, 0.5, 0.3),
  ]
  const d2: BlockSpec[] = [
    ravne(6, { exercise: "skok_cucanj", pct: 0.5 }, sec(60)),
    ravne(8, { exercise: "iskorak", pct: 0.3 }, sec(60)),
    ravne(6, { exercise: "glute_bridge", pct: 0.5 }, sec(60)),
    ravne(
      [4, 3][w],
      { exercise: "wall_sit", durationSec: [60, 90][w] },
      sec(60)
    ),
    absHiit(weekIndex),
  ]
  const d3: BlockSpec[] = [
    ravne(
      5,
      { exercise: "siroki_neutralni_zgib", pct: [0.6, 0.65][w] },
      ACTIVE_REST
    ),
    ravne(6, { exercise: "neutralni_zgib", pct: [0.5, 0.55][w] }, ACTIVE_REST),
    ravne(
      5,
      { exercise: "australijski_zgib", pct: [0.5, 0.55][w] },
      ACTIVE_REST
    ),
    activeRest("cucanj", DOWN, 120),
  ]
  const d4: BlockSpec[] = [
    ravne(5, { exercise: "propadanje", pct: [0.6, 0.65][w] }, ACTIVE_REST),
    ravne(5, { exercise: "sklek", pct: [0.5, 0.55][w] }, ACTIVE_REST),
    ravne(4, { exercise: "incline_sklek", pct: [0.6, 0.65][w] }, ACTIVE_REST),
    ravne(4, { exercise: "bench_dips", pct: [0.5, 0.55][w] }, ACTIVE_REST),
    activeRest("australijski_zgib", DOWN5, 180),
  ]
  const d5: BlockSpec[] = [
    ravne(6, { exercise: "bugarski_cucanj", pct: [0.4, 0.45][w] }, sec(60)),
    ravne(6, { exercise: "cucanj", pct: 0.5 }, sec(60)),
    ravne(5, { exercise: "hamstring_lever", pct: [0.3, 0.35][w] }, sec(60)),
    ravne(
      [4, 3][w],
      { exercise: "wall_sit", durationSec: [60, 75][w] },
      sec(60)
    ),
    absHiit(weekIndex),
  ]
  const d6: BlockSpec[] = [
    tempo(tempoCode, 3, { exercise: "propadanje", pct: [0.4, 0.45][w] }, 180),
    // "50→25% (8…4)": 5 serija (D11-engine).
    silazne({ exercise: "zgib" }, 0.5, 0.25, 5),
    ravne(3, { exercise: "propadanje", pct: [0.6, 0.7][w] }, sec(180)),
    silazne({ exercise: "neutralni_zgib" }, 0.5, 0.25, 5),
    ravne(3, { exercise: "sklek", pct: [0.6, 0.7][w] }, sec(180)),
    silazne({ exercise: "australijski_zgib" }, 0.45, 0.25),
  ]
  return [
    templateDay("upper", 1, 1, "Tempo + ravne + silazne", d1),
    templateDay("noge", 1, 2, "Noge + ABS-HIIT", d2),
    templateDay("upper", 4, 3, "Vuča sa active rest", d3),
    templateDay("upper", 2, 4, "Potisak sa active rest", d4),
    templateDay("noge", 2, 5, "Noge + ABS-HIIT", d5),
    templateDay("upper", 3, 6, "Mešano: tempo + silazne", d6),
  ]
}

// ---------------------------------------------------------------------------
// ENDURANCE (ned. 4–5, D22–D34)
// ---------------------------------------------------------------------------

interface PhaseParams {
  weekIndex: number
  tempoPct: Pct
  emomPct: Pct
  /** Z top + back-off (Zs) i A (od A). */
  topZ: Pct[]
  topA: Pct[]
  topRestSec: number
  legs1: { sets: number; skokCucanj: Pct; cucanj: Pct }
  legs2: { sets: number; skokIskorak: Pct; iskorak: Pct }
  gb1n: { sets: number; pct: Pct }
  wall: { sets: number; sec: number }
  jrSets: [number, number, number, number]
  myo: Pct[]
  na: { sets: number; n: Pct; a: Pct }
  /** (Z + Incline) silazno: vrh 40% Z + `plus`. */
  downPlus: number
  legs3: { sets: number; bugarski: Pct; cucanj: Pct }
  zakorak: { sets: number; pct: Pct }
  hl1n: Pct
  circuitRounds: number
}

function phase(p: PhaseParams): TemplateDay[] {
  const d1: BlockSpec[] = [
    tempo("20X0", 4, { exercise: "zgib", pct: p.tempoPct }, 180),
    emom(8, { exercise: "propadanje", pct: p.emomPct }),
    top("zgib", p.topZ, p.topRestSec),
    emom(8, { exercise: "sklek", pct: p.emomPct }),
    top("australijski_zgib", p.topA, p.topRestSec),
    emom(8, { exercise: "incline_sklek", pct: p.emomPct }),
  ]
  const d2: BlockSpec[] = [
    {
      kind: "superset",
      sets: p.legs1.sets,
      items: [
        { exercise: "skok_cucanj", pct: p.legs1.skokCucanj },
        { exercise: "cucanj", pct: p.legs1.cucanj },
      ],
      rest: sec(60, 90),
    },
    {
      kind: "superset",
      sets: p.legs2.sets,
      items: [
        { exercise: "skok_iskorak", pct: p.legs2.skokIskorak },
        { exercise: "iskorak", pct: p.legs2.iskorak },
      ],
      rest: sec(60, 90),
    },
    ravne(
      p.gb1n.sets,
      { exercise: "glute_bridge_1n", pct: p.gb1n.pct },
      sec(30)
    ),
    ravne(
      p.wall.sets,
      { exercise: "wall_sit", durationSec: p.wall.sec },
      sec(60)
    ),
    absHiit(p.weekIndex),
  ]
  const [jrP, ladderP, jrS, ladderS] = p.jrSets
  const d3: BlockSpec[] = [
    jr("jr", jrP, "propadanje", JR_P),
    jr("ladder", ladderP, "propadanje", LADDER_P),
    jr("jr", jrS, "sklek", JR_S),
    jr("ladder", ladderS, "sklek", LADDER_S),
    activeRest("neutralni_zgib", DOWN5),
  ]
  const d4: BlockSpec[] = [
    {
      kind: "myo",
      pcts: p.myo,
      tail: [3, 2],
      item: { exercise: "zgib", base: "Zs" },
      rest: ACTIVE_REST,
    },
    {
      kind: "superset",
      sets: p.na.sets,
      items: [
        { exercise: "neutralni_zgib", pct: p.na.n },
        { exercise: "australijski_zgib", pct: p.na.a },
      ],
      rest: ACTIVE_REST,
    },
    {
      // 7…1 → 8…1 (Z 16): vrh 40% Z, +1 nedeljno (Sistem 6).
      kind: "piramida_silazna",
      peak: p.downPlus
        ? { pct: 0.4, base: "Z", plus: p.downPlus }
        : { pct: 0.4, base: "Z" },
      items: [{ exercise: "zgib" }, { exercise: "incline_sklek" }],
      rest: MIN_REST,
    },
    activeRest("incline_sklek", DOWN),
  ]
  const d5: BlockSpec[] = [
    {
      kind: "superset",
      sets: p.legs3.sets,
      items: [
        { exercise: "bugarski_cucanj", pct: p.legs3.bugarski },
        { exercise: "cucanj", pct: p.legs3.cucanj },
      ],
      rest: sec(60, 90),
    },
    ravne(p.zakorak.sets, { exercise: "zakorak", pct: p.zakorak.pct }, sec(60)),
    ravne(4, { exercise: "hamstring_lever_1n", pct: p.hl1n }, sec(60)),
    absHiit(p.weekIndex),
  ]
  const d6: BlockSpec[] = [
    emomCircuit(p.circuitRounds, [
      { exercise: "zgib", pct: 0.35 },
      { exercise: "propadanje", pct: 0.4 },
      { exercise: "neutralni_zgib", pct: 0.4 },
      { exercise: "sklek", pct: 0.4 },
      { exercise: "siroki_neutralni_zgib", pct: 0.4 },
      { exercise: "incline_sklek", pct: 0.35 },
      { exercise: "australijski_zgib", pct: 0.4 },
      { exercise: "bench_dips", pct: 0.35 },
    ]),
  ]
  return [
    templateDay("upper", 1, 1, "Tempo + top serije + EMOM", d1),
    templateDay("noge", 1, 2, "Noge + ABS-HIIT", d2),
    templateDay("upper", 4, 3, "JR / ladder + active rest", d3),
    templateDay("upper", 2, 4, "Myo setovi + superset", d4),
    templateDay("noge", 2, 5, "Noge + ABS-HIIT", d5),
    templateDay("upper", 3, 6, "EMOM kružni", d6),
  ]
}

const ENDURANCE: PhaseParams[] = [
  {
    weekIndex: 4,
    tempoPct: 0.5,
    emomPct: 0.35,
    topZ: [0.8, 0.7, 0.6],
    topA: [0.8, 0.7, 0.6],
    topRestSec: 180,
    legs1: { sets: 5, skokCucanj: 0.4, cucanj: 0.3 },
    legs2: { sets: 5, skokIskorak: 0.2, iskorak: 0.15 },
    gb1n: { sets: 5, pct: 0.3 },
    wall: { sets: 4, sec: 90 },
    jrSets: [3, 3, 3, 3],
    myo: [0.8, 0.7, 0.6, 0.5],
    na: { sets: 5, n: 0.45, a: 0.4 },
    downPlus: 0,
    legs3: { sets: 5, bugarski: 0.3, cucanj: 0.4 },
    zakorak: { sets: 5, pct: 0.4 },
    hl1n: 0.2,
    circuitRounds: 5,
  },
  {
    weekIndex: 5,
    tempoPct: 0.5,
    emomPct: 0.35,
    topZ: [0.85, 0.75, 0.65, 0.55],
    topA: [0.85, 0.75, 0.65, 0.55],
    topRestSec: 180,
    legs1: { sets: 6, skokCucanj: 0.4, cucanj: 0.3 },
    legs2: { sets: 5, skokIskorak: 0.2, iskorak: 0.15 },
    gb1n: { sets: 6, pct: 0.3 },
    wall: { sets: 3, sec: 100 },
    jrSets: [4, 3, 3, 3],
    myo: [0.85, 0.75, 0.65, 0.55],
    na: { sets: 4, n: 0.6, a: 0.5 },
    downPlus: 1,
    legs3: { sets: 6, bugarski: 0.3, cucanj: 0.4 },
    zakorak: { sets: 5, pct: 0.4 },
    hl1n: 0.25,
    circuitRounds: 6,
  },
]

// ---------------------------------------------------------------------------
// MAXXING (ned. 6–7, D36–D48; Sistem 7.3, D69-engine)
// ---------------------------------------------------------------------------

/** Kružni EMOM sa opadajućim ponavljanjima: D41 5 krugova (−5%/krug), D48 6 (krug 3 ponovljen). */
const MAXXING_ROUNDS: readonly Pct[][] = [
  [0, -0.05, -0.1, -0.15, -0.2],
  [0, -0.05, -0.1, -0.1, -0.15, -0.2],
]

/** Zgib 4 + 5s TH/BH + 3 + 5s TH/BH + 2: delovi odozdo, dno 10% Z, korak 5% (Sistem 1.3). */
const thBh = (hold: "TH" | "BH"): BlockSpec => ({
  kind: "th_bh",
  sets: 3,
  hold,
  holdSec: 5,
  from: 0.2,
  to: 0.1,
  item: { exercise: "zgib" },
  rest: sec(180),
})

const emom5 = (item: ItemSpec): BlockSpec => emom(5, item)

function maxxing(w: 0 | 1): TemplateDay[] {
  const weekIndex = 6 + w
  const legSets = 5 + w
  const d1: BlockSpec[] = [
    // D36 19/18/16 = 90/85/75% Zs; D43 23/17/15 = 105/80/70% Zs (ceil).
    top(
      "zgib",
      [
        [0.9, 0.85, 0.75],
        [1.05, 0.8, 0.7],
      ][w],
      180
    ),
    emom5({ exercise: "propadanje", pct: 0.4 }),
    thBh("TH"),
    emom5({ exercise: "sklek", pct: 0.4 }),
    thBh("BH"),
    emom5({ exercise: "incline_sklek", pct: 0.45 }),
  ]
  const d2: BlockSpec[] = [
    {
      kind: "kompleks",
      sets: legSets,
      items: [
        { exercise: "bugarski_cucanj", pct: 0.35 },
        { exercise: "skok_cucanj", pct: 0.4 },
        { exercise: "cucanj", pct: 0.4 },
        { exercise: "wall_sit", durationSec: 60 },
      ],
      rest: sec(60, 90),
    },
    {
      kind: "superset",
      sets: legSets,
      items: [
        { exercise: "glute_bridge_1n", pct: 0.35 },
        { exercise: "glute_bridge", pct: 0.5 },
      ],
      rest: sec(30, 60),
    },
    absHiit(weekIndex),
  ]
  const pyramid = (
    exercise: "propadanje" | "sklek",
    sets: number
  ): BlockSpec => ({
    kind: "ladder",
    shape: "piramida",
    sets,
    // Zbir 1…n, n…1 = n(n+1) ≤ ⌈75% × MAX⌉: P 40 → 30 → n = 5, S 58 → 44 → n = 6.
    peak: { sumPct: 0.75, repeatPeak: true },
    item: { exercise },
    rest: ACTIVE_REST,
  })
  const d3: BlockSpec[] = [
    jr("jr", 4, "propadanje", JR_P),
    pyramid("propadanje", 3),
    jr("jr", 3, "sklek", JR_S),
    pyramid("sklek", 3 + w),
    activeRest("neutralni_zgib", DOWN5),
  ]
  const d4: BlockSpec[] = [
    {
      // D39 27/23/19/15, D46 29/25/21/17: odozdo 70% (80%) Zs, korak ⌈15% × Zs⌉ = 4.
      kind: "penalty",
      from: [1.15, 1.25][w],
      to: [0.7, 0.8][w],
      stepPct: 0.15,
      sets: 4,
      item: { exercise: "zgib", base: "Zs" },
      penalty: { exercise: "sklek", pct: 0.4 },
      rest: sec(120),
    },
    {
      kind: "superset",
      sets: 4,
      items: [
        { exercise: "neutralni_zgib", pct: 0.6 },
        { exercise: "australijski_zgib", pct: 0.5 },
      ],
      rest: ACTIVE_REST,
    },
    {
      // 8…1 u obe nedelje: vrh 50% N (šir. neutralni, Sistem 3).
      kind: "piramida_silazna",
      peak: { pct: 0.5 },
      items: [
        { exercise: "siroki_neutralni_zgib" },
        { exercise: "incline_sklek" },
      ],
      rest: MIN_REST,
    },
    activeRest("incline_sklek", DOWN),
  ]
  const d5: BlockSpec[] = [
    {
      kind: "kompleks",
      sets: legSets,
      items: [
        { exercise: "bugarski_cucanj", pct: 0.3 },
        { exercise: "zakorak", pct: 0.35 },
        { exercise: "glute_bridge_1n", pct: 0.4 },
      ],
      rest: sec(60, 90),
    },
    {
      kind: "kompleks",
      sets: legSets,
      items: [
        { exercise: "iskorak", pct: 0.4 },
        { exercise: "cucanj", pct: 0.5 },
        { exercise: "hamstring_lever_1n", pct: 0.3 },
      ],
      rest: sec(45, 60),
    },
    absHiit(weekIndex),
  ]
  const offsets = MAXXING_ROUNDS[w]
  const d6: BlockSpec[] = [
    emomCircuit(
      offsets.length,
      [
        // Krug 1; svaki sledeći krug po `roundOffsets` (klasično zaokruživanje u podacima).
        { exercise: "zgib", pct: 0.55 },
        { exercise: "propadanje", pct: 0.55 },
        { exercise: "neutralni_zgib", pct: 0.55 },
        { exercise: "sklek", pct: 0.55 },
        { exercise: "siroki_neutralni_zgib", pct: 0.45 },
        { exercise: "incline_sklek", pct: 0.45 },
        { exercise: "australijski_zgib", pct: 0.5 },
        { exercise: "bench_dips", pct: 0.45 },
      ],
      [...offsets]
    ),
  ]
  return [
    templateDay("upper", 1, 1, "Top serije + TH/BH + EMOM", d1),
    templateDay("noge", 1, 2, "Noge + ABS-HIIT", d2),
    templateDay("upper", 4, 3, "JR / piramide + active rest", d3),
    templateDay("upper", 2, 4, "Penalty serije + superset", d4),
    templateDay("noge", 2, 5, "Noge + ABS-HIIT", d5),
    templateDay("upper", 3, 6, "EMOM kružni (opadajuće)", d6),
  ]
}

function week(
  index: number,
  phaseName: string,
  days: TemplateDay[]
): TemplateWeek {
  return { index, phase: phaseName, rounding: "ceil", days }
}

/** Zimski nedelje 2–7 (`index` = nedelja ciklusa po Sistemu, test nedelja je 1). */
export const ZIMSKI_WEEKS: readonly TemplateWeek[] = Object.freeze([
  week(2, "adaptation", adaptation(0)),
  week(3, "adaptation", adaptation(1)),
  week(4, "endurance", phase(ENDURANCE[0])),
  week(5, "endurance", phase(ENDURANCE[1])),
  week(6, "maxxing", maxxing(0)),
  week(7, "maxxing", maxxing(1)),
])

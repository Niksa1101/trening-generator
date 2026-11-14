// Zimski ("Beyond Limits", BW teži): brojevi iz originalnog plana, D8–D48 (svih 36 dana treninga:
// Adaptation, Endurance i MAXXING). Maxevi iz Sistema 7.3. ABS-HIIT nije deo poređenja
// (placeholder, D17-engine).

import { down, type GoldenDay, type GoldenException, up } from "./golden"

export const ZIMSKI_MAXES = {
  AZ: 3,
  Z: 16,
  Zs: 21,
  N: 15,
  A: 38,
  P: 40,
  Ps: 47,
  S: 58,
  B: 30,
} as const

const DESC_PS = [20, 18, 16, 14, 12]
const DESC_S = [30, 27, 24, 21, 18]
const DESC_ZN = [8, 7, 6, 5, 4]
const DESC_A = [18, 16, 14, 12, 10]

// ADAPTATION (ned. 2–3) -------------------------------------------------------

const a1 = (abs: number, week: number, n: number[]): GoldenDay => ({
  abs,
  week,
  day: 1,
  blocks: [
    { sets: 4, rest: "120", items: [n[0]] },
    { sets: 5, rest: "min", items: [DESC_PS] },
    { sets: 4, rest: "120", items: [n[1]] },
    { sets: 5, rest: "min", items: [DESC_S] },
    { sets: 3, rest: "120", items: [n[2]] },
    { sets: 5, rest: "min", items: [DESC_S] },
  ],
})

const a2 = (
  abs: number,
  week: number,
  wallSets: number,
  wallSec: number
): GoldenDay => ({
  abs,
  week,
  day: 2,
  blocks: [
    { sets: 6, rest: "60", items: [15] },
    { sets: 8, rest: "60", items: [9] },
    { sets: 6, rest: "60", items: [15] },
    { sets: wallSets, rest: "60", items: [{ sec: wallSec }] },
  ],
})

const a3 = (abs: number, week: number, n: number[]): GoldenDay => ({
  abs,
  week,
  day: 3,
  blocks: [
    { sets: 5, rest: "active", items: [n[0]] },
    { sets: 6, rest: "active", items: [n[1]] },
    { sets: 5, rest: "active", items: [n[2]] },
    { rest: "active 120", items: [[6, 5, 4, 3, 2, 1]] },
  ],
})

const a4 = (abs: number, week: number, n: number[]): GoldenDay => ({
  abs,
  week,
  day: 4,
  blocks: [
    { sets: 5, rest: "active", items: [n[0]] },
    { sets: 5, rest: "active", items: [n[1]] },
    { sets: 4, rest: "active", items: [n[2]] },
    { sets: 4, rest: "active", items: [n[3]] },
    { rest: "active 180", items: [[5, 4, 3, 2, 1]] },
  ],
})

const a5 = (
  abs: number,
  week: number,
  n: number[],
  wallSets: number,
  wallSec: number
): GoldenDay => ({
  abs,
  week,
  day: 5,
  blocks: [
    { sets: 6, rest: "60", items: [n[0]] },
    { sets: 6, rest: "60", items: [n[1]] },
    { sets: 5, rest: "60", items: [n[2]] },
    { sets: wallSets, rest: "60", items: [{ sec: wallSec }] },
  ],
})

const a6 = (abs: number, week: number, n: number[]): GoldenDay => ({
  abs,
  week,
  day: 6,
  blocks: [
    { sets: 3, rest: "180", items: [n[0]] },
    { sets: 5, rest: "min", items: [DESC_ZN] },
    { sets: 3, rest: "180", items: [n[1]] },
    { sets: 5, rest: "min", items: [DESC_ZN] },
    { sets: 3, rest: "180", items: [n[2]] },
    { sets: 5, rest: "min", items: [DESC_A] },
  ],
})

// ENDURANCE (ned. 4–5) --------------------------------------------------------

const e1 = (
  abs: number,
  week: number,
  z: number[],
  a: number[]
): GoldenDay => ({
  abs,
  week,
  day: 1,
  blocks: [
    { sets: 4, rest: "180", items: [8] },
    { sets: 8, rest: "emom 60", items: [14] },
    { sets: z.length, rest: "180", items: [z] },
    { sets: 8, rest: "emom 60", items: [20] },
    { sets: a.length, rest: "180", items: [a] },
    { sets: 8, rest: "emom 60", items: [20] },
  ],
})

const e2 = (
  abs: number,
  week: number,
  s1: number,
  gbSets: number,
  wallSets: number,
  wallSec: number
): GoldenDay => ({
  abs,
  week,
  day: 2,
  blocks: [
    { sets: s1, rest: "60-90", items: [12, 9] },
    { sets: 5, rest: "60-90", items: [6, 5] },
    { sets: gbSets, rest: "30", items: [9] },
    { sets: wallSets, rest: "60", items: [{ sec: wallSec }] },
  ],
})

const e3 = (abs: number, week: number, jrP: number): GoldenDay => ({
  abs,
  week,
  day: 3,
  blocks: [
    { sets: jrP, rest: "active", items: [up(6)] },
    { sets: 3, rest: "active", items: [up(7)] },
    { sets: 3, rest: "active", items: [up(8)] },
    { sets: 3, rest: "active", items: [up(8)] },
    { rest: "active", items: [[5, 4, 3, 2, 1]] },
  ],
})

const e4 = (
  abs: number,
  week: number,
  myo: number[],
  naSets: number,
  na: number[],
  peak: number
): GoldenDay => ({
  abs,
  week,
  day: 4,
  blocks: [
    { sets: 4, rest: "active", items: [myo], tail: [3, 2] },
    { sets: naSets, rest: "active", items: na },
    { rest: "min", items: [down(peak), down(peak)] },
    { rest: "active", items: [[6, 5, 4, 3, 2, 1]] },
  ],
})

const e5 = (
  abs: number,
  week: number,
  s1: number,
  hl: number,
  hlRest = "60"
): GoldenDay => ({
  abs,
  week,
  day: 5,
  blocks: [
    { sets: s1, rest: "60-90", items: [9, 12] },
    { sets: 5, rest: "60", items: [12] },
    { sets: 4, rest: hlRest, items: [hl] },
  ],
})

const e6 = (abs: number, week: number, rounds: number): GoldenDay => ({
  abs,
  week,
  day: 6,
  blocks: [
    { sets: rounds, rest: "emom 60", items: [6, 16, 6, 23, 6, 20, 15, 20] },
  ],
})

// MAXXING (ned. 6–7, D36–D48) ---------------------------------------------------

/** Piramida 1-N-N-1: 1…n, n…1. */
const pyr = (n: number) => [...up(n), ...down(n)]

const m1 = (abs: number, week: number, top: number[]): GoldenDay => ({
  abs,
  week,
  day: 1,
  blocks: [
    { sets: 3, rest: "180", items: [top] },
    { sets: 5, rest: "emom 60", items: [16] },
    { sets: 3, rest: "180", items: [[4, 3, 2]], hold: "TH 5" },
    { sets: 5, rest: "emom 60", items: [23] },
    { sets: 3, rest: "180", items: [[4, 3, 2]], hold: "BH 5" },
    { sets: 5, rest: "emom 60", items: [26] },
  ],
})

const m2 = (abs: number, week: number, sets: number): GoldenDay => ({
  abs,
  week,
  day: 2,
  blocks: [
    { sets, rest: "60-90", items: [11, 12, 12, { sec: 60 }] },
    { sets, rest: "30-60", items: [11, 15] },
  ],
})

const m3 = (abs: number, week: number, pyrS: number): GoldenDay => ({
  abs,
  week,
  day: 3,
  blocks: [
    { sets: 4, rest: "active", items: [up(6)] },
    { sets: 3, rest: "active", items: [pyr(5)] },
    { sets: 3, rest: "active", items: [up(8)] },
    { sets: pyrS, rest: "active", items: [pyr(6)] },
    { rest: "active", items: [[5, 4, 3, 2, 1]] },
  ],
})

const m4 = (abs: number, week: number, penalty: number[]): GoldenDay => ({
  abs,
  week,
  day: 4,
  blocks: [
    { sets: 4, rest: "120", items: [penalty, 23] },
    { sets: 4, rest: "active", items: [9, 19] },
    { rest: "min", items: [down(8), down(8)] },
    { rest: "active", items: [[6, 5, 4, 3, 2, 1]] },
  ],
})

const m5 = (abs: number, week: number, sets: number): GoldenDay => ({
  abs,
  week,
  day: 5,
  blocks: [
    { sets, rest: "60-90", items: [9, 11, 12] },
    { sets, rest: "45-60", items: [12, 15, 9] },
  ],
})

const m6 = (abs: number, week: number, rounds: number[][]): GoldenDay => ({
  abs,
  week,
  day: 6,
  blocks: [{ sets: rounds[0].length, rest: "emom 60", items: rounds }],
})

/** D41: Krug 1…5 po vežbi (zgib, propadanje, neutralni, sklek, šir. N, incline, A, bench). */
const D41_ROUNDS = [
  [9, 8, 7, 6, 6],
  [22, 20, 18, 16, 14],
  [9, 8, 7, 6, 6],
  [32, 29, 26, 23, 20],
  [7, 6, 6, 5, 4],
  [26, 23, 20, 17, 15],
  [19, 17, 15, 13, 11],
  [26, 23, 20, 17, 15],
]

/** D48: kao D41, Krug 4 je ponovljen Krug 3 (6 krugova). */
const D48_ROUNDS = [
  [9, 8, 7, 7, 6, 6],
  [22, 20, 18, 18, 16, 14],
  [9, 8, 7, 7, 6, 6],
  [32, 29, 26, 26, 23, 20],
  [7, 6, 6, 6, 5, 4],
  [26, 23, 20, 20, 17, 15],
  [19, 17, 15, 15, 13, 11],
  [26, 23, 20, 20, 17, 15],
]

export const ZIMSKI_GOLDEN: GoldenDay[] = [
  // Nedelja 2
  a1(8, 2, [6, 10, 23]),
  a2(9, 2, 4, 60),
  a3(10, 2, [9, 8, 19]),
  a4(11, 2, [24, 29, 35, 29]),
  a5(12, 2, [12, 15, 9], 4, 60),
  a6(13, 2, [16, 24, 35]),
  // Nedelja 3
  a1(15, 3, [7, 12, 27]),
  a2(16, 3, 3, 90),
  a3(17, 3, [10, 9, 21]),
  a4(18, 3, [26, 32, 38, 32]),
  a5(19, 3, [14, 15, 11], 3, 75),
  a6(20, 3, [18, 28, 41]),
  // Nedelja 4
  e1(22, 4, [17, 15, 13], [30, 27, 23]),
  e2(23, 4, 5, 5, 4, 90),
  e3(24, 4, 3),
  e4(25, 4, [17, 15, 13, 11], 5, [7, 15], 7),
  e5(26, 4, 5, 6),
  e6(27, 4, 5),
  // Nedelja 5
  e1(29, 5, [18, 16, 14, 12], [32, 29, 25, 21]),
  e2(30, 5, 6, 6, 3, 100),
  e3(31, 5, 4),
  e4(32, 5, [18, 16, 14, 12], 4, [9, 19], 8),
  e5(33, 5, 6, 8, "60-90"),
  e6(34, 5, 6),
  // Nedelja 6 (MAXXING)
  m1(36, 6, [19, 18, 16]),
  m2(37, 6, 5),
  m3(38, 6, 3),
  m4(39, 6, [27, 23, 19, 15]),
  m5(40, 6, 5),
  m6(41, 6, D41_ROUNDS),
  // Nedelja 7 (MAXXING)
  m1(43, 7, [23, 17, 15]),
  m2(44, 7, 6),
  m3(45, 7, 4),
  m4(46, 7, [29, 25, 21, 17]),
  m5(47, 7, 6),
  m6(48, 7, D48_ROUNDS),
]

const CLASSIC =
  "Sistem 11: ENDURANCE faza u podacima koristi klasično zaokruživanje; PRD D4 je uvek ceil"

const emomExceptions = (abs: number): GoldenException[] => [
  {
    abs,
    block: 3,
    data: 20,
    generated: 21,
    reason: `${CLASSIC} (S 35% × 58 = 20.3)`,
  },
  {
    abs,
    block: 5,
    data: 20,
    generated: 21,
    reason: `${CLASSIC} (Incline 35% × 58 = 20.3)`,
  },
]

const circuitExceptions = (abs: number): GoldenException[] => [
  {
    abs,
    block: 0,
    item: 3,
    data: 23,
    generated: 24,
    reason: `${CLASSIC} (S 40% × 58 = 23.2)`,
  },
  {
    abs,
    block: 0,
    item: 5,
    data: 20,
    generated: 21,
    reason: `${CLASSIC} (Incline 35% × 58 = 20.3)`,
  },
  {
    abs,
    block: 0,
    item: 6,
    data: 15,
    generated: 16,
    reason: `${CLASSIC} (A 40% × 38 = 15.2)`,
  },
  {
    abs,
    block: 0,
    item: 7,
    data: 20,
    generated: 21,
    reason: `${CLASSIC} (Bench 35% × 58 = 20.3)`,
  },
]

const CLASSIC_MAXXING =
  "Sistem 11: MAXXING faza u podacima koristi klasično zaokruživanje (kao ENDURANCE); PRD D4 je uvek ceil"

/** [serija, podatak, ceil, računica] za jednu stavku. */
type SetEx = [number, number, number, string]

const setExceptions = (
  abs: number,
  block: number,
  item: number,
  sets: SetEx[]
): GoldenException[] =>
  sets.map(([set, data, generated, calc]) => ({
    abs,
    block,
    item,
    set,
    data,
    generated,
    reason: `${CLASSIC_MAXXING} (${calc})`,
  }))

/** D36/D43 (Dan 1): S EMOM 40% i Incline EMOM 45% S. */
const maxxingDay1Exceptions = (abs: number): GoldenException[] => [
  {
    abs,
    block: 3,
    data: 23,
    generated: 24,
    reason: `${CLASSIC_MAXXING} (S 40% × 58 = 23.2)`,
  },
  {
    abs,
    block: 5,
    data: 26,
    generated: 27,
    reason: `${CLASSIC_MAXXING} (Incline 45% × 58 = 26.1)`,
  },
]

/** D39/D46 (Dan 4): penalty sklek 40% S. */
const maxxingPenaltyException = (abs: number): GoldenException => ({
  abs,
  block: 0,
  item: 1,
  data: 23,
  generated: 24,
  reason: `${CLASSIC_MAXXING} (penalty sklek 40% × 58 = 23.2)`,
})

/** D41: krugovi 55→35% (Z, S), 45→25% (Incline, Bench od S), 50→30% (A), −5% po krugu. */
const D41_EXCEPTIONS: GoldenException[] = [
  ...setExceptions(41, 0, 0, [
    [2, 7, 8, "Z 45% × 16 = 7.2"],
    [3, 6, 7, "Z 40% × 16 = 6.4"],
  ]),
  ...setExceptions(41, 0, 3, [
    [2, 26, 27, "S 45% × 58 = 26.1"],
    [3, 23, 24, "S 40% × 58 = 23.2"],
    [4, 20, 21, "S 35% × 58 = 20.3"],
  ]),
  ...setExceptions(41, 0, 5, [
    [0, 26, 27, "Incline 45% × 58 = 26.1"],
    [1, 23, 24, "Incline 40% × 58 = 23.2"],
    [2, 20, 21, "Incline 35% × 58 = 20.3"],
    [3, 17, 18, "Incline 30% × 58 = 17.4"],
  ]),
  ...setExceptions(41, 0, 6, [
    [1, 17, 18, "A 45% × 38 = 17.1"],
    [2, 15, 16, "A 40% × 38 = 15.2"],
    [3, 13, 14, "A 35% × 38 = 13.3"],
    [4, 11, 12, "A 30% × 38 = 11.4"],
  ]),
  ...setExceptions(41, 0, 7, [
    [0, 26, 27, "Bench 45% × 58 = 26.1"],
    [1, 23, 24, "Bench 40% × 58 = 23.2"],
    [2, 20, 21, "Bench 35% × 58 = 20.3"],
    [3, 17, 18, "Bench 30% × 58 = 17.4"],
  ]),
]

/** D48: kao D41, Krug 4 = Krug 3 (procenti 0, −5, −10, −10, −15, −20%). */
const D48_EXCEPTIONS: GoldenException[] = [
  ...setExceptions(48, 0, 0, [
    [2, 7, 8, "Z 45% × 16 = 7.2"],
    [3, 7, 8, "Z 45% × 16 = 7.2"],
    [4, 6, 7, "Z 40% × 16 = 6.4"],
  ]),
  ...setExceptions(48, 0, 3, [
    [2, 26, 27, "S 45% × 58 = 26.1"],
    [3, 26, 27, "S 45% × 58 = 26.1"],
    [4, 23, 24, "S 40% × 58 = 23.2"],
    [5, 20, 21, "S 35% × 58 = 20.3"],
  ]),
  ...setExceptions(48, 0, 5, [
    [0, 26, 27, "Incline 45% × 58 = 26.1"],
    [1, 23, 24, "Incline 40% × 58 = 23.2"],
    [2, 20, 21, "Incline 35% × 58 = 20.3"],
    [3, 20, 21, "Incline 35% × 58 = 20.3"],
    [4, 17, 18, "Incline 30% × 58 = 17.4"],
  ]),
  ...setExceptions(48, 0, 6, [
    [1, 17, 18, "A 45% × 38 = 17.1"],
    [2, 15, 16, "A 40% × 38 = 15.2"],
    [3, 15, 16, "A 40% × 38 = 15.2"],
    [4, 13, 14, "A 35% × 38 = 13.3"],
    [5, 11, 12, "A 30% × 38 = 11.4"],
  ]),
  ...setExceptions(48, 0, 7, [
    [0, 26, 27, "Bench 45% × 58 = 26.1"],
    [1, 23, 24, "Bench 40% × 58 = 23.2"],
    [2, 20, 21, "Bench 35% × 58 = 20.3"],
    [3, 20, 21, "Bench 35% × 58 = 20.3"],
    [4, 17, 18, "Bench 30% × 58 = 17.4"],
  ]),
]

/** MAXXING (D36–D48): 45 brojeva ±1, svi klasično zaokruživanje (D69-engine). */
export const ZIMSKI_MAXXING_EXCEPTIONS: GoldenException[] = [
  ...maxxingDay1Exceptions(36),
  ...maxxingDay1Exceptions(43),
  maxxingPenaltyException(39),
  maxxingPenaltyException(46),
  ...D41_EXCEPTIONS,
  ...D48_EXCEPTIONS,
]

/**
 * Izuzeci: Sistem 11 za ENDURANCE (±1) + jedna nova anomalija pauze (D33) + MAXXING (±1,
 * klasično zaokruživanje).
 */
export const ZIMSKI_EXCEPTIONS: GoldenException[] = [
  ...emomExceptions(22),
  {
    abs: 22,
    block: 4,
    set: 0,
    data: 30,
    generated: 31,
    reason: `${CLASSIC} (A 80% × 38 = 30.4)`,
  },
  ...emomExceptions(29),
  {
    abs: 29,
    block: 4,
    set: 0,
    data: 32,
    generated: 33,
    reason: `${CLASSIC} (A 85% × 38 = 32.3)`,
  },
  {
    abs: 25,
    block: 1,
    item: 1,
    data: 15,
    generated: 16,
    reason: `${CLASSIC} (A 40% × 38 = 15.2)`,
  },
  ...circuitExceptions(27),
  ...circuitExceptions(34),
  {
    abs: 33,
    block: 2,
    field: "rest",
    data: "60-90",
    generated: "60",
    reason:
      "Nova anomalija: D33 jednonožni HL ima pauzu 60–90s, D26 i Sistem 7.3 60s. Šablon ostaje 60s.",
  },
  ...ZIMSKI_MAXXING_EXCEPTIONS,
]

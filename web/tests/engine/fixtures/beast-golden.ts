// Beast ("Između leta i zime"): brojevi iz originalnog plana, D8–D55 (svi dani treninga).
// Maxevi iz Sistema 7.2. ABS ("Video ABS n") nije deo poređenja (placeholder, D17-engine).

import { down, type GoldenDay, type GoldenException, up, wave } from "./golden"

export const BEAST_MAXES = {
  AZ: 7,
  Z: 43,
  Zs: 46,
  A: 60,
  P: 60,
  Ps: 75,
  S: 83,
  B: 30,
  BUR: 22,
} as const

const WAVE = [12, 18, 24, 30, 36]
const WAVE_Z = [9, 13, 18, 22, 26]
const WAVE_REST = "talas 60/90/120/150/180"
const WAVE_REST_Z = "talas 90/120/180/210/240"

// Nedelje 2–3 ----------------------------------------------------------------

const d8 = (
  abs: number,
  week: number,
  zPeak: number,
  pPeak: number
): GoldenDay => ({
  abs,
  week,
  day: 1,
  blocks: [
    { rest: "do 150", items: ["otkaz"] },
    { rest: "do 90", items: [up(zPeak)] },
    { rest: "do 90", items: [up(pPeak, 2)] },
    { sets: 5, rest: "90", items: [18] },
    { sets: 5, rest: "60", items: [25] },
  ],
})

const d9 = (abs: number, week: number, rounds: number): GoldenDay => ({
  abs,
  week,
  day: 2,
  blocks: [{ sets: rounds, rest: "min", items: [11, 9, 12, 9, { sec: 45 }] }],
})

const d10 = (abs: number, week: number, n: number[]): GoldenDay => ({
  abs,
  week,
  day: 3,
  blocks: [
    { sets: 3, rest: "300", items: [n[0]] },
    { sets: 4, rest: "300", items: [n[1]] },
    { sets: 4, rest: "300", items: [n[2]] },
    { sets: 4, rest: "300", items: [n[3]] },
  ],
})

const d12 = (
  abs: number,
  week: number,
  azSets: number,
  ssSets: number,
  incline: number,
  rest: string
): GoldenDay => ({
  abs,
  week,
  day: 5,
  blocks: [
    { sets: azSets, rest: "240", items: ["MAX"] },
    { sets: 8, rest: "90", items: [34] },
    { sets: ssSets, rest: "180", items: [13, 18] },
    { sets: 6, rest, items: [incline, incline] },
  ],
})

const d13 = (abs: number, week: number, s1: number, s2: number): GoldenDay => ({
  abs,
  week,
  day: 6,
  blocks: [
    { sets: s1, rest: "60-90", items: [15, 15] },
    { sets: s2, rest: "60", items: [12, 12] },
  ],
})

// Nedelje 4–6 ----------------------------------------------------------------

const w4d1 = (
  abs: number,
  week: number,
  groups: number[],
  naSets: number
): GoldenDay => ({
  abs,
  week,
  day: 1,
  blocks: [
    { rest: WAVE_REST, items: [1, wave(groups, WAVE)] },
    { sets: 5, rest: "180", items: [22, 42] },
    { sets: naSets, rest: "120", items: [16, 30] },
  ],
})

const w4d2 = (abs: number, week: number, rounds: number): GoldenDay => ({
  abs,
  week,
  day: 2,
  blocks: [{ sets: rounds, rest: "min", items: [14, 11, 12, 11, { sec: 60 }] }],
})

const w4d3 = (
  abs: number,
  week: number,
  z: number,
  pSets: number,
  nSets: number,
  n: number
): GoldenDay => ({
  abs,
  week,
  day: 3,
  blocks: [
    { sets: 4, rest: "300", items: [z] },
    { sets: pSets, rest: "300", items: [53] },
    { sets: nSets, rest: "300", items: [n] },
    { sets: 5, rest: "300", items: [59] },
  ],
})

const w4d4 = (abs: number, week: number, rounds: number): GoldenDay => ({
  abs,
  week,
  day: 4,
  blocks: [
    { sets: rounds, rest: "emom 60", items: [11, 5] },
    { sets: rounds, rest: "emom 60", items: [15, 6] },
    { sets: rounds, rest: "emom 60", items: [11, 5] },
    { sets: rounds, rest: "emom 60", items: [21, 6] },
  ],
})

const w4d5 = (
  abs: number,
  week: number,
  s1: number,
  s2: number
): GoldenDay => ({
  abs,
  week,
  day: 5,
  blocks: [
    { sets: s1, rest: "60-120", items: [11, 14, 9] },
    { sets: s2, rest: "60", items: [11, 12, 14] },
  ],
})

const w4d6 = (
  abs: number,
  week: number,
  s1: number,
  s2: number
): GoldenDay => ({
  abs,
  week,
  day: 6,
  blocks: [
    { sets: s1, rest: "150-180", items: [3, 24] },
    { sets: s2, rest: "120-180", items: [14, 13, 18] },
    { sets: 6, rest: "120-180", items: [25, 21, 30] },
  ],
})

// Nedelje 7–8 ----------------------------------------------------------------

const w7d1 = (
  abs: number,
  week: number,
  groups: number[],
  peak: number
): GoldenDay => ({
  abs,
  week,
  day: 1,
  blocks: [
    {
      rest: WAVE_REST_Z,
      items: [1, wave(groups, WAVE), wave(groups, WAVE_Z)],
    },
    { rest: "do 90", items: [up(peak / 2), up(peak, 2)] },
  ],
})

const w7d2 = (abs: number, week: number, rounds: number): GoldenDay => ({
  abs,
  week,
  day: 2,
  blocks: [
    { sets: rounds, rest: "min", items: [14, 11, 12, 12, 12, { sec: 90 }] },
  ],
})

const w7d3 = (
  abs: number,
  week: number,
  s1: number,
  s2: number
): GoldenDay => ({
  abs,
  week,
  day: 3,
  blocks: [
    { sets: s1, rest: "300", items: [33, 53] },
    { sets: s2, rest: "300", items: [28, 59] },
  ],
})

const w7d4 = (abs: number, week: number, z: number, p: number): GoldenDay => ({
  abs,
  week,
  day: 4,
  blocks: [
    { rest: "min", items: [up(z), up(z)] },
    { rest: "min", items: [up(p), up(p)] },
    { rest: "min", items: [down(z), down(z)] },
    { rest: "min", items: [down(p), down(p)] },
  ],
})

const w7d5 = (
  abs: number,
  week: number,
  s1: number,
  s2: number,
  zakorak: number
): GoldenDay => ({
  abs,
  week,
  day: 5,
  blocks: [
    { sets: s1, rest: "60-120", items: [12, 15, 11, { sec: 45 }] },
    { sets: s2, rest: "60", items: [12, zakorak, 11, 12] },
  ],
})

const w7d6 = (abs: number, week: number): GoldenDay => ({
  abs,
  week,
  day: 6,
  blocks: [
    { sets: 6, rest: "180-240", items: [3, 34, 14] },
    { sets: 6, rest: "150-180", items: [17, 16, 21] },
    { sets: 6, rest: "150-180", items: [30, 25, 34] },
  ],
})

export const BEAST_GOLDEN: GoldenDay[] = [
  // Nedelja 2
  d8(8, 2, 17, 28),
  d9(9, 2, 4),
  d10(10, 2, [31, 59, 26, 63]),
  d12(12, 2, 3, 8, 25, "180"),
  d13(13, 2, 8, 5),
  // Nedelja 3
  d8(15, 3, 18, 30),
  d9(16, 3, 5),
  d10(17, 3, [33, 63, 28, 67]),
  d12(19, 3, 4, 10, 34, "240"),
  d13(20, 3, 10, 6),
  // Nedelja 4
  w4d1(22, 4, [5, 4, 3, 2, 1], 5),
  w4d2(23, 4, 5),
  w4d3(24, 4, 33, 4, 5, 28),
  w4d4(25, 4, 8),
  w4d5(26, 4, 8, 5),
  w4d6(27, 4, 6, 6),
  // Nedelja 5
  w4d1(29, 5, [4, 4, 3, 2, 2], 7),
  w4d2(30, 5, 5),
  w4d3(31, 5, 31, 4, 5, 26),
  w4d4(32, 5, 9),
  w4d5(33, 5, 9, 6),
  w4d6(34, 5, 6, 7),
  // Nedelja 6
  w4d1(36, 6, [3, 3, 3, 3, 3], 8),
  w4d2(37, 6, 6),
  w4d3(38, 6, 33, 5, 6, 28),
  w4d4(39, 6, 10),
  w4d5(40, 6, 10, 7),
  w4d6(41, 6, 7, 7),
  // Nedelja 7
  w7d1(43, 7, [5, 4, 3, 2, 1], 34),
  w7d2(44, 7, 5),
  w7d3(45, 7, 4, 5),
  w7d4(46, 7, 16, 21),
  w7d5(47, 7, 8, 6, 15),
  w7d6(48, 7),
  // Nedelja 8
  w7d1(50, 8, [3, 3, 3, 3, 3], 36),
  w7d2(51, 8, 6),
  w7d3(52, 8, 5, 6),
  w7d4(53, 8, 17, 22),
  w7d5(54, 8, 10, 7, 14),
  w7d6(55, 8),
]

/**
 * Izuzeci. Sistem 11 za Beast (Propadanje 53 = 70% Ps, D27 N 14 = 30% Zs, D48 Ps/Zs,
 * D53 vrh +1) su rešeni u šablonu (baza i `plus`), pa nisu izuzeci.
 */
export const BEAST_EXCEPTIONS: GoldenException[] = [
  {
    abs: 54,
    block: 1,
    item: 1,
    data: 14,
    generated: 15,
    reason:
      "Nova anomalija: D54 zakorak 14/n, a D47 (ista nedelja-par, Sistem 7.2: 50% B) 15. ⌈0.5 × 30⌉ = 15; 14 = 45% (verovatno greška na sajtu). Šablon ostaje 50%.",
  },
]

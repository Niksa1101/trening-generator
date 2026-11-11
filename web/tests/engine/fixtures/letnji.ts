// Golden fixture za Letnji (Sistem 7.1). Brojevi su prepisani iz originalnog plana (D8–D48);
// sam izvor (`Podaci/`) se ne commituje. Svaki broj je doslovno iz plana, a razlike u odnosu na
// engine (ceil) su u `LETNJI_EXCEPTIONS`.

import type { TestCode } from "@/lib/engine"

/** Maxevi iz test nedelje Letnjeg (Sistem 7.1). */
export const LETNJI_MAXES: Partial<Record<TestCode, number>> = {
  AZ: 11,
  Z: 45,
  Zs: 51,
  N: 35,
  A: 50,
  P: 60,
  Ps: 70,
  S: 86,
  B: 20,
}

/** Vrednost stavke: ponavljanja, šema po seriji, vreme ili "MAX". */
export type GoldenValue = number | number[] | { sec: number } | "MAX"

export interface GoldenBlock {
  /** Serije (piramide: izostavljeno, broj serija je dužina šeme). */
  sets?: number
  /** Kao `formatRest`: "300s", "120–150s", "Do 60s", "min", "EMOM 30s". */
  rest: string
  items: GoldenValue[]
}

export interface GoldenDay {
  /** Dan u originalnom planu (D8…D48). */
  planDay: number
  blocks: GoldenBlock[]
  /** "STOMAK: Video ABS n" */
  abs?: number
  /** "VIDEO: HIIT n" */
  hiit?: number
}

/** Silazna piramida n…1. */
const desc = (n: number) => Array.from({ length: n }, (_, i) => n - i)
/** Puna piramida 1…n…1 (`twice`: vrh 2×). */
const full = (n: number, twice = false) => {
  const up = Array.from({ length: n }, (_, i) => i + 1)
  return [...up, ...(twice ? [n] : []), ...up.slice(0, -1).reverse()]
}

const b = (
  sets: number,
  rest: string,
  ...items: GoldenValue[]
): GoldenBlock => ({
  sets,
  rest,
  items,
})
const pyr = (rest: string, ...items: GoldenValue[]): GoldenBlock => ({
  rest,
  items,
})

const emom8 = (rounds: number): GoldenBlock[] =>
  [9, 12, 7, 18, 7, 18, 10, 18].map((n) => b(rounds, "EMOM 30s", n))

const pairs = (
  rounds: number,
  interval: number,
  incline: number,
  bench: number
) => [
  b(rounds, `EMOM ${interval}s`, 9, 12),
  b(rounds, `EMOM ${interval}s`, 7, 17),
  b(rounds, `EMOM ${interval}s`, 7, incline),
  b(rounds, `EMOM ${interval}s`, 10, bench),
]

/** Nedelja šablona → 6 dana (šablonski dani 1–6 = D(7w−6)…D(7w−1)). */
export const LETNJI_GOLDEN: Record<number, GoldenDay[]> = {
  2: [
    {
      planDay: 8,
      abs: 1,
      blocks: [b(2, "150s", "MAX"), b(5, "300s", 36), b(5, "300s", 27)],
    },
    {
      planDay: 9,
      hiit: 1,
      blocks: [b(5, "60s", 8), b(5, "60s", 12), b(5, "45s", 10)],
    },
    {
      planDay: 10,
      abs: 1,
      blocks: [
        b(6, "180s", 18, 24),
        b(6, "180s", 14, 35),
        b(6, "180s", 13, 35),
      ],
    },
    {
      planDay: 11,
      blocks: [
        pyr("Do 60s", desc(14), desc(14)),
        pyr("Do 60s", desc(13), desc(13)),
        pyr("Do 60s", desc(15), desc(15)),
        pyr("Do 60s", desc(14), desc(14)),
      ],
    },
    {
      planDay: 12,
      hiit: 1,
      blocks: [b(5, "60s", 8), b(5, "60s", 10), b(5, "60s", 8)],
    },
    { planDay: 13, abs: 1, blocks: emom8(12) },
  ],
  3: [
    {
      planDay: 15,
      abs: 2,
      blocks: [b(3, "150s", "MAX"), b(4, "300s", 42), b(4, "300s", 32)],
    },
    {
      planDay: 16,
      hiit: 1,
      blocks: [b(6, "60s", 8), b(5, "60s", 14), b(6, "45s", 10)],
    },
    {
      planDay: 17,
      abs: 2,
      blocks: [
        b(5, "180–240s", 23, 27),
        b(5, "180–240s", 16, 39),
        b(5, "180–240s", 14, 39),
      ],
    },
    {
      planDay: 18,
      blocks: [
        pyr("Do 60s", desc(15), desc(15)),
        pyr("Do 60s", desc(14), desc(14)),
        pyr("Do 60s", desc(16), desc(16)),
        pyr("Do 60s", desc(15), desc(15)),
      ],
    },
    {
      planDay: 19,
      hiit: 1,
      blocks: [b(6, "60s", 8), b(5, "60s", 12), b(6, "60s", 8)],
    },
    { planDay: 20, abs: 2, blocks: emom8(14) },
  ],
  4: [
    {
      planDay: 22,
      abs: 3,
      blocks: [
        b(4, "120–150s", [8, 7, 6, 6]),
        b(5, "300s", 42),
        b(5, "300s", 36),
        pyr("min", full(14), full(14)),
      ],
    },
    {
      planDay: 23,
      hiit: 2,
      blocks: [b(6, "60s", 6, 6), b(6, "60s", 7, 9), b(5, "60s", 6, 8)],
    },
    {
      planDay: 24,
      abs: 3,
      blocks: [
        b(7, "120–180s", 20, 21, 22),
        b(7, "120–180s", 16, 22, 26),
        b(7, "120–180s", 14, 18, 26),
      ],
    },
    {
      planDay: 25,
      blocks: [
        pyr("min", full(14), full(14), full(14)),
        pyr("min", full(14), full(14), full(14)),
        pyr("min", full(15), full(15), full(15)),
      ],
    },
    {
      planDay: 26,
      hiit: 2,
      blocks: [
        b(6, "60s", 6, 8),
        b(5, "60s", 8, { sec: 60 }),
        b(6, "60s", 7, 7),
      ],
    },
    { planDay: 27, abs: 3, blocks: pairs(15, 45, 22, 22) },
  ],
  5: [
    {
      planDay: 29,
      abs: 4,
      blocks: [
        b(4, "120–150s", [8, 7, 6, 6]),
        b(4, "300s", 48),
        b(4, "360s", 41),
        pyr("min", full(15), full(15)),
      ],
    },
    {
      planDay: 30,
      hiit: 2,
      blocks: [b(7, "60s", 7, 6), b(6, "60s", 8, 9), b(6, "60s", 6, 8)],
    },
    {
      planDay: 31,
      abs: 4,
      blocks: [
        b(7, "120–180s", 26, 25, 22),
        b(7, "120–180s", 18, 26, 26),
        b(7, "120–180s", 14, 18, 30),
      ],
    },
    {
      planDay: 32,
      blocks: [
        pyr("min", full(15), full(15), full(15)),
        pyr("min", full(15), full(15), full(15)),
        pyr("min", full(16), full(16), full(16)),
      ],
    },
    {
      planDay: 33,
      hiit: 2,
      blocks: [
        b(6, "60s", 7, 8),
        b(5, "60s", 10, { sec: 60 }),
        b(6, "60s", 7, 8),
      ],
    },
    { planDay: 34, abs: 4, blocks: pairs(15, 40, 17, 17) },
  ],
  6: [
    {
      planDay: 36,
      abs: 5,
      blocks: [
        b(4, "120–150s", [9, 8, 7, 6]),
        b(4, "300s", [63, 48, 42, 39]),
        b(4, "360s", [46, 36, 31, 29]),
        b(5, "90–120s", 1, 10, 5),
        pyr("min", full(16), full(16)),
      ],
    },
    {
      planDay: 37,
      hiit: 3,
      blocks: [
        b(8, "30s", 6, 5),
        b(8, "30s", 6, 7, { sec: 30 }),
        b(6, "30s", 4, 5),
      ],
    },
    {
      planDay: 38,
      abs: 5,
      blocks: [
        b(9, "60–120s", 18, 18, 17),
        b(9, "60–120s", 14, 22, 17),
        b(9, "60–120s", 11, 15, 22),
      ],
    },
    {
      planDay: 39,
      blocks: [
        pyr("min", full(15, true), full(15, true), full(15, true)),
        pyr("min", full(15, true), full(15, true), full(15, true)),
        pyr("min", full(16), full(16), full(16)),
      ],
    },
    {
      planDay: 40,
      hiit: 3,
      blocks: [b(7, "30s", 6, 7), b(7, "45s", 10, 5), b(7, "30s", 5, 6)],
    },
    {
      planDay: 41,
      abs: 5,
      blocks: [b(8, "EMOM 120s", 4), ...pairs(16, 40, 17, 17)],
    },
  ],
  7: [
    {
      planDay: 43,
      abs: 6,
      blocks: [
        b(4, "150–180s", [10, 9, 8, 7]),
        b(4, "300s", [74, 42, 36, 33]),
        b(4, "360s", [51, 34, 29, 25]),
        b(5, "90–120s", 1, 12, 6),
        pyr("min", full(16), full(16)),
      ],
    },
    {
      planDay: 44,
      hiit: 3,
      blocks: [
        b(10, "30s", 7, 6),
        b(10, "30s", 7, 7, { sec: 40 }),
        b(6, "30s", 5, 6),
      ],
    },
    {
      planDay: 45,
      abs: 6,
      blocks: [
        b(10, "60–120s", 18, 18, 22),
        b(10, "60–120s", 14, 22, 17),
        b(10, "60–120s", 11, 15, 26),
      ],
    },
    {
      planDay: 46,
      blocks: [
        pyr("min", full(16), full(16), full(16)),
        pyr("min", full(16), full(16), full(16)),
        pyr("min", full(16), full(16), full(16)),
      ],
    },
    {
      planDay: 47,
      hiit: 3,
      blocks: [b(8, "30s", 6, 7), b(8, "45s", 10, 5), b(8, "30s", 5, 6)],
    },
    {
      planDay: 48,
      abs: 6,
      blocks: [b(10, "EMOM 120s", 4), ...pairs(14, 35, 17, 17)],
    },
  ],
}

/**
 * Brojevi gde plan odstupa od `⌈p × MAX⌉` (engine) za ±1: klasično zaokruživanje u ned. 4–7
 * (Sistem 1.2, 11). `source`: "sistem11" = navedeno u Sistemu 11, "nova" = isti uzrok, a nije
 * navedeno (D19-engine).
 */
export interface GoldenException {
  week: number
  /** Šablonski dan 1–6. */
  day: number
  block: number
  item: number
  /** Indeks serije u šemi (top + back-off). */
  set?: number
  /** Broj iz plana. */
  data: number
  source: "sistem11" | "nova"
  reason: string
}

const classic = "klasično zaokruživanje (Sistem 1.2)"

export const LETNJI_EXCEPTIONS: GoldenException[] = [
  {
    week: 4,
    day: 3,
    block: 0,
    item: 0,
    data: 20,
    source: "sistem11",
    reason: `D24 zgib 40% Zs = 20.4, ${classic}`,
  },
  {
    week: 4,
    day: 6,
    block: 1,
    item: 1,
    data: 17,
    source: "sistem11",
    reason: `D27 sklek 20% S = 17.2, ${classic}`,
  },
  {
    week: 5,
    day: 3,
    block: 2,
    item: 2,
    data: 30,
    source: "sistem11",
    reason: `D31 bench 35% S = 30.1, ${classic}`,
  },
  {
    week: 5,
    day: 6,
    block: 1,
    item: 1,
    data: 17,
    source: "sistem11",
    reason: `D34 sklek 20% S, ${classic}`,
  },
  {
    week: 5,
    day: 6,
    block: 2,
    item: 1,
    data: 17,
    source: "sistem11",
    reason: `D34 incline 20% S, ${classic}`,
  },
  {
    week: 5,
    day: 6,
    block: 3,
    item: 1,
    data: 17,
    source: "sistem11",
    reason: `D34 bench 20% S, ${classic}`,
  },
  {
    week: 6,
    day: 1,
    block: 2,
    item: 0,
    set: 2,
    data: 31,
    source: "sistem11",
    reason: "D36 zgib ~70% Z = 31.5 → 31",
  },
  {
    week: 6,
    day: 1,
    block: 2,
    item: 0,
    set: 3,
    data: 29,
    source: "sistem11",
    reason: `D36 zgib 65% Z = 29.25, ${classic}`,
  },
  {
    week: 6,
    day: 3,
    block: 0,
    item: 2,
    data: 17,
    source: "sistem11",
    reason: `D38 incline 20% S, ${classic}`,
  },
  {
    week: 6,
    day: 3,
    block: 1,
    item: 2,
    data: 17,
    source: "sistem11",
    reason: `D38 sklek 20% S, ${classic}`,
  },
  {
    week: 6,
    day: 6,
    block: 2,
    item: 1,
    data: 17,
    source: "nova",
    reason: `D41 sklek 20% S, ${classic} (kao D34)`,
  },
  {
    week: 6,
    day: 6,
    block: 3,
    item: 1,
    data: 17,
    source: "nova",
    reason: `D41 incline 20% S, ${classic} (kao D34)`,
  },
  {
    week: 6,
    day: 6,
    block: 4,
    item: 1,
    data: 17,
    source: "nova",
    reason: `D41 bench 20% S, ${classic} (kao D34)`,
  },
  {
    week: 7,
    day: 1,
    block: 2,
    item: 0,
    set: 2,
    data: 29,
    source: "sistem11",
    reason: `D43 zgib 65% Z = 29.25, ${classic}`,
  },
  {
    week: 7,
    day: 3,
    block: 1,
    item: 2,
    data: 17,
    source: "nova",
    reason: `D45 sklek 20% S, ${classic} (kao D38)`,
  },
  {
    week: 7,
    day: 6,
    block: 2,
    item: 1,
    data: 17,
    source: "nova",
    reason: `D48 sklek 20% S, ${classic} (kao D34)`,
  },
  {
    week: 7,
    day: 6,
    block: 3,
    item: 1,
    data: 17,
    source: "nova",
    reason: `D48 incline 20% S, ${classic} (kao D34)`,
  },
  {
    week: 7,
    day: 6,
    block: 4,
    item: 1,
    data: 17,
    source: "nova",
    reason: `D48 bench 20% S, ${classic} (kao D34)`,
  },
]

// Primeri iz Sistema 10 i 11 preko `expandBlock` (bez šablona).
import { describe, expect, it } from "vitest"

import {
  type BlockSpec,
  expandBlock,
  type GeneratedBlock,
  maxTable,
  type MaxTable,
} from "@/lib/engine"

// Maxevi iz podataka (Sistem 7.1, 7.2, 7.3).
const LETNJI = maxTable({
  AZ: 11,
  Z: 45,
  Zs: 51,
  N: 35,
  A: 50,
  P: 60,
  Ps: 70,
  S: 86,
  B: 20,
})
const BEAST = maxTable({
  AZ: 7,
  Z: 43,
  Zs: 46,
  A: 60,
  P: 60,
  Ps: 75,
  S: 83,
  B: 30,
  BUR: 22,
})
const ZIMSKI = maxTable({
  AZ: 3,
  Z: 16,
  Zs: 21,
  N: 15,
  A: 38,
  P: 40,
  Ps: 47,
  S: 58,
  B: 30,
})

/** Brojevi po stavkama: `reps` ili cela šema. */
const numbers = (b: GeneratedBlock) =>
  b.items.map((i) => i.reps ?? i.repsScheme)

interface Case {
  challenge: string
  day: number
  plan: string
  maxes: MaxTable
  spec: BlockSpec
  expected: (number | number[] | null)[]
}

const fixed = { kind: "fiksna", sec: 300 } as const

const CASES: Case[] = [
  {
    challenge: "Letnji",
    day: 10,
    plan: "Zgib 18 + Propadanje 24",
    maxes: LETNJI,
    spec: {
      kind: "superset",
      sets: 6,
      items: [
        { exercise: "zgib", pct: 0.4 },
        { exercise: "propadanje", pct: 0.4 },
      ],
      rest: { kind: "fiksna", sec: 180 },
    },
    expected: [18, 24],
  },
  {
    challenge: "Letnji",
    day: 13,
    plan: "Australijski 10",
    maxes: LETNJI,
    spec: {
      kind: "emom",
      intervalSec: 30,
      rounds: 12,
      items: [{ exercise: "australijski_zgib", pct: 0.2 }],
    },
    expected: [10],
  },
  {
    challenge: "Letnji",
    day: 29,
    plan: "Zgib 4 × 41",
    maxes: LETNJI,
    spec: {
      kind: "ravne",
      sets: 4,
      item: { exercise: "zgib", pct: 0.9 },
      rest: { kind: "fiksna", sec: 360 },
    },
    expected: [41],
  },
  {
    challenge: "Letnji",
    day: 36,
    plan: "Propadanje 63 (90% Ps)",
    maxes: LETNJI,
    spec: {
      kind: "ravne",
      sets: 1,
      item: { exercise: "propadanje", base: "Ps", pct: 0.9 },
      rest: fixed,
    },
    expected: [63],
  },
  {
    challenge: "Između",
    day: 10,
    plan: "Zgib 3 × 31",
    maxes: BEAST,
    spec: {
      kind: "ravne",
      sets: 3,
      item: { exercise: "zgib", pct: 0.7 },
      rest: fixed,
    },
    expected: [31],
  },
  {
    challenge: "Između",
    day: 10,
    plan: "Neutralni 26 (60% Z)",
    maxes: BEAST,
    spec: {
      kind: "ravne",
      sets: 4,
      item: { exercise: "neutralni_zgib", base: "Z", pct: 0.6 },
      rest: fixed,
    },
    expected: [26],
  },
  {
    challenge: "Između",
    day: 22,
    plan: "Prop. na šipci 12/18/24/30/36",
    maxes: BEAST,
    spec: {
      kind: "talas",
      groups: [1, 1, 1, 1, 1],
      pcts: [0.2, 0.3, 0.4, 0.5, 0.6],
      items: [
        { exercise: "apsolutni_zgib", fixedReps: 1 },
        { exercise: "propadanje_na_sipci" },
      ],
      rest: { perRepSec: 5 },
    },
    expected: [1, [12, 18, 24, 30, 36]],
  },
  {
    challenge: "Između",
    day: 43,
    plan: "Zgib 9/13/18/22/26",
    maxes: BEAST,
    spec: {
      kind: "talas",
      groups: [1, 1, 1, 1, 1],
      pcts: [0.2, 0.3, 0.4, 0.5, 0.6],
      items: [{ exercise: "zgib" }],
      rest: { perRepSec: 5 },
    },
    expected: [[9, 13, 18, 22, 26]],
  },
  {
    challenge: "Između",
    day: 25,
    plan: "Burpi 6 / burpi sa sklekom 5",
    maxes: BEAST,
    spec: {
      kind: "emom",
      intervalSec: 60,
      rounds: 8,
      items: [
        { exercise: "burpi", pct: 0.25 },
        { exercise: "burpi_sa_sklekom", pct: 0.2 },
      ],
    },
    expected: [6, 5],
  },
  {
    challenge: "Zimski",
    day: 8,
    plan: "Propadanje 20/18/16/14/12",
    maxes: ZIMSKI,
    spec: {
      kind: "silazne",
      from: 0.5,
      to: 0.3,
      item: { exercise: "propadanje" },
      rest: { kind: "minimalna" },
    },
    expected: [[20, 18, 16, 14, 12]],
  },
  {
    challenge: "Zimski",
    day: 22,
    plan: "Zgib 17/15/13 (80/70/60% Zs)",
    maxes: ZIMSKI,
    spec: {
      kind: "top_backoff",
      top: { exercise: "zgib", base: "Zs", pct: 0.8 },
      backoff: [0.7, 0.6],
      backoffBase: "Zs",
      rest: { kind: "fiksna", sec: 180 },
    },
    expected: [[17, 15, 13]],
  },
  {
    challenge: "Zimski",
    day: 18,
    plan: "Incline 38",
    maxes: ZIMSKI,
    spec: {
      kind: "ravne",
      sets: 4,
      item: { exercise: "incline_sklek", pct: 0.65 },
      rest: { kind: "fiksna", sec: 120 },
    },
    expected: [38],
  },
]

describe("Sistem 11: Primeri provere", () => {
  it.each(CASES)("$challenge D$day: $plan", ({ maxes, spec, expected }) => {
    expect(numbers(expandBlock(spec, maxes))).toEqual(expected)
  })
})

describe("Sistem 11: Lista izuzetaka (ceil daje ±1 ili alternativna baza)", () => {
  // [opis, spec, maxes, broj u planu, broj iz engine-a (ceil)]
  const EXCEPTIONS: [string, BlockSpec, MaxTable, number, number][] = [
    ["Letnji D24 zgib 40% Zs (20.4)", rv("zgib", 0.4, "Zs"), LETNJI, 20, 21],
    ["Letnji D27 sklek 20% S (17.2)", rv("sklek", 0.2), LETNJI, 17, 18],
    ["Letnji D31 bench 35% S (30.1)", rv("bench_dips", 0.35), LETNJI, 30, 31],
    ["Letnji D36 zgib ~70% Z (31.5)", rv("zgib", 0.7), LETNJI, 31, 32],
    ["Letnji D36 zgib 65% Z (29.25)", rv("zgib", 0.65), LETNJI, 29, 30],
    ["Zimski D22 sklek EMOM 35% S (20.3)", rv("sklek", 0.35), ZIMSKI, 20, 21],
    ["Zimski D29 sklek 40% S (23.2)", rv("sklek", 0.4), ZIMSKI, 23, 24],
    ["Zimski D22 A 80% (30.4)", rv("australijski_zgib", 0.8), ZIMSKI, 30, 31],
    ["Zimski D29 A 85% (32.3)", rv("australijski_zgib", 0.85), ZIMSKI, 32, 33],
    ["Zimski D25 A 40% (15.2)", rv("australijski_zgib", 0.4), ZIMSKI, 15, 16],
  ]

  it.each(EXCEPTIONS)("%s: plan %#", (_, spec, maxes, plan, engine) => {
    const got = expandBlock(spec, maxes).items[0].reps
    expect(got).toBe(engine)
    expect(Math.abs((got ?? 0) - plan)).toBeLessThanOrEqual(1)
  })

  // Izuzeci koje alternativna baza (Zs/Ps) objašnjava tačno.
  it.each<[string, BlockSpec, MaxTable, number]>([
    ["Letnji D36 zgib 90% Zs", rv("zgib", 0.9, "Zs"), LETNJI, 46],
    ["Letnji D43 propadanje 105% Ps", rv("propadanje", 1.05, "Ps"), LETNJI, 74],
    ["Letnji D43 zgib 100% Zs", rv("zgib", 1, "Zs"), LETNJI, 51],
    ["Letnji D31 zgib 50% Zs", rv("zgib", 0.5, "Zs"), LETNJI, 26],
    ["Letnji D31 propadanje 35% Ps", rv("propadanje", 0.35, "Ps"), LETNJI, 25],
    ["Između D24 propadanje 70% Ps", rv("propadanje", 0.7, "Ps"), BEAST, 53],
    ["Između D27 neutralni 30% Zs", rv("neutralni_zgib", 0.3, "Zs"), BEAST, 14],
    ["Između D48 P 45% Ps", rv("propadanje", 0.45, "Ps"), BEAST, 34],
    ["Između D48 Z 30% Zs", rv("zgib", 0.3, "Zs"), BEAST, 14],
    ["Između D48 N 35% Zs", rv("neutralni_zgib", 0.35, "Zs"), BEAST, 17],
  ])("%s = %s", (_, spec, maxes, plan) => {
    expect(expandBlock(spec, maxes).items[0].reps).toBe(plan)
  })
})

function rv(
  exercise:
    | "zgib"
    | "sklek"
    | "bench_dips"
    | "australijski_zgib"
    | "propadanje"
    | "neutralni_zgib",
  pct: number,
  base?: "Zs" | "Ps"
): BlockSpec {
  return {
    kind: "ravne",
    sets: 1,
    item: { exercise, pct, ...(base ? { base } : {}) },
    rest: { kind: "auto" },
  }
}

describe("Sistem 10: blok 1, dan 1 za Z 20, P 30, AZ 5", () => {
  const maxes = maxTable({ Z: 20, P: 30, AZ: 5 })
  const day = (sets: {
    az: number
    p: [number, number]
    z: [number, number]
  }) => [
    expandBlock(
      {
        kind: "ravne",
        sets: sets.az,
        item: { exercise: "apsolutni_zgib", max: true },
        rest: { kind: "fiksna", sec: 150 },
      },
      maxes
    ),
    expandBlock(
      {
        kind: "ravne",
        sets: sets.p[0],
        item: { exercise: "propadanje", pct: sets.p[1] },
        rest: { kind: "auto" },
      },
      maxes
    ),
    expandBlock(
      {
        kind: "ravne",
        sets: sets.z[0],
        item: { exercise: "zgib", pct: sets.z[1] },
        rest: { kind: "auto" },
      },
      maxes
    ),
  ]

  it("ned. 2: AZ 2×MAX, 5×18, 5×12 (300s)", () => {
    const [az, p, z] = day({ az: 2, p: [5, 0.6], z: [5, 0.6] })
    expect([az.sets, az.items[0].reps, az.items[0].note, az.restSec]).toEqual([
      2,
      5,
      "MAX",
      150,
    ])
    expect([p.sets, p.items[0].reps, p.restSec]).toEqual([5, 18, 300])
    expect([z.sets, z.items[0].reps, z.restSec]).toEqual([5, 12, 300])
  })

  it("ned. 3: AZ 3×MAX, 4×21, 4×14", () => {
    const [az, p, z] = day({ az: 3, p: [4, 0.7], z: [4, 0.7] })
    expect([az.sets, az.items[0].reps]).toEqual([3, 5])
    expect([p.sets, p.items[0].reps]).toEqual([4, 21])
    expect([z.sets, z.items[0].reps]).toEqual([4, 14])
  })
})

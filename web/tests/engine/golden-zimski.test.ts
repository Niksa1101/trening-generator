// Golden: Zimski šablon (Sistem 7.3) preko `expandBlocks` (šablonski dani 1:1, bez rasporeda)
// upoređen sa originalnim planom (D8–D34), + strukturni testovi faze Intenzitet (PRD §3.2).
import { describe, expect, it } from "vitest"

import {
  expandBlocks,
  type GeneratedBlock,
  ladderPeakByPercent,
  maxTable,
  reps,
  triangular,
  type TemplateDay,
  type TemplateWeek,
} from "@/lib/engine"
import { isPlaceholder } from "@/lib/engine/templates/common"
import { blockItems, isHeavyGripBlock } from "@/lib/engine/templates/helpers"
import { ZIMSKI_WEEKS } from "@/lib/engine/templates/zimski"

import {
  applyExceptions,
  down,
  type GoldenBlock,
  normalizeBlock,
  up,
} from "./fixtures/golden"
import {
  ZIMSKI_EXCEPTIONS,
  ZIMSKI_GOLDEN,
  ZIMSKI_MAXES,
} from "./fixtures/zimski-golden"

const MAXES = maxTable(ZIMSKI_MAXES)

function templateDay(week: number, day: number): TemplateDay {
  const d = ZIMSKI_WEEKS.find((w) => w.index === week)?.days.find(
    (x) => x.day === day
  )
  if (!d) throw new Error(`Nema nedelje ${week}, dana ${day}`)
  return d
}

const generate = (day: TemplateDay, maxes = MAXES): GeneratedBlock[] =>
  expandBlocks(day.blocks, maxes, { template: "zimski" })

const training = (blocks: GeneratedBlock[]) =>
  blocks.filter((b) => b.meta.placeholder !== true)

function compare(blocks: GeneratedBlock[], expected: GoldenBlock[]) {
  expect(blocks).toHaveLength(expected.length)
  const actual = blocks.map((b, i) =>
    normalizeBlock(b, expected[i].sets !== undefined)
  )
  expect(actual).toEqual(expected)
}

describe("Zimski golden (Podaci, D8–D34)", () => {
  it("pokriva sve dane treninga iz podataka (24)", () => {
    expect(ZIMSKI_GOLDEN).toHaveLength(24)
    const dataWeeks = ZIMSKI_WEEKS.filter((w) => w.index <= 5)
    expect(dataWeeks.flatMap((w) => w.days)).toHaveLength(24)
  })

  it.each(
    ZIMSKI_GOLDEN.map((d) => [`D${d.abs} (ned. ${d.week}, dan ${d.day})`, d])
  )("%s", (_, golden) => {
    const expected = applyExceptions(golden, ZIMSKI_EXCEPTIONS)
    compare(
      training(generate(templateDay(golden.week, golden.day))),
      expected.blocks
    )
  })

  it("izuzeci: brojevi ±1 (klasično zaokruživanje, Sistem 11), samo u Endurance", () => {
    for (const e of ZIMSKI_EXCEPTIONS) {
      const day = ZIMSKI_GOLDEN.find((d) => d.abs === e.abs)
      expect(day?.week).toBeGreaterThanOrEqual(4)
      if (e.field !== "rest")
        expect(Number(e.generated) - Number(e.data)).toBe(1)
    }
    expect(ZIMSKI_EXCEPTIONS).toHaveLength(16)
  })
})

describe("Zimski šablon: struktura", () => {
  it("nedelje 2–7, 6 dana, faze adaptation/endurance/intenzitet", () => {
    expect(ZIMSKI_WEEKS.map((w) => [w.index, w.phase])).toEqual([
      [2, "adaptation"],
      [3, "adaptation"],
      [4, "endurance"],
      [5, "endurance"],
      [6, "intenzitet"],
      [7, "intenzitet"],
    ])
    for (const w of ZIMSKI_WEEKS) {
      expect(w.rounding).toBe("ceil")
      expect(w.days.map((d) => d.day)).toEqual([1, 2, 3, 4, 5, 6])
    }
  })

  it("prioriteti: Dan 1, Dan 4, pa Dan 6 / Dan 3 (PRD F3.4)", () => {
    const upper = (w: TemplateWeek) =>
      w.days
        .filter((d) => d.role === "upper")
        .sort((a, b) => a.priority - b.priority)
        .map((d) => d.day)
    for (const w of ZIMSKI_WEEKS) expect(upper(w)).toEqual([1, 4, 6, 3])
  })

  it("heavyGrip: top ≥ 80% Zs i myo od ned. 4; nema AZ", () => {
    for (const w of ZIMSKI_WEEKS) {
      const heavy = w.days.filter((d) => d.heavyGrip).map((d) => d.day)
      expect(heavy).toEqual(w.index >= 4 ? [1, 4] : [])
      for (const d of w.days) {
        expect(d.heavyGrip).toBe(d.blocks.some(isHeavyGripBlock))
        for (const b of d.blocks)
          for (const i of blockItems(b))
            expect(i.exercise).not.toBe("apsolutni_zgib")
      }
    }
  })

  it("ABS-HIIT posle dana nogu; od ned. 4 dva kruga sa pauzom 2–3 min", () => {
    for (const w of ZIMSKI_WEEKS) {
      for (const d of w.days) {
        const ph = d.blocks.filter(isPlaceholder)
        expect(ph).toHaveLength(d.role === "noge" ? 1 : 0)
        if (d.role !== "noge") continue
        const last = d.blocks[d.blocks.length - 1]
        expect(last.kind).toBe("hiit")
        if (last.kind === "hiit")
          expect(last.level).toBe(Math.ceil((w.index - 1) / 2))
        expect(last.meta).toMatchObject({
          placeholder: true,
          combo: true,
          template: "zimski",
          templateWeek: w.index,
        })
        if (w.index >= 4)
          expect(last.meta).toMatchObject({
            circuits: 2,
            circuitRestSec: 120,
            circuitRestMaxSec: 180,
          })
        else expect(last.meta?.circuits).toBeUndefined()
      }
    }
    const [gen] = generate(templateDay(4, 2)).filter(
      (b) => b.meta.placeholder === true
    )
    expect([gen.kind, gen.label, gen.items]).toEqual(["hiit", "HIIT 2", []])
  })

  it("EMOM kružni: svaka vežba na svoj minut (meta.circuit)", () => {
    const [b] = generate(templateDay(4, 6))
    expect(b.kind).toBe("emom")
    expect(b.label).toBe("EMOM kružni ×5")
    expect(b.emomIntervalSec).toBe(60)
    expect(b.meta.circuit).toBe(true)
  })

  it("tempo: 30X0 u ned. 2, 20X0 od ned. 3", () => {
    expect(generate(templateDay(2, 1))[0].meta.tempo).toBe("30X0")
    expect(generate(templateDay(3, 1))[0].meta.tempo).toBe("20X0")
    expect(generate(templateDay(6, 1))[0].meta.tempo).toBe("20X0")
  })
})

// ---------------------------------------------------------------------------
// Faza Intenzitet (ned. 6–7): nema podataka, provera po PRD §3.2
// ---------------------------------------------------------------------------

/** Očekivano za maxeve iz Sistema 7.3 (Z 16, Zs 21, N 15, A 38, P 40, S 58, B 30), ceil. */
const INTENZITET: Record<number, Record<number, GoldenBlock[]>> = {
  6: {
    1: [
      { sets: 4, rest: "180", items: [9] }, // tempo 55% Z
      { sets: 8, rest: "emom 60", items: [16] }, // P 40%
      { sets: 3, rest: "240", items: [[19, 17, 15]] }, // 90/80/70% Zs
      { sets: 8, rest: "emom 60", items: [24] }, // S 40%
      { sets: 3, rest: "240", items: [[35, 31, 27]] }, // A 90/80/70%
      { sets: 8, rest: "emom 60", items: [24] }, // Incline 40% S
    ],
    2: [
      { sets: 6, rest: "60-90", items: [14, 11] },
      { sets: 5, rest: "60-90", items: [8, 6] },
      { sets: 6, rest: "30", items: [11] },
      { sets: 3, rest: "60", items: [{ sec: 100 }] },
    ],
    3: [
      { sets: 4, rest: "active", items: [up(6)] },
      { sets: 3, rest: "active", items: [up(7)] },
      { sets: 4, rest: "active", items: [up(8)] },
      { sets: 3, rest: "active", items: [up(8)] },
      { rest: "active", items: [[5, 4, 3, 2, 1]] },
    ],
    4: [
      { sets: 4, rest: "active", items: [[19, 17, 15, 13]], tail: [3, 2] },
      { sets: 4, rest: "active", items: [9, 21] },
      { rest: "min", items: [down(9), down(9)] },
      { rest: "active", items: [[6, 5, 4, 3, 2, 1]] },
    ],
    5: [
      { sets: 6, rest: "60-90", items: [11, 14] },
      { sets: 6, rest: "60", items: [14] },
      { sets: 4, rest: "60", items: [8] },
    ],
    6: [{ sets: 7, rest: "emom 60", items: [7, 18, 7, 27, 7, 24, 18, 24] }],
  },
  7: {
    1: [
      { sets: 4, rest: "180", items: [9] },
      { sets: 8, rest: "emom 60", items: [16] },
      { sets: 4, rest: "240", items: [[20, 18, 16, 14]] }, // 95/85/75/65% Zs
      { sets: 8, rest: "emom 60", items: [24] },
      { sets: 4, rest: "240", items: [[37, 33, 29, 25]] },
      { sets: 8, rest: "emom 60", items: [24] },
    ],
    2: [
      { sets: 7, rest: "60-90", items: [14, 11] },
      { sets: 6, rest: "60-90", items: [8, 6] },
      { sets: 6, rest: "30", items: [12] },
      { sets: 2, rest: "60", items: [{ sec: 120 }] },
    ],
    3: [
      { sets: 4, rest: "active", items: [up(7)] },
      { sets: 3, rest: "active", items: [up(8)] },
      { sets: 4, rest: "active", items: [up(9)] },
      { sets: 3, rest: "active", items: [up(9)] },
      { rest: "active", items: [[5, 4, 3, 2, 1]] },
    ],
    4: [
      { sets: 4, rest: "active", items: [[20, 18, 16, 14]], tail: [3, 2] },
      { sets: 4, rest: "active", items: [10, 23] },
      { rest: "min", items: [down(10), down(10)] },
      { rest: "active", items: [[6, 5, 4, 3, 2, 1]] },
    ],
    5: [
      { sets: 7, rest: "60-90", items: [11, 14] },
      { sets: 6, rest: "60", items: [15] },
      { sets: 4, rest: "60", items: [9] },
    ],
    6: [{ sets: 7, rest: "emom 60", items: [8, 20, 8, 29, 8, 27, 19, 27] }],
  },
}

const DAYS = [6, 7].flatMap((w) =>
  [1, 2, 3, 4, 5, 6].map((d) => [`ned. ${w}, dan ${d}`, w, d] as const)
)

describe("Zimski Intenzitet (PRD §3.2)", () => {
  it.each(DAYS)("%s: brojevi za maxeve iz 7.3", (_, w, d) => {
    compare(training(generate(templateDay(w, d))), INTENZITET[w][d])
  })

  it("procenti iz PRD tabele (planirani, pre plafona)", () => {
    const pcts = (w: number, d: number) =>
      training(generate(templateDay(w, d))).map((b) =>
        b.meta.setFormulas
          ? b.meta.setFormulas["0"].map((f) => f.plannedPct)
          : b.items.map((i) => i.plannedPct)
      )
    expect(pcts(6, 1)).toEqual([
      [0.55],
      [0.4],
      [0.9, 0.8, 0.7],
      [0.4],
      [0.9, 0.8, 0.7],
      [0.4],
    ])
    expect(pcts(7, 1)[2]).toEqual([0.95, 0.85, 0.75, 0.65])
    expect(pcts(7, 1)[4]).toEqual([0.95, 0.85, 0.75, 0.65])
    expect(pcts(6, 4)[0]).toEqual([0.9, 0.8, 0.7, 0.6])
    expect(pcts(7, 4)[0]).toEqual([0.95, 0.85, 0.75, 0.65])
    expect(pcts(6, 4)[1]).toEqual([0.6, 0.55])
    expect(pcts(7, 4)[1]).toEqual([0.65, 0.6])
    expect(pcts(6, 6)[0]).toEqual([0.4, 0.45, 0.45, 0.45, 0.45, 0.4, 0.45, 0.4])
    // ned. 7: svi +5%
    expect(pcts(7, 6)[0]).toEqual([0.45, 0.5, 0.5, 0.5, 0.5, 0.45, 0.5, 0.45])
  })

  it("top serije od Zs (zgib) i myo od Zs; pauza 240s za ≥ 90%", () => {
    for (const w of [6, 7]) {
      const d1 = generate(templateDay(w, 1))
      expect(d1[2].meta.setFormulas?.["0"].every((f) => f.base === "Zs")).toBe(
        true
      )
      expect([d1[2].restSec, d1[4].restSec, d1[0].restSec]).toEqual([
        240, 240, 180,
      ])
      const [myo] = generate(templateDay(w, 4))
      expect(myo.items[0].baseCode).toBe("Zs")
      expect(myo.meta.myoTail).toEqual([3, 2])
      expect(myo.items[0].note).toMatch(/\+3\+2/)
    }
  })

  it("JR/ladder vrh: najveći n sa n(n+1)/2 ≤ ⌈p × MAX⌉ (+1 u ned. 7)", () => {
    for (const P of [25, 40, 61]) {
      for (const S of [30, 58, 97]) {
        const maxes = maxTable({ ...ZIMSKI_MAXES, P, S })
        for (const w of [6, 7]) {
          const blocks = training(generate(templateDay(w, 3), maxes)).filter(
            (b) => b.kind === "jr" || b.kind === "ladder"
          )
          expect(blocks).toHaveLength(4)
          for (const b of blocks) {
            const pk = b.meta.peak
            if (!pk || pk.target === undefined) throw new Error("nema vrha")
            const p = b.items[0].plannedPct ?? 0
            const max = b.items[0].baseValue ?? 0
            const target = reps(p, max)
            expect(pk.target).toBe(target) // ceil
            const n = ladderPeakByPercent(p, max)
            expect(triangular(n)).toBeLessThanOrEqual(target)
            expect(triangular(n + 1)).toBeGreaterThan(target)
            expect(pk.value).toBe(n + (w === 7 ? 1 : 0))
            expect(b.items[0].repsScheme).toEqual(up(pk.value))
          }
        }
      }
    }
  })

  it("svaka stavka sa procentom je ⌈p × MAX⌉ (ceil, PRD D4)", () => {
    const maxes = maxTable({ ...ZIMSKI_MAXES, Z: 23, Zs: 27, A: 41, S: 67 })
    for (const w of [6, 7]) {
      for (const d of [1, 2, 4, 5, 6]) {
        for (const b of training(generate(templateDay(w, d), maxes))) {
          const formulas = b.meta.setFormulas?.["0"]
          if (formulas) {
            const scheme = b.items[0].repsScheme ?? []
            formulas.forEach((f, i) =>
              expect(scheme[i]).toBe(Math.ceil(f.pct * f.baseValue - 1e-9))
            )
            continue
          }
          for (const i of b.items) {
            if (i.reps === null || i.pct === null || i.baseValue === null)
              continue
            expect(i.reps).toBe(reps(i.pct, i.baseValue))
          }
        }
      }
    }
  })
})

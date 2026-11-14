// Golden: Zimski šablon (Sistem 7.3) preko `expandBlocks` (šablonski dani 1:1, bez rasporeda)
// upoređen sa originalnim planom: svih 36 dana treninga D8–D48 (Adaptation, Endurance, MAXXING),
// + strukturni testovi novih MAXXING konstrukcija (TH/BH, penalty, piramida 1-N-N-1, EMOM po krugovima).
import { describe, expect, it } from "vitest"

import {
  expandBlocks,
  type GeneratedBlock,
  maxTable,
  peakBySumPct,
  pyramidSum,
  reps,
  type TemplateDay,
  type TemplateWeek,
} from "@/lib/engine"
import { isPlaceholder } from "@/lib/engine/templates/common"
import { blockItems, isHeavyGripBlock } from "@/lib/engine/templates/helpers"
import { ZIMSKI_WEEKS } from "@/lib/engine/templates/zimski"

import {
  applyExceptions,
  type GoldenBlock,
  normalizeBlock,
} from "./fixtures/golden"
import {
  ZIMSKI_EXCEPTIONS,
  ZIMSKI_GOLDEN,
  ZIMSKI_MAXES,
  ZIMSKI_MAXXING_EXCEPTIONS,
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

describe("Zimski golden (Podaci, D8–D48)", () => {
  it("pokriva sve dane treninga iz podataka (36, od toga 12 MAXXING)", () => {
    expect(ZIMSKI_GOLDEN).toHaveLength(36)
    expect(ZIMSKI_WEEKS.flatMap((w) => w.days)).toHaveLength(36)
    expect(ZIMSKI_GOLDEN.filter((d) => d.week >= 6).map((d) => d.abs)).toEqual([
      36, 37, 38, 39, 40, 41, 43, 44, 45, 46, 47, 48,
    ])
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

  it("izuzeci: brojevi +1 (klasično zaokruživanje, Sistem 11), samo u Endurance i MAXXING", () => {
    for (const e of ZIMSKI_EXCEPTIONS) {
      const day = ZIMSKI_GOLDEN.find((d) => d.abs === e.abs)
      expect(day?.week).toBeGreaterThanOrEqual(4)
      if (e.field !== "rest")
        expect(Number(e.generated) - Number(e.data)).toBe(1)
    }
    expect(ZIMSKI_EXCEPTIONS).toHaveLength(16 + 45)
  })

  it("MAXXING izuzeci: 45, svi brojevi (ne pauze), po danu D36 2, D39 1, D41 17, D43 2, D46 1, D48 22", () => {
    expect(ZIMSKI_MAXXING_EXCEPTIONS).toHaveLength(45)
    const byDay = new Map<number, number>()
    for (const e of ZIMSKI_MAXXING_EXCEPTIONS) {
      expect(e.field).toBeUndefined()
      expect(e.reason).toMatch(/klasično zaokruživanje/)
      byDay.set(e.abs, (byDay.get(e.abs) ?? 0) + 1)
    }
    expect(Object.fromEntries(byDay)).toEqual({
      36: 2,
      39: 1,
      41: 17,
      43: 2,
      46: 1,
      48: 22,
    })
  })
})

describe("Zimski šablon: struktura", () => {
  it("nedelje 2–7, 6 dana, faze adaptation/endurance/maxxing (bez dizajnirane faze)", () => {
    expect(ZIMSKI_WEEKS.map((w) => [w.index, w.phase])).toEqual([
      [2, "adaptation"],
      [3, "adaptation"],
      [4, "endurance"],
      [5, "endurance"],
      [6, "maxxing"],
      [7, "maxxing"],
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

  it("heavyGrip: top ≥ 80% Zs i myo / penalty od ned. 4; nema AZ", () => {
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
    for (const w of [6, 7]) {
      expect(templateDay(w, 4).blocks[0].kind).toBe("penalty")
      expect(templateDay(w, 1).blocks[0].kind).toBe("top_backoff")
    }
  })

  it("ABS-HIIT posle dana nogu; 2 kruga sa pauzom 2–3 min u ned. 4, 5 i 7 (ned. 6: 1 krug, D37/D40)", () => {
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
        if ([4, 5, 7].includes(w.index))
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

  it("EMOM kružni: svaka vežba na svoj minut (meta.circuit); pauza posle kruga samo u Endurance", () => {
    const [b] = generate(templateDay(4, 6))
    expect(b.kind).toBe("emom")
    expect(b.label).toBe("EMOM kružni ×5")
    expect(b.emomIntervalSec).toBe(60)
    expect(b.meta.circuit).toBe(true)
    expect(b.meta.circuitRestText).toMatch(/1–2 min/)
    const [m] = generate(templateDay(7, 6))
    expect(m.label).toBe("EMOM kružni ×6")
    expect(m.meta.circuit).toBe(true)
    expect(m.meta.circuitRestText).toBeUndefined()
  })

  it("tempo: 30X0 u ned. 2, 20X0 u ned. 3–5; MAXXING nema tempo", () => {
    expect(generate(templateDay(2, 1))[0].meta.tempo).toBe("30X0")
    expect(generate(templateDay(3, 1))[0].meta.tempo).toBe("20X0")
    expect(generate(templateDay(5, 1))[0].meta.tempo).toBe("20X0")
    for (const w of [6, 7])
      for (const d of [1, 2, 3, 4, 5, 6])
        expect(templateDay(w, d).blocks.some((b) => b.kind === "tempo")).toBe(
          false
        )
  })
})

// ---------------------------------------------------------------------------
// MAXXING konstrukcije (D69-engine): pravila za druge maxeve
// ---------------------------------------------------------------------------

describe("MAXXING: TH/BH (delovi serije sa izdržajem)", () => {
  it("D36: 3 × (4 + 5s TH + 3 + 5s TH + 2), pa BH; delovi odozdo od 10% Z, korak ⌈5% × Z⌉", () => {
    const d1 = generate(templateDay(6, 1))
    for (const [i, code, where] of [
      [2, "TH", "gore"],
      [4, "BH", "dole"],
    ] as const) {
      const b = d1[i]
      expect(b.kind).toBe("th_bh")
      expect(b.sets).toBe(3)
      expect(b.restSec).toBe(180)
      expect(b.meta.holds).toEqual({ code, sec: 5, position: where })
      expect(b.items).toHaveLength(1)
      const it0 = b.items[0]
      expect([it0.exerciseCode, it0.baseCode, it0.pct, it0.plannedPct]).toEqual(
        ["zgib", "Z", 0.1, 0.1]
      )
      expect(it0.repsScheme).toEqual([4, 3, 2])
      expect(it0.reps).toBeNull()
      expect(it0.note).toBe(`4 + 5s ${code} + 3 + 5s ${code} + 2`)
      expect(b.meta.descending).toEqual({
        pTop: 0.2,
        pBottom: 0.1,
        stepPct: 0.05,
        stepReps: 1,
      })
      expect(b.text).toMatch(new RegExp(`${code}: izdržaj ${where} 5s`))
    }
  })

  it("delovi se skaliraju sa Z (Sistem 1.3), broj delova ostaje 3", () => {
    for (const [Z, parts] of [
      [5, [3, 2, 1]],
      [23, [7, 5, 3]],
      [40, [8, 6, 4]],
    ] as const) {
      const b = generate(templateDay(7, 1), maxTable({ ...ZIMSKI_MAXES, Z }))[2]
      expect(b.items[0].repsScheme).toEqual(parts)
      const bottom = reps(0.1, Z)
      const step = reps(0.05, Z)
      expect(b.items[0].repsScheme).toEqual([
        bottom + 2 * step,
        bottom + step,
        bottom,
      ])
    }
  })
})

describe("MAXXING: penalty serije", () => {
  it("D39/D46: zgib odozdo 70% (80%) Zs, korak ⌈15% × Zs⌉; kaznena serija sklek 40% S; 120s", () => {
    for (const [w, bottom, scheme] of [
      [6, 0.7, [27, 23, 19, 15]],
      [7, 0.8, [29, 25, 21, 17]],
    ] as const) {
      const [b] = generate(templateDay(w, 4))
      expect(b.kind).toBe("penalty")
      expect(b.sets).toBe(4)
      expect([b.restKind, b.restSec]).toEqual(["fiksna", 120])
      expect(b.meta.penalty).toEqual({ position: 1, trigger: "secenje" })
      expect(b.text).toMatch(/presečeš seriju/)
      const [main, pen] = b.items
      expect([main.exerciseCode, main.baseCode, main.pct]).toEqual([
        "zgib",
        "Zs",
        bottom,
      ])
      expect(main.repsScheme).toEqual(scheme)
      expect(b.meta.descending?.stepReps).toBe(4)
      expect([pen.exerciseCode, pen.baseCode, pen.pct, pen.reps]).toEqual([
        "sklek",
        "S",
        0.4,
        24,
      ])
      expect(pen.note).toMatch(/kaznena serija/)
      // iznad maxa: prva serija > Zs
      expect(scheme[0]).toBeGreaterThan(ZIMSKI_MAXES.Zs)
    }
  })

  it("za druge maxeve: dno ⌈p × Zs⌉ + k × ⌈15% × Zs⌉", () => {
    for (const Zs of [8, 30, 55]) {
      const [b] = generate(templateDay(6, 4), maxTable({ ...ZIMSKI_MAXES, Zs }))
      const bottom = reps(0.7, Zs)
      const step = reps(0.15, Zs)
      expect(b.items[0].repsScheme).toEqual(
        [3, 2, 1, 0].map((k) => bottom + k * step)
      )
    }
  })
})

describe("MAXXING: piramida 1-N-N-1 (ladder sa spuštanjem)", () => {
  it("D38: piramida propadanje 3 × (1–5–5–1), sklek 3 × (1–6–6–1); D45 sklek 4 serije", () => {
    const d = generate(templateDay(6, 3))
    expect(d[1].label).toBe("Piramida 3×(1–5–5–1)")
    expect(d[3].label).toBe("Piramida 3×(1–6–6–1)")
    expect(d[1].kind).toBe("ladder")
    expect(d[1].meta.hold).toBe("4s gore")
    expect(d[1].meta.peak).toMatchObject({
      source: "sumPct",
      shape: "puna",
      repeatPeak: true,
      value: 5,
      target: 30,
    })
    expect(generate(templateDay(7, 3))[3].sets).toBe(4)
  })

  it("vrh: najveći n sa n(n+1) ≤ ⌈75% × MAX⌉ (P i S)", () => {
    for (const P of [12, 25, 40, 61]) {
      for (const S of [20, 58, 97]) {
        const maxes = maxTable({ ...ZIMSKI_MAXES, P, S })
        const d = generate(templateDay(6, 3), maxes)
        for (const [b, max] of [
          [d[1], P],
          [d[3], S],
        ] as const) {
          const target = reps(0.75, max)
          const n = b.meta.peak?.value ?? -1
          expect(n).toBe(peakBySumPct(0.75, max, "puna", true))
          expect(pyramidSum(n, "puna", 1, true)).toBeLessThanOrEqual(target)
          expect(pyramidSum(n + 1, "puna", 1, true)).toBeGreaterThan(target)
          expect(n * (n + 1)).toBe(pyramidSum(n, "puna", 1, true))
        }
      }
    }
  })
})

describe("MAXXING: kružni EMOM sa opadajućim ponavljanjima", () => {
  it("D41 5 krugova (−5%/krug), D48 6 krugova (krug 4 = krug 3); formule po krugu", () => {
    for (const [w, offs] of [
      [6, [0, -0.05, -0.1, -0.15, -0.2]],
      [7, [0, -0.05, -0.1, -0.1, -0.15, -0.2]],
    ] as const) {
      const [b] = generate(templateDay(w, 6))
      expect(b.sets).toBe(offs.length)
      expect(b.meta.roundOffsets).toEqual(offs)
      expect(b.items.map((i) => i.plannedPct)).toEqual([
        0.55, 0.55, 0.55, 0.55, 0.45, 0.45, 0.5, 0.45,
      ])
      expect(b.items.map((i) => i.baseCode)).toEqual([
        "Z",
        "P",
        "N",
        "S",
        "N",
        "S",
        "A",
        "S",
      ])
      for (const it of b.items) {
        const f = b.meta.setFormulas?.[String(it.position)] ?? []
        expect(f).toHaveLength(offs.length)
        expect(it.repsScheme).toHaveLength(offs.length)
        f.forEach((x, r) => {
          expect(x.plannedPct).toBeCloseTo((it.plannedPct ?? 0) + offs[r], 9)
          expect(it.repsScheme?.[r]).toBe(reps(x.pct, x.baseValue))
        })
      }
      if (w === 7)
        for (const it of b.items)
          expect(it.repsScheme?.[3]).toBe(it.repsScheme?.[2])
    }
  })
})

describe("MAXXING: ⌈p × MAX⌉ za druge maxeve (ceil, PRD D4)", () => {
  it("svaka stavka sa procentom i svaki krug / deo / serija", () => {
    const maxes = maxTable({
      ...ZIMSKI_MAXES,
      Z: 23,
      Zs: 27,
      N: 19,
      A: 41,
      P: 33,
      S: 67,
      B: 24,
    })
    for (const w of [6, 7]) {
      for (const d of [1, 2, 3, 4, 5, 6]) {
        for (const b of training(generate(templateDay(w, d), maxes))) {
          for (const i of b.items) {
            const formulas = b.meta.setFormulas?.[String(i.position)]
            if (formulas) {
              formulas.forEach((f, k) =>
                expect(i.repsScheme?.[k]).toBe(reps(f.pct, f.baseValue))
              )
              continue
            }
            if (i.pct === null || i.baseValue === null) continue
            if (i.reps !== null) {
              expect(i.reps).toBe(reps(i.pct, i.baseValue))
              continue
            }
            const scheme = i.repsScheme ?? []
            if (b.meta.descending)
              expect(scheme[scheme.length - 1]).toBe(reps(i.pct, i.baseValue))
          }
        }
      }
    }
  })
})

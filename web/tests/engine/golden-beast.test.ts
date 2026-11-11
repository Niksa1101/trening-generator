// Golden: Beast šablon (Sistem 7.2) preko `expandBlocks` (šablonski dani 1:1, bez rasporeda)
// upoređen sa originalnim planom za sve dane D8–D55.
import { describe, expect, it } from "vitest"

import {
  expandBlocks,
  type GeneratedBlock,
  maxTable,
  type TemplateDay,
  type TemplateWeek,
} from "@/lib/engine"
import { BEAST_WEEKS, BEAST_WEEKS_BEZ_AZ } from "@/lib/engine/templates/beast"
import { isPlaceholder } from "@/lib/engine/templates/common"
import { blockItems, isHeavyGripBlock } from "@/lib/engine/templates/helpers"

import {
  BEAST_EXCEPTIONS,
  BEAST_GOLDEN,
  BEAST_MAXES,
} from "./fixtures/beast-golden"
import { applyExceptions, normalizeBlock } from "./fixtures/golden"

const MAXES = maxTable(BEAST_MAXES)

function templateDay(
  weeks: readonly TemplateWeek[],
  week: number,
  day: number
): TemplateDay {
  const w = weeks.find((x) => x.index === week)
  const d = w?.days.find((x) => x.day === day)
  if (!d) throw new Error(`Nema nedelje ${week}, dana ${day}`)
  return d
}

function generate(day: TemplateDay, maxes = MAXES): GeneratedBlock[] {
  return expandBlocks(day.blocks, maxes, { template: "beast" })
}

const training = (blocks: GeneratedBlock[]) =>
  blocks.filter((b) => b.meta.placeholder !== true)

describe("Beast golden (Podaci, D8–D55)", () => {
  it("pokriva sve dane treninga iz podataka (40)", () => {
    expect(BEAST_GOLDEN).toHaveLength(40)
    const templateDays = BEAST_WEEKS.flatMap((w) => w.days).length
    expect(templateDays).toBe(40)
  })

  it.each(
    BEAST_GOLDEN.map((d) => [`D${d.abs} (ned. ${d.week}, dan ${d.day})`, d])
  )("%s", (_, golden) => {
    const expected = applyExceptions(golden, BEAST_EXCEPTIONS)
    const blocks = training(
      generate(templateDay(BEAST_WEEKS, golden.week, golden.day))
    )
    expect(blocks).toHaveLength(expected.blocks.length)
    const actual = blocks.map((b, i) =>
      normalizeBlock(b, expected.blocks[i].sets !== undefined)
    )
    expect(actual).toEqual(expected.blocks)
  })

  it("izuzeci su ±1 i svaki je iskorišćen", () => {
    for (const e of BEAST_EXCEPTIONS) {
      expect(Math.abs(Number(e.data) - Number(e.generated))).toBe(1)
      expect(BEAST_GOLDEN.some((d) => d.abs === e.abs)).toBe(true)
      expect(e.reason.length).toBeGreaterThan(10)
    }
  })
})

describe("Beast šablon: struktura", () => {
  it("nedelje 2–8, 5 dana u ned. 2–3 i 6 od ned. 4", () => {
    expect(BEAST_WEEKS.map((w) => w.index)).toEqual([2, 3, 4, 5, 6, 7, 8])
    expect(BEAST_WEEKS.map((w) => w.days.length)).toEqual([5, 5, 6, 6, 6, 6, 6])
    for (const w of BEAST_WEEKS) expect(w.rounding).toBe("ceil")
    expect(BEAST_WEEKS[0].days.map((d) => d.day)).toEqual([1, 2, 3, 5, 6])
  })

  it("prioriteti upper dana po PRD F3.4", () => {
    const upper = (w: TemplateWeek) =>
      w.days
        .filter((d) => d.role === "upper")
        .sort((a, b) => a.priority - b.priority)
        .map((d) => d.day)
    // ned. 2–3: D8-tip, D10-tip, D12-tip
    expect(upper(BEAST_WEEKS[0])).toEqual([1, 3, 5])
    // ned. 4+: Dan 1, Dan 3, Dan 4 / Dan 6
    for (const w of BEAST_WEEKS.slice(2)) expect(upper(w)).toEqual([1, 3, 4, 6])
    for (const w of BEAST_WEEKS) {
      const legs = w.days.filter((d) => d.role === "noge")
      expect(legs.map((d) => d.priority)).toEqual([1, 2])
    }
  })

  it("heavyGrip: AZ, MAX, top ≥ 80% Zs/Ps, myo (PRD F3.4)", () => {
    const heavy = (w: TemplateWeek) =>
      w.days.filter((d) => d.heavyGrip).map((d) => d.day)
    expect(heavy(BEAST_WEEKS[0])).toEqual([1, 5]) // AZ lestvica, AZ MAX
    for (const w of BEAST_WEEKS.slice(2)) expect(heavy(w)).toEqual([1, 6]) // talas AZ, AZ kompleks
    for (const w of BEAST_WEEKS)
      for (const d of w.days)
        expect(d.heavyGrip).toBe(d.blocks.some(isHeavyGripBlock))
  })

  it("ABS posle upper slota 1 i 2 (PRD F8.2), poslednji blok dana", () => {
    for (const w of BEAST_WEEKS) {
      for (const d of w.days) {
        const ph = d.blocks.filter(isPlaceholder)
        const expected = d.role === "upper" && d.priority <= 2 ? 1 : 0
        expect(ph).toHaveLength(expected)
        if (expected) {
          const last = d.blocks[d.blocks.length - 1]
          expect(last.kind).toBe("abs")
          expect(last.meta).toMatchObject({
            placeholder: true,
            template: "beast",
            templateWeek: w.index,
          })
          if (last.kind === "abs")
            expect(last.level).toBe(Math.min(6, w.index - 1))
        }
      }
    }
  })

  it("N i široki N u Beast-u nikad ne koriste bazu N (nema N testa)", () => {
    for (const w of BEAST_WEEKS)
      for (const d of w.days)
        for (const b of d.blocks)
          for (const i of blockItems(b)) {
            if (
              i.exercise === "neutralni_zgib" ||
              i.exercise === "siroki_neutralni_zgib"
            ) {
              expect(["Z", "Zs"]).toContain(i.base)
            }
          }
  })

  it("skok iskorak je 'ukupno' (ne po nozi)", () => {
    const blocks = generate(templateDay(BEAST_WEEKS, 2, 6))
    const it0 = blocks[0].items[0]
    expect([it0.exerciseCode, it0.perLeg, it0.note]).toEqual([
      "skok_iskorak",
      false,
      "ukupno",
    ])
  })

  it("burpi bez BUR testa: fiksno 5 (PRD F2.5)", () => {
    const { BUR: _bur, ...rest } = BEAST_MAXES
    void _bur
    const blocks = generate(templateDay(BEAST_WEEKS, 4, 4), maxTable(rest))
    expect(blocks.map((b) => b.items.map((i) => i.reps))).toEqual([
      [11, 5],
      [15, 5],
      [11, 5],
      [21, 5],
    ])
    expect(blocks[1].items[1].note).toMatch(/BUR/)
  })

  it("pauze talasa ned. 7–8: 5s po pon. propadanja + 30/30/60/60/60s", () => {
    const [talas] = generate(templateDay(BEAST_WEEKS, 7, 1))
    expect(talas.restPerRepSec).toBe(5)
    expect(talas.meta.restExtraSec).toEqual([30, 30, 60, 60, 60])
    expect(talas.sets).toBe(15)
  })

  it("lestvice se skaliraju sa maxom (Z 30: zbir ≈ 3.5 × 30 → vrh 14)", () => {
    const maxes = maxTable({ ...BEAST_MAXES, Z: 30 })
    const blocks = generate(templateDay(BEAST_WEEKS, 2, 1), maxes)
    expect(blocks[1].meta.peak).toMatchObject({ value: 14, source: "volumeX" })
  })
})

describe("Beast bez AZ (PRD F2.5)", () => {
  const all = BEAST_WEEKS_BEZ_AZ.flatMap((w) => w.days)

  it("nema apsolutnog zgiba ni MAX-a", () => {
    for (const d of all)
      for (const b of d.blocks)
        for (const i of blockItems(b)) {
          expect(i.exercise).not.toBe("apsolutni_zgib")
          expect(i.max).not.toBe(true)
        }
  })

  it("isti dani i prioriteti; heavyGrip više nije postavljen", () => {
    expect(BEAST_WEEKS_BEZ_AZ.map((w) => w.days.length)).toEqual(
      BEAST_WEEKS.map((w) => w.days.length)
    )
    expect(all.some((d) => d.heavyGrip)).toBe(false)
  })

  it("AZ blokovi otpadaju, talas zadržava propadanje, AZ + P postaje ravne", () => {
    const w2d1 = templateDay(BEAST_WEEKS_BEZ_AZ, 2, 1)
    expect(w2d1.blocks.map((b) => b.kind)).toEqual([
      "lestvica",
      "lestvica",
      "ravne",
      "ravne",
      "abs",
    ])
    const w2d5 = templateDay(BEAST_WEEKS_BEZ_AZ, 2, 5)
    expect(w2d5.blocks).toHaveLength(3)

    const [talas] = generate(templateDay(BEAST_WEEKS_BEZ_AZ, 4, 1))
    expect(talas.items.map((i) => i.exerciseCode)).toEqual([
      "propadanje_na_sipci",
    ])
    expect(talas.meta.groupRestSec).toEqual([60, 90, 120, 150, 180])

    const [ap] = generate(templateDay(BEAST_WEEKS_BEZ_AZ, 4, 6))
    expect([ap.kind, ap.sets, ap.items[0].reps]).toEqual(["ravne", 6, 24])

    const [ap7] = generate(templateDay(BEAST_WEEKS_BEZ_AZ, 7, 6))
    expect(ap7.items.map((i) => i.reps)).toEqual([34, 14])
  })
})

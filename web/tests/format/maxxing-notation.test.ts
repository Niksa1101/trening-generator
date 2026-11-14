// Notacija MAXXING konstrukcija (D69-engine, D70-ui): TH/BH, penalty, EMOM po krugovima,
// piramida 1-N-N-1, plafon silaznih. Blokovi su pravi izlaz engine-a za Zimski ned. 6.
import { describe, expect, it } from "vitest"

import {
  type BlockSpec,
  expandBlock,
  type GeneratedBlock,
  generateCycle,
  getTemplate,
  maxTable,
} from "@/lib/engine"
import {
  blockHints,
  blockTitle,
  formatItemDose,
  formatRest,
  formulaLines,
  isPenaltyItem,
  itemNote,
  penaltyLine,
} from "@/lib/format/notation"

import { cycleInput } from "../engine/fixtures/cycle"
import { ZIMSKI_MAXES } from "../engine/fixtures/zimski-golden"

const plan = generateCycle(cycleInput({ goal: "max" }))
const maxxing = plan.days.filter(
  (d) => d.weekKind === "trening" && (d.templateWeek ?? 0) >= 6
)
const blocksOf = (week: number, day: number): GeneratedBlock[] =>
  maxxing.find((d) => d.templateWeek === week && d.templateDay === day)!.blocks
const find = (blocks: GeneratedBlock[], pred: (b: GeneratedBlock) => boolean) =>
  blocks.find(pred)!

/** Penalty blok kakav engine daje na slotu 1 (podrazumevani raspored ga uvek spušta, D69). */
function penaltyBlock(week: 6 | 7 = 6): GeneratedBlock {
  const tw = getTemplate("zimski").find((w) => w.index === week)!
  const spec = tw.days
    .find((d) => d.day === 4)!
    .blocks.find((b): b is BlockSpec => b.kind === "penalty")!
  return expandBlock(spec, maxTable(ZIMSKI_MAXES), { template: "zimski" })
}

describe("TH/BH (th_bh)", () => {
  const [th, bh] = blocksOf(6, 1).filter((b) => b.kind === "th_bh")

  it("doziranje: serije × delovi sa izdržajem", () => {
    expect(formatItemDose(th, th.items[0])).toBe(
      "3 × (4 + 5s TH + 3 + 5s TH + 2)"
    )
    expect(formatItemDose(bh, bh.items[0])).toBe(
      "3 × (4 + 5s BH + 3 + 5s BH + 2)"
    )
    expect(blockTitle(th)).toBe("Serije sa izdržajem (TH 5s)")
  })

  it("formula odozdo po delu i izdržaj; napomena se ne ponavlja", () => {
    expect(formulaLines(th, th.items[0])).toEqual([
      "Odozdo: ⌈10% × Z 16⌉ = 2, svaki deo +1",
      "Gore do 20% (korak 5%)",
      "Između delova 5s TH (gore); svi delovi su jedna serija",
    ])
    expect(itemNote(th.items[0], th)).toBeNull()
    expect(itemNote(th.items[0])).toBe("4 + 5s TH + 3 + 5s TH + 2")
  })

  it("lakat: BH → TH bedž", () => {
    const b = { ...bh, meta: { ...bh.meta, elbowHoldFrom: "BH" } }
    expect(blockHints(b)).toContain("BH → TH, lakat")
  })
})

describe("penalty", () => {
  const pen = penaltyBlock()
  const [main, extra] = pen.items

  it("glavna vežba silazno, kaznena serija kao poseban red", () => {
    expect(pen.kind).toBe("penalty")
    expect(formatItemDose(pen, main)).toBe("27 / 23 / 19 / 15")
    expect(isPenaltyItem(pen, main)).toBe(false)
    expect(isPenaltyItem(pen, extra)).toBe(true)
    expect(formatItemDose(pen, extra)).toBe(`${extra.reps}`)
    expect(penaltyLine(pen, extra)).toBe(
      `Penalty set: Sklek ${extra.reps} (posle svakog sečenja)`
    )
    expect(pen.text).toBeTruthy()
    expect(formatRest(pen)).toBe("120s")
  })

  it("formula glavne i kaznene serije", () => {
    expect(formulaLines(pen, main)[0]).toBe(
      "Odozdo: ⌈70% × Zs 21⌉ = 15, svaka serija +4"
    )
    const lines = formulaLines(pen, extra)
    expect(lines[0]).toBe(`⌈40% × S 58⌉ = ${extra.reps}`)
    expect(lines).toContain(
      "Jedna kaznena serija posle svakog sečenja; cilj: što manje"
    )
  })

  it("van slota 1: ravne serije + bedž rasporeda", () => {
    const de = find(blocksOf(6, 4), (b) => b.meta.deHeavy === "penalty")
    expect(de.kind).toBe("ravne")
    expect(blockHints(de)).toContain("Penalty → ravne serije (raspored)")
    expect(blockHints(de)).not.toContain("Najteži hvat spušten (raspored)")
    expect(blockHints({ ...de, meta: { deHeavy: "myo" } })).toContain(
      "Najteži hvat spušten (raspored)"
    )
  })
})

describe("EMOM po krugovima (kružni, opadajuće)", () => {
  const emom = find(blocksOf(6, 6), (b) => b.kind === "emom")

  it("doziranje po krugu i pauza u krugovima", () => {
    expect(formatItemDose(emom, emom.items[0])).toBe(
      "Krug 1–5: 9 / 8 / 8 / 7 / 6"
    )
    expect(formatItemDose(emom, emom.items[2])).toBe(
      "Krug 1–5: 9 / 8 / 7 / 6 / 6"
    )
    expect(formatRest(emom)).toBe("EMOM 60s, 5 krugova")
    expect(blockHints(emom)).toEqual([
      "Svaka vežba na svoj minut",
      "Ponavljanja opadaju po krugu",
    ])
  })

  it("formula po krugu", () => {
    expect(formulaLines(emom, emom.items[0])).toEqual([
      "Krug 1: ⌈55% × Z 16⌉ = 9",
      "Krug 2: ⌈50% × Z 16⌉ = 8",
      "Krug 3: ⌈45% × Z 16⌉ = 8",
      "Krug 4: ⌈40% × Z 16⌉ = 7",
      "Krug 5: ⌈35% × Z 16⌉ = 6",
    ])
  })

  it("isti krugovi se spajaju", () => {
    const b = {
      ...emom,
      sets: 3,
      meta: {
        ...emom.meta,
        setFormulas: {
          "0": [0.5, 0.5, 0.4].map((pct) => ({
            base: "Z" as const,
            baseValue: 16,
            pct,
            plannedPct: pct,
          })),
        },
      },
    }
    const it0 = { ...emom.items[0], repsScheme: [8, 8, 7] }
    expect(formulaLines(b, it0)).toEqual([
      "Krugovi 1–2: ⌈50% × Z 16⌉ = 8",
      "Krug 3: ⌈40% × Z 16⌉ = 7",
    ])
  })
})

describe("piramida 1-N-N-1 i JR", () => {
  const blocks = blocksOf(7, 3)
  const pyramid = find(blocks, (b) => b.label === "Piramida 3×(1–5–5–1)")
  const jr = find(blocks, (b) => b.kind === "jr")

  it("doziranje sa ponovljenim vrhom", () => {
    expect(formatItemDose(pyramid, pyramid.items[0])).toBe(
      "3 × (1…5…1, vrh 2×)"
    )
    expect(formatItemDose(jr, jr.items[0])).toBe("4 × (1…6)")
  })

  it("formula zbira i izdržaj", () => {
    expect(formulaLines(pyramid, pyramid.items[0])).toEqual([
      "Zbir ≤ ⌈75% × P 40⌉ = 30",
      "Vrh 5 (2×)",
    ])
    expect(formulaLines(jr, jr.items[0])).toEqual([
      "Zbir 1…6 ≤ ⌈60% × P 40⌉ = 24",
    ])
    expect(blockHints(pyramid)).toContain("Zadržaj: 4s gore")
  })

  it("JR sa brojem serija jednakim dužini šeme se i dalje piše kao ponavljanje", () => {
    const b = { ...jr, sets: 4 }
    const it4 = { ...jr.items[0], repsScheme: [1, 2, 3, 4] }
    expect(formatItemDose(b, it4)).toBe("4 × (1 / 2 / 3 / 4)")
  })
})

describe("plafon silaznih (capReps)", () => {
  it("formula i bedž", () => {
    const pen = penaltyBlock()
    const capped = {
      ...pen,
      meta: {
        ...pen.meta,
        descending: { ...pen.meta.descending!, capReps: 20 },
      },
    }
    expect(formulaLines(capped, capped.items[0])).toContain(
      "Plafon: najviše 20 po seriji"
    )
    expect(blockHints(capped)).toContain("Plafon: ≤ 20 po seriji")
  })
})

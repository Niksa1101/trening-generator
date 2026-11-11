// Golden: Letnji nedelje 2–7 iz maxeva Sistema 7.1 (šablonski dani 1:1, bez rasporeda),
// poređeno sa originalnim planom (fixture), plus deload (Sistem 9.2–9.4) iz istih maxeva.
import { describe, expect, it } from "vitest"

import {
  expandBlocks,
  formatRest,
  type GeneratedBlock,
  type GeneratedItem,
  getDeload,
  getTemplate,
  maxTable,
  normalize,
  type RestValue,
} from "@/lib/engine"

import {
  type GoldenException,
  type GoldenValue,
  LETNJI_EXCEPTIONS,
  LETNJI_GOLDEN,
  LETNJI_MAXES,
} from "./fixtures/letnji"

const MAXES = maxTable(LETNJI_MAXES)

function restOf(b: GeneratedBlock): string {
  const r: RestValue = {
    kind: b.restKind,
    sec: b.restSec,
    maxSec: typeof b.meta.restMaxSec === "number" ? b.meta.restMaxSec : null,
    perRepSec: b.restPerRepSec,
    extraSec: null,
    text: null,
  }
  return formatRest(r, b.emomIntervalSec)
}

function valueOf(i: GeneratedItem): GoldenValue {
  if (i.durationSec !== null) return { sec: i.durationSec }
  if (i.repsScheme !== null) return i.repsScheme
  if (i.note === "MAX") return "MAX"
  return i.reps ?? Number.NaN
}

const isPlaceholder = (b: GeneratedBlock) => b.meta.placeholder === true

interface Diff {
  week: number
  day: number
  block: number
  item: number
  set?: number
  data: number
  engine: number
}

/** DB numeric(4,2) i F3 PK: ⌈p × MAX⌉ se poklapa za svaku stavku i seriju. */
function assertFormula(b: GeneratedBlock) {
  for (const it of b.items) {
    if (it.pct !== null) expect(normalize(it.pct * 100) % 1).toBe(0)
    if (
      it.reps !== null &&
      it.pct !== null &&
      it.baseValue !== null &&
      it.note !== "MAX"
    ) {
      expect(it.reps).toBe(Math.ceil(normalize(it.pct * it.baseValue)))
    }
    const formulas = b.meta.setFormulas?.[String(it.position)]
    if (formulas && it.repsScheme) {
      formulas.forEach((f, s) =>
        expect(it.repsScheme?.[s]).toBe(
          Math.ceil(normalize(f.pct * f.baseValue))
        )
      )
    }
  }
}

describe("Letnji golden (Sistem 7.1, D8–D48)", () => {
  const weeks = getTemplate("letnji")
  const diffs: Diff[] = []
  let numbers = 0
  let days = 0

  it("ima nedelje 2–7 sa po 6 dana (D1…D6)", () => {
    expect(weeks.map((w) => w.index)).toEqual([2, 3, 4, 5, 6, 7])
    for (const w of weeks) {
      expect(w.days.map((d) => d.day)).toEqual([1, 2, 3, 4, 5, 6])
      expect(w.days.map((d) => d.role)).toEqual([
        "upper",
        "noge",
        "upper",
        "upper",
        "noge",
        "upper",
      ])
      // PRD F3.4: slot 1 = D1, slot 2 = D3, slot 3 = D6 / D4.
      const upper = w.days
        .filter((d) => d.role === "upper")
        .sort((a, b) => a.priority - b.priority)
      expect(upper.map((d) => d.day)).toEqual([1, 3, 6, 4])
      expect(w.days.filter((d) => d.heavyGrip).map((d) => d.day)).toEqual([1])
    }
  })

  for (const w of weeks) {
    w.days.forEach((d, di) => {
      const golden = LETNJI_GOLDEN[w.index][di]
      it(`ned. ${w.index}, dan ${d.day} (D${golden.planDay}): ${d.title}`, () => {
        const gen = expandBlocks(d.blocks, MAXES, { template: "letnji" })
        gen.forEach(assertFormula)
        const real = gen.filter((b) => !isPlaceholder(b))
        const ph = gen.filter(isPlaceholder)
        // ABS/HIIT placeholder na kraju dana, nivo iz plana (D17-engine).
        const expectedPh = [
          ...(golden.abs ? [["abs", golden.abs]] : []),
          ...(golden.hiit ? [["hiit", golden.hiit]] : []),
        ]
        expect(ph.map((b) => [b.kind, b.meta.level])).toEqual(expectedPh)
        if (ph.length) expect(gen.at(-1)).toBe(ph[0])
        expect(real.length).toBe(golden.blocks.length)

        real.forEach((b, bi) => {
          const g = golden.blocks[bi]
          expect(restOf(b), `blok ${bi} pauza`).toBe(g.rest)
          if (g.sets !== undefined)
            expect(b.sets, `blok ${bi} serije`).toBe(g.sets)
          expect(b.items.length, `blok ${bi} stavke`).toBe(g.items.length)
          b.items.forEach((it, ii) => {
            const want = g.items[ii]
            const got = valueOf(it)
            const at = { week: w.index, day: d.day, block: bi, item: ii }
            if (want === "MAX") {
              expect(got).toBe("MAX")
              expect(it.reps).toBe(LETNJI_MAXES.AZ)
              numbers++
            } else if (typeof want === "object" && !Array.isArray(want)) {
              expect(got).toEqual(want)
              numbers++
            } else if (Array.isArray(want)) {
              expect(Array.isArray(got), JSON.stringify(at)).toBe(true)
              const arr = got as number[]
              expect(arr.length).toBe(want.length)
              want.forEach((v, s) => {
                numbers++
                if (arr[s] !== v)
                  diffs.push({ ...at, set: s, data: v, engine: arr[s] })
              })
            } else {
              numbers++
              if (got !== want)
                diffs.push({ ...at, data: want, engine: got as number })
            }
          })
        })
        days++
      })
    })
  }

  it("sva neslaganja su poznati izuzeci (±1), i svaki izuzetak postoji", () => {
    expect(days).toBe(36)
    const key = (
      e: Pick<GoldenException, "week" | "day" | "block" | "item" | "set">
    ) => `${e.week}/${e.day}/${e.block}/${e.item}/${e.set ?? "-"}`
    const exc = new Map(LETNJI_EXCEPTIONS.map((e) => [key(e), e]))
    for (const d of diffs) {
      const e = exc.get(key(d))
      expect(e, `neočekivano neslaganje ${JSON.stringify(d)}`).toBeDefined()
      expect(e?.data).toBe(d.data)
      expect(Math.abs(d.engine - d.data)).toBe(1)
    }
    expect(diffs.map(key).sort()).toEqual([...exc.keys()].sort())
    // 18 izuzetaka (11 iz Sistema 11, 7 novih istog uzroka) od 1744 poređena broja.
    expect(
      LETNJI_EXCEPTIONS.filter((e) => e.source === "sistem11")
    ).toHaveLength(11)
    expect(numbers).toBe(1744) // svaki stepenik piramide i serija šeme
  })
})

describe("deload posle Letnjeg (Sistem 9.2–9.4, maxevi ciklusa)", () => {
  /** [serije, pauza, ...vrednosti] po bloku (bez placeholdera i teksta). */
  type Row = [number, string, ...(number | number[])[]]
  const expected: Record<number, Record<number, Row[]>> = {
    1: {
      1: [
        [2, "150s", 6],
        [3, "180s", 23],
        [3, "180s", 30],
      ],
      2: [
        [3, "60s", 6],
        [3, "60s", 8],
        [3, "60s", 8],
      ],
      4: [
        [3, "120s", 11, 26],
        [3, "120s", 15, 26],
      ],
      6: [[2, "EMOM 60s", 9, 18, 12, 10]],
    },
    2: {
      1: [
        [2, "150s", 7],
        [3, "240s", 27],
        [3, "240s", 36],
        [2, "180s", 43],
      ],
      2: [
        [3, "60s", 8],
        [3, "60s", 8],
        [3, "60s", 9],
      ],
      4: [
        [2, "240–300s", 32],
        [2, "240–300s", 42],
        [2, "240–300s", 52],
        [2, "240–300s", 30],
      ],
      5: [
        [2, "90s", 14],
        [2, "90s", 18],
        [2, "90s", 26],
        [2, "90s", 15],
      ],
    },
  }

  const gen = (template: "letnji" | "beast" | "zimski") =>
    getDeload(template).map((w) => ({
      index: w.index,
      days: w.days.map((d) => ({
        day: d.day,
        role: d.role,
        heavyGrip: d.heavyGrip,
        blocks: expandBlocks(d.blocks, MAXES, { template }),
      })),
    }))

  it("Letnji: standardni deload, 4 dana nedeljno, brojevi iz maxeva", () => {
    const weeks = gen("letnji")
    expect(weeks.map((w) => w.index)).toEqual([1, 2])
    for (const w of weeks) {
      expect(w.days.map((d) => d.day)).toEqual(
        Object.keys(expected[w.index]).map(Number)
      )
      expect(w.days.filter((d) => d.role === "noge").map((d) => d.day)).toEqual(
        [2]
      )
      expect(w.days.filter((d) => d.heavyGrip).map((d) => d.day)).toEqual([1])
      for (const d of w.days) {
        d.blocks.forEach(assertFormula)
        const real = d.blocks.filter(
          (b) => !isPlaceholder(b) && b.kind !== "tekst"
        )
        const rows = real.map((b) => [
          b.sets,
          restOf(b),
          ...b.items.map((i) => i.reps ?? i.repsScheme ?? Number.NaN),
        ])
        expect(rows, `deload ${w.index}, dan ${d.day}`).toEqual(
          expected[w.index][d.day]
        )
        // 9.1: bez MAX, bez minimalnih pauza, EMOM ≥ 60s, bez burpija u nedelji 1.
        for (const b of real) {
          expect(b.items.some((i) => i.note === "MAX")).toBe(false)
          expect(b.restKind).not.toBe("minimalna")
          if (b.restKind === "emom")
            expect(b.emomIntervalSec).toBeGreaterThanOrEqual(60)
          expect(b.items.some((i) => i.exerciseCode === "burpi")).toBe(false)
        }
      }
    }
    // ABS lagano (nivo 1) na D2, ½ HIIT na D9 (PRD F8.2); AZ u oba "teška" dana (9.4).
    const ph = weeks.flatMap((w) =>
      w.days.flatMap((d) =>
        d.blocks
          .filter(isPlaceholder)
          .map((b) => [w.index, d.day, b.kind, b.meta.level, b.meta.intensity])
      )
    )
    expect(ph).toEqual([
      [1, 2, "abs", 1, "lagano"],
      [2, 2, "hiit", 1, "pola"],
    ])
    const tekst = weeks[1].days.flatMap((d) =>
      d.blocks.filter((b) => b.kind === "tekst")
    )
    expect(tekst.map((b) => b.meta.exerciseCode)).toEqual(["zgib", "mobilnost"])
  })

  it("Beast: D1 po 2 serije, D6 1 krug, burpi 20% BUR u nedelji 2 (9.4)", () => {
    const weeks = gen("beast")
    const d1 = weeks[0].days[0].blocks
    expect(d1.map((b) => b.sets)).toEqual([2, 2, 2])
    expect(weeks[0].days[3].blocks[0].sets).toBe(1)
    const burpi = weeks[1].days[1].blocks.find(
      (b) => b.items[0]?.exerciseCode === "burpi"
    )
    // Letnji maxevi nemaju BUR → fiksno 5 (PRD F2.5).
    expect([burpi?.sets, burpi?.emomIntervalSec, burpi?.items[0].reps]).toEqual(
      [1, 60, 5]
    )
    expect(
      weeks[0].days
        .flatMap((d) => d.blocks)
        .some((b) => b.items.some((i) => i.exerciseCode === "burpi"))
    ).toBe(false)
  })

  it("Zimski: D8 jedna serija više na 60% (9.4), ostalo standardno", () => {
    const weeks = gen("zimski")
    expect(weeks[1].days[0].blocks.map((b) => b.sets)).toEqual([2, 4, 4, 2])
    expect(weeks[0].days[0].blocks.map((b) => b.sets)).toEqual([2, 3, 3])
  })
})

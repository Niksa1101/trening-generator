import { describe, expect, it } from "vitest"

import type { GeneratedItem } from "@/lib/engine/types"
import {
  type BlockLike,
  blockHints,
  blockTitle,
  dayNotes,
  exerciseName,
  formatItemDose,
  formatRest,
  formatScheme,
  formulaLines,
  maxSourceText,
  pctLabel,
  substitutionText,
  testName,
} from "@/lib/format/notation"

function item(over: Partial<GeneratedItem> = {}): GeneratedItem {
  return {
    position: 0,
    exerciseCode: "zgib",
    baseCode: "Z",
    baseValue: 45,
    pct: 0.6,
    plannedPct: 0.6,
    reps: 27,
    repsScheme: null,
    durationSec: null,
    perLeg: false,
    band: null,
    substitutedFrom: null,
    note: null,
    ...over,
  }
}

function block(
  over: Partial<BlockLike> = {},
  items: GeneratedItem[] = [item()]
): BlockLike {
  return {
    position: 0,
    kind: "ravne",
    label: null,
    sets: 5,
    restKind: "fiksna",
    restSec: 300,
    restPerRepSec: null,
    emomIntervalSec: null,
    text: null,
    meta: {},
    items,
    ...over,
  }
}

describe("pctLabel", () => {
  it("formatira procente bez suvišnih decimala", () => {
    expect(pctLabel(0.6)).toBe("60%")
    expect(pctLabel(0.05)).toBe("5%")
    expect(pctLabel(1.05)).toBe("105%")
    expect(pctLabel(0.128)).toBe("12.8%")
    expect(pctLabel(0.55)).toBe("55%")
  })
})

describe("formatScheme (F4.5)", () => {
  it("kratke šeme sa kosom crtom", () => {
    expect(formatScheme([30, 27, 24, 21, 18])).toBe("30 / 27 / 24 / 21 / 18")
    expect(formatScheme([46, 36, 32, 30])).toBe("46 / 36 / 32 / 30")
    expect(formatScheme([8, 7, 6, 6])).toBe("8 / 7 / 6 / 6")
  })

  it("pune piramide 1…14…1 i vrh 2×", () => {
    const up = Array.from({ length: 14 }, (_, i) => i + 1)
    expect(formatScheme([...up, ...up.slice(0, -1).reverse()])).toBe("1…14…1")
    const up15 = Array.from({ length: 15 }, (_, i) => i + 1)
    expect(formatScheme([...up15, ...[...up15].reverse()])).toBe(
      "1…15…1 (vrh 2×)"
    )
  })

  it("lestvice i silazne piramide", () => {
    expect(formatScheme(Array.from({ length: 17 }, (_, i) => i + 1))).toBe(
      "1…17"
    )
    expect(formatScheme(Array.from({ length: 15 }, (_, i) => 15 - i))).toBe(
      "15…1"
    )
    expect(
      formatScheme(Array.from({ length: 17 }, (_, i) => 2 * (i + 1)))
    ).toBe("2…34 (po 2)")
  })

  it("talas sažima uzastopne iste brojeve", () => {
    expect(
      formatScheme([12, 12, 12, 12, 12, 18, 18, 18, 18, 24, 24, 24, 30, 30, 36])
    ).toBe("5 × 12 · 4 × 18 · 3 × 24 · 2 × 30 · 1 × 36")
  })

  it("iste serije kao N × reps", () => {
    expect(formatScheme([31, 31, 31])).toBe("3 × 31")
    expect(formatScheme([7])).toBe("7")
  })
})

describe("formatItemDose", () => {
  it("ravne serije: 5 × 27, po nozi /n, vreme", () => {
    expect(formatItemDose(block(), item())).toBe("5 × 27")
    expect(
      formatItemDose(
        block(),
        item({ exerciseCode: "bugarski_cucanj", reps: 8, perLeg: true })
      )
    ).toBe("5 × 8/n")
    expect(
      formatItemDose(
        block({ sets: 4 }),
        item({ reps: null, durationSec: 60, baseCode: null, pct: null })
      )
    ).toBe("4 × 60s")
  })

  it("× MAX", () => {
    expect(
      formatItemDose(
        block({ sets: 2 }),
        item({ exerciseCode: "apsolutni_zgib", reps: 11, pct: 1, note: "MAX" })
      )
    ).toBe("2 × MAX (11)")
  })

  it("superset i EMOM: krugovi su u zaglavlju", () => {
    expect(
      formatItemDose(block({ kind: "superset", sets: 6 }), item({ reps: 18 }))
    ).toBe("18")
    expect(
      formatItemDose(
        block({ kind: "emom", sets: 12, restKind: "emom" }),
        item({ reps: 9 })
      )
    ).toBe("9")
  })

  it("JR ponavlja šemu, myo dodaje rep", () => {
    expect(
      formatItemDose(
        block({ kind: "jr", sets: 4 }),
        item({ reps: null, repsScheme: [1, 2, 3, 4, 5, 6] })
      )
    ).toBe("4 × (1…6)")
    expect(
      formatItemDose(
        block({ kind: "myo", sets: 4, meta: { myoTail: [3, 2] } }),
        item({ reps: null, repsScheme: [17, 15, 13, 11] })
      )
    ).toBe("17 / 15 / 13 / 11 +3+2")
    expect(
      formatItemDose(
        block({ kind: "top_backoff", sets: 4 }),
        item({ reps: null, repsScheme: [46, 36, 32, 30] })
      )
    ).toBe("46 / 36 / 32 / 30")
  })
})

describe("formatRest (F4.5)", () => {
  it("vrste pauze", () => {
    expect(formatRest(block())).toBe("300s")
    expect(formatRest(block({ restSec: 120, meta: { restMaxSec: 150 } }))).toBe(
      "120–150s"
    )
    expect(formatRest(block({ restKind: "do", restSec: 90 }))).toBe("Do 90s")
    expect(formatRest(block({ restKind: "minimalna", restSec: null }))).toBe(
      "min"
    )
    expect(
      formatRest(
        block({
          kind: "emom",
          restKind: "emom",
          restSec: null,
          emomIntervalSec: 40,
          sets: 15,
        })
      )
    ).toBe("EMOM 40s × 15")
    expect(
      formatRest(
        block({
          kind: "talas",
          restKind: "po_ponavljanju",
          restSec: null,
          restPerRepSec: 5,
        })
      )
    ).toBe("5s po pon.")
    expect(formatRest(block({ restKind: "nema", restSec: null }))).toBeNull()
  })

  it("EMOM krugovi i HIIT rad/odmor", () => {
    expect(
      formatRest(
        block({
          kind: "emom",
          restKind: "emom",
          emomIntervalSec: 60,
          sets: 2,
          meta: { rotate: true },
        })
      )
    ).toBe("EMOM 60s, 2 kruga")
    expect(
      formatRest(block({ kind: "hiit", restSec: 30, meta: { workSec: 30 } }))
    ).toBe("30s rad / 30s odmor")
  })
})

describe("formulaLines (F4.4)", () => {
  it("osnovna formula", () => {
    expect(formulaLines(block(), item())).toEqual(["⌈60% × Z 45⌉ = 27"])
  })

  it("plafon i MAX", () => {
    expect(
      formulaLines(block(), item({ pct: 0.75, plannedPct: 0.8, reps: 34 }))
    ).toEqual(["⌈75% × Z 45⌉ = 34", "Plan 80%, plafon 75%"])
    expect(
      formulaLines(
        block({ sets: 2 }),
        item({
          exerciseCode: "apsolutni_zgib",
          baseCode: "AZ",
          baseValue: 11,
          pct: 1,
          plannedPct: 1,
          reps: 11,
          note: "MAX",
        })
      )
    ).toEqual(["MAX = AZ 11"])
  })

  it("top + back-off po seriji (setFormulas)", () => {
    const b = block({
      kind: "top_backoff",
      sets: 4,
      meta: {
        setFormulas: {
          "0": [
            { base: "Ps", baseValue: 70, pct: 0.9, plannedPct: 0.9 },
            { base: "P", baseValue: 60, pct: 0.8, plannedPct: 0.8 },
            { base: "P", baseValue: 60, pct: 0.7, plannedPct: 0.7 },
            { base: "P", baseValue: 60, pct: 0.65, plannedPct: 0.65 },
          ],
        },
      },
    })
    expect(
      formulaLines(
        b,
        item({
          exerciseCode: "propadanje",
          baseCode: "Ps",
          baseValue: 70,
          pct: 0.9,
          reps: null,
          repsScheme: [63, 48, 42, 39],
        })
      )
    ).toEqual([
      "1. serija: ⌈90% × Ps 70⌉ = 63",
      "2. serija: ⌈80% × P 60⌉ = 48",
      "3. serija: ⌈70% × P 60⌉ = 42",
      "4. serija: ⌈65% × P 60⌉ = 39",
    ])
  })

  it("talas spaja iste serije", () => {
    const f = (pct: number) => ({
      base: "P" as const,
      baseValue: 60,
      pct,
      plannedPct: pct,
    })
    const b = block({
      kind: "talas",
      meta: { setFormulas: { "1": [f(0.2), f(0.2), f(0.3)] } },
    })
    expect(
      formulaLines(
        b,
        item({
          position: 1,
          baseCode: "P",
          baseValue: 60,
          pct: 0.2,
          reps: null,
          repsScheme: [12, 12, 18],
        })
      )
    ).toEqual(["Serije 1–2: ⌈20% × P 60⌉ = 12", "3. serija: ⌈30% × P 60⌉ = 18"])
  })

  it("vrh piramide sa +1 i JR zbir", () => {
    const pyr = block({
      kind: "piramida_silazna",
      meta: { peak: { value: 15, source: "pct", plus: 1 } },
    })
    expect(
      formulaLines(
        pyr,
        item({
          baseCode: "N",
          baseValue: 35,
          pct: 0.4,
          plannedPct: 0.4,
          reps: null,
          repsScheme: [15, 14, 13],
        })
      )
    ).toEqual(["Vrh: ⌈40% × N 35⌉ + 1 = 15"])
    const jr = block({
      kind: "jr",
      sets: 4,
      meta: { peak: { value: 6, source: "sumPct", target: 24 } },
    })
    expect(
      formulaLines(
        jr,
        item({
          baseCode: "P",
          baseValue: 40,
          pct: 0.6,
          reps: null,
          repsScheme: [1, 2, 3, 4, 5, 6],
        })
      )
    ).toEqual(["Zbir 1…6 ≤ ⌈60% × P 40⌉ = 24"])
  })

  it("silazne serije odozdo i fiksne stavke", () => {
    const b = block({
      kind: "silazne",
      meta: {
        descending: { pTop: 0.5, pBottom: 0.3, stepPct: 0.05, stepReps: 2 },
      },
    })
    expect(
      formulaLines(
        b,
        item({
          baseCode: "P",
          baseValue: 40,
          pct: 0.3,
          plannedPct: 0.3,
          reps: null,
          repsScheme: [20, 18, 16, 14, 12],
        })
      )[0]
    ).toBe("Odozdo: ⌈30% × P 40⌉ = 12, svaka serija +2")
    expect(
      formulaLines(
        block({ kind: "abs" }),
        item({ baseCode: null, baseValue: null, pct: null, reps: 12 })
      )
    ).toEqual(["Fiksno (ne računa se iz maxa)"])
  })
})

describe("nazivi, zamene i napomene", () => {
  it("vežbe i testovi na srpskom", () => {
    expect(exerciseName("bugarski_cucanj")).toBe("Bugarski čučanj")
    expect(testName("Zs")).toBe("Zgib sa zastajanjem")
    expect(testName("BEEP_S")).toBe("Beep sklek")
  })

  it("izvedeni max je označen", () => {
    expect(maxSourceText("Zs", { value: 50, source: "izvedeno" })).toBe(
      "izveden: ⌈110% × Z⌉"
    )
    expect(maxSourceText("Z", { value: 47, source: "rir_korigovano" })).toBe(
      "rezultat + 2 (lakat)"
    )
  })

  it("zamena: uklanja kod iz napomene", () => {
    expect(
      substitutionText(
        item({
          substitutedFrom: "propadanje",
          note: "propadanje umesto propadanja: P1 zadržaj na pola puta",
        })
      )
    ).toBe("Umesto propadanja: P1 zadržaj na pola puta")
    expect(substitutionText(item({ substitutedFrom: "chin_up" }))).toBe(
      "Umesto: Chin-up (podhvat)"
    )
  })

  it("napomene dana i oznake bloka", () => {
    expect(
      dayNotes(
        "Pred-teški slot: vuča najviše 75%. Izostavljeno zbog rasporeda: Silazne piramide (dan 4)"
      )
    ).toEqual([
      "Pred-teški slot: vuča najviše 75%",
      "Izostavljeno zbog rasporeda: Silazne piramide (dan 4)",
    ])
    expect(dayNotes(null)).toEqual([])
    expect(blockTitle(block())).toBe("Ravne serije")
    expect(blockTitle(block({ label: "Superset ×6" }))).toBe("Superset ×6")
    expect(
      blockHints(
        block({
          meta: { emomIntervalRaisedFrom: 45, elbowVolume: { factor: 0.5 } },
        })
      )
    ).toEqual(["Lakat: interval podignut sa 45s", "Lakat: volumen 50%"])
  })
})

describe("datumi sr-Latn", async () => {
  const { formatIsoDate, formatIsoRange } = await import("@/lib/format/date")
  it("formatira ISO dan bez pomeranja zone", () => {
    expect(formatIsoDate("2026-11-11", "long")).toBe(
      "sreda, 11. novembar 2026."
    )
    expect(formatIsoDate("2026-11-16", "short")).toBe("pon 16. nov")
    expect(formatIsoRange("2026-11-16", "2026-11-22")).toBe("16. nov – 22. nov")
  })
})

describe("daySummary", async () => {
  const { daySummary } = await import("@/lib/format/notation")
  it("vežbe redom bez ponavljanja + ABS natpis", () => {
    expect(
      daySummary([
        block({}, [item({ exerciseCode: "apsolutni_zgib" })]),
        block({}, [item(), item({ position: 1, exerciseCode: "propadanje" })]),
        block({ kind: "emom" }, [item()]),
        block({ kind: "abs", label: "ABS 1" }, []),
        block({ kind: "tekst", text: "Rehab" }, []),
      ])
    ).toBe(`Apsolutni zgib · Zgib · Propadanje · ABS${String.fromCharCode(0xa0)}1`)
  })
})

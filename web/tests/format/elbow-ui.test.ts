import { describe, expect, it } from "vitest"

import {
  clampPainScore,
  emptyPainScores,
  painFormInitial,
  painFormToPayloads,
  painSeverity,
  phaseChangeText,
  worstPainCell,
} from "@/lib/format/elbow"
import { dipsPhaseInfo, elbowPhaseInfo } from "@/lib/format/elbow-phases"
import {
  formatMaxChange,
  formatPctChange,
  formatSetCompletion,
  formatSigned,
  maxTrend,
} from "@/lib/format/history"
import { parseOptionalInt, toleratedSummary } from "@/lib/format/settings"

const DAY = "11111111-1111-4111-8111-111111111111"

describe("forma bola → payload (F7.7)", () => {
  it("pravi 4 unosa (levi/desni × spolja/unutra) sa vežbom i beleškom", () => {
    const payloads = painFormToPayloads({
      planDayId: DAY,
      moment: "sutradan",
      scores: {
        "levi-spolja": 2,
        "levi-unutra": 0,
        "desni-spolja": 5,
        "desni-unutra": 1,
      },
      exerciseCode: "zgib",
      note: "  bolelo pri spuštanju ",
    })
    expect(payloads).toEqual([
      {
        planDayId: DAY,
        moment: "sutradan",
        arm: "levi",
        side: "spolja",
        score: 2,
        exerciseCode: "zgib",
        note: "bolelo pri spuštanju",
      },
      {
        planDayId: DAY,
        moment: "sutradan",
        arm: "levi",
        side: "unutra",
        score: 0,
        exerciseCode: "zgib",
        note: "bolelo pri spuštanju",
      },
      {
        planDayId: DAY,
        moment: "sutradan",
        arm: "desni",
        side: "spolja",
        score: 5,
        exerciseCode: "zgib",
        note: "bolelo pri spuštanju",
      },
      {
        planDayId: DAY,
        moment: "sutradan",
        arm: "desni",
        side: "unutra",
        score: 1,
        exerciseCode: "zgib",
        note: "bolelo pri spuštanju",
      },
    ])
  })

  it("prazna beleška i vežba su null, skor se ograničava na 0–10", () => {
    const [first, , third] = painFormToPayloads({
      planDayId: DAY,
      moment: "tokom",
      scores: { ...emptyPainScores(), "levi-spolja": 14, "desni-spolja": -3 },
      exerciseCode: "",
      note: "   ",
    })
    expect(first).toMatchObject({ score: 10, exerciseCode: null, note: null })
    expect(third.score).toBe(0)
  })

  it("clampPainScore zaokružuje i odbacuje NaN", () => {
    expect(clampPainScore(3.6)).toBe(4)
    expect(clampPainScore(Number.NaN)).toBe(0)
  })

  it("gori lakat: najveći skor, kod jednakih prvi po redu forme", () => {
    expect(
      worstPainCell({
        "levi-spolja": 3,
        "levi-unutra": 3,
        "desni-spolja": 1,
        "desni-unutra": 6,
      })
    ).toEqual({ arm: "desni", side: "unutra", score: 6 })
    expect(
      worstPainCell({
        "levi-spolja": 0,
        "levi-unutra": 4,
        "desni-spolja": 4,
        "desni-unutra": 0,
      })
    ).toEqual({ arm: "levi", side: "unutra", score: 4 })
    expect(worstPainCell(emptyPainScores())).toEqual({
      arm: "levi",
      side: "spolja",
      score: 0,
    })
  })

  it("početno stanje iz postojećih unosa tog treninga i momenta", () => {
    const logs = [
      {
        planDayId: DAY,
        moment: "tokom" as const,
        arm: "desni" as const,
        side: "unutra" as const,
        score: 4,
        exerciseCode: "sklek",
        note: "x",
      },
      {
        planDayId: DAY,
        moment: "sutradan" as const,
        arm: "levi" as const,
        side: "spolja" as const,
        score: 7,
        exerciseCode: null,
        note: null,
      },
      {
        planDayId: "drugi",
        moment: "tokom" as const,
        arm: "levi" as const,
        side: "spolja" as const,
        score: 9,
        exerciseCode: null,
        note: null,
      },
    ]
    const init = painFormInitial(logs, DAY, "tokom")
    expect(init.existing).toBe(true)
    expect(init.scores).toEqual({ ...emptyPainScores(), "desni-unutra": 4 })
    expect(init.exerciseCode).toBe("sklek")
    expect(init.note).toBe("x")
    expect(painFormInitial([], DAY, "tokom")).toEqual({
      scores: emptyPainScores(),
      exerciseCode: null,
      note: "",
      existing: false,
    })
  })

  it("ozbiljnost po Sistemu 13.4 i tekst promene faze", () => {
    expect([3, 4, 5, 6].map(painSeverity)).toEqual([
      "nizak",
      "srednji",
      "srednji",
      "visok",
    ])
    expect(phaseChangeText("L1", "L2")).toBe("L1 → L2")
    expect(phaseChangeText("P0", "P0")).toBe("P0 (ponovo)")
  })
})

describe("opis faza iz tabela engine-a", () => {
  it("L0: plafon vuče 60%, zabrane i EMOM ≥ 60s", () => {
    const info = elbowPhaseInfo("L0")
    expect(info.title).toBe("Uvod")
    expect(info.lines.join(" ")).toContain("vuča 60%")
    expect(info.lines.join(" ")).toContain("apsolutni zgib")
    expect(info.lines.join(" ")).toContain("EMOM interval najmanje 60s")
  })

  it("L4: plafon raste po nedelji u fazi", () => {
    expect(elbowPhaseInfo("L4", 0).lines[1]).toContain("vuča 85%")
    expect(elbowPhaseInfo("L4", 3).lines[1]).toContain("vuča 100%")
  })

  it("P0 i P4", () => {
    expect(dipsPhaseInfo("P0").lines[0]).toContain("20–30s")
    expect(dipsPhaseInfo("P4", 1).lines.join(" ")).toContain(
      "Plafon propadanja 70%"
    )
  })
})

describe("istorija: razlika maxeva (F10)", () => {
  it("predznak i procenat sa decimalnim zarezom", () => {
    expect(formatSigned(3)).toBe("+3")
    expect(formatSigned(-2)).toBe("−2")
    expect(formatSigned(0)).toBe("0")
    expect(formatPctChange(12.5)).toBe("+12,5 %")
    expect(formatPctChange(-4)).toBe("−4 %")
  })

  it("pre → posle sa razlikom i %, bez retesta samo strelica", () => {
    expect(formatMaxChange({ before: 12, after: 15, diff: 3, pct: 25 })).toBe(
      "12 → 15 (+3, +25 %)"
    )
    expect(
      formatMaxChange({ before: 12, after: null, diff: null, pct: null })
    ).toBe("12 → —")
    expect(formatMaxChange({ before: 0, after: 4, diff: 4, pct: null })).toBe(
      "0 → 4 (+4)"
    )
    expect(maxTrend({ before: 10, after: 9, diff: -1, pct: -10 })).toBe("dole")
    expect(maxTrend({ before: 10, after: null, diff: null, pct: null })).toBe(
      "nepoznato"
    )
  })

  it("odrađene serije", () => {
    expect(formatSetCompletion({ done: 412, total: 520, pct: 79.2 })).toBe(
      "412 / 520 serija (79,2 %)"
    )
    expect(formatSetCompletion({ done: 0, total: 0, pct: null })).toBe(
      "Nema serija u planu"
    )
  })
})

describe("podešavanja: tolerisani volumen", () => {
  it("parseOptionalInt", () => {
    expect(parseOptionalInt("")).toBeNull()
    expect(parseOptionalInt(" 12 ")).toBe(12)
    expect(parseOptionalInt("1.5")).toBeNaN()
    expect(parseOptionalInt("-3")).toBeNaN()
  })

  it("toleratedSummary", () => {
    expect(toleratedSummary({ repsPerSet: 5, totalPerSession: null })).toBe(
      "5 po seriji"
    )
    expect(toleratedSummary({ repsPerSet: 5, totalPerSession: 170 })).toBe(
      "5 po seriji · 170 ukupno po treningu"
    )
  })
})

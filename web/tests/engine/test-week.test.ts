// Test nedelja, retest i lakat varijanta (Sistem 2.2, 2.3, 9.5; PRD F2.1, F2.6, F3.3).
import { describe, expect, it } from "vitest"

import {
  EngineError,
  expandBlock,
  expandBlocks,
  getTemplate,
  getTestWeek,
  maxTable,
  RIR_BONUS,
  type Schedule,
  SCHEDULE_DAYS,
  TEMPLATE_BY_GOAL,
  TEMPLATE_IDS,
  testedCodes,
  testInstructions,
  TRAINING_WEEKS,
} from "@/lib/engine"

const DEFAULT: Schedule = {
  pon: "upper",
  uto: "noge",
  sre: "odmor",
  cet: "upper",
  pet: "noge",
  sub: "upper",
  ned: "odmor",
}

const make = (slots: string): Schedule => {
  const map = { U: "upper", N: "noge", O: "odmor" } as const
  return Object.fromEntries(
    SCHEDULE_DAYS.map((d, i) => [d, map[slots[i] as keyof typeof map]])
  ) as Schedule
}

describe("normalna test nedelja (Sistem 2.2)", () => {
  it("dani 1–6 testovi redom, dan 7 odmor, bez burpija za izgled", () => {
    const week = getTestWeek({ kind: "test", goal: "izgled" })
    expect(week.map((d) => [d.day, d.dayType])).toEqual([
      [1, "test"],
      [2, "test"],
      [3, "test"],
      [4, "test"],
      [5, "test"],
      [6, "test"],
      [7, "odmor"],
    ])
    expect(week.map((d) => d.tests)).toEqual([
      ["AZ", "P", "A"],
      ["Z", "Ps"],
      ["Zs", "B"],
      ["Ns", "S"],
      ["N", "BEEP_P"],
      ["BEEP_Z", "BEEP_S"],
      [],
    ])
    expect(week.flatMap((d) => d.tests)).toEqual(testedCodes({}))
    expect(week[0].title).toBe("Testovi: apsolutni zgib, propadanje, australijski zgib")
    expect(week[6].blocks.map((b) => b.kind)).toEqual(["tekst"])
    for (const d of week) expect(d.weekday).toBeUndefined()
  })

  it("burpi samo za izdržljivost (PRD F2.5), na danu 3", () => {
    const week = getTestWeek({ kind: "test", goal: "izdrzljivost" })
    expect(week[2].tests).toEqual(["Zs", "B", "BUR"])
    expect(week.flatMap((d) => d.tests)).toEqual(
      expect.arrayContaining(testedCodes({ includeBurpi: true }))
    )
  })

  it("test blokovi: bez stavki, protokol i uputstvo u meta/tekstu, beep sa EMOM intervalom", () => {
    const week = getTestWeek({ kind: "test", goal: "max" })
    const blocks = week.flatMap((d) => expandBlocks(d.blocks, {}))
    const tests = blocks.filter((b) => b.kind === "test")
    expect(tests).toHaveLength(13)
    for (const b of tests) {
      expect(b.items).toEqual([])
      expect(b.text?.length).toBeGreaterThan(10)
      expect(b.meta.previous).toBeNull()
    }
    const beeps = tests.filter((b) => b.meta.protocol === "beep")
    expect(beeps.map((b) => [b.meta.testCode, b.restKind, b.emomIntervalSec, b.sets])).toEqual([
      ["BEEP_P", "emom", 45, null],
      ["BEEP_Z", "emom", 60, null],
      ["BEEP_S", "emom", 30, null],
    ])
    const b = tests.find((t) => t.meta.testCode === "B")
    expect([b?.meta.protocol, b?.meta.perLeg, b?.restKind, b?.sets]).toEqual(["max_60s", true, "nema", 1])
    const zs = tests.find((t) => t.meta.testCode === "Zs")
    expect([zs?.label, zs?.meta.paused, zs?.meta.exerciseCode]).toEqual(["Test: Zgib", true, "zgib"])
    expect(testInstructions("BEEP_S")).toContain("EMOM 30s")
    expect(testInstructions("AZ")).toContain("upiši 0")
    expect(testInstructions("S")).toContain("manje od 15")
    expect(testInstructions("B")).toContain("slabiju nogu")
    expect(testInstructions("BUR")).toContain("MAX za 60s")
  })
})

describe("retest (Sistem 9.5, PRD F3.3)", () => {
  it("isti redosled; burpi samo ako je sledeći cilj izdržljivost", () => {
    const without = getTestWeek({ kind: "retest", nextGoal: "max" })
    const withB = getTestWeek({ kind: "retest", nextGoal: "izdrzljivost", goal: "max" })
    expect(without.flatMap((d) => d.tests)).toEqual(testedCodes({}))
    expect(withB.flatMap((d) => d.tests)).toContain("BUR")
    // Cilj tekućeg ciklusa ne odlučuje o burpiju na retestu.
    expect(getTestWeek({ kind: "retest", goal: "izdrzljivost" }).flatMap((d) => d.tests)).not.toContain("BUR")
    expect(without[6].blocks[0]).toMatchObject({ kind: "tekst" })
    expect((without[6].blocks[0] as { text: string }).text).toContain("nove maxeve")
  })

  it("prethodni max i guma u meta (prikaz na retestu)", () => {
    const week = getTestWeek({ kind: "retest", nextGoal: "izgled" })
    const z = expandBlock(week[1].blocks[0], maxTable({ Z: 45 }, { Z: "crvena" }))
    expect([z.meta.testCode, z.meta.previous, z.meta.band]).toEqual(["Z", 45, "crvena"])
  })
})

describe("lakat varijanta (PRD F2.6)", () => {
  it("podrazumevani raspored: testovi samo na upper danima, vuča sa 2 u rezervi", () => {
    const week = getTestWeek({ kind: "test", goal: "izgled", elbowMode: true, schedule: DEFAULT })
    expect(week.map((d) => [d.weekday, d.day, d.tests])).toEqual([
      ["pon", 1, ["Z", "S"]],
      ["uto", 2, []],
      ["sre", 3, []],
      ["cet", 4, ["A", "B"]],
      ["pet", 5, []],
      ["sub", 6, ["N", "BEEP_S"]],
      ["ned", 7, []],
    ])
    const all = week.flatMap((d) => d.tests)
    for (const c of ["AZ", "Zs", "Ns", "P", "Ps", "BEEP_Z", "BEEP_P"] as const) {
      expect(all).not.toContain(c)
    }
    expect([...all].sort()).toEqual(testedCodes({ elbowMode: true }).sort())
    for (const d of week) {
      expect(d.dayType).toBe(DEFAULT[d.weekday ?? "pon"] === "upper" ? "test" : "odmor")
    }
    const blocks = week.flatMap((d) => expandBlocks(d.blocks, {}))
    const rir = blocks.filter((b) => b.meta.rir !== undefined).map((b) => [b.meta.testCode, b.meta.rir])
    expect(rir).toEqual([
      ["Z", RIR_BONUS],
      ["A", RIR_BONUS],
      ["N", RIR_BONUS],
    ])
    expect(blocks.find((b) => b.meta.testCode === "Z")?.text).toContain("2 ponavljanja u rezervi")
    expect(week[6].blocks).toHaveLength(1)
    expect(week[1].blocks).toEqual([])
  })

  it("burpi (izdržljivost) ide uz B; 2 i 4 upper dana", () => {
    const two = getTestWeek({
      kind: "retest",
      nextGoal: "izdrzljivost",
      elbowMode: true,
      schedule: make("UNOOUNO"),
    })
    expect(two.filter((d) => d.dayType === "test").map((d) => [d.weekday, d.tests])).toEqual([
      ["pon", ["Z", "N", "S"]],
      ["pet", ["A", "B", "BUR", "BEEP_S"]],
    ])
    const four = getTestWeek({ kind: "test", elbowMode: true, schedule: make("UNUOUNU") })
    expect(four.filter((d) => d.dayType === "test").map((d) => [d.weekday, d.tests])).toEqual([
      ["pon", ["Z", "S"]],
      ["sre", ["A", "B"]],
      ["pet", ["N"]],
      ["ned", ["BEEP_S"]],
    ])
  })

  it("nikad dva dana vuče zaredom; traži raspored sa upper danom", () => {
    expect(() =>
      getTestWeek({ kind: "test", elbowMode: true, schedule: make("UUNOUNO") })
    ).toThrow(EngineError)
    expect(() => getTestWeek({ kind: "test", elbowMode: true })).toThrow(/raspored/)
    expect(() =>
      getTestWeek({ kind: "test", elbowMode: true, schedule: make("NONOOOO") })
    ).toThrow(/upper/)
    // Prelaz ned → pon se računa kao zaredom (kao `consecutiveUpperPairs`).
    expect(() =>
      getTestWeek({ kind: "test", elbowMode: true, schedule: make("UNOUNOU") })
    ).toThrow(/zaredom/)
    // Upper dani zaredom su u redu ako samo jedan nosi vuču (ned: samo beep S).
    expect(() =>
      getTestWeek({ kind: "test", elbowMode: true, schedule: make("UNUNUOU") })
    ).not.toThrow()
  })

  it("beep test bez intervala je greška u specifikaciji", () => {
    expect(() =>
      expandBlock(
        { kind: "test", test: "BEEP_S", exercise: "sklek", protocol: "beep", text: "x" },
        {}
      )
    ).toThrow(EngineError)
  })
})

describe("registar šablona (PRD §3)", () => {
  it("cilj → šablon, broj trening nedelja, getTemplate", () => {
    expect(TEMPLATE_BY_GOAL).toEqual({ max: "zimski", izdrzljivost: "beast", izgled: "letnji" })
    expect(TRAINING_WEEKS).toEqual({ zimski: 6, beast: 7, letnji: 6 })
    for (const id of TEMPLATE_IDS) {
      const weeks = getTemplate(id)
      expect(weeks).toHaveLength(TRAINING_WEEKS[id])
      expect(weeks[0].index).toBe(2)
      // Kopija: izmena niza ne menja registar.
      weeks.pop()
      expect(getTemplate(id)).toHaveLength(TRAINING_WEEKS[id])
    }
    expect(() => getTemplate("x" as never)).toThrow(EngineError)
  })
})

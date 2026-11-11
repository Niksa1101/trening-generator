import { describe, expect, it } from "vitest"

import {
  bandRetestRequired,
  deriveMax,
  maxTable,
  resolveMaxes,
  type TestCode,
  type TestInput,
  testedCodes,
} from "@/lib/engine"

const t = (
  values: Partial<Record<TestCode, number | null>>,
  bands: Partial<Record<TestCode, string>> = {}
): TestInput[] =>
  (Object.entries(values) as [TestCode, number | null][]).map(
    ([code, value]) => ({
      code,
      value,
      ...(bands[code] ? { band: bands[code] } : {}),
    })
  )

describe("izvedeni maxevi (PRD F2.5)", () => {
  it("Beast bez N: N = ⌈0.8 × Z⌉, Zs i Ps testirani ostaju", () => {
    const r = resolveMaxes(
      t({ AZ: 7, Z: 43, Zs: 46, A: 60, P: 60, Ps: 75, S: 83, B: 30, BUR: 22 }),
      { template: "beast" }
    )
    expect(r.values.N).toEqual({
      code: "N",
      value: 35,
      source: "izvedeno",
      raw: null,
      band: null,
      derivedFrom: "Z",
      factor: 0.8,
    })
    expect(r.values.Zs).toMatchObject({
      value: 46,
      source: "testirano",
      raw: 46,
    })
    expect(r.values.Ps?.value).toBe(75)
    expect([
      r.bezAZ,
      r.burFallback,
      r.noDipsMax,
      r.missing,
      r.bandRetest,
      r.ignored,
    ]).toEqual([false, false, false, [], [], []])
  })

  it("Zs = ⌈1.1 × Z⌉, Ps = ⌈1.2 × P⌉, Ns se ne izvodi", () => {
    const r = resolveMaxes(t({ Z: 45, A: 50, P: 60, S: 86, B: 20, N: 35 }), {
      template: "letnji",
    })
    expect(r.values.Zs).toMatchObject({
      value: 50,
      source: "izvedeno",
      derivedFrom: "Z",
      factor: 1.1,
    })
    expect(r.values.Ps).toMatchObject({
      value: 72,
      source: "izvedeno",
      derivedFrom: "P",
      factor: 1.2,
    })
    expect(r.values.N?.source).toBe("testirano")
    expect(r.values.Ns).toBeUndefined()
  })

  it("Zs float: ⌈1.1 × 50⌉ = 55 (ne 56)", () => {
    const r = resolveMaxes(t({ Z: 50, A: 50, P: 50, S: 50, B: 20 }), {
      template: "letnji",
    })
    expect(r.values.Zs?.value).toBe(55)
  })

  it("AZ < 5 ili prazno → bez AZ; Beast bez BUR → fallback 5", () => {
    expect(
      resolveMaxes(t({ AZ: 3, Z: 16, A: 38, P: 40, S: 58, B: 30 }), {
        template: "zimski",
      }).bezAZ
    ).toBe(true)
    expect(
      resolveMaxes(t({ AZ: 5, Z: 16, A: 38, P: 40, S: 58, B: 30 }), {
        template: "zimski",
      }).bezAZ
    ).toBe(false)
    const beast = resolveMaxes(
      t({ AZ: null, Z: 43, A: 60, P: 60, S: 83, B: 30 }),
      { template: "beast" }
    )
    expect([beast.bezAZ, beast.burFallback]).toEqual([true, true])
    expect(
      resolveMaxes(t({ Z: 43, A: 60, P: 60, S: 83, B: 30 }), {
        template: "letnji",
      }).burFallback
    ).toBe(false)
  })

  it("nedostajuće obavezne baze", () => {
    const r = resolveMaxes(t({ Z: 10, S: 20 }), { template: "letnji" })
    expect(r.missing).toEqual(["A", "P", "B"])
  })

  it("prenet iz retesta: vrednost se ne menja ni u lakat režimu", () => {
    const r = resolveMaxes([{ code: "Z", value: 20, carried: true }], {
      template: "zimski",
      elbowMode: true,
    })
    expect(r.values.Z).toMatchObject({ value: 20, source: "prenet" })
  })

  it("guma se pamti i nasleđuje na izvedene baze", () => {
    const r = resolveMaxes(
      t({ Z: 4, A: 12, P: 8, S: 20, B: 10 }, { Z: "crvena" }),
      { template: "zimski" }
    )
    expect([
      r.values.Z?.band,
      r.values.N?.band,
      r.values.Zs?.band,
      r.values.Ps?.band,
    ]).toEqual(["crvena", "crvena", "crvena", null])
    expect(r.bandRetest).toEqual([])
  })

  it("greške: dupli test i neispravna vrednost", () => {
    expect(() =>
      resolveMaxes(
        [
          { code: "Z", value: 1 },
          { code: "Z", value: null },
        ],
        { template: "letnji" }
      )
    ).toThrow(RangeError)
    expect(() =>
      resolveMaxes([{ code: "Z", value: 4.5 }], { template: "letnji" })
    ).toThrow(RangeError)
    expect(() =>
      resolveMaxes([{ code: "Z", value: 501 }], { template: "letnji" })
    ).toThrow(RangeError)
  })

  it("deriveMax i maxTable", () => {
    const z = maxTable({ Z: 21 }, { Z: "plava" }).Z
    expect(z).toEqual({
      code: "Z",
      value: 21,
      source: "testirano",
      raw: 21,
      band: "plava",
    })
    expect(z && deriveMax("Zs", z, 1.1)).toMatchObject({
      value: 24,
      band: "plava",
    })
  })
})

describe("minimumi i guma (Sistem 2.4, PRD F2.4)", () => {
  it.each<[TestCode, number, boolean]>([
    ["Z", 4, true],
    ["Z", 5, false],
    ["Zs", 4, true],
    ["N", 4, true],
    ["P", 4, true],
    ["P", 5, false],
    ["S", 14, true],
    ["S", 15, false],
    ["A", 9, true],
    ["A", 10, false],
    ["AZ", 0, false],
    ["B", 1, false],
  ])("%s = %s → guma: %s", (code, value, required) => {
    expect(bandRetestRequired([{ code, value }]).length > 0).toBe(required)
  })

  it("upisana guma ispunjava zahtev; netestirano se preskače", () => {
    expect(
      bandRetestRequired([{ code: "Z", value: 3, band: "crvena" }])
    ).toEqual([])
    expect(bandRetestRequired([{ code: "Z", value: null }])).toEqual([])
    expect(bandRetestRequired([{ code: "S", value: 10 }])).toEqual([
      { code: "S", value: 10, min: 15 },
    ])
  })

  it("lakat: poredi se rezultat + 2, a netestirani kodovi se ignorišu", () => {
    expect(
      bandRetestRequired([{ code: "Z", value: 3 }], { elbowMode: true })
    ).toEqual([])
    expect(
      bandRetestRequired([{ code: "Z", value: 2 }], { elbowMode: true })
    ).toEqual([{ code: "Z", value: 4, min: 5 }])
    expect(
      bandRetestRequired([{ code: "Zs", value: 2 }], { elbowMode: true })
    ).toEqual([])
    expect(
      bandRetestRequired([{ code: "Z", value: 2, carried: true }], {
        elbowMode: true,
      })
    ).toEqual([{ code: "Z", value: 2, min: 5 }])
  })

  it("resolveMaxes vraća zahteve za gumu", () => {
    const r = resolveMaxes(t({ Z: 3, A: 8, P: 40, S: 58, B: 30 }), {
      template: "zimski",
    })
    expect(r.bandRetest.map((b) => b.code)).toEqual(["Z", "A"])
  })
})

describe("lakat varijanta test nedelje (PRD F2.6, Sistem 13.3)", () => {
  it("Z, N, A: rezultat + 2 (rir_korigovano); AZ, Zs, Ns, Ps, beep Z/P se ignorišu", () => {
    const r = resolveMaxes(
      t({
        AZ: 6,
        Z: 10,
        Zs: 12,
        N: 8,
        Ns: 9,
        A: 20,
        Ps: 30,
        S: 40,
        B: 25,
        BEEP_Z: 8,
        BEEP_S: 12,
        BEEP_P: 7,
      }),
      { template: "letnji", elbowMode: true }
    )
    expect(r.values.Z).toMatchObject({
      value: 12,
      raw: 10,
      source: "rir_korigovano",
    })
    expect(r.values.N).toMatchObject({
      value: 10,
      raw: 8,
      source: "rir_korigovano",
    })
    expect(r.values.A).toMatchObject({ value: 22, source: "rir_korigovano" })
    expect(r.values.S).toMatchObject({ value: 40, source: "testirano" })
    expect(r.values.BEEP_S?.value).toBe(12)
    expect(r.ignored).toEqual(["AZ", "Zs", "Ns", "Ps", "BEEP_Z", "BEEP_P"])
    // Zs se izvodi iz korigovanog Z
    expect(r.values.Zs).toMatchObject({ value: 14, source: "izvedeno" })
    expect(r.values.AZ).toBeUndefined()
    expect(r.bezAZ).toBe(true)
  })

  it("bez P: P0 sa zamenama od S, P nije u nedostajućim", () => {
    const r = resolveMaxes(t({ Z: 10, A: 20, S: 40, B: 25 }), {
      template: "letnji",
      elbowMode: true,
    })
    expect([r.noDipsMax, r.missing, r.values.Ps]).toEqual([true, [], undefined])
  })

  it("P testiran u P4 (Sistem 13.6): + 2, Ps izveden", () => {
    const r = resolveMaxes(t({ Z: 10, A: 20, P: 18, S: 40, B: 25 }), {
      template: "letnji",
      elbowMode: true,
    })
    expect(r.values.P).toMatchObject({ value: 20, source: "rir_korigovano" })
    expect(r.values.Ps?.value).toBe(24)
    expect(r.noDipsMax).toBe(false)
  })

  it("vuča koja ne može da se testira: ⌈0.8 × stari max⌉", () => {
    const r = resolveMaxes(t({ Z: null, A: 20, S: 40, B: 25 }), {
      template: "zimski",
      elbowMode: true,
      previous: { Z: 21, N: 17, A: 99 },
    })
    expect(r.values.Z).toMatchObject({
      value: 17,
      source: "izvedeno",
      derivedFrom: "Z",
      factor: 0.8,
    })
    expect(r.values.N).toMatchObject({
      value: 14,
      source: "izvedeno",
      derivedFrom: "N",
    })
    expect(r.values.A?.value).toBe(22)
  })

  it("lista testova: normalna, lakat, sa burpijem", () => {
    expect(testedCodes({})).toEqual([
      "AZ",
      "P",
      "A",
      "Z",
      "Ps",
      "Zs",
      "B",
      "Ns",
      "S",
      "N",
      "BEEP_P",
      "BEEP_Z",
      "BEEP_S",
    ])
    expect(testedCodes({ elbowMode: true })).toEqual([
      "A",
      "Z",
      "B",
      "S",
      "N",
      "BEEP_S",
    ])
    expect(testedCodes({ includeBurpi: true }).at(-1)).toBe("BUR")
  })
})

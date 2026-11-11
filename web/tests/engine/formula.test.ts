import { describe, expect, it } from "vitest"

import {
  ceilSafe,
  descendingCount,
  descendingFromBottom,
  expandGroups,
  isPctStep,
  ladderPeakByPercent,
  myoTotals,
  normalize,
  pyramidPeakByVolume,
  pyramidScheme,
  pyramidSum,
  reps,
  restPerRep,
  scaleScheme,
  schemeMaxUnits,
  schemeSum,
  triangular,
  volumeMaxUnits,
} from "@/lib/engine"

describe("formula: Sistem 1.1 (reps = ⌈p × MAX⌉)", () => {
  it.each([
    [0.6, 45, 27],
    [0.7, 45, 32],
    [0.9, 45, 41],
    [0.4, 86, 35],
    [0.2, 86, 18],
  ])("⌈%s × %s⌉ = %s", (p, max, expected) => {
    expect(reps(p, max)).toBe(expected)
  })

  it("float zaštita: 0.55 × 100 = 55.00000000000001 daje 55, ne 56", () => {
    expect(0.55 * 100).toBeGreaterThan(55)
    expect(reps(0.55, 100)).toBe(55)
    expect(1.1 * 50).toBeGreaterThan(55)
    expect(reps(1.1, 50)).toBe(55)
    expect(reps(0.6, 45)).toBe(27)
    expect(reps(0.7, 30)).toBe(21)
    expect(reps(0.35, 60)).toBe(21)
    expect(reps(1.05, 70)).toBe(74)
    expect(reps(1.1, 20)).toBe(22)
  })

  it("odbija neispravan ulaz", () => {
    expect(() => reps(-0.1, 10)).toThrow(RangeError)
    expect(() => reps(Number.NaN, 10)).toThrow(RangeError)
    expect(() => reps(0.5, 10.5)).toThrow(RangeError)
    expect(() => reps(0.5, -1)).toThrow(RangeError)
    expect(reps(0.5, 0)).toBe(0)
  })

  it("normalize, ceilSafe i korak 5%", () => {
    expect(normalize(27.000000000000004)).toBe(27)
    expect(ceilSafe(27.000000000000004)).toBe(27)
    expect(ceilSafe(27.0000001)).toBe(28)
    expect(isPctStep(0.35)).toBe(true)
    expect(isPctStep(1.05)).toBe(true)
    expect(isPctStep(0.28)).toBe(false)
  })
})

describe("silazne odozdo (Sistem 1.3, 4C)", () => {
  it("S 58, 50→30% → 30/27/24/21/18", () => {
    expect(descendingFromBottom(0.3, 0.5, 0.05, 58)).toEqual([
      30, 27, 24, 21, 18,
    ])
  })

  it("Zimski D8: P 40, 50→30% → 20/18/16/14/12", () => {
    expect(descendingFromBottom(0.3, 0.5, 0.05, 40)).toEqual([
      20, 18, 16, 14, 12,
    ])
  })

  it("Zimski D13: Z 16, 5 serija od 25% → 8/7/6/5/4; A 38, 45→25% → 18…10", () => {
    expect(descendingFromBottom(0.25, 0.5, 0.05, 16, 5)).toEqual([
      8, 7, 6, 5, 4,
    ])
    expect(descendingFromBottom(0.25, 0.45, 0.05, 38)).toEqual([
      18, 16, 14, 12, 10,
    ])
  })

  it("broj serija i greške", () => {
    expect(descendingCount(0.3, 0.5, 0.05)).toBe(5)
    expect(descendingCount(0.25, 0.5, 0.05)).toBe(6)
    expect(() => descendingCount(0.5, 0.3, 0.05)).toThrow(RangeError)
    expect(() => descendingCount(0.3, 0.5, 0)).toThrow(RangeError)
    expect(() => descendingFromBottom(0.3, 0.5, 0.05, 40, 0)).toThrow(
      RangeError
    )
  })
})

describe("piramide i lestvice (Sistem 4D, 4G)", () => {
  it("Z 43, 3.5 × MAX → vrh 17 (zbir 153)", () => {
    expect(pyramidPeakByVolume(3.5 * 43, "lestvica")).toBe(17)
    expect(pyramidPeakByVolume(3.5 * 43, "silazna")).toBe(17)
    expect(pyramidSum(17, "lestvica")).toBe(153)
  })

  it("P 60 lestvica 2,4,6…: 3.5 × P → 28, 4 × P → 30", () => {
    expect(pyramidPeakByVolume(3.5 * 60, "lestvica", 2)).toBe(28)
    expect(pyramidPeakByVolume(4 * 60, "lestvica", 2)).toBe(30)
    expect(pyramidSum(28, "lestvica", 2)).toBe(210)
  })

  it("puna piramida: zbir n², sa ponovljenim vrhom n(n+1)", () => {
    expect(pyramidSum(14, "puna")).toBe(196)
    expect(pyramidSum(15, "puna", 1, true)).toBe(240)
    expect(pyramidPeakByVolume(196, "puna")).toBe(14)
    expect(pyramidPeakByVolume(240, "puna", 1, true)).toBe(15)
  })

  it("kod jednake udaljenosti bira manji vrh; nula cilj → 0", () => {
    // zbirovi 10 (n=4) i 15 (n=5): 12.5 je tačno između
    expect(pyramidPeakByVolume(12.5, "lestvica")).toBe(4)
    expect(pyramidPeakByVolume(0, "lestvica")).toBe(0)
    expect(() => pyramidPeakByVolume(-1, "lestvica")).toThrow(RangeError)
  })

  it("šeme", () => {
    expect(pyramidScheme(4, "silazna")).toEqual([4, 3, 2, 1])
    expect(pyramidScheme(4, "silazna", 1, true)).toEqual([4, 4, 3, 2, 1])
    expect(pyramidScheme(3, "puna")).toEqual([1, 2, 3, 2, 1])
    expect(pyramidScheme(3, "puna", 1, true)).toEqual([1, 2, 3, 3, 2, 1])
    expect(pyramidScheme(6, "lestvica", 2)).toEqual([2, 4, 6])
    expect(pyramidScheme(3, "lestvica", 1, true)).toEqual([1, 2, 3, 3])
    expect(pyramidScheme(0, "lestvica")).toEqual([])
    expect(() => pyramidScheme(5, "lestvica", 2)).toThrow(RangeError)
    expect(() => pyramidScheme(-1, "puna")).toThrow(RangeError)
  })

  it("JR/ladder vrh po procentu (PRD 3.2): n(n+1)/2 ≤ ⌈p × MAX⌉", () => {
    expect(triangular(6)).toBe(21)
    expect(ladderPeakByPercent(0.55, 40)).toBe(6) // cilj 22 → 1–6 (21)
    expect(ladderPeakByPercent(0.7, 40)).toBe(7) // cilj 28 → 1–7 (28)
    expect(ladderPeakByPercent(0.65, 58)).toBe(8) // cilj 38 → 1–8 (36)
    expect(ladderPeakByPercent(0.6, 58)).toBe(7) // cilj 35 → 1–7 (28)
    expect(ladderPeakByPercent(0.5, 0)).toBe(0)
  })
})

describe("ostale pomoćne iz Sistema 4 i 12", () => {
  it("talas: grupe → serije, pauza 5s po ponavljanju", () => {
    expect(expandGroups([2, 1], [12, 18])).toEqual([12, 12, 18])
    expect(() => expandGroups([1], [1, 2])).toThrow(RangeError)
    expect(restPerRep(12, 5)).toBe(60)
    expect(restPerRep(36, 5, 60)).toBe(240)
  })

  it("myo, skaliranje šeme i volumen u max jedinicama", () => {
    expect(myoTotals([17, 15, 13, 11], [3, 2])).toEqual([22, 20, 18, 16])
    expect(scaleScheme([2, 4, 34], 0.5)).toEqual([1, 2, 17])
    expect(() => scaleScheme([1], -1)).toThrow(RangeError)
    expect(schemeSum([1, 2, 3])).toBe(6)
    expect(volumeMaxUnits(5, 0.6)).toBe(3)
    expect(schemeMaxUnits([30, 27, 24, 21, 18], 60)).toBe(2)
    expect(schemeMaxUnits([1], 0)).toBe(0)
  })
})

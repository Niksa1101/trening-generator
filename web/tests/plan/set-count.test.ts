import { describe, expect, it } from "vitest"

import {
  autoDayStatus,
  blockSetCount,
  daySetCount,
  isOptionalItem,
  itemSetCount,
  setGroups,
  setSquareLabel,
  setTarget,
  statusSetCount,
} from "@/lib/plan/set-count"

const item = (
  position: number,
  dose: { reps?: number; repsScheme?: number[]; durationSec?: number }
) => ({
  position,
  reps: dose.reps ?? null,
  repsScheme: dose.repsScheme ?? null,
  durationSec: dose.durationSec ?? null,
})

describe("broj serija po tipu bloka (F5.3)", () => {
  it("ravne / superset: plan_block.sets po stavci", () => {
    const b = { kind: "superset", sets: 4, meta: {} }
    expect(itemSetCount(b, item(0, { reps: 10 }), 2)).toBe(4)
    expect(
      blockSetCount({
        ...b,
        items: [item(0, { reps: 10 }), item(1, { reps: 8 })],
      })
    ).toBe(8)
  })

  it("šema (piramida, top + back-off, myo): stepenik = serija, cilj iz šeme", () => {
    const b = { kind: "piramida_puna", sets: 9, meta: {} }
    const it = item(0, { repsScheme: [2, 4, 6, 4, 2] })
    expect(itemSetCount(b, it, 1)).toBe(5)
    expect(setTarget(it, 2)).toEqual({ reps: 6, durationSec: null })
  })

  it("JR / ladder: lestvice × stepenici", () => {
    const b = { kind: "jr", sets: 3, meta: {} }
    const it = item(0, { repsScheme: [1, 2, 3, 4] })
    expect(itemSetCount(b, it, 1)).toBe(12)
    expect(setTarget(it, 5)).toEqual({ reps: 2, durationSec: null })
  })

  it("EMOM: runde po stavci, ukupno runde × stavke", () => {
    const b = { kind: "emom", sets: 6, meta: { rotate: true } }
    const items = [
      item(0, { reps: 5 }),
      item(1, { reps: 5 }),
      item(2, { reps: 5 }),
    ]
    expect(blockSetCount({ ...b, items })).toBe(18)
  })

  it("HIIT: intervali se smenjuju po vežbama (i krugovi)", () => {
    const b = { kind: "hiit", sets: 8, meta: { rotate: true } }
    const items = [0, 1, 2].map((i) => item(i, { durationSec: 40 }))
    expect(items.map((it) => itemSetCount(b, it, 3))).toEqual([3, 3, 2])
    expect(blockSetCount({ ...b, items })).toBe(8)
    const twice = { ...b, meta: { rotate: true, circuits: 2 } }
    expect(blockSetCount({ ...twice, items })).toBe(16)
    expect(setTarget(items[0], 0)).toEqual({ reps: null, durationSec: 40 })
  })

  it("tekst i test se ne čekiraju", () => {
    expect(
      itemSetCount(
        { kind: "tekst", sets: null, meta: {} },
        item(0, { reps: 1 }),
        1
      )
    ).toBe(0)
    expect(
      itemSetCount({ kind: "test", sets: 1, meta: {} }, item(0, { reps: 1 }), 1)
    ).toBe(0)
  })

  it("status dana po čekiranim serijama", () => {
    expect(autoDayStatus(0, 0)).toBeNull()
    expect(autoDayStatus(0, 5)).toBe("planiran")
    expect(autoDayStatus(2, 5)).toBe("delimicno")
    expect(autoDayStatus(5, 5)).toBe("zavrsen")
  })
})

describe("MAXXING: TH/BH i penalty (D70-ui)", () => {
  it("TH/BH: serije × delovi, cilj = deo", () => {
    const b = { kind: "th_bh", sets: 3, meta: {} }
    const it0 = item(0, { repsScheme: [4, 3, 2] })
    expect(itemSetCount(b, it0, 1)).toBe(9)
    expect(blockSetCount({ ...b, items: [it0] })).toBe(9)
    expect([0, 1, 2, 3, 8].map((i) => setTarget(it0, i).reps)).toEqual([
      4, 3, 2, 4, 2,
    ])
    expect(setGroups("th_bh", 9, [4, 3, 2])).toEqual([
      [0, 1, 2],
      [3, 4, 5],
      [6, 7, 8],
    ])
    expect(setSquareLabel("th_bh", 4, 3)).toBe("Serija 2, deo 2")
    expect(setSquareLabel("jr", 7, 6)).toBe("Serija 2, stepenik 2")
    expect(setSquareLabel("ravne", 2, null)).toBe("Serija 3")
  })

  it("grupe samo kad se šema ponavlja", () => {
    expect(setGroups("piramida_silazna", 8, [8, 7, 6, 5, 4, 3, 2, 1])).toEqual([
      [0, 1, 2, 3, 4, 5, 6, 7],
    ])
    expect(setGroups("ladder", 3, [1, 2, 3])).toEqual([[0, 1, 2]])
    expect(
      setGroups("ladder", 20, [1, 2, 3, 4, 5, 5, 4, 3, 2, 1])
    ).toHaveLength(2)
  })

  it("penalty stavka: `sets` mesta za upis, ali ne ulazi u status dana", () => {
    const b = {
      kind: "penalty",
      sets: 4,
      meta: { penalty: { position: 1, trigger: "secenje" } },
    }
    const main = item(0, { repsScheme: [27, 23, 19, 15] })
    const extra = item(1, { reps: 24 })
    expect(isOptionalItem(b, main)).toBe(false)
    expect(isOptionalItem(b, extra)).toBe(true)
    expect(itemSetCount(b, extra, 2)).toBe(4)
    expect(statusSetCount(b, extra, 2)).toBe(0)
    expect(statusSetCount(b, main, 2)).toBe(4)
    expect(blockSetCount({ ...b, items: [main, extra] })).toBe(4)
    expect(daySetCount({ blocks: [{ ...b, items: [main, extra] }] })).toBe(4)
    // Bez `meta.penalty` nijedna stavka nije opciona.
    expect(isOptionalItem({ meta: {} }, extra)).toBe(false)
  })

  it("EMOM po krugovima: dužina šeme = krugovi, cilj kruga r = šema[r]", () => {
    const b = { kind: "emom", sets: 5, meta: { circuit: true } }
    const z = item(0, { repsScheme: [9, 8, 8, 7, 6] })
    expect(itemSetCount(b, z, 8)).toBe(5)
    expect(setTarget(z, 3)).toEqual({ reps: 7, durationSec: null })
  })
})

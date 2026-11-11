import { describe, expect, it } from "vitest"

import {
  autoDayStatus,
  blockSetCount,
  itemSetCount,
  setTarget,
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

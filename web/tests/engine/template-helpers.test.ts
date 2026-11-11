// templates/helpers.ts: najteži hvat (PRD F3.4) i varijanta bez AZ (PRD F2.5).
import { describe, expect, it } from "vitest"

import type { BlockSpec } from "@/lib/engine"
import {
  ACTIVE_REST,
  blockItems,
  hasHeavyGrip,
  isHeavyGripBlock,
  templateDay,
  withoutAZBlock,
} from "@/lib/engine/templates/helpers"

const rest = { kind: "fiksna", sec: 180 } as const
const az = { exercise: "apsolutni_zgib", pct: 0.4 } as const
const p = { exercise: "propadanje", pct: 0.4 } as const
const s = { exercise: "sklek", pct: 0.3 } as const

describe("blockItems", () => {
  it("vraća stavke po vrsti bloka", () => {
    expect(blockItems({ kind: "tekst", text: "x" })).toEqual([])
    expect(blockItems({ kind: "active_rest", text: "dovoljno" })).toEqual([])
    expect(
      blockItems({
        kind: "active_rest",
        text: "x",
        exercise: "cucanj",
        scheme: [3, 2, 1],
      })
    ).toEqual([{ exercise: "cucanj" }])
    expect(
      blockItems({
        kind: "top_backoff",
        top: { exercise: "zgib", base: "Zs", pct: 0.9 },
        backoff: [0.8],
        rest,
      })
    ).toHaveLength(1)
  })
})

describe("isHeavyGripBlock (PRD F3.4)", () => {
  const ravne = (base: "Z" | "Zs" | "Ps", pct: number): BlockSpec => ({
    kind: "ravne",
    sets: 3,
    item: { exercise: "zgib", base, pct },
    rest,
  })

  it("top ≥ 80% Zs/Ps da, Z ili < 80% ne", () => {
    expect(isHeavyGripBlock(ravne("Zs", 0.8))).toBe(true)
    expect(isHeavyGripBlock(ravne("Ps", 0.95))).toBe(true)
    expect(isHeavyGripBlock(ravne("Zs", 0.75))).toBe(false)
    expect(isHeavyGripBlock(ravne("Z", 0.9))).toBe(false)
  })

  it("myo, MAX, lestvica do otkaza i AZ", () => {
    expect(
      isHeavyGripBlock({
        kind: "myo",
        pcts: [0.7],
        tail: [3],
        item: { exercise: "zgib", base: "Zs" },
      })
    ).toBe(true)
    expect(
      isHeavyGripBlock({
        kind: "ravne",
        sets: 2,
        item: { exercise: "zgib", max: true },
        rest,
      })
    ).toBe(true)
    expect(
      isHeavyGripBlock({
        kind: "lestvica",
        target: { toFailure: true },
        items: [{ exercise: "zgib" }],
        rest,
      })
    ).toBe(true)
    expect(
      hasHeavyGrip([{ kind: "superset", sets: 6, items: [az, p], rest }])
    ).toBe(true)
    expect(hasHeavyGrip([{ kind: "tekst", text: "x" }])).toBe(false)
  })

  it("templateDay izvodi heavyGrip iz blokova", () => {
    const d = templateDay("upper", 1, 1, "x", [
      { kind: "ravne", sets: 1, item: s, rest: ACTIVE_REST },
    ])
    expect(d).toMatchObject({
      role: "upper",
      priority: 1,
      day: 1,
      heavyGrip: false,
    })
  })
})

describe("withoutAZBlock (PRD F2.5)", () => {
  it("blok bez AZ ostaje isti objekat", () => {
    const b: BlockSpec = { kind: "superset", sets: 6, items: [p, s], rest }
    expect(withoutAZBlock(b)).toBe(b)
  })

  it("superset samo sa AZ nestaje, sa jednom vežbom postaje ravne (meta ostaje)", () => {
    expect(
      withoutAZBlock({ kind: "superset", sets: 3, items: [az], rest })
    ).toBeNull()
    expect(
      withoutAZBlock({
        kind: "superset",
        sets: 6,
        items: [az, p],
        rest,
        meta: { x: 1 },
      })
    ).toEqual({ kind: "ravne", sets: 6, item: p, rest, meta: { x: 1 } })
  })

  it("kompleks sa 2+ preostale vežbe ostaje kompleks", () => {
    expect(
      withoutAZBlock({ kind: "kompleks", sets: 6, items: [az, p, s], rest })
    ).toEqual({ kind: "kompleks", sets: 6, items: [p, s], rest })
  })

  it("EMOM samo sa AZ nestaje; ravne AZ nestaje", () => {
    expect(
      withoutAZBlock({ kind: "emom", intervalSec: 120, rounds: 5, items: [az] })
    ).toBeNull()
    expect(
      withoutAZBlock({ kind: "ravne", sets: 2, item: az, rest })
    ).toBeNull()
  })
})

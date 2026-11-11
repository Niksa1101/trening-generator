import { describe, expect, it } from "vitest"

import {
  applyRestFactor,
  defaultRest,
  formatRest,
  type RestQuery,
  type RestSpec,
  resolveRest,
  roundRestSec,
  scaleSec,
} from "@/lib/engine"

const q = (over: Partial<RestQuery>): RestQuery => ({
  blockKind: "ravne",
  exercises: ["zgib"],
  ...over,
})

describe("pauze po tipu bloka (Sistem 5)", () => {
  it.each<[string, RestQuery, RestSpec]>([
    ["ravne ≥ 60% zgib", q({ pct: 0.6 }), { kind: "fiksna", sec: 300 }],
    ["zgib ≥ 90% → 360s", q({ pct: 0.9 }), { kind: "fiksna", sec: 360 }],
    [
      "propadanje 90% → 300s",
      q({ pct: 0.9, exercises: ["propadanje"] }),
      { kind: "fiksna", sec: 300 },
    ],
    [
      "Beast ravne 70–75% → 300s",
      q({ pct: 0.75, template: "beast" }),
      { kind: "fiksna", sec: 300 },
    ],
    [
      "AZ serije 70% → 120–150s",
      q({ pct: 0.7, exercises: ["apsolutni_zgib"] }),
      { kind: "fiksna", sec: 120, maxSec: 150 },
    ],
    [
      "AZ 90% → 150–180s",
      q({ pct: 0.9, exercises: ["apsolutni_zgib"] }),
      { kind: "fiksna", sec: 150, maxSec: 180 },
    ],
    [
      "AZ × MAX Letnji → 150s",
      q({ max: true, exercises: ["apsolutni_zgib"], template: "letnji" }),
      { kind: "fiksna", sec: 150 },
    ],
    [
      "AZ × MAX Beast → 240s",
      q({ max: true, exercises: ["apsolutni_zgib"], template: "beast" }),
      { kind: "fiksna", sec: 240 },
    ],
    [
      "Zimski ravne 60–75% → 120s",
      q({ pct: 0.6, template: "zimski", sets: 4 }),
      { kind: "fiksna", sec: 120 },
    ],
    [
      "Zimski 3 serije 40–70% → 180s",
      q({ pct: 0.6, template: "zimski", sets: 3 }),
      { kind: "fiksna", sec: 180 },
    ],
    [
      "Zimski top serije Zs → 180s",
      q({ blockKind: "top_backoff", pct: 0.8, template: "zimski" }),
      { kind: "fiksna", sec: 180 },
    ],
    [
      "Beast sklek 40% × 8 → 90s",
      q({ pct: 0.4, sets: 8, template: "beast", exercises: ["sklek"] }),
      { kind: "fiksna", sec: 90 },
    ],
    [
      "lake pomoćne: A 30% → 90s",
      q({ pct: 0.3, exercises: ["australijski_zgib"] }),
      { kind: "fiksna", sec: 90 },
    ],
    [
      "lake pomoćne: incline 30% → 60s",
      q({ pct: 0.3, exercises: ["incline_sklek"] }),
      { kind: "fiksna", sec: 60 },
    ],
    [
      "superset 2 vežbe 40% → 180s",
      q({ blockKind: "superset", pct: 0.4, exercises: ["zgib", "propadanje"] }),
      { kind: "fiksna", sec: 180 },
    ],
    [
      "superset 2 vežbe 45–50% → 180–240s",
      q({ blockKind: "superset", pct: 0.5, exercises: ["zgib", "propadanje"] }),
      { kind: "fiksna", sec: 180, maxSec: 240 },
    ],
    [
      "kompleks 3 vežbe × 7 → 120–180s",
      q({
        blockKind: "kompleks",
        sets: 7,
        exercises: ["zgib", "propadanje", "sklek"],
      }),
      { kind: "fiksna", sec: 120, maxSec: 180 },
    ],
    [
      "kompleks 3 vežbe × 9 → 60–120s",
      q({
        blockKind: "kompleks",
        sets: 9,
        exercises: ["zgib", "propadanje", "sklek"],
      }),
      { kind: "fiksna", sec: 60, maxSec: 120 },
    ],
    [
      "kompleks sa AZ → 150–180s",
      q({
        blockKind: "kompleks",
        sets: 6,
        exercises: ["apsolutni_zgib", "propadanje"],
      }),
      { kind: "fiksna", sec: 150, maxSec: 180 },
    ],
    [
      "noge → 60s",
      q({ blockKind: "superset", exercises: ["bugarski_cucanj", "zakorak"] }),
      { kind: "fiksna", sec: 60 },
    ],
    [
      "glute bridge → 45s",
      q({ exercises: ["glute_bridge"] }),
      { kind: "fiksna", sec: 45 },
    ],
    [
      "talas → 5s po pon.",
      q({ blockKind: "talas" }),
      { kind: "po_ponavljanju", perRepSec: 5 },
    ],
    [
      "silazna piramida → Do 60s",
      q({ blockKind: "piramida_silazna" }),
      { kind: "do", sec: 60 },
    ],
    [
      "lestvica (Beast) → Do 90s",
      q({ blockKind: "lestvica" }),
      { kind: "do", sec: 90 },
    ],
    [
      "AZ lestvica do otkaza → Do 150s",
      q({ blockKind: "lestvica", max: true, exercises: ["apsolutni_zgib"] }),
      { kind: "do", sec: 150 },
    ],
    [
      "puna piramida → min",
      q({ blockKind: "piramida_puna" }),
      { kind: "minimalna" },
    ],
    ["silazne → min", q({ blockKind: "silazne" }), { kind: "minimalna" }],
    ["kružni → min", q({ blockKind: "kruzni" }), { kind: "minimalna" }],
    ["EMOM → ostatak intervala", q({ blockKind: "emom" }), { kind: "emom" }],
    ["JR → active rest", q({ blockKind: "jr" }), { kind: "active_rest" }],
    ["myo → 180s", q({ blockKind: "myo" }), { kind: "fiksna", sec: 180 }],
    [
      "tempo → 120–180s",
      q({ blockKind: "tempo" }),
      { kind: "fiksna", sec: 120, maxSec: 180 },
    ],
    [
      "tekst → nema",
      q({ blockKind: "tekst", exercises: [] }),
      { kind: "nema" },
    ],
    ["test → nema", q({ blockKind: "test", exercises: [] }), { kind: "nema" }],
    [
      "ABS → min",
      q({ blockKind: "abs", exercises: ["crunch"] }),
      { kind: "minimalna" },
    ],
  ])("%s", (_, query, expected) => {
    expect(defaultRest(query)).toEqual(expected)
  })
})

describe("razrešavanje i faktor pauze (Sistem 13.3)", () => {
  it("resolveRest za sve vrste", () => {
    const base = q({})
    expect(
      resolveRest({ kind: "fiksna", sec: 120, maxSec: 150 }, base)
    ).toMatchObject({ kind: "fiksna", sec: 120, maxSec: 150 })
    expect(resolveRest({ kind: "do", sec: 60 }, base)).toMatchObject({
      kind: "do",
      sec: 60,
      maxSec: null,
    })
    expect(
      resolveRest({ kind: "po_ponavljanju", perRepSec: 5, extraSec: 30 }, base)
    ).toMatchObject({ perRepSec: 5, extraSec: 30 })
    expect(
      resolveRest({ kind: "po_ponavljanju", perRepSec: 5 }, base).extraSec
    ).toBeNull()
    expect(
      resolveRest({ kind: "active_rest", sec: 120, text: "čučanj" }, base)
    ).toMatchObject({ sec: 120, text: "čučanj" })
    expect(resolveRest({ kind: "active_rest" }, base)).toMatchObject({
      sec: null,
      text: null,
    })
    expect(resolveRest({ kind: "minimalna" }, base).kind).toBe("minimalna")
    expect(resolveRest({ kind: "auto" }, q({ pct: 0.9 }))).toMatchObject({
      kind: "fiksna",
      sec: 360,
    })
  })

  it("faktor 1 je identitet; ×1.5 i ×1.25 zaokružuju nagore na 5s", () => {
    const r = resolveRest({ kind: "fiksna", sec: 120, maxSec: 150 }, q({}))
    expect(applyRestFactor(r, 1)).toBe(r)
    expect(applyRestFactor(r, 1.5)).toMatchObject({ sec: 180, maxSec: 225 })
    expect(applyRestFactor(r, 1.25)).toMatchObject({ sec: 150, maxSec: 190 })
    const p = resolveRest(
      { kind: "po_ponavljanju", perRepSec: 5, extraSec: 30 },
      q({})
    )
    expect(applyRestFactor(p, 1.5)).toMatchObject({
      perRepSec: 8,
      extraSec: 45,
    })
    expect(() => applyRestFactor(r, 0)).toThrow(RangeError)
    expect(roundRestSec(56.25)).toBe(60)
    expect(roundRestSec(45)).toBe(45)
    expect(scaleSec(30, 1.5)).toBe(45)
    expect(scaleSec(null, 1.5)).toBeNull()
    expect(scaleSec(33, 1)).toBe(33)
  })

  it("prikaz (PRD F4.5)", () => {
    const f = (spec: RestSpec, emom?: number) =>
      formatRest(resolveRest(spec, q({})), emom)
    expect(f({ kind: "fiksna", sec: 300 })).toBe("300s")
    expect(f({ kind: "fiksna", sec: 120, maxSec: 150 })).toBe("120–150s")
    expect(f({ kind: "do", sec: 90 })).toBe("Do 90s")
    expect(f({ kind: "minimalna" })).toBe("min")
    expect(f({ kind: "emom" }, 40)).toBe("EMOM 40s")
    expect(f({ kind: "emom" })).toBe("EMOM")
    expect(f({ kind: "po_ponavljanju", perRepSec: 5 })).toBe("5s po pon.")
    expect(f({ kind: "active_rest", sec: 120 })).toBe("active rest 120s")
    expect(f({ kind: "active_rest" })).toBe("active rest")
    expect(f({ kind: "nema" })).toBe("")
  })
})

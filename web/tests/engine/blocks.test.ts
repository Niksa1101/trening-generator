import { describe, expect, it } from "vitest"

import {
  type BlockModifiers,
  type BlockSpec,
  type DraftItem,
  EngineError,
  expandBlock,
  expandBlocks,
  type GeneratedItem,
  IDENTITY_MODIFIERS,
  maxTable,
} from "@/lib/engine"

const LETNJI = maxTable(
  { AZ: 11, Z: 45, Zs: 51, N: 35, A: 50, P: 60, Ps: 70, S: 86, B: 20 },
  { Z: "crvena" }
)
const BEAST = maxTable({
  AZ: 7,
  Z: 43,
  Zs: 46,
  A: 60,
  P: 60,
  Ps: 75,
  S: 83,
  B: 30,
})
const ZIMSKI = maxTable({
  AZ: 3,
  Z: 16,
  Zs: 21,
  N: 15,
  A: 38,
  P: 40,
  Ps: 47,
  S: 58,
  B: 30,
})

/** DB check: tačno jedno od reps, repsScheme, durationSec. */
function assertOneDose(items: GeneratedItem[]) {
  for (const i of items) {
    const n = [i.reps, i.repsScheme, i.durationSec].filter(
      (v) => v !== null
    ).length
    expect(n, i.exerciseCode).toBe(1)
  }
}

describe("ravne, superset, kompleks, tempo", () => {
  it("ravne: formula, guma, pozicija, pauza 300s", () => {
    const b = expandBlock(
      {
        kind: "ravne",
        sets: 5,
        item: { exercise: "zgib", pct: 0.6 },
        rest: { kind: "auto" },
      },
      LETNJI,
      { position: 3 }
    )
    expect(b).toMatchObject({
      position: 3,
      kind: "ravne",
      label: null,
      sets: 5,
      restKind: "fiksna",
      restSec: 300,
    })
    expect(b.items[0]).toEqual({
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
      band: "crvena",
      substitutedFrom: null,
      note: null,
    })
  })

  it("noge: po nozi iz kataloga, wall sit vreme, opseg pauze u meta", () => {
    const b = expandBlock(
      {
        kind: "superset",
        sets: 5,
        items: [
          { exercise: "bugarski_cucanj", pct: 0.4 },
          { exercise: "wall_sit", durationSec: 60 },
          { exercise: "skok_iskorak", pct: 0.35, perLeg: false },
        ],
        rest: { kind: "fiksna", sec: 60, maxSec: 90 },
      },
      BEAST
    )
    expect(b.label).toBe("Superset ×5")
    expect(
      b.items.map((i) => [i.exerciseCode, i.reps, i.durationSec, i.perLeg])
    ).toEqual([
      ["bugarski_cucanj", 12, null, true],
      ["wall_sit", null, 60, false],
      ["skok_iskorak", 11, null, false],
    ])
    expect(b.items[1].baseCode).toBeNull()
    expect(b.meta.restMaxSec).toBe(90)
    assertOneDose(b.items)
  })

  it("kompleks Letnji D24: Z 40% Zs + P 30% Ps + incline 25%", () => {
    const b = expandBlock(
      {
        kind: "kompleks",
        sets: 7,
        items: [
          { exercise: "zgib", base: "Zs", pct: 0.4 },
          { exercise: "propadanje", base: "Ps", pct: 0.3 },
          { exercise: "incline_sklek", pct: 0.25 },
        ],
        rest: { kind: "auto" },
      },
      LETNJI
    )
    expect(b.label).toBe("Kompleks ×7")
    expect(b.items.map((i) => i.reps)).toEqual([21, 21, 22])
    expect([b.restSec, b.meta.restMaxSec]).toEqual([120, 180])
  })

  it("tempo 30X0 (Zimski D8: Z 4×35% = 6)", () => {
    const b = expandBlock(
      {
        kind: "tempo",
        tempo: "30X0",
        sets: 4,
        item: { exercise: "zgib", pct: 0.35 },
        rest: { kind: "fiksna", sec: 120 },
      },
      ZIMSKI
    )
    expect([b.label, b.meta.tempo, b.sets, b.items[0].reps]).toEqual([
      "Tempo 30X0",
      "30X0",
      4,
      6,
    ])
  })

  it("label i meta iz šablona imaju prednost / se prenose", () => {
    const b = expandBlock(
      {
        kind: "ravne",
        sets: 2,
        label: "Otvarač",
        meta: { izvor: "9.3" },
        item: { exercise: "sklek", fixedReps: 10, note: "lagano" },
        rest: { kind: "nema" },
      },
      LETNJI
    )
    expect([
      b.label,
      b.meta.izvor,
      b.items[0].reps,
      b.items[0].note,
      b.restKind,
    ]).toEqual(["Otvarač", "9.3", 10, "lagano", "nema"])
  })
})

describe("top + back-off (Sistem 4A)", () => {
  it("Letnji D36: Z 90% Zs, 80/70/65% Z → 46/36/32/30 sa formulama po seriji", () => {
    const b = expandBlock(
      {
        kind: "top_backoff",
        top: { exercise: "zgib", base: "Zs", pct: 0.9 },
        backoff: [0.8, 0.7, 0.65],
        rest: { kind: "auto" },
      },
      LETNJI
    )
    expect(b.sets).toBe(4)
    expect(b.restSec).toBe(360)
    const item = b.items[0]
    expect([
      item.baseCode,
      item.baseValue,
      item.pct,
      item.reps,
      item.repsScheme,
    ]).toEqual(["Zs", 51, 0.9, null, [46, 36, 32, 30]])
    expect(b.meta.setFormulas?.["0"]?.map((f) => `${f.pct}×${f.base}`)).toEqual(
      ["0.9×Zs", "0.8×Z", "0.7×Z", "0.65×Z"]
    )
  })

  it("Letnji D43: propadanje 105% Ps, 70/60/55% P", () => {
    const b = expandBlock(
      {
        kind: "top_backoff",
        top: { exercise: "propadanje", base: "Ps", pct: 1.05 },
        backoff: [0.7, 0.6, 0.55],
        rest: { kind: "fiksna", sec: 300 },
      },
      LETNJI
    )
    expect(b.items[0].repsScheme).toEqual([74, 42, 36, 33])
  })
})

describe("silazne (Sistem 1.3, 4C)", () => {
  it("S 58 → 30/27/24/21/18, pct = dno, meta.descending", () => {
    const b = expandBlock(
      {
        kind: "silazne",
        from: 0.5,
        to: 0.3,
        item: { exercise: "sklek" },
        rest: { kind: "auto" },
      },
      ZIMSKI
    )
    expect(b.items[0].repsScheme).toEqual([30, 27, 24, 21, 18])
    expect([b.items[0].pct, b.items[0].plannedPct, b.sets, b.restKind]).toEqual(
      [0.3, 0.3, 5, "minimalna"]
    )
    expect(b.meta.descending).toEqual({
      pTop: 0.5,
      pBottom: 0.3,
      stepPct: 0.05,
      stepReps: 3,
    })
  })

  it("Zimski D13: Z 16, 5 serija od 25% → 8…4", () => {
    const b = expandBlock(
      {
        kind: "silazne",
        from: 0.5,
        to: 0.25,
        sets: 5,
        item: { exercise: "zgib" },
        rest: { kind: "minimalna" },
      },
      ZIMSKI
    )
    expect(b.items[0].repsScheme).toEqual([8, 7, 6, 5, 4])
  })

  it("greške: bez baze, neispravan broj serija", () => {
    expect(() =>
      expandBlock(
        {
          kind: "silazne",
          from: 0.5,
          to: 0.3,
          item: { exercise: "wall_sit" },
          rest: { kind: "minimalna" },
        },
        ZIMSKI
      )
    ).toThrow(EngineError)
    expect(() =>
      expandBlock(
        {
          kind: "silazne",
          from: 0.5,
          to: 0.3,
          sets: 0,
          item: { exercise: "sklek" },
          rest: { kind: "minimalna" },
        },
        ZIMSKI
      )
    ).toThrow(EngineError)
  })
})

describe("piramide i lestvice (Sistem 4D)", () => {
  it("Letnji D11: silazna piramida šir. N + pike, vrh 40% N = 14; ista šema za obe vežbe", () => {
    const b = expandBlock(
      {
        kind: "piramida_silazna",
        peak: { pct: 0.4 },
        items: [
          { exercise: "siroki_neutralni_zgib" },
          { exercise: "pike_sklek" },
        ],
        rest: { kind: "auto" },
      },
      LETNJI
    )
    expect([b.label, b.restKind, b.restSec, b.sets]).toEqual([
      "Silazna piramida",
      "do",
      60,
      14,
    ])
    expect(b.items[0].repsScheme?.[0]).toBe(14)
    expect(b.items[1].repsScheme).toEqual(b.items[0].repsScheme)
    expect(b.items[1]).toMatchObject({ baseCode: "N", baseValue: 35, pct: 0.4 })
    expect(b.meta.peak).toEqual({ value: 14, source: "pct" })
  })

  it("Letnji D18: vrhovi +1; D11 fiksni vrh 14", () => {
    const plus = expandBlock(
      {
        kind: "piramida_silazna",
        peak: { pct: 0.35, plus: 1 },
        items: [{ exercise: "neutralni_zgib" }],
        rest: { kind: "auto" },
      },
      LETNJI
    )
    expect(plus.items[0].repsScheme?.[0]).toBe(14)
    const fixed = expandBlock(
      {
        kind: "piramida_silazna",
        peak: { fixed: 14 },
        items: [
          { exercise: "australijski_zgib" },
          { exercise: "incline_sklek" },
        ],
        rest: { kind: "do", sec: 60 },
      },
      LETNJI
    )
    expect(fixed.items[0]).toMatchObject({ baseCode: null, pct: null })
    expect(fixed.items[0].repsScheme?.length).toBe(14)
    expect(fixed.meta.peak?.source).toBe("fixed")
  })

  it("Letnji D25/D39: puna piramida vrh 30% A = 15; vrh 15 (2×)", () => {
    const b = expandBlock(
      {
        kind: "piramida_puna",
        peak: { pct: 0.3 },
        items: [
          { exercise: "australijski_chin_up" },
          { exercise: "skullcrusher" },
          { exercise: "bench_dips" },
        ],
        rest: { kind: "auto" },
      },
      LETNJI
    )
    expect([b.label, b.restKind]).toEqual(["Puna piramida", "minimalna"])
    expect(b.items[0].repsScheme).toEqual([
      1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 14, 13, 12, 11, 10, 9,
      8, 7, 6, 5, 4, 3, 2, 1,
    ])
    const twice = expandBlock(
      {
        kind: "piramida_puna",
        peak: { pct: 0.4, plus: 1, repeatPeak: true },
        items: [{ exercise: "chin_up" }, { exercise: "sklek" }],
        rest: { kind: "minimalna" },
      },
      LETNJI
    )
    const s = twice.items[0].repsScheme ?? []
    expect(s.filter((v) => v === 15)).toHaveLength(2)
    expect(s.reduce((a, v) => a + v, 0)).toBe(240)
  })

  it("Beast D8: Z lestvica 3.5 × Z → 17; P 2,4,6… 3.5 × P → 28", () => {
    const z = expandBlock(
      {
        kind: "lestvica",
        target: { volumeX: 3.5 },
        items: [{ exercise: "zgib" }],
        rest: { kind: "auto" },
      },
      BEAST
    )
    expect([
      z.items[0].repsScheme?.at(-1),
      z.sets,
      z.restSec,
      z.meta.peak?.target,
    ]).toEqual([17, 17, 90, 150.5])
    const p = expandBlock(
      {
        kind: "lestvica",
        target: { volumeX: 3.5 },
        step: 2,
        items: [{ exercise: "propadanje" }],
        rest: { kind: "auto" },
      },
      BEAST
    )
    expect(p.items[0].repsScheme?.at(-1)).toBe(28)
    expect(p.items[0].repsScheme?.reduce((a, v) => a + v, 0)).toBe(210)
    expect(p.meta.peak?.step).toBe(2)
  })

  it("Beast D43: sklek 2,4…do 40% S (34), šir. N = pola (17); ned. 8 +1 → 36/18", () => {
    const spec = (plus: number): BlockSpec => ({
      kind: "lestvica",
      target: { pct: 0.4, base: "S", plus },
      step: 2,
      items: [
        { exercise: "sklek" },
        { exercise: "siroki_neutralni_zgib", schemeFactor: 0.5 },
      ],
      rest: { kind: "do", sec: 90 },
    })
    const w7 = expandBlock(spec(0), BEAST)
    expect(w7.items.map((i) => i.repsScheme?.at(-1))).toEqual([34, 17])
    const w8 = expandBlock(spec(1), BEAST)
    expect(w8.items.map((i) => i.repsScheme?.at(-1))).toEqual([36, 18])
  })

  it("Beast D46: lestvica Z 1…35% Z = 16, isti broj burpija", () => {
    const b = expandBlock(
      {
        kind: "lestvica",
        target: { pct: 0.35 },
        items: [{ exercise: "zgib" }, { exercise: "burpi" }],
        rest: { kind: "minimalna" },
      },
      BEAST
    )
    expect(b.items.map((i) => i.repsScheme?.at(-1))).toEqual([16, 16])
  })

  it("lestvica do otkaza (AZ): 1…AZ, pauza Do 150s", () => {
    const b = expandBlock(
      {
        kind: "lestvica",
        target: { toFailure: true },
        items: [{ exercise: "apsolutni_zgib" }],
        rest: { kind: "auto" },
      },
      BEAST
    )
    expect([b.label, b.restKind, b.restSec]).toEqual([
      "Lestvica do otkaza",
      "do",
      150,
    ])
    expect(b.items[0]).toMatchObject({
      repsScheme: [1, 2, 3, 4, 5, 6, 7],
      note: "do otkaza",
      baseCode: "AZ",
    })
    expect(() =>
      expandBlock(
        {
          kind: "lestvica",
          target: { toFailure: true },
          items: [{ exercise: "wall_sit" }],
          rest: { kind: "auto" },
        },
        BEAST
      )
    ).toThrow(EngineError)
  })

  it("greške: bez stavki, vrh bez baze", () => {
    expect(() =>
      expandBlock(
        {
          kind: "piramida_puna",
          peak: { pct: 0.4 },
          items: [],
          rest: { kind: "auto" },
        },
        LETNJI
      )
    ).toThrow(EngineError)
    expect(() =>
      expandBlock(
        {
          kind: "piramida_puna",
          peak: { pct: 0.4 },
          items: [{ exercise: "wall_sit" }],
          rest: { kind: "auto" },
        },
        LETNJI
      )
    ).toThrow(EngineError)
  })
})

describe("JR / ladder (Sistem 4G, PRD 3.2)", () => {
  it("Zimski D24: JR propadanje 3×(1–6), ladder 3×(1–7), JR sklek 3×(1–8)", () => {
    const jr = expandBlock(
      {
        kind: "jr",
        sets: 3,
        peak: { sumPct: 0.55 },
        item: { exercise: "propadanje" },
        rest: { kind: "auto" },
      },
      ZIMSKI
    )
    expect([
      jr.label,
      jr.sets,
      jr.restKind,
      jr.items[0].repsScheme,
      jr.meta.hold,
    ]).toEqual([
      "JR 3×(1–6)",
      3,
      "active_rest",
      [1, 2, 3, 4, 5, 6],
      "4s gore, 4s dole",
    ])
    expect(jr.meta.peak).toEqual({ value: 6, source: "sumPct", target: 22 })
    const ladder = expandBlock(
      {
        kind: "ladder",
        sets: 3,
        peak: { sumPct: 0.7 },
        item: { exercise: "propadanje" },
        rest: { kind: "auto" },
      },
      ZIMSKI
    )
    expect([ladder.label, ladder.items[0].repsScheme?.at(-1)]).toEqual([
      "Ladder 3×(1–7)",
      7,
    ])
    const sklek = expandBlock(
      {
        kind: "jr",
        sets: 3,
        peak: { sumPct: 0.65 },
        item: { exercise: "sklek" },
        rest: { kind: "active_rest" },
      },
      ZIMSKI
    )
    expect(sklek.items[0].repsScheme?.at(-1)).toBe(8)
  })
})

describe("EMOM (Sistem 4E)", () => {
  it("Letnji D27: EMOM 45s × 15 parova (Z 20% + P 20%)", () => {
    const b = expandBlock(
      {
        kind: "emom",
        intervalSec: 45,
        rounds: 15,
        items: [
          { exercise: "zgib", pct: 0.2 },
          { exercise: "propadanje", pct: 0.2 },
        ],
      },
      LETNJI
    )
    expect([b.label, b.sets, b.restKind, b.emomIntervalSec, b.restSec]).toEqual(
      ["EMOM 45s × 15", 15, "emom", 45, null]
    )
    expect(b.items.map((i) => i.reps)).toEqual([9, 12])
  })

  it("burpi bez BUR testa: fiksno 5 (PRD F2.5)", () => {
    const b = expandBlock(
      {
        kind: "emom",
        intervalSec: 60,
        rounds: 8,
        items: [
          { exercise: "zgib", pct: 0.25 },
          { exercise: "burpi_sa_sklekom", pct: 0.2 },
        ],
      },
      BEAST
    )
    expect(b.items[1]).toMatchObject({
      reps: 5,
      baseCode: null,
      pct: null,
      note: "fiksno 5 (nema BUR testa)",
    })
  })

  it("greške: bez stavki, interval 0", () => {
    expect(() =>
      expandBlock(
        { kind: "emom", intervalSec: 30, rounds: 12, items: [] },
        LETNJI
      )
    ).toThrow(EngineError)
    expect(() =>
      expandBlock(
        {
          kind: "emom",
          intervalSec: 0,
          rounds: 12,
          items: [{ exercise: "zgib", pct: 0.2 }],
        },
        LETNJI
      )
    ).toThrow(EngineError)
  })
})

describe("talas (Sistem 4F)", () => {
  it("Beast D22: grupe 5-4-3-2-1, pauza 5s po ponavljanju propadanja", () => {
    const b = expandBlock(
      {
        kind: "talas",
        groups: [5, 4, 3, 2, 1],
        pcts: [0.2, 0.3, 0.4, 0.5, 0.6],
        items: [
          { exercise: "apsolutni_zgib", fixedReps: 1 },
          { exercise: "propadanje_na_sipci" },
        ],
        rest: { perRepSec: 5 },
      },
      BEAST
    )
    expect([b.sets, b.restKind, b.restPerRepSec]).toEqual([
      15,
      "po_ponavljanju",
      5,
    ])
    expect(b.items[0]).toMatchObject({ reps: 1, baseCode: null })
    expect(b.items[1].repsScheme).toEqual([
      12, 12, 12, 12, 12, 18, 18, 18, 18, 24, 24, 24, 30, 30, 36,
    ])
    expect(b.items[1]).toMatchObject({ baseCode: "P", pct: 0.2 })
    expect(b.meta.groups).toEqual([5, 4, 3, 2, 1])
    expect(b.meta.groupRestSec).toEqual([60, 90, 120, 150, 180])
    expect(b.meta.setFormulas?.["1"]).toHaveLength(15)
    assertOneDose(b.items)
  })

  it("Beast D43: sa zgibom, dodatak na pauzu po grupi", () => {
    const b = expandBlock(
      {
        kind: "talas",
        groups: [5, 4, 3, 2, 1],
        pcts: [0.2, 0.3, 0.4, 0.5, 0.6],
        items: [
          { exercise: "apsolutni_zgib", fixedReps: 1 },
          { exercise: "propadanje_na_sipci" },
          { exercise: "zgib" },
        ],
        rest: { perRepSec: 5, extraSec: [30, 30, 60, 60, 60] },
      },
      BEAST
    )
    expect(b.meta.groupRestSec).toEqual([90, 120, 180, 210, 240])
    expect(b.meta.restExtraSec).toEqual([30, 30, 60, 60, 60])
    expect(
      b.items[2].repsScheme?.filter((v, i, a) => a.indexOf(v) === i)
    ).toEqual([9, 13, 18, 22, 26])
  })

  it("konstantan dodatak i bez procentnih stavki", () => {
    const b = expandBlock(
      {
        kind: "talas",
        groups: [1, 1],
        pcts: [0.2, 0.3],
        items: [{ exercise: "propadanje_na_sipci" }],
        rest: { perRepSec: 5, extraSec: 30 },
      },
      BEAST
    )
    expect(b.meta.groupRestSec).toEqual([90, 120])
    const onlyFixed = expandBlock(
      {
        kind: "talas",
        groups: [2],
        pcts: [0.2],
        items: [{ exercise: "apsolutni_zgib", fixedReps: 1 }],
        rest: { perRepSec: 5 },
      },
      BEAST
    )
    expect(onlyFixed.meta.groupRestSec).toEqual([0])
  })

  it("greške: grupe i procenti različite dužine", () => {
    expect(() =>
      expandBlock(
        {
          kind: "talas",
          groups: [1],
          pcts: [0.2, 0.3],
          items: [{ exercise: "zgib" }],
          rest: { perRepSec: 5 },
        },
        BEAST
      )
    ).toThrow(EngineError)
    expect(() =>
      expandBlock(
        {
          kind: "talas",
          groups: [0],
          pcts: [0.2],
          items: [{ exercise: "zgib" }],
          rest: { perRepSec: 5 },
        },
        BEAST
      )
    ).toThrow(EngineError)
  })
})

describe("myo (Sistem 4G)", () => {
  it("Zimski D25: (80/70/60/50% Zs) + 3 + 2 → 17/15/13/11", () => {
    const b = expandBlock(
      {
        kind: "myo",
        pcts: [0.8, 0.7, 0.6, 0.5],
        tail: [3, 2],
        item: { exercise: "zgib", base: "Zs" },
      },
      ZIMSKI
    )
    expect([b.label, b.sets, b.restSec]).toEqual(["Myo setovi", 4, 180])
    expect(b.items[0]).toMatchObject({
      repsScheme: [17, 15, 13, 11],
      baseCode: "Zs",
      pct: 0.8,
      note: "+3+2 (10–15s između delova)",
    })
    expect(b.meta.myoTail).toEqual([3, 2])
    expect(b.meta.setFormulas?.["0"]?.map((f) => f.pct)).toEqual([
      0.8, 0.7, 0.6, 0.5,
    ])
  })

  it("bez repa i sa zadatom pauzom; greška bez procenata", () => {
    const b = expandBlock(
      {
        kind: "myo",
        pcts: [0.8],
        tail: [],
        item: { exercise: "zgib", base: "Zs" },
        rest: { kind: "active_rest" },
      },
      ZIMSKI
    )
    expect([b.items[0].note, b.restKind]).toEqual([null, "active_rest"])
    expect(() =>
      expandBlock(
        { kind: "myo", pcts: [], tail: [], item: { exercise: "zgib" } },
        ZIMSKI
      )
    ).toThrow(EngineError)
  })
})

describe("kružni, ABS, HIIT, active rest, tekst", () => {
  it("Beast D9: kružni ×4, minimalna pauza", () => {
    const b = expandBlock(
      {
        kind: "kruzni",
        rounds: 4,
        items: [
          { exercise: "bugarski_cucanj", pct: 0.35 },
          { exercise: "glute_lever", pct: 0.3 },
          { exercise: "cucanj", pct: 0.4 },
          { exercise: "zakorak", pct: 0.3 },
          { exercise: "wall_sit", durationSec: 45 },
        ],
      },
      BEAST
    )
    expect([b.label, b.sets, b.restKind]).toEqual(["Kružni ×4", 4, "minimalna"])
    expect(b.items.map((i) => i.reps ?? i.durationSec)).toEqual([
      11, 9, 12, 9, 45,
    ])
    expect(() =>
      expandBlock({ kind: "kruzni", rounds: 4, items: [] }, BEAST)
    ).toThrow(EngineError)
  })

  it("ABS i HIIT: fiksni brojevi, nivo, rad/odmor", () => {
    const abs = expandBlock(
      {
        kind: "abs",
        level: 2,
        rounds: 3,
        items: [
          { exercise: "crunch", fixedReps: 20 },
          { exercise: "plank_podlaktice", durationSec: 40 },
        ],
      },
      BEAST
    )
    expect([abs.label, abs.meta.level, abs.restKind]).toEqual([
      "ABS 2",
      2,
      "minimalna",
    ])
    const hiit = expandBlock(
      {
        kind: "hiit",
        level: 1,
        rounds: 8,
        workSec: 30,
        restSec: 30,
        items: [
          { exercise: "jumping_jacks" },
          { exercise: "burpi", fixedReps: 5 },
        ],
      },
      BEAST
    )
    expect([
      hiit.label,
      hiit.meta.workSec,
      hiit.restKind,
      hiit.restSec,
    ]).toEqual(["HIIT 1", 30, "fiksna", 30])
    expect(hiit.items.map((i) => i.durationSec ?? i.reps)).toEqual([30, 5])
    assertOneDose(hiit.items)
  })

  it("active rest: čučanj 6…1 u 120s; bez vežbe samo tekst", () => {
    const b = expandBlock(
      {
        kind: "active_rest",
        text: "čučanj 6-5-4-3-2-1 u 120s",
        exercise: "cucanj",
        scheme: [6, 5, 4, 3, 2, 1],
        windowSec: 120,
      },
      ZIMSKI
    )
    expect([b.restKind, b.restSec, b.text, b.label]).toEqual([
      "active_rest",
      120,
      "čučanj 6-5-4-3-2-1 u 120s",
      "Active rest",
    ])
    expect(b.items[0]).toMatchObject({
      exerciseCode: "cucanj",
      repsScheme: [6, 5, 4, 3, 2, 1],
      baseCode: null,
    })
    const t = expandBlock(
      { kind: "active_rest", text: "N 5-4-3-2-1 dovoljno" },
      ZIMSKI
    )
    expect([t.items.length, t.restSec]).toEqual([0, null])
  })

  it("tekst: rehab bez stavki", () => {
    const b = expandBlock(
      { kind: "tekst", text: "Rehab podlaktice", exercise: "rehab_podlaktice" },
      ZIMSKI
    )
    expect([
      b.kind,
      b.text,
      b.items.length,
      b.meta.exerciseCode,
      b.restKind,
    ]).toEqual(["tekst", "Rehab podlaktice", 0, "rehab_podlaktice", "nema"])
    expect(expandBlock({ kind: "tekst", text: "x" }, ZIMSKI).meta).toEqual({})
  })
})

describe("validacija stavki i maxeva", () => {
  it("tačno jedno doziranje", () => {
    expect(() =>
      expandBlock(
        {
          kind: "ravne",
          sets: 3,
          item: { exercise: "zgib" },
          rest: { kind: "auto" },
        },
        LETNJI
      )
    ).toThrow(EngineError)
    expect(() =>
      expandBlock(
        {
          kind: "ravne",
          sets: 3,
          item: { exercise: "zgib", pct: 0.5, fixedReps: 5 },
          rest: { kind: "auto" },
        },
        LETNJI
      )
    ).toThrow(/tačno jedno doziranje/)
    expect(() =>
      expandBlock(
        { kind: "superset", sets: 3, items: [], rest: { kind: "auto" } },
        LETNJI
      )
    ).toThrow(EngineError)
    expect(() =>
      expandBlock(
        {
          kind: "ravne",
          sets: 0,
          item: { exercise: "zgib", pct: 0.5 },
          rest: { kind: "auto" },
        },
        LETNJI
      )
    ).toThrow(EngineError)
  })

  it("nedostajući max baca missing_max", () => {
    try {
      expandBlock(
        {
          kind: "ravne",
          sets: 3,
          item: { exercise: "neutralni_zgib", pct: 0.5 },
          rest: { kind: "auto" },
        },
        BEAST
      )
      expect.unreachable()
    } catch (e) {
      expect(e).toBeInstanceOf(EngineError)
      expect((e as EngineError).code).toBe("missing_max")
    }
  })
})

describe("modifikatori (TECH §4.4 koraci 6–10)", () => {
  it("identitet ne menja ništa", () => {
    const spec: BlockSpec = {
      kind: "ravne",
      sets: 5,
      item: { exercise: "zgib", pct: 0.8 },
      rest: { kind: "auto" },
    }
    expect(
      expandBlock(spec, LETNJI, { modifiers: IDENTITY_MODIFIERS })
    ).toEqual(expandBlock(spec, LETNJI))
  })

  // Primer lakat L0 modifikatora (samo za test redosleda): plafon vuče 60%, V 50%, pauza ×1.5,
  // propadanje → uski incline sklek od S × 0.8.
  const elbowLike: Partial<BlockModifiers> = {
    capPct: (q) => (q.pattern === "vuca" ? Math.min(q.pct, 0.6) : q.pct),
    sets: (sets, q) =>
      q.patterns.includes("vuca") ? Math.max(2, Math.round(sets * 0.5)) : sets,
    peak: (peak, q) =>
      q.patterns.includes("vuca") ? Math.round(peak * Math.sqrt(0.5)) : peak,
    restFactor: () => 1.5,
    substitute: (d: DraftItem): DraftItem =>
      d.exercise === "propadanje"
        ? {
            ...d,
            exercise: "uski_incline_sklek",
            base: d.base === null ? null : "S",
            pct: d.pct === null ? null : d.pct * 0.8,
            schemeFactor: 0.8,
            substitutedFrom: "propadanje",
          }
        : d,
  }

  it("plafon → pct, plannedPct ostaje; V → serije; pauza × 1.5", () => {
    const b = expandBlock(
      {
        kind: "ravne",
        sets: 5,
        item: { exercise: "zgib", pct: 0.8 },
        rest: { kind: "auto" },
      },
      LETNJI,
      { modifiers: elbowLike }
    )
    expect([
      b.sets,
      b.restSec,
      b.items[0].pct,
      b.items[0].plannedPct,
      b.items[0].reps,
    ]).toEqual([3, 450, 0.6, 0.8, 27])
  })

  it("MAX pod plafonom postaje ⌈plafon × MAX⌉", () => {
    const b = expandBlock(
      {
        kind: "ravne",
        sets: 2,
        item: { exercise: "apsolutni_zgib", max: true },
        rest: { kind: "auto" },
      },
      LETNJI,
      { modifiers: elbowLike }
    )
    expect(b.items[0]).toMatchObject({
      pct: 0.6,
      plannedPct: 1,
      reps: 7,
      note: null,
    })
  })

  it("zamena (korak 10) pre ceil-a (korak 11): propadanje 60% P → uski incline 48% S", () => {
    const b = expandBlock(
      {
        kind: "ravne",
        sets: 5,
        item: { exercise: "propadanje", pct: 0.6 },
        rest: { kind: "auto" },
      },
      LETNJI,
      { modifiers: elbowLike }
    )
    expect(b.items[0]).toMatchObject({
      exerciseCode: "uski_incline_sklek",
      substitutedFrom: "propadanje",
      baseCode: "S",
      baseValue: 86,
      pct: 0.48,
      plannedPct: 0.6,
      reps: 42,
    })
  })

  it("EMOM: runde × V, interval × faktor pauze (30s → 45s)", () => {
    const b = expandBlock(
      {
        kind: "emom",
        intervalSec: 30,
        rounds: 12,
        items: [{ exercise: "zgib", pct: 0.2 }],
      },
      LETNJI,
      { modifiers: elbowLike }
    )
    expect([b.sets, b.emomIntervalSec, b.label]).toEqual([
      6,
      45,
      "EMOM 45s × 6",
    ])
  })

  it("piramida: vrh × √V; šema zamenjene vežbe × faktor", () => {
    const b = expandBlock(
      {
        kind: "piramida_silazna",
        peak: { pct: 0.4 },
        items: [
          { exercise: "siroki_neutralni_zgib" },
          { exercise: "propadanje" },
        ],
        rest: { kind: "do", sec: 60 },
      },
      LETNJI,
      { modifiers: elbowLike }
    )
    // vrh: min(40%, 60%) × 35 = 14 → round(14 × 0.707) = 10
    expect(b.items[0].repsScheme?.[0]).toBe(10)
    expect(b.items[1]).toMatchObject({
      exerciseCode: "uski_incline_sklek",
      substitutedFrom: "propadanje",
    })
    expect(b.items[1].repsScheme?.[0]).toBe(8)
    expect([b.restSec]).toEqual([90])
  })

  it("top + back-off, silazne, talas, myo, jr, kružni prolaze kroz hook-ove", () => {
    const tb = expandBlock(
      {
        kind: "top_backoff",
        top: { exercise: "zgib", base: "Zs", pct: 0.9 },
        backoff: [0.8, 0.7, 0.65],
        rest: { kind: "auto" },
      },
      LETNJI,
      { modifiers: elbowLike }
    )
    expect(tb.items[0].repsScheme).toEqual([31, 27, 27])
    const sil = expandBlock(
      {
        kind: "silazne",
        from: 0.5,
        to: 0.3,
        item: { exercise: "propadanje" },
        rest: { kind: "minimalna" },
      },
      ZIMSKI,
      { modifiers: elbowLike }
    )
    expect(sil.items[0]).toMatchObject({
      exerciseCode: "uski_incline_sklek",
      baseCode: "S",
      pct: 0.24,
    })
    expect(sil.items[0].repsScheme).toEqual([26, 23, 20, 17, 14])
    const talas = expandBlock(
      {
        kind: "talas",
        groups: [5, 4],
        pcts: [0.2, 0.3],
        items: [{ exercise: "zgib" }],
        rest: { perRepSec: 5, extraSec: 30 },
      },
      BEAST,
      { modifiers: elbowLike }
    )
    expect([
      talas.meta.groups,
      talas.restPerRepSec,
      talas.meta.groupRestSec,
    ]).toEqual([[3, 2], 8, [117, 149]])
    const myo = expandBlock(
      {
        kind: "myo",
        pcts: [0.8, 0.7, 0.6, 0.5],
        tail: [3, 2],
        item: { exercise: "zgib", base: "Zs" },
      },
      ZIMSKI,
      { modifiers: elbowLike }
    )
    expect([myo.sets, myo.items[0].repsScheme]).toEqual([2, [13, 13]])
    const jr = expandBlock(
      {
        kind: "jr",
        sets: 4,
        peak: { sumPct: 0.55 },
        item: { exercise: "neutralni_zgib" },
        rest: { kind: "auto" },
      },
      ZIMSKI,
      { modifiers: elbowLike }
    )
    expect(jr.sets).toBe(2)
    const kr = expandBlock(
      {
        kind: "kruzni",
        rounds: 6,
        items: [{ exercise: "zgib", pct: 0.4 }],
        rest: { kind: "fiksna", sec: 60 },
      },
      ZIMSKI,
      { modifiers: elbowLike }
    )
    expect([kr.sets, kr.restSec]).toEqual([3, 90])
  })
})

describe("expandBlocks", () => {
  it("pozicije 0…n−1 i šablon za pauze", () => {
    const blocks = expandBlocks(
      [
        {
          kind: "ravne",
          sets: 4,
          item: { exercise: "zgib", pct: 0.6 },
          rest: { kind: "auto" },
        },
        {
          kind: "silazne",
          from: 0.5,
          to: 0.3,
          item: { exercise: "propadanje" },
          rest: { kind: "auto" },
        },
      ],
      ZIMSKI,
      { template: "zimski" }
    )
    expect(blocks.map((b) => [b.position, b.restKind, b.restSec])).toEqual([
      [0, "fiksna", 120],
      [1, "minimalna", null],
    ])
  })
})

describe("MAXXING blokovi (D69-engine)", () => {
  it("th_bh i penalty: podrazumevane pauze 180s / 120s, broj delova iz procenata", () => {
    const [th, pen] = expandBlocks(
      [
        {
          kind: "th_bh",
          sets: 2,
          hold: "BH",
          holdSec: 3,
          from: 0.3,
          to: 0.1,
          item: { exercise: "zgib" },
          rest: { kind: "auto" },
        },
        {
          kind: "penalty",
          from: 1.1,
          to: 0.9,
          stepPct: 0.1,
          item: { exercise: "zgib", base: "Zs" },
          penalty: { exercise: "sklek", fixedReps: 10 },
          rest: { kind: "auto" },
        },
      ],
      ZIMSKI,
      { template: "zimski" }
    )
    expect([th.restSec, th.sets, th.items[0].repsScheme]).toEqual([
      180,
      2,
      [6, 5, 4, 3, 2],
    ])
    expect(th.items[0].note).toBe(
      "6 + 3s BH + 5 + 3s BH + 4 + 3s BH + 3 + 3s BH + 2"
    )
    // Zs 21: dno ⌈0.9 × 21⌉ = 19, korak ⌈0.1 × 21⌉ = 3
    expect([pen.restSec, pen.sets, pen.items[0].repsScheme]).toEqual([
      120,
      3,
      [25, 22, 19],
    ])
    expect(pen.items[1]).toMatchObject({
      reps: 10,
      note: "kaznena serija, posle svakog sečenja",
    })
  })

  it("EMOM roundOffsets: dužina = krugovi, procenat kruga ≥ 0; fiksna stavka ostaje", () => {
    const emom = (roundOffsets: number[]): BlockSpec => ({
      kind: "emom",
      intervalSec: 60,
      rounds: 2,
      roundOffsets,
      items: [
        { exercise: "zgib", pct: 0.05 },
        { exercise: "sklek", fixedReps: 5 },
      ],
    })
    expect(() => expandBlock(emom([0]), ZIMSKI)).toThrow(/roundOffsets/)
    expect(() => expandBlock(emom([0, -0.1]), ZIMSKI)).toThrow(/< 0/)
    const b = expandBlock(emom([0, -0.05]), ZIMSKI)
    expect(b.items.map((i) => i.reps ?? i.repsScheme)).toEqual([[1, 0], 5])
  })
})

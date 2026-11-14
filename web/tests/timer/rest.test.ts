import { describe, expect, it } from "vitest"

import {
  afterSet,
  AUTO_REST_KINDS,
  beepLevel,
  beepResult,
  BEEP_INTERVAL_SEC,
  emomIntervals,
  emomOneExercisePerInterval,
  emomProgressLabel,
  groupOf,
  holdsOf,
  perRepReferenceIndex,
  type RestBlock,
  restNote,
  restPlan,
} from "@/components/timer/rest"

const block = (b: Partial<RestBlock>): RestBlock => ({
  kind: "ravne",
  restKind: "fiksna",
  restSec: null,
  restPerRepSec: null,
  emomIntervalSec: null,
  sets: 5,
  meta: {},
  ...b,
})

describe("restPlan po tipu pauze (F6.1)", () => {
  it("fiksna odbrojava trajanje iz plana, opseg nosi gornju granicu", () => {
    expect(
      restPlan(block({ restSec: 300 }), { setIndex: 0, reps: 27 })
    ).toEqual({ mode: "countdown", sec: 300, maxSec: null, upTo: false })
    expect(
      restPlan(block({ restSec: 120, meta: { restMaxSec: 150 } }), {
        setIndex: 0,
        reps: 10,
      })
    ).toEqual({ mode: "countdown", sec: 120, maxSec: 150, upTo: false })
  })

  it("'Do X' odbrojava do X", () => {
    expect(
      restPlan(block({ restKind: "do", restSec: 90 }), { setIndex: 1, reps: 5 })
    ).toEqual({ mode: "countdown", sec: 90, maxSec: null, upTo: true })
  })

  it("'min' meri proteklo vreme", () => {
    expect(
      restPlan(block({ restKind: "minimalna" }), { setIndex: 0, reps: 1 })
    ).toEqual({ mode: "stopwatch" })
  })

  it("po ponavljanju: ponavljanja × s/pon. + dodatak grupe talasa", () => {
    const talas = block({
      kind: "talas",
      restKind: "po_ponavljanju",
      restPerRepSec: 5,
      meta: { groups: [5, 4, 3], restExtraSec: [30, 30, 60] },
    })
    // Serija 0 je u grupi 0: 12 × 5 + 30.
    expect(restPlan(talas, { setIndex: 0, reps: 12 })).toMatchObject({
      mode: "countdown",
      sec: 90,
    })
    // Serija 9 je u grupi 2 (5 + 4 = 9): 18 × 5 + 60.
    expect(restPlan(talas, { setIndex: 9, reps: 18 })).toMatchObject({
      sec: 150,
    })
    // Stvarni broj menja pauzu.
    expect(restPlan(talas, { setIndex: 0, reps: 10 })).toMatchObject({
      sec: 80,
    })
  })

  it("po ponavljanju sa jednim dodatkom i bez broja (groupRestSec)", () => {
    const b = block({
      restKind: "po_ponavljanju",
      restPerRepSec: 5,
      meta: { restExtraSec: 15, groups: [2, 2], groupRestSec: [75, 65] },
    })
    expect(restPlan(b, { setIndex: 0, reps: 10 })).toMatchObject({ sec: 65 })
    expect(restPlan(b, { setIndex: 3, reps: null })).toMatchObject({ sec: 65 })
    expect(restPlan(b, { setIndex: 0, reps: null })).toMatchObject({ sec: 75 })
  })

  it("emom, active rest i nema bez automatske pauze", () => {
    expect(
      restPlan(block({ restKind: "emom", emomIntervalSec: 40 }), {
        setIndex: 0,
        reps: 5,
      })
    ).toBeNull()
    expect(
      restPlan(block({ restKind: "nema" }), { setIndex: 0, reps: 5 })
    ).toBeNull()
    const ar = block({ restKind: "active_rest", restSec: 60 })
    expect(restPlan(ar, { setIndex: 0, reps: 5 })).toBeNull()
    expect(restPlan(ar, { setIndex: 0, reps: 5, manual: true })).toMatchObject({
      sec: 60,
    })
    expect(AUTO_REST_KINDS.has("emom")).toBe(false)
    expect(AUTO_REST_KINDS.has("active_rest")).toBe(false)
    expect(AUTO_REST_KINDS.has("po_ponavljanju")).toBe(true)
  })

  it("fiksna bez trajanja nema tajmer", () => {
    expect(
      restPlan(block({ restSec: null }), { setIndex: 0, reps: 1 })
    ).toBeNull()
  })
})

describe("groupOf i referentna stavka talasa", () => {
  it("grupa po kumulativnom broju serija", () => {
    const meta = { groups: [5, 4, 3, 2, 1] }
    expect([0, 4, 5, 8, 9, 12, 14, 99].map((i) => groupOf(meta, i))).toEqual([
      0, 0, 1, 1, 2, 3, 4, 4,
    ])
    expect(groupOf({}, 3)).toBe(0)
  })

  it("prva stavka sa šemom određuje pauzu (AZ 1 je fiksna)", () => {
    expect(
      perRepReferenceIndex([{ repsScheme: null }, { repsScheme: [12, 12] }])
    ).toBe(1)
    expect(perRepReferenceIndex([{ repsScheme: null }])).toBe(0)
  })
})

describe("emomIntervals (F6.2)", () => {
  it("par: svaki interval su obe vežbe, serija = interval", () => {
    const iv = emomIntervals({ sets: 3, meta: {} }, 2)
    expect(iv).toEqual([
      { items: [0, 1], setIndex: 0 },
      { items: [0, 1], setIndex: 1 },
      { items: [0, 1], setIndex: 2 },
    ])
  })

  it("rotacija: vežbe se smenjuju, krugovi × vežbe intervala", () => {
    const iv = emomIntervals({ sets: 2, meta: { rotate: true } }, 4)
    expect(iv).toHaveLength(8)
    expect(iv[0]).toEqual({ items: [0], setIndex: 0 })
    expect(iv[3]).toEqual({ items: [3], setIndex: 0 })
    expect(iv[4]).toEqual({ items: [0], setIndex: 1 })
    expect(iv[7]).toEqual({ items: [3], setIndex: 1 })
  })

  it("prazan blok nema intervala", () => {
    expect(emomIntervals({ sets: null, meta: {} }, 2)).toEqual([])
    expect(emomIntervals({ sets: 4, meta: {} }, 0)).toEqual([])
  })
})

describe("beep test (F6.3)", () => {
  it("intervali Z 60s, S 30s, P 45s", () => {
    expect(BEEP_INTERVAL_SEC).toEqual({ BEEP_Z: 60, BEEP_S: 30, BEEP_P: 45 })
  })

  it("nivo n traži n ponavljanja; rezultat je poslednji završeni nivo", () => {
    expect(beepLevel(0)).toBe(1)
    expect(beepLevel(6)).toBe(7)
    // Prekid tokom nivoa 7 (6 završenih intervala) → 6.
    expect(beepResult(6)).toBe(6)
    // Prekid na prvom nivou → 0.
    expect(beepResult(0)).toBe(0)
    expect(beepResult(-1)).toBe(0)
  })
})

describe("MAXXING tajmeri (D70-ui)", () => {
  const thBh = block({
    kind: "th_bh",
    restSec: 180,
    sets: 3,
    meta: { holds: { code: "TH", sec: 5, position: "gore" } },
  })
  const parts = { repsScheme: [4, 3, 2] }

  it("TH/BH: izdržaj između delova, pauza bloka posle poslednjeg dela", () => {
    expect(holdsOf(thBh.meta)).toEqual({ code: "TH", sec: 5, position: "gore" })
    expect(afterSet(thBh, parts, 0)).toEqual({
      type: "hold",
      sec: 5,
      title: "Izdržaj TH 5s (gore)",
      next: "Sledeći deo: 3",
    })
    expect(afterSet(thBh, parts, 1)).toMatchObject({
      type: "hold",
      next: "Sledeći deo: 2",
    })
    expect(afterSet(thBh, parts, 2)).toEqual({ type: "rest" })
    // Druga serija: delovi 3, 4, 5.
    expect(afterSet(thBh, parts, 3)).toMatchObject({ type: "hold" })
    expect(afterSet(thBh, parts, 5)).toEqual({ type: "rest" })
    expect(restPlan(thBh, { setIndex: 2, reps: 2 })).toMatchObject({ sec: 180 })
    expect(restNote(thBh.meta)).toBe("TH 5s između delova")
  })

  it("penalty: pauza posle serije glavne vežbe, kaznena serija bez tajmera", () => {
    const pen = block({
      kind: "penalty",
      restSec: 120,
      meta: { penalty: { position: 1, trigger: "secenje" } },
    })
    expect(afterSet(pen, { repsScheme: [27, 23, 19, 15] }, 0)).toEqual({
      type: "rest",
    })
    expect(restPlan(pen, { setIndex: 0, reps: 27 })).toMatchObject({ sec: 120 })
    expect(afterSet(pen, { optional: true, repsScheme: null }, 0)).toEqual({
      type: "none",
    })
  })

  it("EMOM i active rest nemaju automatsku pauzu", () => {
    expect(
      afterSet(
        block({ kind: "emom", restKind: "emom" }),
        { repsScheme: null },
        0
      )
    ).toEqual({ type: "none" })
    expect(
      afterSet(block({ kind: "ladder", restKind: "active_rest" }), parts, 0)
    ).toEqual({ type: "none" })
  })

  it("piramida: ručna štoperica active rest-a i napomena izdržaja", () => {
    const pyr = block({
      kind: "ladder",
      restKind: "active_rest",
      meta: { hold: "4s gore" },
    })
    expect(restPlan(pyr, { setIndex: 0, reps: 1 })).toBeNull()
    expect(restPlan(pyr, { setIndex: 0, reps: 1, manual: true })).toEqual({
      mode: "stopwatch",
    })
    expect(restNote(pyr.meta)).toBe("Zadržaj: 4s gore")
    expect(restNote({})).toBeNull()
  })

  it("kružni EMOM: svaka vežba na svoj minut, krug r = set_index r", () => {
    const meta = { circuit: true }
    expect(emomOneExercisePerInterval(meta)).toBe(true)
    expect(emomOneExercisePerInterval({})).toBe(false)
    const iv = emomIntervals({ sets: 5, meta }, 8)
    expect(iv).toHaveLength(40)
    expect(iv[0]).toEqual({ items: [0], setIndex: 0 })
    expect(iv[9]).toEqual({ items: [1], setIndex: 1 })
    expect(iv[39]).toEqual({ items: [7], setIndex: 4 })
    expect(emomProgressLabel(9, 40, 8)).toBe("Krug 2 / 5 · vežba 2 / 8")
    expect(emomProgressLabel(3, 15, 1)).toBe("Krug 4 / 15")
  })
})

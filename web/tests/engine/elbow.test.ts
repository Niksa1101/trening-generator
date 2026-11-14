// Lakat režim (PRD F7, Sistem 13; TECH §9.1 "Lakat" i "Pravilo bola"; D37–D39-engine).

import { describe, expect, it } from "vitest"

import {
  addDays,
  azAllowed,
  blockVolumeFactor,
  type BlockSpec,
  capFor,
  classifyTraining,
  controlVolume,
  type CycleInput,
  DIPS_PHASE_TABLE,
  DIPS_PHASES,
  dayVolumes,
  ELBOW_PHASE_TABLE,
  ELBOW_PHASES,
  elbowBlockModifiers,
  elbowCapPct,
  elbowPolicyFactory,
  expandBlock,
  floorPct,
  fullDipsAllowed,
  type GeneratedBlock,
  type GeneratedDay,
  generateCycle,
  getExercise,
  GOALS,
  isDipsFamily,
  isGrowthTracked,
  itemVolume,
  maxTable,
  NO_ELBOW_POLICY,
  noMinimalPullRest,
  type PainLogEntry,
  type PhaseHistoryEntry,
  prohibitBlock,
  projectionTable,
  projectPhases,
  proposePhase,
  proposePhaseFor,
  pullCapFor,
  queryVolumeFactor,
  recomputeFrom,
  scalePeak,
  scaleSets,
  substituteBlock,
  substituteDay,
  substituteItem,
  substitutionNote,
  type TestCode,
  trainingPains,
  weekdayIndex,
  worstTraining,
} from "@/lib/engine"
import { ZIMSKI_WEEKS } from "@/lib/engine/templates/zimski"

import { cycleInput, MAXES_BY_GOAL, testsFrom } from "./fixtures/cycle"

const START = "2026-11-16"
const TRAINING_START = addDays(START, 7)

/** Lakat test nedelja: P, AZ, Zs, Ps se ne testiraju (PRD F2.6). */
function elbowMaxes(goal: (typeof GOALS)[number]): Partial<Record<TestCode, number>> {
  const m = { ...MAXES_BY_GOAL[goal] }
  for (const c of ["P", "AZ", "Zs", "Ps", "Ns", "BEEP_Z", "BEEP_P"] as const) delete m[c]
  return m
}

const elbowInput = (goal: (typeof GOALS)[number], over: Partial<CycleInput> = {}) =>
  cycleInput({ goal, elbowMode: true, tests: testsFrom(elbowMaxes(goal)), ...over })

const items = (d: GeneratedDay) => d.blocks.flatMap((b) => b.items)
const isPull = (e: Parameters<typeof getExercise>[0]) => getExercise(e).pattern === "vuca"
const trainingDays = (days: GeneratedDay[]) =>
  days.filter((d) => d.dayType !== "odmor" && (d.weekKind === "trening" || d.weekKind === "lakat_deload" || d.weekKind === "deload"))

// ---------------------------------------------------------------------------
// Tabele
// ---------------------------------------------------------------------------

describe("tabele faza (Sistem 13.2, 13.6)", () => {
  it("L0–L4: V, I, pauze, zabrane", () => {
    const row = (p: (typeof ELBOW_PHASES)[number]) => {
      const t = ELBOW_PHASE_TABLE[p]
      return [t.volume.vuca, t.volume.potisak, t.volume.noge, t.pullCap.join("/"), t.pushCap, t.restFactor]
    }
    expect(ELBOW_PHASES.map(row)).toEqual([
      [0.5, 0.7, 1, "0.6", 0.7, 1.5],
      [0.6, 0.8, 1, "0.6", 0.75, 1.5],
      [0.8, 0.9, 1, "0.65/0.7", 0.8, 1.25],
      [0.9, 1, 1, "0.7/0.75", 0.9, 1],
      [1, 1, 1, "0.85/0.9/0.95/1", 1, 1],
    ])
    expect(ELBOW_PHASE_TABLE.L0.forbidden).toMatchObject({ az: true, max: true, top: "sve", myo: true, chinUp: true, skullcrusher: true, emomUnder60: true })
    expect(ELBOW_PHASE_TABLE.L2.forbidden).toMatchObject({ max: true, top: "sve", myo: true, chinUp: false, emomUnder60: false })
    expect(ELBOW_PHASE_TABLE.L3.forbidden).toMatchObject({ max: true, top: "od90", myo: false })
    expect(ELBOW_PHASE_TABLE.L0.maxPullDays).toBe(3)
  })

  it("opsezi rastu po nedelji u fazi; L4 85 → 100% (+5%/ned.), AZ tek kad L4 prođe", () => {
    expect([0, 1, 2].map((w) => pullCapFor("L2", w))).toEqual([0.65, 0.7, 0.7])
    expect([0, 1, 2, 3, 9].map((w) => pullCapFor("L4", w))).toEqual([0.85, 0.9, 0.95, 1, 1])
    expect([azAllowed("L3", 5), azAllowed("L4", 1), azAllowed("L4", 2)]).toEqual([false, false, true])
    expect([fullDipsAllowed("P3", 9), fullDipsAllowed("P4", 1), fullDipsAllowed("P4", 2)]).toEqual([false, false, true])
  })

  it("P0–P4: pred-vežbe, doziranje i plafoni", () => {
    expect(DIPS_PHASES.map((p) => [DIPS_PHASE_TABLE[p].standalone.exercise, DIPS_PHASE_TABLE[p].combined.exercise])).toEqual([
      ["zadrzaj_gore_propadanje", "uski_incline_sklek"],
      ["zadrzaj_pola_puta_propadanje", "uski_sklek"],
      ["negativ_propadanje", "uski_sklek"],
      ["propadanje_guma", "propadanje_guma"],
      ["propadanje", "propadanje"],
    ])
    expect(DIPS_PHASE_TABLE.P0.combined).toMatchObject({ base: "S", pctFactor: 0.8 })
    expect(DIPS_PHASE_TABLE.P3.cap).toEqual([0.5])
    expect(DIPS_PHASE_TABLE.P3.restFactor).toBe(1.25)
    expect(DIPS_PHASE_TABLE.P4.cap).toEqual([0.6, 0.7, 0.8])
  })
})

// ---------------------------------------------------------------------------
// Modifikatori (13.3, F7.4)
// ---------------------------------------------------------------------------

const MAXES = maxTable({ Z: 20, N: 16, A: 30, S: 50, P: 30, P_GUMA: 20, B: 20, BUR: 20 })
const env = (elbow: (typeof ELBOW_PHASES)[number], extra: Partial<Parameters<typeof elbowBlockModifiers>[0]> = {}) => ({
  elbow,
  elbowWeek: 0,
  dips: "P0" as const,
  dipsWeek: 0,
  maxes: MAXES,
  ...extra,
})

describe("formula 13.3: serije, vrh, EMOM, plafon", () => {
  it.each([
    [5, 0.5, 3],
    [4, 0.5, 2],
    [3, 0.5, 2],
    [2, 0.5, 2],
    [1, 0.5, 1],
    [10, 0.6, 6],
    [7, 0.8, 6],
    [6, 1, 6],
    [12, 0.25, 3],
  ])("serije %i × V %f → %i (max(2, round), nikad više od plana)", (s, v, out) => {
    expect(scaleSets(s, v)).toBe(out)
  })

  it("vrh × √V", () => {
    expect(scalePeak(16, 0.5)).toBeCloseTo(11.3137, 3)
    expect(scalePeak(16, 1)).toBe(16)
  })

  it("L0 ravne vuče: serije, plafon 60%, pauza × 1.5", () => {
    const m = elbowBlockModifiers(env("L0"), null)
    const b = expandBlock({ kind: "ravne", sets: 5, item: { exercise: "zgib", pct: 0.8 }, rest: { kind: "fiksna", sec: 300 } }, MAXES, { modifiers: m })
    expect([b.sets, b.items[0].pct, b.items[0].plannedPct, b.items[0].reps, b.restSec]).toEqual([3, 0.6, 0.8, 12, 450])
  })

  it("L0 piramida: vrh × √V (V = najmanji V u bloku, vuča 0.5)", () => {
    const spec: BlockSpec = { kind: "piramida_puna", peak: { fixed: 16 }, items: [{ exercise: "neutralni_zgib" }, { exercise: "sklek" }], rest: { kind: "minimalna" } }
    expect(blockVolumeFactor(env("L0"), spec)).toBe(0.5)
    const b = expandBlock(spec, MAXES, { modifiers: elbowBlockModifiers(env("L0"), 0.5) })
    expect(b.meta.peak?.value).toBe(Math.ceil(16 * Math.sqrt(0.5)))
  })

  it("EMOM: runde × V, interval × faktor pauze", () => {
    const b = expandBlock({ kind: "emom", intervalSec: 40, rounds: 15, items: [{ exercise: "zgib", pct: 0.2 }] }, MAXES, { modifiers: elbowBlockModifiers(env("L1"), null) })
    expect([b.sets, b.emomIntervalSec]).toEqual([9, 60])
    const l2 = expandBlock({ kind: "emom", intervalSec: 40, rounds: 15, items: [{ exercise: "sklek", pct: 0.2 }] }, MAXES, { modifiers: elbowBlockModifiers(env("L2"), null) })
    expect([l2.sets, l2.emomIntervalSec]).toEqual([14, 50])
  })

  it("V po obrascu: noge 100%, P tok i core bez V, upit bez zamena", () => {
    const e = env("L0")
    expect(blockVolumeFactor(e, { kind: "ravne", sets: 6, item: { exercise: "bugarski_cucanj", pct: 0.3 }, rest: { kind: "auto" } })).toBe(1)
    expect(blockVolumeFactor(e, { kind: "ravne", sets: 6, item: { exercise: "uski_sklek", pct: 0.3, substitutedFrom: "propadanje" }, rest: { kind: "auto" } })).toBe(1)
    expect(queryVolumeFactor(e, { blockKind: "superset", patterns: ["vuca", "potisak"], exercises: ["zgib", "sklek"] })).toBe(0.5)
    expect(queryVolumeFactor(e, { blockKind: "abs", patterns: ["core"], exercises: ["crunch"] })).toBe(1)
  })

  it("plafoni: vuča, sklek, P3 guma, P4 propadanje (60 → 70 → 80%, pa L pravila)", () => {
    expect(capFor(env("L2", { elbowWeek: 1 }), "zgib")).toBe(0.7)
    expect(capFor(env("L1"), "incline_sklek")).toBe(0.75)
    expect(capFor(env("L1"), "bugarski_cucanj")).toBeNull()
    expect(capFor(env("L3", { dips: "P3" }), "propadanje_guma")).toBe(0.5)
    expect(capFor(env("L3", { dips: "P2" }), "negativ_propadanje")).toBeNull()
    expect([0, 1, 2, 3].map((w) => capFor(env("L4", { dips: "P4", dipsWeek: w }), "propadanje"))).toEqual([0.6, 0.7, 0.8, 1])
    expect(capFor(env("L2", { dips: "P4", dipsWeek: 2 }), "propadanje")).toBe(0.8)
  })

  it("pauza: P blok ima faktor P faze, noge 1", () => {
    const rf = elbowBlockModifiers(env("L0", { dips: "P3" }), null).restFactor
    expect(rf?.({ blockKind: "ravne", patterns: ["potisak"], exercises: ["propadanje_guma"] })).toBe(1.25)
    expect(rf?.({ blockKind: "ravne", patterns: ["noge"], exercises: ["cucanj"] })).toBe(1)
    expect(rf?.({ blockKind: "ravne", patterns: ["vuca"], exercises: ["zgib"] })).toBe(1.5)
  })
})

describe("donja granica tolerisanog (F7.4)", () => {
  it("floorPct: najmanji procenat sa 2 decimale koji daje cilj", () => {
    for (const [target, max] of [[5, 45], [1, 20], [8, 10], [27, 45], [10, 100]]) {
      const p = floorPct(target, max)
      expect(Math.ceil(Math.round(p * max * 1e9) / 1e9)).toBe(target)
      expect(Math.abs(p * 100 - Math.round(p * 100))).toBeLessThan(1e-9)
    }
  })

  it("po seriji: granica pobeđuje plafon, ali ne prelazi plan", () => {
    const tol = [{ exercise: "zgib" as const, repsPerSet: 16 }]
    const e = env("L0", { tolerated: tol })
    const q = { blockKind: "ravne" as const, exercise: "zgib" as const, pattern: "vuca" as const, base: "Z" as const, pct: 0.9 }
    const p = elbowCapPct(e, q)
    expect(p).toBeGreaterThan(0.6)
    expect(Math.ceil(p * 20)).toBe(16)
    // plan je ispod granice: ostaje plan (9 × 2 = 18 > 16, ali 0.5 × 20 = 10 → 10)
    expect(elbowCapPct(e, { ...q, pct: 0.5 })).toBe(0.5)
    // šeme (piramide) se ne diraju po seriji
    expect(elbowCapPct(e, { ...q, blockKind: "piramida_puna" })).toBe(0.6)
    const b = expandBlock({ kind: "ravne", sets: 5, item: { exercise: "zgib", pct: 0.9 }, rest: { kind: "auto" } }, MAXES, { modifiers: elbowBlockModifiers(e, null) })
    expect(b.items[0].reps).toBe(16)
    expect(Math.ceil(Math.round((b.items[0].pct ?? 0) * 20 * 1e9) / 1e9)).toBe(16)
  })

  it("ukupno po treningu: V se podiže do granice, najviše do punog plana", () => {
    const specs: BlockSpec[] = [{ kind: "ravne", sets: 10, item: { exercise: "sklek", pct: 0.4 }, rest: { kind: "auto" } }]
    const e = env("L0")
    const expand = (f: readonly number[]) => specs.map((s, i) => expandBlock(s, MAXES, { position: i, modifiers: elbowBlockModifiers(e, f[i]) }))
    const nominal = specs.map((s) => blockVolumeFactor(e, s))
    expect(nominal).toEqual([0.7])
    const vol = (bs: GeneratedBlock[]) => dayVolumes(bs).get("sklek") ?? 0
    expect(vol(expand(nominal))).toBe(7 * 20)
    const up = controlVolume({ nominal, expand, limits: new Map(), floors: new Map([["sklek", 170]]) })
    expect(vol(up.blocks)).toBeGreaterThanOrEqual(170)
    expect(up.limitedBy[0]).toBe("tolerisano")
    const capped = controlVolume({ nominal, expand, limits: new Map(), floors: new Map([["sklek", 5000]]) })
    expect(vol(capped.blocks)).toBe(200) // pun plan
    expect(capped.factors[0]).toBe(1)
  })

  it("rast ≤ 15%: V se spušta dok vežba ne stane u granicu", () => {
    const specs: BlockSpec[] = [{ kind: "ravne", sets: 10, item: { exercise: "zgib", pct: 0.3 }, rest: { kind: "auto" } }]
    const e = env("L4")
    const expand = (f: readonly number[]) => specs.map((s, i) => expandBlock(s, MAXES, { position: i, modifiers: elbowBlockModifiers(e, f[i]) }))
    const r = controlVolume({ nominal: [1], expand, limits: new Map([["zgib", 40 * 1.15]]), floors: new Map() })
    expect(dayVolumes(r.blocks).get("zgib")).toBeLessThanOrEqual(46)
    expect(r.limitedBy[0]).toBe("rast")
    // granica tolerisanog pobeđuje ograničenje rasta
    const both = controlVolume({ nominal: [1], expand, limits: new Map([["zgib", 46]]), floors: new Map([["zgib", 60]]) })
    expect(dayVolumes(both.blocks).get("zgib")).toBeGreaterThanOrEqual(60)
  })

  it("volumen stavke: šema, JR × serije, vreme 0", () => {
    const jr = expandBlock({ kind: "jr", sets: 3, peak: { fixed: 4 }, item: { exercise: "sklek" }, rest: { kind: "active_rest" } }, MAXES)
    expect(itemVolume(jr, jr.items[0])).toBe(30)
    const hold = expandBlock({ kind: "ravne", sets: 3, item: { exercise: "zadrzaj_gore_propadanje", durationSec: 20 }, rest: { kind: "auto" } }, MAXES)
    expect(itemVolume(hold, hold.items[0])).toBe(0)
    expect(isGrowthTracked(hold.items[0])).toBe(false)
  })
})

// ---------------------------------------------------------------------------
// Zamene 13.5 / 13.6
// ---------------------------------------------------------------------------

const sctx = (elbow: (typeof ELBOW_PHASES)[number], dips: (typeof DIPS_PHASES)[number], dipsWeek = 0, maxes = MAXES) => ({ elbow, dips, dipsWeek, maxes })

describe("zamene 13.5 (L0–L2)", () => {
  it.each([
    ["chin_up", "neutralni_zgib"],
    ["siroki_neutralni_zgib", "neutralni_zgib"],
    ["australijski_chin_up", "australijski_zgib"],
  ] as const)("%s → %s", (from, to) => {
    const it0 = substituteItem({ exercise: from, pct: 0.4 }, sctx("L2", "P0"))
    expect(it0).toMatchObject({ exercise: to, pct: 0.4, substitutedFrom: from })
    expect(it0.note).toMatch(/^umesto /)
    expect(substituteItem({ exercise: from, pct: 0.4 }, sctx("L3", "P0")).exercise).toBe(from)
  })

  it("skullcrusher → incline sklek (S × 0.8) u L0–L2; u L3+ ide tok P; vraća se u P4", () => {
    expect(substituteItem({ exercise: "skullcrusher", pct: 0.3 }, sctx("L1", "P4"))).toMatchObject({ exercise: "incline_sklek", base: "S", pctFactor: 0.8 })
    expect(substituteItem({ exercise: "skullcrusher", pct: 0.3 }, sctx("L3", "P1")).exercise).toBe("uski_sklek")
    expect(substituteItem({ exercise: "skullcrusher", pct: 0.3 }, sctx("L3", "P4")).exercise).toBe("skullcrusher")
  })

  it("burpi → polu-burpi bez skleka u L0–L1", () => {
    for (const e of ["burpi", "burpi_sa_sklekom", "polu_burpi"] as const) {
      expect(substituteItem({ exercise: e, pct: 0.2 }, sctx("L1", "P0")).exercise).toBe("polu_burpi_bez_skleka")
      expect(substituteItem({ exercise: e, pct: 0.2 }, sctx("L2", "P0")).exercise).toBe(e)
    }
  })

  it("zgib sa max < 8 → sa gumom (napomena), osim ako je guma već upisana", () => {
    const weak = maxTable({ Z: 6, S: 30 })
    expect(substituteItem({ exercise: "zgib", pct: 0.5 }, sctx("L0", "P0", 0, weak)).note).toMatch(/sa gumom/)
    expect(substituteItem({ exercise: "zgib", pct: 0.5 }, sctx("L3", "P0", 0, weak)).note).toBeUndefined()
    const banded = maxTable({ Z: 6, S: 30 }, { Z: "crvena" })
    expect(substituteItem({ exercise: "zgib", pct: 0.5 }, sctx("L0", "P0", 0, banded)).note).toBeUndefined()
  })

  it("napomena: umesto propadanja: P1 …", () => {
    expect(substitutionNote("propadanje", "P1", "zadrzaj_pola_puta_propadanje")).toBe("umesto propadanja: P1 zadržaj na pola puta (propadanje)")
  })
})

describe("P0–P4 (13.6): porodica propadanja → pred-vežba trenutne P faze", () => {
  const straight: BlockSpec = { kind: "ravne", sets: 5, item: { exercise: "propadanje", pct: 0.6 }, rest: { kind: "fiksna", sec: 300 } }
  const superset: BlockSpec = { kind: "superset", sets: 5, items: [{ exercise: "zgib", pct: 0.4 }, { exercise: "propadanje", pct: 0.4 }], rest: { kind: "fiksna", sec: 180 } }

  it.each([
    ["P0", "zadrzaj_gore_propadanje", { durationSec: 20 }, 60],
    ["P1", "zadrzaj_pola_puta_propadanje", { durationSec: 10 }, 90],
    ["P2", "negativ_propadanje", { reps: 3 }, 120],
  ] as const)("%s: samostalne serije → %s, isti broj serija, pauza iz tabele", (p, ex, dose, rest) => {
    const s = substituteBlock(straight, sctx("L2", p))
    const b = expandBlock(s, MAXES)
    expect([b.kind, b.sets, b.restSec, b.items[0].exerciseCode, b.items[0].substitutedFrom]).toEqual(["ravne", 5, rest, ex, "propadanje"])
    expect(b.items[0]).toMatchObject(dose)
    expect(b.items[0].note).toMatch(new RegExp(`^umesto propadanja: ${p} `))
  })

  it("doziranje raste po nedelji u fazi (P0 20 → 30s, P2 3 → 5)", () => {
    const at = (p: "P0" | "P2", w: number) => expandBlock(substituteBlock(straight, sctx("L2", p, w)), MAXES).items[0]
    expect([at("P0", 0).durationSec, at("P0", 1).durationSec, at("P0", 5).durationSec]).toEqual([20, 30, 30])
    expect([at("P2", 0).reps, at("P2", 1).reps, at("P2", 2).reps]).toEqual([3, 4, 5])
  })

  it("top + back-off, silazne i myo propadanja su samostalni (broj serija ostaje)", () => {
    const top: BlockSpec = { kind: "top_backoff", top: { exercise: "propadanje", base: "Ps", pct: 0.9 }, backoff: [0.8, 0.7], rest: { kind: "auto" } }
    const desc: BlockSpec = { kind: "silazne", from: 0.5, to: 0.3, item: { exercise: "propadanje" }, rest: { kind: "minimalna" } }
    const myo: BlockSpec = { kind: "myo", pcts: [0.6, 0.5], tail: [3], item: { exercise: "bench_dips" } }
    expect(expandBlock(substituteBlock(top, sctx("L0", "P0")), MAXES).sets).toBe(3)
    expect(expandBlock(substituteBlock(desc, sctx("L0", "P1")), MAXES).sets).toBe(5)
    expect(expandBlock(substituteBlock(myo, sctx("L0", "P2")), MAXES).sets).toBe(2)
  })

  it("kombinacije: P0 uski incline od S × 0.8, P1/P2 uski sklek, P3 guma (plafon 50%), P4 propadanje", () => {
    const at = (p: (typeof DIPS_PHASES)[number], w = 0) =>
      expandBlock(substituteBlock(superset, sctx("L2", p, w)), MAXES, { modifiers: elbowBlockModifiers(env("L2", { dips: p, dipsWeek: w }), null) }).items[1]
    expect(at("P0")).toMatchObject({ exerciseCode: "uski_incline_sklek", baseCode: "S", pct: 0.32, reps: 16, substitutedFrom: "propadanje" })
    expect(at("P1")).toMatchObject({ exerciseCode: "uski_sklek", baseCode: "S", pct: 0.32 })
    expect(at("P2")).toMatchObject({ exerciseCode: "uski_sklek" })
    expect(at("P3")).toMatchObject({ exerciseCode: "propadanje_guma", baseCode: "P_GUMA", pct: 0.4, reps: 8 })
    expect(at("P4")).toMatchObject({ exerciseCode: "propadanje", baseCode: "P", pct: 0.4, substitutedFrom: null })
    const heavy: BlockSpec = { kind: "ravne", sets: 3, item: { exercise: "propadanje", pct: 0.8 }, rest: { kind: "auto" } }
    const p3 = expandBlock(substituteBlock(heavy, sctx("L3", "P3")), MAXES, { modifiers: elbowBlockModifiers(env("L3", { dips: "P3" }), null) })
    expect(p3.items[0]).toMatchObject({ exerciseCode: "propadanje_guma", pct: 0.5 })
    const p4 = expandBlock(substituteBlock(heavy, sctx("L4", "P4")), MAXES, { modifiers: elbowBlockModifiers(env("L4", { dips: "P4" }), null) })
    expect(p4.items[0]).toMatchObject({ exerciseCode: "propadanje", pct: 0.6 })
  })

  it("P4: bench dips i na šipci → propadanje dok P4 nije stabilan 2 nedelje", () => {
    for (const e of ["bench_dips", "propadanje_na_sipci"] as const) {
      expect(substituteItem({ exercise: e, pct: 0.3 }, sctx("L3", "P4", 1))).toMatchObject({ exercise: "propadanje", base: "P", substitutedFrom: e })
      expect(substituteItem({ exercise: e, pct: 0.3 }, sctx("L3", "P4", 2)).exercise).toBe(e)
    }
  })

  it("bez maxa P / P_guma: zamena od S × 0.8 (nema missing_max)", () => {
    const noP = maxTable({ Z: 20, S: 50 })
    expect(substituteItem({ exercise: "propadanje", pct: 0.4 }, sctx("L3", "P3", 0, noP))).toMatchObject({ exercise: "uski_sklek", base: "S" })
    expect(substituteItem({ exercise: "propadanje", pct: 0.4 }, sctx("L4", "P4", 0, noP)).note).toMatch(/nema maxa P/)
    expect(substituteItem({ exercise: "bench_dips", pct: 0.4 }, sctx("L4", "P4", 0, noP)).note).toMatch(/nema maxa P/)
    expect(substituteItem({ exercise: "bench_dips", pct: 0.4 }, sctx("L4", "P4", 5, noP)).exercise).toBe("bench_dips")
  })

  it("vrh piramide/lestvice/JR prati zamenu prve stavke (baza S, % × 0.8)", () => {
    const ladder: BlockSpec = { kind: "lestvica", target: { pct: 0.35, base: "P" }, items: [{ exercise: "propadanje" }, { exercise: "burpi" }], rest: { kind: "minimalna" } }
    const s = substituteBlock(ladder, sctx("L2", "P0"))
    expect(s.kind === "lestvica" && s.target).toEqual({ pct: 0.28, base: "S" })
    const jr: BlockSpec = { kind: "jr", sets: 3, peak: { sumPct: 0.6 }, item: { exercise: "propadanje" }, rest: { kind: "active_rest" } }
    const j = substituteBlock(jr, sctx("L2", "P1"))
    expect(j.kind === "jr" && j.peak).toEqual({ sumPct: 0.48, base: "S" })
    const vol: BlockSpec = { kind: "piramida_silazna", peak: { volumeX: 3.5 }, items: [{ exercise: "propadanje" }], rest: { kind: "minimalna" } }
    const v = substituteBlock(vol, sctx("L2", "P0"))
    expect(v.kind === "piramida_silazna" && v.peak).toEqual({ volumeX: 2.8, base: "S" })
    expect(() => expandBlock(v, maxTable({ S: 50 }))).not.toThrow()
    // vrh nije od prve stavke → ostaje
    const other: BlockSpec = { kind: "piramida_puna", peak: { pct: 0.3, base: "A" }, items: [{ exercise: "australijski_chin_up" }, { exercise: "bench_dips" }], rest: { kind: "minimalna" } }
    const o = substituteBlock(other, sctx("L1", "P0"))
    expect(o.kind === "piramida_puna" && o.peak).toEqual({ pct: 0.3, base: "A" })
    const fixed: BlockSpec = { kind: "piramida_puna", peak: { fixed: 5 }, items: [{ exercise: "propadanje" }], rest: { kind: "minimalna" } }
    expect(substituteBlock(fixed, sctx("L1", "P0")).kind === "piramida_puna").toBe(true)
  })

  it("top + back-off u P4 prati bazu zamene; talas % grupe × 0.8; active rest; tekst ostaje", () => {
    const top: BlockSpec = { kind: "top_backoff", top: { exercise: "bench_dips", pct: 0.5 }, backoff: [0.4], rest: { kind: "auto" } }
    const t = substituteBlock(top, sctx("L3", "P4", 0))
    expect(t.kind === "top_backoff" && [t.top.exercise, t.backoffBase]).toEqual(["propadanje", "P"])
    const wave: BlockSpec = { kind: "talas", groups: [2, 1], pcts: [0.2, 0.3], items: [{ exercise: "propadanje_na_sipci" }, { exercise: "zgib" }], rest: { perRepSec: 5 } }
    const w = expandBlock(substituteBlock(wave, sctx("L0", "P0")), MAXES)
    expect(w.items[0].repsScheme).toEqual([8, 8, 12])
    const ar: BlockSpec = { kind: "active_rest", text: "x", exercise: "chin_up", scheme: [5, 4] }
    const a = substituteBlock(ar, sctx("L0", "P0"))
    expect(a.kind === "active_rest" && a.exercise).toBe("neutralni_zgib")
    const tx: BlockSpec = { kind: "tekst", text: "x" }
    expect(substituteBlock(tx, sctx("L0", "P0"))).toBe(tx)
    const day = substituteDay({ role: "upper", priority: 1, heavyGrip: false, day: 1, title: "t", blocks: [superset] }, sctx("L0", "P0"))
    expect(day.blocks[0].kind === "superset" && day.blocks[0].items[1].exercise).toBe("uski_incline_sklek")
  })
})

// ---------------------------------------------------------------------------
// Zabrane
// ---------------------------------------------------------------------------

describe("zabrane L faza (transformDay)", () => {
  const L = ELBOW_PHASE_TABLE
  it("AZ otpada do L4 (i u L4 dok faza ne prođe)", () => {
    const az: BlockSpec = { kind: "ravne", sets: 2, item: { exercise: "apsolutni_zgib", pct: 0.5 }, rest: { kind: "auto" } }
    expect(prohibitBlock(az, L.L3, 9)).toBeNull()
    expect(prohibitBlock(az, L.L4, 1)).toBeNull()
    expect(prohibitBlock(az, L.L4, 2)).toBe(az)
  })

  it("MAX → 70%, myo → ravne serije bez top serije (L0–L2), myo ostaje u L3", () => {
    const max: BlockSpec = { kind: "ravne", sets: 3, item: { exercise: "zgib", max: true }, rest: { kind: "auto" } }
    const m = prohibitBlock(max, L.L3, 0)
    expect(m?.kind === "ravne" && m.item).toMatchObject({ pct: 0.7 })
    const myo: BlockSpec = { kind: "myo", pcts: [0.9, 0.8, 0.7], tail: [3, 2], item: { exercise: "zgib", base: "Zs" } }
    const y = prohibitBlock(myo, L.L1, 0)
    expect(y?.kind).toBe("top_backoff")
    expect(y?.kind === "top_backoff" && y.top.pct).toBe(0.6)
    expect(prohibitBlock(myo, L.L3, 0)).toBe(myo)
  })

  it("top serije: sve u L0–L2, samo ≥ 90% u L3", () => {
    const top = (pct: number): BlockSpec => ({ kind: "top_backoff", top: { exercise: "zgib", base: "Zs", pct }, backoff: [0.8, 0.7], backoffBase: "Zs", rest: { kind: "auto" } })
    const a = prohibitBlock(top(0.85), L.L2, 0)
    expect(a?.kind === "top_backoff" && [a.top.pct, a.top.base, a.meta?.elbowNoTop]).toEqual([0.8, "Zs", true])
    expect(prohibitBlock(top(0.85), L.L3, 0)).toEqual(top(0.85))
    const c = prohibitBlock(top(0.9), L.L3, 0)
    expect(c?.kind === "top_backoff" && c.top.pct).toBe(0.8)
    const lone: BlockSpec = { kind: "top_backoff", top: { exercise: "zgib", pct: 0.9 }, backoff: [], rest: { kind: "auto" } }
    expect(prohibitBlock(lone, L.L0, 0)).toEqual(lone)
  })

  it("L0–L1: minimalna pauza na vuči → Do 60s; bez vuče i talas ostaju", () => {
    const pyr: BlockSpec = { kind: "piramida_puna", peak: { fixed: 5 }, items: [{ exercise: "zgib" }, { exercise: "sklek" }], rest: { kind: "auto" } }
    const r = noMinimalPullRest(pyr)
    expect(r.kind === "piramida_puna" && r.rest).toEqual({ kind: "do", sec: 60 })
    const push: BlockSpec = { ...pyr, items: [{ exercise: "sklek" }] } as BlockSpec
    expect(noMinimalPullRest(push)).toBe(push)
    const fixed: BlockSpec = { kind: "ravne", sets: 2, item: { exercise: "zgib", pct: 0.4 }, rest: { kind: "fiksna", sec: 90 } }
    expect(noMinimalPullRest(fixed)).toBe(fixed)
    const emom: BlockSpec = { kind: "emom", intervalSec: 60, rounds: 2, items: [{ exercise: "zgib", pct: 0.2 }] }
    expect(noMinimalPullRest(emom)).toBe(emom)
  })
})

// ---------------------------------------------------------------------------
// Projekcija
// ---------------------------------------------------------------------------

describe("projekcija faza (TECH §4.4)", () => {
  const cal = [
    { weekStart: START, weekKind: "test" as const },
    ...[0, 1, 2].map((i) => ({ weekStart: addDays(TRAINING_START, 7 * i), weekKind: "trening" as const })),
    { weekStart: addDays(TRAINING_START, 21), weekKind: "lakat_deload" as const },
    ...[4, 5, 6, 7, 8, 9, 10, 11].map((i) => ({ weekStart: addDays(TRAINING_START, 7 * i), weekKind: "trening" as const })),
  ]
  const input = { start: { elbow: "L0", dips: "P0" } as const, trainingStart: TRAINING_START, history: [], calendar: cal }

  it("2 trening nedelje po fazi, bez skokova; lakat deload zamrzava i ima L1", () => {
    const t = projectionTable(input)
    expect(t.map((w) => `${w.weekKind[0]}${w.elbow}${w.dips}`)).toEqual([
      "tL0P0",
      "tL0P0",
      "tL0P0",
      "tL1P1",
      "lL1P1",
      "tL1P1",
      "tL2P2",
      "tL2P2",
      "tL3P3",
      "tL3P3",
      "tL4P4",
      "tL4P4",
      "tL4P4",
    ])
    const p = projectPhases(input, addDays(TRAINING_START, 7 * 11 + 2))
    // 10 trening nedelja pre nedelje 11 (lakat deload se ne broji): L4 od 8., nedelja u fazi 2
    expect([p.elbow.phase, p.elbow.weekInPhase, p.dips.weekInPhase]).toEqual(["L4", 2, 2])
    expect(projectPhases(input, START).elbow).toMatchObject({ phase: "L0", weekInPhase: 0 })
  })

  it("potvrđena promena je novo sidro od datuma (i usred nedelje), L i P nezavisno", () => {
    const mid = addDays(TRAINING_START, 7 * 5 + 3)
    const history: PhaseHistoryEntry[] = [{ kind: "L", phase: "L1", effectiveFrom: mid }]
    const h = { ...input, history }
    expect(projectPhases(h, addDays(mid, -1)).elbow.phase).toBe("L2")
    expect(projectPhases(h, mid).elbow).toMatchObject({ phase: "L1", weekInPhase: 0, anchor: mid })
    // delimična nedelja sidra se ne broji: L1 traje 2 cele nedelje posle sidra (6. i 7.)
    expect(projectPhases(h, addDays(TRAINING_START, 7 * 7)).elbow).toMatchObject({ phase: "L1", weekInPhase: 1 })
    expect(projectPhases(h, addDays(TRAINING_START, 7 * 8)).elbow.phase).toBe("L2")
    expect(projectPhases(h, addDays(TRAINING_START, 7 * 9)).dips.phase).toBe("P4")
    expect(projectPhases(input, TRAINING_START).elbow.anchor).toBe(TRAINING_START)
  })

  it("bez kalendara: svaka nedelja od početka se broji", () => {
    const p = projectPhases({ start: { elbow: "L3", dips: "P2" }, trainingStart: TRAINING_START, history: [] }, addDays(TRAINING_START, 15))
    expect([p.elbow.phase, p.dips.phase]).toEqual(["L4", "P3"])
    expect(projectPhases({ start: { elbow: "L3", dips: "P2" }, trainingStart: TRAINING_START, history: [{ kind: "P", phase: "P0", effectiveFrom: START }] }, TRAINING_START).dips.phase).toBe("P0")
  })
})

// ---------------------------------------------------------------------------
// Ceo ciklus (PK F7)
// ---------------------------------------------------------------------------

describe.each(GOALS)("PK F7 kroz generateCycle (%s)", (goal) => {
  const plan = generateCycle(elbowInput(goal))
  const train = trainingDays(plan.days)

  it("lakat test nedelja bez P: plan radi (P0 od S)", () => {
    expect(plan.days.length).toBeGreaterThan(50)
    expect(plan.days.flatMap(items).some((i) => i.baseCode === "P" || i.baseCode === "Ps")).toBe(false)
  })

  it("L0: vuča ≤ 60%, nema AZ/MAX/top/myo/chin-up/skullcrusher, EMOM ≥ 60s", () => {
    const l0 = train.filter((d) => d.elbowPhase === "L0")
    expect(l0.length).toBeGreaterThan(3)
    for (const d of l0) {
      for (const b of d.blocks) {
        expect(b.kind).not.toBe("myo")
        if (b.kind === "emom") expect(b.emomIntervalSec).toBeGreaterThanOrEqual(60)
        if (b.kind === "top_backoff") expect(b.meta.elbowNoTop === true || b.meta.deHeavy !== undefined).toBe(true)
        for (const f of Object.values(b.meta.setFormulas ?? {}).flat()) {
          if (f.base === "Z" || f.base === "Zs" || f.base === "N" || f.base === "A") expect(f.pct).toBeLessThanOrEqual(0.6)
        }
        for (const i of b.items) {
          expect(["apsolutni_zgib", "chin_up", "australijski_chin_up", "skullcrusher", "burpi", "burpi_sa_sklekom"]).not.toContain(i.exerciseCode)
          expect(i.note ?? "").not.toBe("MAX")
          expect(i.note ?? "").not.toMatch(/do otkaza/)
          if (isPull(i.exerciseCode) && i.pct !== null) expect(i.pct).toBeLessThanOrEqual(0.6)
        }
      }
    }
  })

  it("nema dva dana vuče zaredom (F), najviše 3 dana vuče nedeljno", () => {
    const pullDays = plan.days.filter((d) => items(d).some((i) => isPull(i.exerciseCode))).map((d) => d.date)
    for (let i = 1; i < pullDays.length; i++) expect(addDays(pullDays[i - 1], 1)).not.toBe(pullDays[i])
    const perWeek = new Map<number, number>()
    for (const d of plan.days) if (items(d).some((i) => isPull(i.exerciseCode))) perWeek.set(d.weekIndex, (perWeek.get(d.weekIndex) ?? 0) + 1)
    for (const n of perWeek.values()) expect(n).toBeLessThanOrEqual(3)
  })

  it("P0: nema nijednog propadanja (cela porodica)", () => {
    const p0 = train.filter((d) => d.dipsPhase === "P0")
    expect(p0.length).toBeGreaterThan(3)
    for (const i of p0.flatMap(items)) expect(isDipsFamily(i.exerciseCode)).toBe(false)
    expect(p0.flatMap(items).some((i) => i.substitutedFrom !== null && isDipsFamily(i.substitutedFrom))).toBe(true)
  })

  it("F3 PK: ⌈p × MAX⌉ se poklapa i procenti imaju 2 decimale", () => {
    for (const i of plan.days.flatMap(items)) {
      if (i.reps === null || i.pct === null || i.baseValue === null || i.note === "MAX") continue
      expect(i.reps).toBe(Math.ceil(Math.round(i.pct * i.baseValue * 1e9) / 1e9))
      expect(Math.abs(i.pct * 100 - Math.round(i.pct * 100))).toBeLessThan(1e-9)
    }
  })

  it("lakat deload: ubačen posle svake 3 trening nedelje, L1 (nikad teže), šablon pauzira", () => {
    const ld = plan.weeks.filter((w) => w.weekKind === "lakat_deload")
    expect(ld.length).toBeGreaterThan(0)
    for (const w of ld) {
      const next = plan.weeks.find((x) => x.weekIndex === w.weekIndex + 1)
      expect(next?.weekKind).toBe("trening")
      expect(next?.templateWeek).toBe(w.templateWeek)
      const before = plan.weeks.filter((x) => x.weekKind === "trening" && x.weekIndex < w.weekIndex)
      expect(before.length % 3).toBe(0)
      for (const d of plan.days.filter((x) => x.weekIndex === w.weekIndex)) expect(["L0", "L1"]).toContain(d.elbowPhase)
    }
  })

  it("rast ≤ 15% po vežbi (isti slot prethodne trening nedelje), osim na najmanjem volumenu", () => {
    const upper = plan.days.filter((d) => d.dayType !== "odmor" && (d.weekKind === "trening" || d.weekKind === "lakat_deload"))
    const trening = plan.weeks.filter((w) => w.weekKind === "trening").map((w) => w.weekIndex)
    const key = (d: GeneratedDay) => `${d.dayType}${weekdayIndex(d.date)}`
    let checked = 0
    for (const d of upper) {
      const prevWeek = [...trening].reverse().find((w) => w < d.weekIndex)
      if (prevWeek === undefined) continue
      const ref = plan.days.find((x) => x.weekIndex === prevWeek && key(x) === key(d))
      if (!ref) continue
      const refVol = dayVolumes(ref.blocks, isGrowthTracked)
      for (const [e, v] of dayVolumes(d.blocks, isGrowthTracked)) {
        const r = refVol.get(e)
        if (!r) continue
        checked++
        if (v <= r * 1.15 + 1e-9) continue
        // dozvoljeno samo kad su svi blokovi te vežbe na minimumu
        for (const b of d.blocks.filter((x) => x.items.some((i) => i.exerciseCode === e))) {
          const f = (b.meta.elbowVolume as { factor?: number } | undefined)?.factor ?? 1
          // najmanji faktor, najmanji broj serija ili blok na koji V ne deluje (active rest)
          expect(f <= 0.26 || (b.sets ?? 0) <= 3 || b.kind === "active_rest").toBe(true)
        }
      }
    }
    expect(checked).toBeGreaterThan(10)
  })

  it("determinizam: isti ulaz → identičan plan", () => {
    expect(generateCycle(elbowInput(goal))).toEqual(plan)
  })
})

describe("lakat ciklus: projekcija, raspored, tolerisano, preračun", () => {
  it("faze napreduju po projekciji; L0–L2 slot 3 samo EMOM, od L3 naizmenično", () => {
    const plan = generateCycle(elbowInput("izgled"))
    const byWeek = new Map(plan.days.map((d) => [d.weekIndex, `${d.weekKind}:${d.elbowPhase}/${d.dipsPhase}`]))
    expect([...byWeek.values()]).toEqual([
      "trening:L0/P0",
      "trening:L0/P0",
      "trening:L1/P1",
      "lakat_deload:L1/P1",
      "trening:L1/P1",
      "trening:L2/P2",
      "trening:L2/P2",
      "deload:L3/P3",
      "deload:L3/P3",
      "retest:L3/P3",
    ])
    const sat = plan.days.filter((d) => d.weekKind === "trening" && weekdayIndex(d.date) === 5)
    for (const d of sat) expect(d.blocks.every((b) => ["emom", "abs"].includes(b.kind))).toBe(true)
    const l3 = generateCycle(elbowInput("izgled", { startPhases: { elbow: "L3", dips: "P3" } }))
    const satL3 = l3.days.filter((d) => d.weekKind === "trening" && weekdayIndex(d.date) === 5).map((d) => d.templateDay)
    expect(new Set(satL3)).toEqual(new Set([6, 4]))
  })

  it("F7.11: posle L4 plafon vuče 100%, pauze normalne, EMOM bez minimuma", () => {
    const plan = generateCycle(elbowInput("izgled", { startPhases: { elbow: "L4", dips: "P4" }, tests: testsFrom(MAXES_BY_GOAL.izgled) }))
    const late = trainingDays(plan.days).filter((d) => d.weekKind === "trening" && d.weekIndex >= 5)
    const pulls = late.flatMap(items).filter((i) => isPull(i.exerciseCode) && i.pct !== null && i.plannedPct !== null)
    expect(pulls.some((i) => (i.pct ?? 0) > 0.85)).toBe(true)
    expect(pulls.every((i) => i.pct === i.plannedPct)).toBe(true)
    expect(late.flatMap((d) => d.blocks).some((b) => b.kind === "emom" && (b.emomIntervalSec ?? 0) < 60)).toBe(true)
    // lakat deload ostaje dok je lakat režim uključen
    expect(plan.weeks.some((w) => w.weekKind === "lakat_deload")).toBe(true)
    expect(plan.days.filter((d) => d.weekKind === "lakat_deload").every((d) => d.elbowPhase === "L1")).toBe(true)
  })

  it("tolerisano: ukupno po treningu ne pada ispod granice (do punog plana)", () => {
    const tolerated = [{ exercise: "sklek" as const, totalPerSession: 170 }, { exercise: "zgib" as const, repsPerSet: 5 }]
    const plan = generateCycle(elbowInput("izgled", { tolerated }))
    const plain = generateCycle(elbowInput("izgled"))
    let raised = 0
    for (const d of trainingDays(plan.days)) {
      const v = dayVolumes(d.blocks).get("sklek") ?? 0
      const base = dayVolumes(plain.days.find((x) => x.date === d.date)?.blocks ?? []).get("sklek") ?? 0
      expect(v).toBeGreaterThanOrEqual(Math.min(base, 170))
      if (d.blocks.some((b) => (b.meta.elbowVolume as { limitedBy?: string } | undefined)?.limitedBy === "tolerisano")) raised++
      for (const i of items(d)) if (i.exerciseCode === "zgib" && i.reps !== null && (i.plannedPct ?? 0) * (i.baseValue ?? 0) >= 5) expect(i.reps).toBeGreaterThanOrEqual(5)
    }
    expect(raised).toBeGreaterThan(0)
    expect(plan.inputsHash).not.toBe(plain.inputsHash)
  })

  it.each(GOALS)("recomputeFrom (%s): faza se menja od datuma, raniji dani identični", (goal) => {
    const input = elbowInput(goal)
    const full = generateCycle(input)
    const from = full.days[10].date
    const eff = addDays(from, 3)
    const history: PhaseHistoryEntry[] = [
      { kind: "L", phase: "L2", effectiveFrom: eff },
      { kind: "P", phase: "P2", effectiveFrom: eff },
    ]
    const r = recomputeFrom(input, from, history)
    expect(r.days[0].date).toBe(from)
    for (const d of r.days) {
      const orig = full.days.find((x) => x.date === d.date)
      if (d.date < eff) expect(d).toEqual(orig)
      else {
        expect([d.weekIndex, d.weekKind, d.templateWeek]).toEqual([orig?.weekIndex, orig?.weekKind, orig?.templateWeek])
      }
    }
    const firstTrening = r.days.find((d) => d.date >= eff && d.weekKind === "trening")
    expect(firstTrening?.elbowPhase).toBe("L2")
    expect(firstTrening?.dipsPhase).toBe("P2")
    expect(r.days.filter((d) => d.weekKind === "lakat_deload" && d.date >= eff).every((d) => d.elbowPhase === "L1")).toBe(true)
  })

  it("lakat test nedelja bez P i P3/P4 bez maxa gume / P: plan radi", () => {
    for (const goal of GOALS) {
      expect(() => generateCycle(elbowInput(goal, { startPhases: { elbow: "L3", dips: "P3" } }))).not.toThrow()
      expect(() => generateCycle(elbowInput(goal, { startPhases: { elbow: "L4", dips: "P4" } }))).not.toThrow()
    }
  })
})

describe("politika (ElbowPolicy)", () => {
  it("van lakat režima: NO_ELBOW_POLICY", () => {
    expect(elbowPolicyFactory({ elbowMode: false }, [])).toBe(NO_ELBOW_POLICY)
  })

  it("bez kalendara i početka: faze iz istorije, opcije rasporeda i minimalni EMOM", () => {
    const p = elbowPolicyFactory({ elbowMode: true }, [{ kind: "L", phase: "L3", effectiveFrom: START }])
    const week = { template: "letnji" as const, weekIndex: 1, weekKind: "trening" as const, templateWeek: 2, trainingOrdinal: 0, weekStart: START }
    expect(p.phasesFor(week, START)).toEqual({ elbow: "L3", dips: "P0" })
    expect(p.phasesFor({ ...week, weekKind: "lakat_deload" }, START)).toEqual({ elbow: "L1", dips: "P0" })
    expect(p.scheduleOptions(week, { elbow: "L2", dips: "P0" })).toEqual({ elbowSlot3EmomOnly: true })
    expect(p.scheduleOptions(week, { elbow: "L3", dips: "P0" })).toEqual({})
    expect(p.scheduleOptions(week, null)).toEqual({})
    const ctx = { ...week, date: START, weekday: "pon" as const, role: "upper" as const, slot: 1, templateDay: 1, phases: { elbow: "L1" as const, dips: "P0" as const } }
    expect(p.minEmomIntervalSec(ctx)).toBe(60)
    expect(p.minEmomIntervalSec({ ...ctx, phases: { elbow: "L2", dips: "P0" } })).toBeNull()
    const m = p.modifiers(ctx)
    expect(m.sets?.(10, { blockKind: "ravne", patterns: ["vuca"], exercises: ["zgib"] })).toBe(6)
    const calOnly = elbowPolicyFactory({ elbowMode: true, calendar: [{ weekStart: START, weekKind: "test" }] }, [])
    expect(calOnly.phasesFor(week, START)).toEqual({ elbow: "L0", dips: "P0" })
  })
})

// ---------------------------------------------------------------------------
// Pravilo bola (13.4)
// ---------------------------------------------------------------------------

let seq = 0
function log(planDayId: string, date: string, moment: "tokom" | "sutradan", score: number, over: Partial<PainLogEntry> = {}): PainLogEntry {
  seq++
  return { id: `id${String(seq).padStart(3, "0")}`, planDayId, date, moment, arm: "levi", side: "spolja", score, ...over }
}

/** 3 treninga u prozoru: dva bez bola + jedan zadati. */
function window(t: number | null, s: number | null, start = TRAINING_START): PainLogEntry[] {
  const out = [log("d1", addDays(start, 1), "tokom", 1), log("d1", addDays(start, 1), "sutradan", 1), log("d2", addDays(start, 4), "tokom", 2)]
  if (t !== null) out.push(log("d3", addDays(start, 8), "tokom", t))
  if (s !== null) out.push(log("d3", addDays(start, 8), "sutradan", s))
  return out
}

describe("pravilo bola (Sistem 13.4, TECH §4.6)", () => {
  it.each([
    [0, 0, "napred"],
    [3, 3, "napred"],
    [3, 2, "napred"],
    [2, null, "napred"],
    [4, 4, "ponovi"],
    [5, 3, "ponovi"],
    [2, 3, "ponovi"],
    [1, 3, "ponovi"],
    [3, 5, "ponovi"],
    [6, 2, "nazad"],
    [2, 6, "nazad"],
    [1, 4, "nazad"],
    [null, 6, "nazad"],
    [null, 4, "ponovi"],
    [null, null, "napred"],
  ] as const)("tokom %s, sutradan %s → %s", (t, s, out) => {
    expect(classifyTraining(t, s)).toBe(out)
  })

  const opts = { startDate: TRAINING_START }
  const today = addDays(TRAINING_START, 14)

  it("napred posle ≥ 14 dana i ≥ 3 treninga; dokaz = svi unosi u prozoru", () => {
    const logs = window(2, 2)
    const p = proposePhaseFor("L", logs, [], today, opts)
    expect(p).toMatchObject({ kind: "L", from: "L0", to: "L1", decision: "napred", trainings: 3, windowStart: TRAINING_START })
    expect(p?.evidence).toEqual(logs.map((l) => l.id).sort())
    expect(p?.reason).toMatch(/napred: L0 → L1/)
    expect(proposePhaseFor("L", logs, [], addDays(today, -1), opts)).toBeNull()
    expect(proposePhaseFor("L", logs.slice(0, 3), [], today, opts)).toBeNull()
  })

  it("ponovi: 4–5 ili sutradan malo gore; dokaz = treninzi sa tom odlukom", () => {
    const p = proposePhaseFor("L", window(4, 4), [], today, opts)
    expect(p).toMatchObject({ from: "L0", to: "L0", decision: "ponovi" })
    expect(p?.evidence).toHaveLength(2)
    expect(p?.worst).toMatchObject({ planDayId: "d3", during: 4, nextDay: 4 })
    expect(proposePhaseFor("L", window(2, 3), [], today, opts)?.reason).toMatch(/prolazi do podne/)
  })

  it("nazad odmah (bez min. trajanja): L jednu nazad, najniže L0", () => {
    const hist: PhaseHistoryEntry[] = [{ kind: "L", phase: "L2", effectiveFrom: TRAINING_START }]
    const early = addDays(TRAINING_START, 8)
    expect(proposePhaseFor("L", window(7, 7), hist, early, opts)).toMatchObject({ from: "L2", to: "L1", decision: "nazad" })
    expect(proposePhaseFor("L", window(7, 7), [], early, opts)).toMatchObject({ from: "L0", to: "L0", decision: "nazad" })
    expect(proposePhaseFor("L", window(7, 7), [], early, opts)?.reason).toMatch(/najniža faza/)
    expect(proposePhaseFor("L", window(2, 6), hist, early, opts)?.reason).toMatch(/preko 5/)
    expect(proposePhaseFor("L", window(1, 5), hist, early, opts)?.reason).toMatch(/ne prolazi do podne/)
  })

  it.each([
    ["P4", "P3"],
    ["P3", "P2"],
    ["P2", "P1"],
    ["P1", "P0"],
  ] as const)("P nazad: %s → %s (nikad direktno na P0 iz P2–P4)", (from, to) => {
    const hist: PhaseHistoryEntry[] = [{ kind: "P", phase: from, effectiveFrom: TRAINING_START }]
    expect(proposePhaseFor("P", window(8, 8), hist, today, opts)).toMatchObject({ kind: "P", from, to, decision: "nazad" })
  })

  it("gori lakat i gora strana odlučuju", () => {
    const logs = [
      ...window(1, 1),
      log("d3", addDays(TRAINING_START, 8), "tokom", 6, { arm: "desni", side: "unutra" }),
    ]
    expect(proposePhaseFor("L", logs, [], today, opts)?.decision).toBe("nazad")
    const tp = trainingPains(logs, "L").find((t) => t.planDayId === "d3")
    expect([tp?.during, tp?.nextDay]).toEqual([6, 1])
  })

  it("prozor počinje od poslednje potvrđene promene te vrste; L i P nezavisno; unosi sa vežbom", () => {
    const later = addDays(TRAINING_START, 10)
    const hist: PhaseHistoryEntry[] = [
      { kind: "L", phase: "L1", effectiveFrom: TRAINING_START },
      { kind: "L", phase: "L2", effectiveFrom: later },
      { kind: "L", phase: "L4", effectiveFrom: addDays(today, 5) }, // budućnost: ne važi
    ]
    const logs = [...window(2, 2), log("d9", addDays(TRAINING_START, 12), "tokom", 9, { exerciseCode: "propadanje" })]
    expect(proposePhaseFor("L", logs, hist, today, opts)).toBeNull()
    const props = proposePhase(logs, hist, today, opts)
    expect(props.map((p) => [p.kind, p.decision, p.from, p.to])).toEqual([["P", "nazad", "P0", "P0"]])
    const pullOnly = [...window(2, 2), log("d9", addDays(TRAINING_START, 12), "tokom", 9, { exerciseCode: "zgib" })]
    expect(proposePhase(pullOnly, [], today, opts).map((p) => [p.kind, p.decision])).toEqual([
      ["L", "nazad"],
      ["P", "napred"],
    ])
  })

  it("posle L4 / P4 nema predloga napred (F7.11); start faze; prazno → nema predloga", () => {
    const o = { startDate: TRAINING_START, startPhases: { elbow: "L4", dips: "P4" } as const }
    expect(proposePhase(window(1, 1), [], today, o)).toEqual([])
    expect(proposePhase([], [], today, opts)).toEqual([])
    expect(() => proposePhase([log("x", TRAINING_START, "tokom", 11)], [], today, opts)).toThrow(/0–10/)
  })

  it("najgori trening: težina, pa skor, pa kasniji", () => {
    const ts = trainingPains([...window(4, 4), log("d4", addDays(TRAINING_START, 9), "tokom", 5)], "L")
    expect(worstTraining(ts)?.planDayId).toBe("d4")
    expect(worstTraining([])).toBeNull()
    const sameDate = trainingPains([log("b", TRAINING_START, "tokom", 1), log("a", TRAINING_START, "tokom", 1), log("a", addDays(TRAINING_START, -1), "sutradan", 1)], "L")
    expect(sameDate.map((t) => t.planDayId)).toEqual(["a", "b"])
  })
})

// ---------------------------------------------------------------------------
// Zimski MAXXING u lakat režimu (D69-engine)
// ---------------------------------------------------------------------------

describe("Zimski MAXXING u lakat režimu (D69-engine)", () => {
  const L = ELBOW_PHASE_TABLE
  const ZM = maxTable(MAXES_BY_GOAL.max)
  const tday = (w: number, d: number) => {
    const t = ZIMSKI_WEEKS.find((x) => x.index === w)?.days.find((x) => x.day === d)
    if (!t) throw new Error(`nema ned. ${w}, dana ${d}`)
    return t
  }

  it("penalty serije: L0–L3 → ravne 70% Zs bez kaznene serije (kao MAX); L4 ostaje, plafon seče serije", () => {
    const pen = tday(6, 4).blocks[0]
    for (const p of ["L0", "L1", "L2", "L3"] as const) {
      const out = prohibitBlock(pen, L[p], 0)
      expect(out?.kind).toBe("ravne")
      if (out?.kind !== "ravne") continue
      expect(out.sets).toBe(4)
      expect(out.item).toMatchObject({ exercise: "zgib", base: "Zs", pct: 0.7 })
      expect(out.meta?.deHeavy).toBe("penalty")
      expect(out.label).toBe("Ravne serije 70% (umesto penalty serija)")
    }
    expect(prohibitBlock(pen, L.L4, 0)).toBe(pen)
    // L4, 1. nedelja: plafon vuče 85% → serije ≤ ⌈0.85 × Zs 21⌉ = 18 (rad iznad maxa ne postoji)
    const env = { elbow: "L4", elbowWeek: 0, dips: "P4", dipsWeek: 5, maxes: ZM } as const
    const b = expandBlock(pen, ZM, { template: "zimski", modifiers: elbowBlockModifiers(env, null) })
    expect(b.items[0].repsScheme).toEqual([18, 18, 18, 15])
    expect(b.meta.descending?.capReps).toBe(18)
    expect(b.items[1]).toMatchObject({ exerciseCode: "sklek", reps: 24 })
  })

  it("TH/BH: BH → TH u L0–L1 (vis sa opruženim laktom pod težinom), od L2 BH ostaje; TH uvek ostaje", () => {
    const th = tday(6, 1).blocks[2]
    const bh = tday(6, 1).blocks[4]
    for (const p of ["L0", "L1"] as const) {
      const o = prohibitBlock(bh, L[p], 0)
      expect(o?.kind === "th_bh" && [o.hold, o.meta?.elbowHoldFrom]).toEqual(["TH", "BH"])
      expect(prohibitBlock(th, L[p], 0)).toBe(th)
    }
    for (const p of ["L2", "L3", "L4"] as const) expect(prohibitBlock(bh, L[p], 0)).toBe(bh)
    expect(ELBOW_PHASES.filter((p) => L[p].forbidden.bottomHold)).toEqual(["L0", "L1"])
  })

  it("P0: bench dips i propadanje u kružnom EMOM-u → uski incline sklek od S × 0.8 po krugu; piramida propadanja od S × 0.8", () => {
    const ctx = { elbow: "L0", dips: "P0", dipsWeek: 0, maxes: ZM } as const
    const b = expandBlock(substituteBlock(tday(7, 6).blocks[0], ctx), ZM, { template: "zimski" })
    for (const [pos, from, pcts] of [
      [1, "propadanje", [0.44, 0.4, 0.36, 0.36, 0.32, 0.28]],
      [7, "bench_dips", [0.36, 0.32, 0.28, 0.28, 0.24, 0.2]],
    ] as const) {
      expect(b.items[pos]).toMatchObject({ exerciseCode: "uski_incline_sklek", substitutedFrom: from, baseCode: "S" })
      const f = b.meta.setFormulas?.[String(pos)] ?? []
      expect(f.map((x) => x.pct)).toEqual(pcts)
      expect(b.items[pos].repsScheme).toEqual(pcts.map((p) => Math.ceil(Math.round(p * 58 * 1e9) / 1e9)))
    }
    const pyr = expandBlock(substituteBlock(tday(6, 3).blocks[1], ctx), ZM, { template: "zimski" })
    expect(pyr.items[0]).toMatchObject({ exerciseCode: "uski_incline_sklek", substitutedFrom: "propadanje", baseCode: "S", pct: 0.6 })
    expect(pyr.meta.peak).toMatchObject({ source: "sumPct", target: 35, value: 5, shape: "puna", repeatPeak: true })
    expect(pyr.label).toBe("Piramida 3×(1–5–5–1)")
  })

  it("kružni EMOM u L0: interval 60s × 1.5 = 90s, krugovi × V (vuča 0.5 → 3 od 5, prvi krugovi)", () => {
    const env = { elbow: "L0", elbowWeek: 0, dips: "P0", dipsWeek: 0, maxes: ZM } as const
    const spec = substituteBlock(tday(6, 6).blocks[0], { elbow: "L0", dips: "P0", dipsWeek: 0, maxes: ZM })
    const b = expandBlock(spec, ZM, { template: "zimski", modifiers: elbowBlockModifiers(env, null) })
    expect(b.emomIntervalSec).toBe(90)
    expect(b.sets).toBe(3)
    expect(b.meta.roundOffsets).toEqual([0, -0.05, -0.1])
    expect(b.items[0].repsScheme).toEqual([9, 8, 8])
    for (const it of b.items) expect(it.repsScheme).toHaveLength(3)
  })

  it("ceo ciklus, L0/P0 u MAXXING nedeljama: nema penalty serija, BH ni propadanja; vuča ≤ 60%; EMOM ≥ 60s", () => {
    const input = elbowInput("max")
    const w6 = generateCycle(input).weeks.find((w) => w.weekKind === "trening" && w.templateWeek === 6)
    if (!w6) throw new Error("nema ned. 6")
    const history: PhaseHistoryEntry[] = [
      { kind: "L", phase: "L0", effectiveFrom: w6.startDate },
      { kind: "P", phase: "P0", effectiveFrom: w6.startDate },
    ]
    const days = recomputeFrom(input, w6.startDate, history).days.filter((d) => d.weekKind === "trening" && d.dayType !== "odmor")
    expect(new Set(days.map((d) => d.templateWeek))).toEqual(new Set([6, 7]))
    let thbh = 0
    for (const d of days) {
      expect([d.elbowPhase, d.dipsPhase]).toEqual(["L0", "P0"])
      for (const b of d.blocks) {
        expect(b.kind).not.toBe("penalty")
        expect(b.meta.penalty).toBeUndefined()
        if (b.kind === "th_bh") {
          thbh++
          expect(b.meta.holds?.code).toBe("TH")
        }
        if (b.kind === "emom") expect(b.emomIntervalSec).toBeGreaterThanOrEqual(60)
        for (const f of Object.values(b.meta.setFormulas ?? {}).flat()) {
          if (f.base === "Z" || f.base === "Zs" || f.base === "N" || f.base === "A") expect(f.pct).toBeLessThanOrEqual(0.6)
        }
        for (const i of b.items) {
          expect(isDipsFamily(i.exerciseCode)).toBe(false)
          if (isPull(i.exerciseCode) && i.pct !== null) expect(i.pct).toBeLessThanOrEqual(0.6)
        }
      }
    }
    // Dan 1 (TH + BH→TH) je na slotu 1 obe nedelje
    expect(thbh).toBe(4)
  })

  it("ceo ciklus, L4/P4: penalty dan je slot 2 (podrazumevani raspored), pa je penalty spušten na ravne 70% (D30); BH ostaje", () => {
    const plan = generateCycle(elbowInput("max", { startPhases: { elbow: "L4", dips: "P4" } }))
    const maxxing = plan.days.filter((d) => d.weekKind === "trening" && (d.templateWeek ?? 0) >= 6)
    const d4 = maxxing.filter((d) => d.templateDay === 4)
    expect(d4).toHaveLength(2)
    for (const d of d4) {
      expect(d.blocks[0].kind).toBe("ravne")
      expect(d.blocks[0].meta.deHeavy).toBe("penalty")
    }
    // BH ostaje u L4
    const d1 = maxxing.filter((d) => d.templateDay === 1)
    expect(d1.flatMap((d) => d.blocks).filter((b) => b.kind === "th_bh").map((b) => b.meta.holds?.code)).toEqual(["TH", "BH", "TH", "BH"])
  })
})

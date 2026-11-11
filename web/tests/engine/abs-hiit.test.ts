// ABS/HIIT biblioteka (PRD F8) i raspored placeholdera po šablonu (F8.2, D17-engine).
import { describe, expect, it } from "vitest"

import {
  ABS_LEVELS,
  absHiitLevel,
  type BlockSpec,
  EngineError,
  expandAbsHiit,
  fillAbsHiit,
  fullBurpiAllowed,
  getExercise,
  hangAllowed,
  HIIT_LEVELS,
  type TemplateWeek,
} from "@/lib/engine"
import { BEAST_WEEKS } from "@/lib/engine/templates/beast"
import { absPlaceholder, hiitPlaceholder, isPlaceholder } from "@/lib/engine/templates/common"
import { getDeload } from "@/lib/engine/templates/deload"
import { LETNJI_WEEKS } from "@/lib/engine/templates/letnji"
import { ZIMSKI_WEEKS } from "@/lib/engine/templates/zimski"

const ctx = { weekOrdinal: 0, cycleOrdinal: 1 }

describe("biblioteka (F8.1)", () => {
  it("ABS 1–6: 4–6 vežbi, 2–3 kruga, bez opreme ili sa šipkom, rast po nivou", () => {
    expect(ABS_LEVELS.map((l) => l.level)).toEqual([1, 2, 3, 4, 5, 6])
    let prevRounds = 0
    let prevItems = 0
    for (const l of ABS_LEVELS) {
      expect(l.items.length).toBeGreaterThanOrEqual(4)
      expect(l.items.length).toBeLessThanOrEqual(6)
      expect(l.rounds).toBeGreaterThanOrEqual(2)
      expect(l.rounds).toBeLessThanOrEqual(3)
      expect(l.rounds).toBeGreaterThanOrEqual(prevRounds)
      expect(l.items.length).toBeGreaterThanOrEqual(prevItems)
      prevRounds = l.rounds
      prevItems = l.items.length
      for (const it of l.items) {
        expect(getExercise(it.exercise).family).toBe("abs")
        if (getExercise(it.exercise).hang) expect(it.noHang).toBeDefined()
      }
    }
  })

  it("HIIT 1–3: 30/30 → 40/20 → 45/15, 6–10 rundi", () => {
    expect(HIIT_LEVELS.map((l) => [l.workSec, l.restSec])).toEqual([
      [30, 30],
      [40, 20],
      [45, 15],
    ])
    for (const l of HIIT_LEVELS) {
      expect(l.rounds).toBeGreaterThanOrEqual(6)
      expect(l.rounds).toBeLessThanOrEqual(10)
    }
  })
})

describe("nivo (F8.3)", () => {
  it("raste na svake 2 nedelje, prvi ciklus od 1, sledeći od 2, sa plafonom", () => {
    const abs = [0, 1, 2, 3, 4, 5, 6].map((w) => absHiitLevel("abs", { weekOrdinal: w, cycleOrdinal: 1 }))
    expect(abs).toEqual([1, 1, 2, 2, 3, 3, 4])
    const hiit = [0, 1, 2, 3, 4, 5, 6].map((w) => absHiitLevel("hiit", { weekOrdinal: w, cycleOrdinal: 1 }))
    expect(hiit).toEqual([1, 1, 2, 2, 3, 3, 3])
    expect(absHiitLevel("abs", { weekOrdinal: 0, cycleOrdinal: 2 })).toBe(2)
    expect(absHiitLevel("abs", { weekOrdinal: 20, cycleOrdinal: 5 })).toBe(6)
    expect(absHiitLevel("hiit", { weekOrdinal: 2, cycleOrdinal: 3 })).toBe(3)
  })

  it("neispravan ulaz", () => {
    expect(() => absHiitLevel("abs", { weekOrdinal: -1, cycleOrdinal: 1 })).toThrow(EngineError)
    expect(() => absHiitLevel("abs", { weekOrdinal: 0, cycleOrdinal: 0 })).toThrow(EngineError)
    expect(() => absHiitLevel("hiit", { weekOrdinal: 1.5, cycleOrdinal: 1 })).toThrow(EngineError)
  })
})

describe("fillAbsHiit / expandAbsHiit", () => {
  it("ABS placeholder → konkretan blok sa fiksnim brojevima", () => {
    const b = expandAbsHiit(absPlaceholder(3, { template: "letnji", templateWeek: 4 }), {}, { weekOrdinal: 2, cycleOrdinal: 1 })
    expect(b).toMatchObject({ kind: "abs", label: "ABS 2", sets: 2, restKind: "fiksna", restSec: 60 })
    expect(b.meta).toMatchObject({ level: 2, sourceLevel: 3, template: "letnji", filled: true })
    expect(b.meta.placeholder).toBeUndefined()
    expect(b.text).toMatch(/^ABS 2: 5 vežbi/)
    expect(b.items.map((i) => [i.exerciseCode, i.reps, i.durationSec])).toEqual([
      ["crunch", 15, null],
      ["reverse_crunch", 12, null],
      ["plank_podlaktice", null, 40],
      ["dead_bug", 12, null],
      ["russian_twist", 20, null],
    ])
    for (const it of b.items) expect(it.baseCode).toBeNull()
  })

  it("HIIT placeholder → intervali rad/odmor, vežbe se smenjuju", () => {
    const b = expandAbsHiit(hiitPlaceholder(1), {}, { weekOrdinal: 4, cycleOrdinal: 1 })
    expect(b).toMatchObject({ kind: "hiit", label: "HIIT 3", sets: 10, restKind: "fiksna", restSec: 15 })
    expect(b.meta).toMatchObject({ level: 3, workSec: 45, rotate: true })
    expect(b.items.every((i) => i.durationSec === 45)).toBe(true)
    expect(b.items.map((i) => i.exerciseCode)).toContain("burpi")
  })

  it("deload: ABS lagano = nivo 1, HIIT pola = nivo 1 sa pola rundi (F8.2)", () => {
    const [d1, d2] = getDeload("letnji")
    const abs = d1.days.flatMap((d) => d.blocks).find(isPlaceholder)
    const hiit = d2.days.flatMap((d) => d.blocks).find(isPlaceholder)
    if (!abs || !hiit) throw new Error("deload bez placeholdera")
    const late = { weekOrdinal: 9, cycleOrdinal: 3 }
    const a = expandAbsHiit(abs, {}, late)
    const h = expandAbsHiit(hiit, {}, late)
    expect(a.meta.level).toBe(1)
    expect(h).toMatchObject({ label: "HIIT 1 (pola)", sets: 3 })
    expect(h.text).toMatch(/\(pola\)/)
  })

  it("Zimski ABS-HIIT combo: HIIT nivo sa ABS vežbama, 2 kruga od ned. 4", () => {
    const blocks = (w: number) =>
      ZIMSKI_WEEKS.find((x) => x.index === w)?.days.flatMap((d) => d.blocks).filter(isPlaceholder) ?? []
    const w3 = expandAbsHiit(blocks(3)[0], {}, ctx)
    const w4 = expandAbsHiit(blocks(4)[0], {}, { weekOrdinal: 2, cycleOrdinal: 1 })
    expect(w3.label).toBe("ABS-HIIT 1")
    expect(w3.items.map((i) => getExercise(i.exerciseCode).family)).toEqual(["hiit", "abs", "hiit", "abs", "hiit", "abs"])
    expect(w3.meta.circuits).toBeUndefined()
    expect(w4.meta).toMatchObject({ combo: true, circuits: 2, circuitRestSec: 120, circuitRestMaxSec: 180 })
    expect(w4.text).toMatch(/2 kruga, između krugova 120–180s/)
  })

  it("blok koji nije placeholder ostaje isti", () => {
    const spec: BlockSpec = { kind: "abs", level: 2, rounds: 2, items: [{ exercise: "crunch", fixedReps: 10 }] }
    expect(fillAbsHiit(spec, ctx)).toBe(spec)
    const b = expandAbsHiit(spec, {}, ctx)
    expect(b.text).toBeNull()
  })
})

describe("lakat ograničenja (F8.4)", () => {
  it("bez visa pre L3", () => {
    expect(["L0", "L1", "L2"].map((p) => hangAllowed(p as "L0"))).toEqual([false, false, false])
    expect(hangAllowed("L3")).toBe(true)
    expect(hangAllowed(null)).toBe(true)
    const late = { weekOrdinal: 10, cycleOrdinal: 1 } // ABS 6: toes-to-bar + podizanje nogu u visu
    const normal = expandAbsHiit(absPlaceholder(6), {}, late)
    expect(normal.items.map((i) => i.exerciseCode)).toEqual(expect.arrayContaining(["toes_to_bar", "podizanje_nogu_vis"]))
    for (const phase of ["L0", "L1", "L2"] as const) {
      const b = expandAbsHiit(absPlaceholder(6), {}, { ...late, elbowPhase: phase })
      expect(b.items.some((i) => getExercise(i.exerciseCode).hang)).toBe(false)
      const subs = b.items.filter((i) => i.substitutedFrom !== null)
      expect(subs.map((i) => [i.substitutedFrom, i.exerciseCode])).toEqual([
        ["toes_to_bar", "bocni_plank"],
        ["podizanje_nogu_vis", "podizanje_nogu_lezeci"],
      ])
      expect(subs[0]).toMatchObject({ durationSec: 30, reps: null, note: "umesto: Toes-to-bar (lakat)" })
    }
    const l3 = expandAbsHiit(absPlaceholder(6), {}, { ...late, elbowPhase: "L3" })
    expect(l3.items.map((i) => i.exerciseCode)).toEqual(normal.items.map((i) => i.exerciseCode))
  })

  it("L0–L1: burpi → polu-burpi bez skleka; L2+ burpi ostaje", () => {
    expect(fullBurpiAllowed("L1")).toBe(false)
    expect(fullBurpiAllowed("L2")).toBe(true)
    const late = { weekOrdinal: 4, cycleOrdinal: 1 }
    for (const phase of ["L0", "L1"] as const) {
      const b = expandAbsHiit(hiitPlaceholder(3), {}, { ...late, elbowPhase: phase })
      expect(b.items.map((i) => i.exerciseCode)).not.toContain("burpi")
      const sub = b.items.find((i) => i.substitutedFrom === "burpi")
      expect(sub?.exerciseCode).toBe("polu_burpi_bez_skleka")
    }
    const l2 = expandAbsHiit(hiitPlaceholder(3), {}, { ...late, elbowPhase: "L2" })
    expect(l2.items.map((i) => i.exerciseCode)).toContain("burpi")
  })
})

describe("raspored placeholdera po šablonu (F8.2)", () => {
  const placements = (weeks: readonly TemplateWeek[]) =>
    weeks.flatMap((w) =>
      w.days.flatMap((d) =>
        d.blocks.filter(isPlaceholder).map((b) => ({ week: w.index, day: d.day, role: d.role, priority: d.priority, kind: b.kind, combo: b.meta?.combo === true }))
      )
    )

  it("Letnji: ABS posle svakog upper dana osim piramida (D4), HIIT posle dana nogu", () => {
    const p = placements(LETNJI_WEEKS)
    for (const w of LETNJI_WEEKS) {
      for (const d of w.days) {
        const kinds = p.filter((x) => x.week === w.index && x.day === d.day).map((x) => x.kind)
        if (d.role === "noge") expect(kinds).toEqual(["hiit"])
        else expect(kinds).toEqual(d.day === 4 ? [] : ["abs"])
      }
    }
  })

  it("Beast: ABS samo posle upper prioriteta 1 i 2", () => {
    const p = placements(BEAST_WEEKS)
    expect(p.every((x) => x.kind === "abs" && x.role === "upper" && x.priority <= 2)).toBe(true)
    expect(p).toHaveLength(BEAST_WEEKS.length * 2)
  })

  it("Zimski: ABS-HIIT (combo) posle svakog dana nogu", () => {
    const p = placements(ZIMSKI_WEEKS)
    expect(p.every((x) => x.kind === "hiit" && x.role === "noge" && x.combo)).toBe(true)
    expect(p).toHaveLength(ZIMSKI_WEEKS.length * 2)
  })

  it("Deload: ABS lagano na D2, HIIT pola na D9", () => {
    for (const t of ["letnji", "beast", "zimski"] as const) {
      const [d1, d2] = getDeload(t)
      expect(placements([d1])).toEqual([{ week: 1, day: 2, role: "noge", priority: 1, kind: "abs", combo: false }])
      expect(placements([d2])).toEqual([{ week: 2, day: 2, role: "noge", priority: 1, kind: "hiit", combo: false }])
    }
  })
})

// Mapiranje rasporeda (PRD F3.4, Sistem 13.7; TECH §9.1).
import { describe, expect, it } from "vitest"

import {
  type BlockSpec,
  composeModifiers,
  deHeavyBlock,
  EngineError,
  emomOnlyDay,
  enforceMinEmom,
  expandBlock,
  type GeneratedBlock,
  IDENTITY_MODIFIERS,
  isNearFailureBlock,
  type MappedDay,
  mapWeek,
  maxTable,
  type PctQuery,
  type Schedule,
  slotModifiers,
  slotOrder,
  type TemplateDay,
  type TemplateWeek,
  validateSchedule,
} from "@/lib/engine"
import { BEAST_WEEKS } from "@/lib/engine/templates/beast"
import { getDeload } from "@/lib/engine/templates/deload"
import { LETNJI_WEEKS } from "@/lib/engine/templates/letnji"
import { ZIMSKI_WEEKS } from "@/lib/engine/templates/zimski"

import { DEFAULT_SCHEDULE, FOUR_UPPER, TWO_UPPER_ONE_LEG } from "./fixtures/cycle"

const week = (weeks: readonly TemplateWeek[], index: number): TemplateWeek => {
  const w = weeks.find((x) => x.index === index)
  if (!w) throw new Error(`nema nedelje ${index}`)
  return w
}

const trainingDays = (days: MappedDay[]) => days.filter((d) => d.templateDay !== null)
const dayOf = (days: MappedDay[], wd: MappedDay["weekday"]) => {
  const d = days.find((x) => x.weekday === wd)
  if (!d) throw new Error(wd)
  return d
}
const tday = (d: MappedDay): TemplateDay => {
  if (!d.templateDay) throw new Error(`${d.weekday} je odmor`)
  return d.templateDay
}

describe("validateSchedule", () => {
  it("prihvata podrazumevani raspored i 4 upper", () => {
    expect(() => validateSchedule(DEFAULT_SCHEDULE)).not.toThrow()
    expect(() => validateSchedule(FOUR_UPPER)).not.toThrow()
    expect(() => validateSchedule(DEFAULT_SCHEDULE, { elbowMode: true })).not.toThrow()
  })

  it.each<[string, Partial<Schedule>]>([
    ["1 upper", { cet: "odmor", sub: "odmor" }],
    ["5 upper", { sre: "upper", ned: "upper" }],
    ["0 noge", { uto: "odmor", pet: "odmor" }],
    ["3 noge", { sre: "noge" }],
  ])("odbija %s", (_, patch) => {
    expect(() => validateSchedule({ ...DEFAULT_SCHEDULE, ...patch })).toThrow(EngineError)
  })

  it("odbija nepoznatu vrednost", () => {
    const bad = { ...DEFAULT_SCHEDULE, ned: "trcanje" } as unknown as Schedule
    expect(() => validateSchedule(bad)).toThrow(/nepoznata/)
  })

  it("lakat režim: dva upper dana zaredom nisu dozvoljena (i ned → pon)", () => {
    expect(() => validateSchedule(FOUR_UPPER, { elbowMode: true })).toThrow(/zaredom/)
    expect(() => validateSchedule(FOUR_UPPER)).not.toThrow()
  })
})

describe("slotOrder", () => {
  it("slot 1 = prvi upper posle odmora; subota je pred-teški slot", () => {
    const o = slotOrder(DEFAULT_SCHEDULE)
    expect(o.anchor).toBe("pon")
    expect(o.upper).toEqual(["pon", "cet", "sub"])
    expect(o.legs).toEqual(["uto", "pet"])
    expect(o.preHeavy).toBe("sub")
  })

  it("početak nedelje bira između kandidata posle odmora", () => {
    expect(slotOrder(DEFAULT_SCHEDULE, "sre").anchor).toBe("cet")
    expect(slotOrder(DEFAULT_SCHEDULE, "sre").upper).toEqual(["cet", "sub", "pon"])
  })

  it("bez pred-teškog slota kad je između više od jednog dana", () => {
    const o = slotOrder(TWO_UPPER_ONE_LEG)
    expect(o.anchor).toBe("pon")
    expect(o.preHeavy).toBeNull()
  })

  it("rezervna pravila: bez upper posle odmora → posle ne-upper dana → prvi upper", () => {
    const noRestBefore: Schedule = {
      pon: "noge",
      uto: "upper",
      sre: "upper",
      cet: "noge",
      pet: "upper",
      sub: "odmor",
      ned: "noge",
    }
    expect(slotOrder(noRestBefore).anchor).toBe("uto")
    expect(slotOrder(noRestBefore).preHeavy).toBeNull() // pet → uto: 4 dana
    const allUpper = {
      pon: "upper",
      uto: "upper",
      sre: "upper",
      cet: "upper",
      pet: "upper",
      sub: "upper",
      ned: "upper",
    } as Schedule
    expect(slotOrder(allUpper, "sre").anchor).toBe("sre")
    expect(slotOrder(allUpper, "sre").preHeavy).toBe("uto")
    const none = { ...DEFAULT_SCHEDULE, pon: "odmor", cet: "odmor", sub: "odmor" } as Schedule
    expect(() => slotOrder(none)).toThrow(EngineError)
  })
})

describe("mapWeek: Letnji 6 → 5 dana (Sistem 13.7)", () => {
  const w2 = week(LETNJI_WEEKS, 2)

  it("neparna nedelja: slot 3 = D6 (EMOM), D4 izostavljen; parna obrnuto", () => {
    const odd = mapWeek(w2, DEFAULT_SCHEDULE, 1)
    const even = mapWeek(w2, DEFAULT_SCHEDULE, 2)
    expect(tday(dayOf(odd.days, "pon")).day).toBe(1)
    expect(tday(dayOf(odd.days, "cet")).day).toBe(3)
    expect(tday(dayOf(odd.days, "sub")).day).toBe(6)
    expect(tday(dayOf(even.days, "sub")).day).toBe(4)
    expect(odd.omitted.map((o) => o.templateDay)).toEqual([4])
    expect(even.omitted.map((o) => o.templateDay)).toEqual([6])
    expect(odd.omitted[0]).toMatchObject({ slot: 3, weekday: "sub", reason: "izostavljeno zbog rasporeda" })
    expect(dayOf(odd.days, "sub").notes).toMatch(/Izostavljeno zbog rasporeda: .*\(dan 4\)/)
  })

  it("noge redom: D2 na prvi, D5 na drugi slot nogu; 5 dana treninga", () => {
    const m = mapWeek(w2, DEFAULT_SCHEDULE, 1)
    expect(tday(dayOf(m.days, "uto")).day).toBe(2)
    expect(tday(dayOf(m.days, "pet")).day).toBe(5)
    expect(trainingDays(m.days)).toHaveLength(5)
    expect(dayOf(m.days, "sre").restReason).toBe("odmor")
  })

  it("izostavljeni dan se ne pojavljuje ni na jednom drugom danu te nedelje", () => {
    for (const tw of LETNJI_WEEKS) {
      for (const wi of [1, 2, 3, 4]) {
        const m = mapWeek(tw, DEFAULT_SCHEDULE, wi)
        const used = trainingDays(m.days).map((d) => tday(d).day)
        expect(new Set(used).size).toBe(used.length)
        for (const o of m.omitted) expect(used).not.toContain(o.templateDay)
        expect(used.length + m.omitted.length).toBe(tw.days.length)
      }
    }
  })

  it("4 upper slota: svi dani, bez izostavljenih", () => {
    const m = mapWeek(w2, FOUR_UPPER, 1)
    expect(m.omitted).toEqual([])
    expect(trainingDays(m.days)).toHaveLength(6)
    expect(m.order.upper.map((d) => tday(dayOf(m.days, d)).day)).toEqual([1, 3, 6, 4])
  })

  it("2 upper i 1 noge: poslednji slot rotira preostale (round robin), višak nema", () => {
    const picks = [1, 2, 3, 4].map((wi) => {
      const m = mapWeek(w2, TWO_UPPER_ONE_LEG, wi)
      return [tday(dayOf(m.days, "pet")).day, tday(dayOf(m.days, "sre")).day]
    })
    // upper slot 2: D3, D6, D4, D3 …; noge: D2, D5, D2, D5
    expect(picks).toEqual([
      [3, 2],
      [6, 5],
      [4, 2],
      [3, 5],
    ])
  })
})

describe("mapWeek: višak slotova = odmor", () => {
  it("Beast ned. 2–3 (3 upper) na 4 upper slota: slot 4 je odmor", () => {
    const m = mapWeek(week(BEAST_WEEKS, 2), FOUR_UPPER, 1)
    const slot4 = dayOf(m.days, m.order.upper[3])
    expect(slot4.templateDay).toBeNull()
    expect(slot4.restReason).toBe("visak_slotova")
    expect(slot4.slot).toBe(4)
    expect(trainingDays(m.days)).toHaveLength(5)
  })

  it("deload (1 dan nogu) na 2 slota nogu: drugi slot nogu je odmor", () => {
    const m = mapWeek(getDeload("letnji")[0], DEFAULT_SCHEDULE, 7)
    expect(tday(dayOf(m.days, "uto")).day).toBe(2)
    expect(dayOf(m.days, "pet")).toMatchObject({ templateDay: null, restReason: "visak_slotova", scheduleSlot: "noge" })
  })
})

const MAXES = maxTable({ AZ: 10, Z: 40, Zs: 44, N: 32, A: 50, P: 50, Ps: 60, S: 80, B: 30, BUR: 20 })

function expandDay(d: MappedDay): GeneratedBlock[] {
  const mods = slotModifiers(d.caps)
  return tday(d).blocks
    .filter((b) => !(b.kind === "abs" || b.kind === "hiit"))
    .map((b, i) => expandBlock(b, MAXES, { position: i, modifiers: mods }))
}

describe("najteži hvat samo na slotu 1 (rešeni konflikti, D30-engine)", () => {
  it("Beast ned. 2–3: D12 (AZ ×MAX) na slotu 3 → 2 × 70% AZ, pred-teški plafon vuče 75%", () => {
    for (const idx of [2, 3]) {
      const m = mapWeek(week(BEAST_WEEKS, idx), DEFAULT_SCHEDULE, idx - 1)
      const sat = dayOf(m.days, "sub")
      expect(tday(sat).day).toBe(5)
      expect(sat.caps).toEqual({ heavyCap: true, preHeavy: true })
      expect(tday(sat).blocks.some(isNearFailureBlock)).toBe(false)
      const blocks = expandDay(sat)
      const az = blocks[0]
      expect(az).toMatchObject({ kind: "ravne", sets: 2, label: "2 × 70% (umesto MAX)" })
      expect(az.items[0]).toMatchObject({ exerciseCode: "apsolutni_zgib", pct: 0.7, reps: 7, note: null })
      for (const b of blocks) {
        for (const it of b.items) {
          if (it.pct !== null && ["zgib", "neutralni_zgib", "australijski_zgib", "apsolutni_zgib"].includes(it.exerciseCode)) {
            expect(it.pct).toBeLessThanOrEqual(0.75)
          }
        }
      }
      // Slot 1 (D8) zadržava lestvicu do otkaza.
      expect(tday(dayOf(m.days, "pon")).blocks.some(isNearFailureBlock)).toBe(true)
    }
  })

  it("Beast ned. 4+: Dan 6 (AZ 40% kompleks) na slotu 3 ostaje submaksimalan, bez MAX", () => {
    const m = mapWeek(week(BEAST_WEEKS, 4), DEFAULT_SCHEDULE, 4)
    const sat = dayOf(m.days, "sub")
    expect(tday(sat).day).toBe(6)
    const blocks = expandDay(sat)
    expect(blocks[0].items[0]).toMatchObject({ exerciseCode: "apsolutni_zgib", pct: 0.4, plannedPct: 0.4 })
    expect(tday(sat).blocks.some(isNearFailureBlock)).toBe(false)
  })

  it("Zimski Dan 4 (myo) na slotu 2 → ravne 70/60/50% Zs, nije pred-teški", () => {
    const m = mapWeek(week(ZIMSKI_WEEKS, 4), DEFAULT_SCHEDULE, 3)
    const thu = dayOf(m.days, "cet")
    expect(tday(thu).day).toBe(4)
    expect(thu.caps).toEqual({ heavyCap: true, preHeavy: false })
    const first = expandDay(thu)[0]
    expect(first.kind).toBe("top_backoff")
    expect(first.label).toBe("Ravne serije 70/60/50% (umesto myo)")
    expect(first.meta.deHeavy).toBe("myo")
    expect(first.items[0].repsScheme).toEqual([31, 27, 22]) // Zs 44
    expect(first.restKind).toBe("active_rest")
  })

  it("Zimski Dan 1 (top 90% Zs) ostaje na slotu 1 netaknut", () => {
    const m = mapWeek(week(ZIMSKI_WEEKS, 6), DEFAULT_SCHEDULE, 5)
    const mon = dayOf(m.days, "pon")
    expect(tday(mon).day).toBe(1)
    expect(mon.caps).toEqual({ heavyCap: false, preHeavy: false })
    expect(tday(mon).blocks.some(isNearFailureBlock)).toBe(true)
  })

  it("Zimski MAXXING (D69-engine): slot 1 = Dan 1 (top + TH/BH), slot 2 = Dan 4 (penalty → ravne 70% Zs), slot 3 = Dan 6 / Dan 3", () => {
    for (const [idx, wi, sat] of [
      [6, 5, 6],
      [7, 6, 3],
    ] as const) {
      const m = mapWeek(week(ZIMSKI_WEEKS, idx), DEFAULT_SCHEDULE, wi)
      const mon = dayOf(m.days, "pon")
      expect(tday(mon).day).toBe(1)
      expect(tday(mon).blocks.map((b) => b.kind)).toEqual(["top_backoff", "emom", "th_bh", "emom", "th_bh", "emom"])
      const thu = dayOf(m.days, "cet")
      expect(tday(thu).day).toBe(4)
      expect(thu.notes).toMatch(/Najteži hvat spušten/)
      const [pen] = expandDay(thu)
      expect(pen).toMatchObject({ kind: "ravne", sets: 4, restSec: 120, label: "Ravne serije 70% (umesto penalty serija)" })
      expect(pen.meta.deHeavy).toBe("penalty")
      expect(pen.items).toHaveLength(1) // bez kaznene serije
      expect(pen.items[0]).toMatchObject({ exerciseCode: "zgib", baseCode: "Zs", pct: 0.7, reps: 31 }) // Zs 44
      expect(tday(dayOf(m.days, "sub")).day).toBe(sat)
      expect(m.omitted.map((o) => o.templateDay)).toEqual([sat === 6 ? 3 : 6])
    }
  })

  it("TH/BH nije najteži hvat (submaksimalni delovi); pred-teški slot ga ne menja; penalty jeste", () => {
    const d1 = week(ZIMSKI_WEEKS, 6).days.find((d) => d.day === 1)
    const d4 = week(ZIMSKI_WEEKS, 6).days.find((d) => d.day === 4)
    if (!d1 || !d4) throw new Error("nema dana")
    expect(d1.blocks.filter((b) => b.kind === "th_bh").map(isNearFailureBlock)).toEqual([false, false])
    expect(isNearFailureBlock(d4.blocks[0])).toBe(true)
    const thBh = d1.blocks[2]
    expect(deHeavyBlock(thBh)).toBe(thBh)
    const capped = expandBlock(thBh, MAXES, { modifiers: slotModifiers({ heavyCap: true, preHeavy: true }) })
    expect(capped.items[0].repsScheme).toEqual([8, 6, 4]) // Z 40: dno 10%, korak 5% (plafon 75% ne seče)
  })

  it("nijedan šablon nema najteži hvat van slota 1 (svi šabloni, nedelje i rasporedi)", () => {
    for (const weeks of [LETNJI_WEEKS, BEAST_WEEKS, ZIMSKI_WEEKS, getDeload("beast")]) {
      for (const tw of weeks) {
        for (const sch of [DEFAULT_SCHEDULE, FOUR_UPPER, TWO_UPPER_ONE_LEG]) {
          for (const wi of [1, 2]) {
            const m = mapWeek(tw, sch, wi)
            for (const d of trainingDays(m.days)) {
              if (d.role === "upper" && d.slot !== 1) {
                expect(tday(d).blocks.some(isNearFailureBlock)).toBe(false)
                for (const b of expandDay(d)) {
                  for (const it of b.items) {
                    if (it.baseCode === "Zs" || it.baseCode === "Ps") expect(it.pct ?? 0).toBeLessThan(0.8)
                    expect(it.note).not.toBe("MAX")
                  }
                }
              }
            }
          }
        }
      }
    }
  })
})

describe("deHeavyBlock i plafoni", () => {
  it("lestvica do otkaza sa 2 vežbe → superset 2 × 70%", () => {
    const spec: BlockSpec = {
      kind: "lestvica",
      target: { toFailure: true },
      items: [{ exercise: "apsolutni_zgib" }, { exercise: "zgib" }],
      rest: { kind: "do", sec: 150 },
    }
    expect(isNearFailureBlock(spec)).toBe(true)
    const out = deHeavyBlock(spec)
    expect(out).toMatchObject({ kind: "superset", sets: 2, meta: { deHeavy: "do_otkaza" } })
  })

  it("lestvica do otkaza sa 1 vežbom → ravne 2 × 70%", () => {
    const out = deHeavyBlock({
      kind: "lestvica",
      target: { toFailure: true },
      items: [{ exercise: "apsolutni_zgib" }],
      rest: { kind: "do", sec: 150 },
    })
    expect(out).toMatchObject({ kind: "ravne", sets: 2, item: { exercise: "apsolutni_zgib", pct: 0.7 } })
  })

  it("MAX u drugim blokovima → 70% (serije ostaju)", () => {
    const item = { exercise: "zgib" as const, max: true }
    const cases: BlockSpec[] = [
      { kind: "tempo", tempo: "30X0", sets: 3, item, rest: { kind: "auto" } },
      { kind: "top_backoff", top: item, backoff: [0.6], rest: { kind: "auto" } },
      { kind: "superset", sets: 4, items: [item, { exercise: "sklek", pct: 0.4 }], rest: { kind: "auto" } },
    ]
    for (const c of cases) {
      const out = deHeavyBlock(c)
      expect(isNearFailureBlock(out)).toBe(false)
      expect(out.meta?.deHeavy).toBe("max")
    }
    const plain: BlockSpec = { kind: "ravne", sets: 3, item: { exercise: "zgib", pct: 0.5 }, rest: { kind: "auto" } }
    expect(deHeavyBlock(plain)).toBe(plain)
  })

  it("myo bez baze ostaje na podrazumevanoj bazi", () => {
    const out = deHeavyBlock({ kind: "myo", pcts: [0.8, 0.7], tail: [3], item: { exercise: "zgib" } })
    expect(out).toMatchObject({ kind: "top_backoff", top: { exercise: "zgib", pct: 0.7 }, backoff: [0.6, 0.5] })
    expect(out.kind === "top_backoff" && out.backoffBase).toBeUndefined()
  })

  it("top ≥ 80% Ps i AZ > 75% su najteži hvat", () => {
    expect(isNearFailureBlock({ kind: "top_backoff", top: { exercise: "propadanje", base: "Ps", pct: 0.9 }, backoff: [0.8], rest: { kind: "auto" } })).toBe(true)
    expect(isNearFailureBlock({ kind: "ravne", sets: 3, item: { exercise: "apsolutni_zgib", pct: 0.8 }, rest: { kind: "auto" } })).toBe(true)
    expect(isNearFailureBlock({ kind: "ravne", sets: 3, item: { exercise: "apsolutni_zgib", pct: 0.7 }, rest: { kind: "auto" } })).toBe(false)
  })

  it("slotModifiers: plafoni po slotu", () => {
    const q = (o: Partial<PctQuery>): PctQuery => ({ blockKind: "ravne", exercise: "zgib", pattern: "vuca", base: "Z", pct: 0.9, ...o })
    expect(slotModifiers({ heavyCap: false, preHeavy: false })).toEqual({})
    const pre = slotModifiers({ heavyCap: true, preHeavy: true })
    const other = slotModifiers({ heavyCap: true, preHeavy: false })
    expect(pre.capPct?.(q({}))).toBe(0.75)
    expect(other.capPct?.(q({}))).toBe(0.9)
    expect(other.capPct?.(q({ base: "Zs", pct: 0.85 }))).toBe(0.75)
    expect(other.capPct?.(q({ base: "Ps", exercise: "propadanje", pattern: "potisak", pct: 0.8 }))).toBe(0.75)
    expect(other.capPct?.(q({ exercise: "apsolutni_zgib", base: "AZ", pct: 0.9 }))).toBe(0.75)
    expect(pre.capPct?.(q({ exercise: "sklek", pattern: "potisak", base: "S", pct: 0.9 }))).toBe(0.9)
  })

  it("composeModifiers: manji plafon, ulančani hook-ovi", () => {
    const a = { capPct: () => 0.6, sets: (n: number) => n - 1, peak: (n: number) => n + 1, restFactor: () => 1.5, substitute: IDENTITY_MODIFIERS.substitute }
    const b = { capPct: () => 0.7, sets: (n: number) => n * 2, peak: (n: number) => n * 2, restFactor: () => 2, substitute: IDENTITY_MODIFIERS.substitute }
    const c = composeModifiers(a, b)
    const q = { blockKind: "ravne" as const, patterns: [], exercises: [] }
    expect(c.capPct?.({ blockKind: "ravne", exercise: "zgib", pattern: "vuca", base: "Z", pct: 1 })).toBe(0.6)
    expect(c.sets?.(5, q)).toBe(8)
    expect(c.peak?.(5, q)).toBe(12)
    expect(c.restFactor?.(q)).toBe(3)
    const item = { exercise: "zgib" as const, base: null, plannedPct: null, pct: null, max: false, fixedReps: 1, durationSec: null, perLeg: false, schemeFactor: 1, substitutedFrom: null, note: null }
    expect(c.substitute?.(item, { blockKind: "ravne" })).toEqual(item)
    expect(composeModifiers({}, b).capPct).toBe(b.capPct)
  })
})

describe("lakat: slot 3 samo EMOM ≥ 60s (mehanizam)", () => {
  it("Letnji: slot 3 uvek EMOM dan (D6), D4 izostavljen i u parnoj nedelji", () => {
    const m = mapWeek(week(LETNJI_WEEKS, 3), DEFAULT_SCHEDULE, 2, { elbowSlot3EmomOnly: true })
    const sat = dayOf(m.days, "sub")
    expect(tday(sat).day).toBe(6)
    expect(sat.minEmomIntervalSec).toBe(60)
    expect(m.omitted.map((o) => o.templateDay)).toEqual([4])
    expect(tday(sat).blocks.every((b) => ["emom", "abs", "hiit", "tekst"].includes(b.kind))).toBe(true)
  })

  it("Beast ned. 2 (D12 bez EMOM-a): ravne/superset postaju EMOM 60s, ostalo otpada", () => {
    const m = mapWeek(week(BEAST_WEEKS, 2), DEFAULT_SCHEDULE, 1, { elbowSlot3EmomOnly: true })
    const sat = tday(dayOf(m.days, "sub"))
    expect(sat.blocks.map((b) => b.kind)).toEqual(["emom", "emom", "emom", "emom"])
    expect(sat.blocks[0]).toMatchObject({ intervalSec: 60, rounds: 2, meta: { emomFrom: "ravne" } })
  })

  it("slot 3 bez ijednog EMOM bloka postaje odmor (izostavljeno)", () => {
    const tw: TemplateWeek = {
      index: 9,
      phase: "test",
      rounding: "ceil",
      days: [
        { role: "upper", priority: 1, heavyGrip: false, day: 1, title: "A", blocks: [] },
        { role: "upper", priority: 2, heavyGrip: false, day: 2, title: "B", blocks: [] },
        {
          role: "upper",
          priority: 3,
          heavyGrip: false,
          day: 3,
          title: "C",
          blocks: [{ kind: "piramida_puna", peak: { fixed: 5 }, items: [{ exercise: "sklek" }], rest: { kind: "minimalna" } }],
        },
        { role: "noge", priority: 1, heavyGrip: false, day: 4, title: "N", blocks: [] },
      ],
    }
    const m = mapWeek(tw, DEFAULT_SCHEDULE, 1, { elbowSlot3EmomOnly: true })
    const sat = dayOf(m.days, "sub")
    expect(sat).toMatchObject({ templateDay: null, restReason: "lakat_slot3", slot: 3 })
    expect(m.omitted.map((o) => o.templateDay)).toEqual([3])
    expect(sat.notes).toMatch(/Izostavljeno zbog rasporeda: C/)
  })

  it("bez opcije ili sa 2 upper slota nema efekta", () => {
    const m = mapWeek(week(LETNJI_WEEKS, 3), TWO_UPPER_ONE_LEG, 1, { elbowSlot3EmomOnly: true })
    expect(m.days.every((d) => d.minEmomIntervalSec === null)).toBe(true)
  })

  it("emomOnlyDay čuva EMOM, ABS/HIIT i tekst; enforceMinEmom diže interval posle faktora", () => {
    const d = emomOnlyDay(tday(dayOf(mapWeek(week(LETNJI_WEEKS, 2), DEFAULT_SCHEDULE, 1).days, "sub")))
    const b = expandBlock(d.blocks[0], MAXES)
    expect(b.emomIntervalSec).toBe(30)
    const raised = enforceMinEmom(b, 60)
    expect(raised).toMatchObject({ emomIntervalSec: 60, label: "EMOM 60s × 12", meta: { emomIntervalRaisedFrom: 30 } })
    expect(enforceMinEmom(raised, 60)).toBe(raised)
    const custom = enforceMinEmom({ ...b, label: "Moj EMOM" }, 60)
    expect(custom.label).toBe("Moj EMOM")
    const notEmom = expandBlock({ kind: "ravne", sets: 2, item: { exercise: "zgib", pct: 0.5 }, rest: { kind: "auto" } }, MAXES)
    expect(enforceMinEmom(notEmom, 60)).toBe(notEmom)
  })
})

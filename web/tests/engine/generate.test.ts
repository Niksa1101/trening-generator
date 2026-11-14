// Generisanje ciklusa (TECH §4.4–4.5, §9.1; PRD F3, F7.10, F8, F9).
import { describe, expect, it } from "vitest"

import {
  addDays,
  basicElbowPolicy,
  buildCalendar,
  canonicalJson,
  cycleCalendar,
  type CycleInput,
  diffDays,
  EngineError,
  ENGINE_VERSION,
  type ElbowPolicy,
  type ElbowPolicyFactory,
  type GeneratedBlock,
  type GeneratedDay,
  type GeneratedPlan,
  generateCycle,
  generateTestWeek,
  getExercise,
  getTemplate,
  type Goal,
  type MaxTable,
  NO_ELBOW_POLICY,
  peakBySumPct,
  phasesAt,
  recomputeFrom,
  reps,
  resolveMaxes,
  sha256Hex,
  TEMPLATE_BY_GOAL,
  TRAINING_WEEKS,
  weekdayOf,
} from "@/lib/engine"

import {
  cycleInput,
  DEFAULT_SCHEDULE,
  EXTRA_MAXES,
  FOUR_UPPER,
  testsFrom,
  TWO_UPPER_ONE_LEG,
} from "./fixtures/cycle"

const GOALS: Goal[] = ["izgled", "izdrzljivost", "max"]
const START = "2026-11-16" // ponedeljak

const kinds = (plan: GeneratedPlan) => plan.weeks.map((w) => w.weekKind)
const blocksOf = (plan: GeneratedPlan) => plan.days.flatMap((d) => d.blocks)
/** Vežbe u planu (bez retesta, koji uvek testira i AZ). */
const exercisesOf = (days: GeneratedDay[]) =>
  days.filter((d) => d.weekKind !== "retest").flatMap((d) => d.blocks.flatMap((b) => [...b.items.map((i) => i.exerciseCode), ...(b.meta.exerciseCode ? [b.meta.exerciseCode] : [])]))

// ---------------------------------------------------------------------------
// Kalendar
// ---------------------------------------------------------------------------

describe("kalendar ciklusa (PRD §3.1, F7.10)", () => {
  it.each(GOALS)("%s: test → trening → deload 2 → retest", (goal) => {
    const template = TEMPLATE_BY_GOAL[goal]
    const n = TRAINING_WEEKS[template]
    const cal = cycleCalendar({ goal, startDate: START, elbowMode: false })
    expect(cal.map((w) => w.weekKind)).toEqual([
      "test",
      ...Array<string>(n).fill("trening"),
      "deload",
      "deload",
      "retest",
    ])
    expect(cal.filter((w) => w.weekKind === "trening").map((w) => w.templateWeek)).toEqual(
      getTemplate(template).map((w) => w.index)
    )
    expect(cal.filter((w) => w.weekKind === "deload").map((w) => w.templateWeek)).toEqual([1, 2])
    expect(cal[0].startDate).toBe(START)
    expect(cal[cal.length - 1].endDate).toBe(addDays(START, 7 * (n + 4) - 1))

    const plan = generateCycle(cycleInput({ goal }))
    expect(plan.trainingWeeks).toBe(n)
    expect(plan.days).toHaveLength(7 * (n + 3))
    expect(plan.days[0].date).toBe(addDays(START, 7))
    expect(plan.days[plan.days.length - 1].date).toBe(plan.endDate)
    expect(plan.endDate).toBe(cal[cal.length - 1].endDate)
    expect(kinds(plan)).toEqual(cal.slice(1).map((w) => w.weekKind))
    // Dani su uzastopni, bez rupa i duplikata.
    plan.days.forEach((d, i) => expect(diffDays(plan.days[0].date, d.date)).toBe(i))
    plan.days.forEach((d) => expect(d.weekIndex).toBe(Math.floor(diffDays(START, d.date) / 7)))
  })

  it("dužine: Letnji 6, Beast 7, Zimski 6 trening nedelja", () => {
    expect(GOALS.map((g) => generateCycle(cycleInput({ goal: g })).trainingWeeks)).toEqual([6, 7, 6])
  })

  it("lakat: lakat deload posle svake 3 trening nedelje (sledeća nedelja šablona), kraj se pomera", () => {
    const letnji = cycleCalendar({ goal: "izgled", startDate: START, elbowMode: true })
    expect(letnji.map((w) => `${w.weekKind}:${w.templateWeek ?? "-"}`)).toEqual([
      "test:-",
      "trening:2",
      "trening:3",
      "trening:4",
      "lakat_deload:5",
      "trening:5",
      "trening:6",
      "trening:7",
      "deload:1",
      "deload:2",
      "retest:-",
    ])
    const beast = cycleCalendar({ goal: "izdrzljivost", startDate: START, elbowMode: true })
    expect(beast.filter((w) => w.weekKind === "lakat_deload").map((w) => [w.weekIndex, w.templateWeek])).toEqual([
      [4, 5],
      [8, 8],
    ])
    const normal = cycleCalendar({ goal: "izdrzljivost", startDate: START, elbowMode: false })
    expect(diffDays(normal[normal.length - 1].endDate, beast[beast.length - 1].endDate)).toBe(14)
  })

  it("buildCalendar odbija neispravan datum", () => {
    expect(() => buildCalendar({ startDate: "2026-02-30", weeks: [], deload: [], elbowMode: false })).toThrow(EngineError)
  })
})

// ---------------------------------------------------------------------------
// Test nedelja i retest
// ---------------------------------------------------------------------------

describe("generateTestWeek i retest", () => {
  it("normalna test nedelja: 6 dana testova + odmor, od datuma početka", () => {
    const tw = generateTestWeek({ goal: "izgled", elbowMode: false, startDate: "2026-11-18", schedule: DEFAULT_SCHEDULE })
    expect(tw.days).toHaveLength(7)
    expect(tw.days.map((d) => d.date)).toEqual(Array.from({ length: 7 }, (_, i) => addDays("2026-11-18", i)))
    expect(tw.days.map((d) => d.dayType)).toEqual(["test", "test", "test", "test", "test", "test", "odmor"])
    expect(tw.days.every((d) => d.weekKind === "test" && d.weekIndex === 0 && d.elbowPhase === null)).toBe(true)
    expect(tw.endDate).toBe("2026-11-24")
    expect(tw.days[0].blocks.map((b) => b.meta.testCode)).toEqual(["AZ", "P", "A"])
    expect(tw.days[0].blocks[0].meta.previous).toBeNull()
    expect(blocksOf({ days: tw.days } as GeneratedPlan).some((b) => b.meta.testCode === "BUR")).toBe(false)
    const beast = generateTestWeek({ goal: "izdrzljivost", elbowMode: false, startDate: START, schedule: DEFAULT_SCHEDULE })
    expect(beast.days[2].blocks.map((b) => b.meta.testCode)).toEqual(["Zs", "B", "BUR"])
    expect(tw.inputsHash).not.toBe(beast.inputsHash)
  })

  it("lakat test nedelja: testovi samo na upper danima rasporeda, vezani za dan u nedelji, faze L0/P0", () => {
    const start = "2026-11-19" // četvrtak
    const tw = generateTestWeek({ goal: "max", elbowMode: true, startDate: start, schedule: DEFAULT_SCHEDULE })
    for (const d of tw.days) {
      expect(d.dayType).toBe(DEFAULT_SCHEDULE[weekdayOf(d.date)] === "upper" ? "test" : "odmor")
      expect([d.elbowPhase, d.dipsPhase]).toEqual(["L0", "P0"])
    }
    const mon = tw.days.find((d) => weekdayOf(d.date) === "pon")
    expect(mon?.blocks.map((b) => b.meta.testCode)).toEqual(["Z", "S"])
    const custom = generateTestWeek({ goal: "max", elbowMode: true, startDate: start, schedule: DEFAULT_SCHEDULE, startPhases: { elbow: "L2", dips: "P1" } })
    expect(custom.days[0].elbowPhase).toBe("L2")
    expect(() => generateTestWeek({ goal: "max", elbowMode: true, startDate: start, schedule: FOUR_UPPER })).toThrow(/zaredom/)
  })

  it("retest: burpi samo kad je sledeći cilj izdržljivost (podrazumevano isti cilj)", () => {
    const hasBur = (input: CycleInput) =>
      generateCycle(input)
        .days.filter((d) => d.weekKind === "retest")
        .some((d) => d.blocks.some((b) => b.meta.testCode === "BUR"))
    expect(hasBur(cycleInput({ goal: "izdrzljivost" }))).toBe(true)
    expect(hasBur(cycleInput({ goal: "izdrzljivost", nextGoal: "max" }))).toBe(false)
    expect(hasBur(cycleInput({ goal: "izgled" }))).toBe(false)
    expect(hasBur(cycleInput({ goal: "izgled", nextGoal: "izdrzljivost" }))).toBe(true)
  })

  it("retest prikazuje prethodne maxeve ciklusa", () => {
    const plan = generateCycle(cycleInput({ goal: "izgled" }))
    const retest = plan.days.filter((d) => d.weekKind === "retest")
    expect(retest).toHaveLength(7)
    const z = retest.flatMap((d) => d.blocks).find((b) => b.meta.testCode === "Z")
    expect(z?.meta.previous).toBe(45)
    expect(retest.every((d) => d.templateWeek === null && d.templateDay !== null)).toBe(true)
  })
})

// ---------------------------------------------------------------------------
// PK iz F3: baza, procenat, rezultat i ⌈p × MAX⌉
// ---------------------------------------------------------------------------

const twoDecimals = (p: number) => Math.abs(p * 100 - Math.round(p * 100)) < 1e-9

function checkItemPK(block: GeneratedBlock, maxes: MaxTable): void {
  for (const it of block.items) {
    const doses = [it.reps, it.repsScheme, it.durationSec].filter((x) => x !== null)
    expect(doses, `${block.label} ${it.exerciseCode}`).toHaveLength(1)
    if (it.baseCode === null) {
      expect(it.baseValue).toBeNull()
      expect(it.pct).toBeNull()
      continue
    }
    const where = `${block.kind} ${block.label} ${it.exerciseCode}`
    expect(it.baseValue, where).toBe(maxes[it.baseCode]?.value)
    if (it.pct === null && block.meta.peak?.source === "volumeX") {
      // Vrh po volumenu (Sistem 4D): baza i cilj (x × MAX) bez procenta po seriji.
      expect(block.meta.peak.target ?? 0, where).toBeGreaterThan(0)
      expect(it.repsScheme, where).not.toBeNull()
      continue
    }
    expect(it.pct, where).not.toBeNull()
    expect(it.plannedPct, where).not.toBeNull()
    const pct = it.pct ?? NaN
    const bv = it.baseValue ?? NaN
    expect(twoDecimals(pct), `${where} pct ${pct}`).toBe(true)
    expect(twoDecimals(it.plannedPct ?? NaN), where).toBe(true)
    if (it.reps !== null) {
      expect(it.reps, where).toBe(reps(pct, bv))
      continue
    }
    const scheme = it.repsScheme
    if (!scheme) continue
    const formulas = block.meta.setFormulas?.[String(it.position)]
    if (formulas) {
      expect(formulas).toHaveLength(scheme.length)
      formulas.forEach((f, i) => {
        expect(f.baseValue, where).toBe(maxes[f.base]?.value)
        expect(twoDecimals(f.pct), where).toBe(true)
        expect(scheme[i], `${where} serija ${i}`).toBe(reps(f.pct, f.baseValue))
      })
      continue
    }
    if (block.kind === "silazne" || block.kind === "th_bh" || block.kind === "penalty") {
      // Silazno odozdo (Sistem 1.3): dno = ⌈p × MAX⌉, korak = ⌈step × MAX⌉ (D69-engine: TH/BH delovi, penalty).
      const step = block.meta.descending?.stepReps ?? NaN
      const cap = block.meta.descending?.capReps ?? Infinity
      expect(scheme[scheme.length - 1], where).toBe(Math.min(cap, reps(pct, bv)))
      scheme.forEach((v, i) => expect(v, where).toBe(Math.min(cap, reps(pct, bv) + (scheme.length - 1 - i) * step)))
      continue
    }
    const peak = block.meta.peak
    expect(peak, where).toBeDefined()
    if (!peak) continue
    if (peak.source === "pct") {
      const step = peak.step ?? 1
      const raw = reps(pct, bv) + (peak.plus ?? 0) * step
      expect(peak.value, where).toBe(Math.ceil(raw / step) * step)
    } else if (peak.source === "sumPct") {
      expect(peak.target, where).toBe(reps(pct, bv))
      expect(peak.value, where).toBe(peakBySumPct(pct, bv, peak.shape ?? "lestvica", peak.repeatPeak ?? false) + (peak.plus ?? 0))
    } else if (peak.source === "toFailure") {
      expect(pct).toBe(1)
      expect(Math.max(...scheme), where).toBe(bv)
    }
  }
}

function checkPlanPK(plan: GeneratedPlan, maxes: MaxTable): number {
  let n = 0
  for (const d of plan.days) {
    expect(d.blocks.map((b) => b.position)).toEqual(d.blocks.map((_, i) => i))
    for (const b of d.blocks) {
      expect(b.meta.placeholder, `${d.date} ${b.label}`).toBeUndefined()
      checkItemPK(b, maxes)
      b.items.forEach((it, i) => expect(it.position).toBe(i))
      n += b.items.length
    }
  }
  return n
}

describe("PK F3: svaka stavka ima bazu, procenat i rezultat; ⌈p × MAX⌉ se poklapa", () => {
  const sets = (goal: Goal) => [testsFrom(cycleInput({ goal }).tests.reduce((a, t) => ({ ...a, [t.code]: t.value }), {})), ...EXTRA_MAXES.map(testsFrom)]
  for (const goal of GOALS) {
    for (const [si, tests] of sets(goal).entries()) {
      for (const schedule of [DEFAULT_SCHEDULE, FOUR_UPPER, TWO_UPPER_ONE_LEG]) {
        it(`${goal}, maxevi #${si}, ${Object.values(schedule).join("/")}`, () => {
          const input = cycleInput({ goal, tests, schedule })
          const plan = generateCycle(input)
          const resolved = resolveMaxes(tests, { template: TEMPLATE_BY_GOAL[goal] })
          expect(checkPlanPK(plan, resolved.values)).toBeGreaterThan(100)
          if (resolved.bezAZ) expect(exercisesOf(plan.days)).not.toContain("apsolutni_zgib")
        })
      }
    }
  }

  it("Zimski (AZ 3): plan bez apsolutnog zgiba, i u deloadu", () => {
    const plan = generateCycle(cycleInput({ goal: "max" }))
    expect(exercisesOf(plan.days)).not.toContain("apsolutni_zgib")
    expect(exercisesOf(generateCycle(cycleInput({ goal: "izgled" })).days)).toContain("apsolutni_zgib")
  })
})

// ---------------------------------------------------------------------------
// Raspored, fiksne stavke, ABS/HIIT u planu
// ---------------------------------------------------------------------------

describe("plan: raspored, rehab/prehab i ABS/HIIT", () => {
  const plan = generateCycle(cycleInput({ goal: "izgled" }))
  const training = plan.days.filter((d) => d.weekKind === "trening")

  it("dani prate raspored; izostavljeni dan se beleži u nedelji i ne pojavljuje drugde", () => {
    for (const d of plan.days.filter((x) => x.weekKind !== "retest")) {
      if (d.dayType !== "odmor") expect(d.dayType).toBe(DEFAULT_SCHEDULE[weekdayOf(d.date)])
    }
    for (const w of plan.weeks.filter((x) => x.weekKind === "trening")) {
      expect(w.omitted).toHaveLength(1)
      const days = plan.days.filter((d) => d.weekIndex === w.weekIndex)
      expect(days.map((d) => d.templateDay)).not.toContain(w.omitted[0].templateDay)
      expect(days.find((d) => weekdayOf(d.date) === "sub")?.notes).toMatch(/Izostavljeno zbog rasporeda/)
    }
    expect(plan.weeks[0].omitted[0].templateDay).toBe(4) // ned. 1 (neparna): D6 na suboti
    expect(plan.weeks[1].omitted[0].templateDay).toBe(6)
  })

  it("rehab uveče posle upper slota 1 i 2, prehab uz dane nogu", () => {
    for (const d of training) {
      const fixed = d.blocks.filter((b) => b.meta.fixed).map((b) => [b.meta.fixed, b.text])
      const wd = weekdayOf(d.date)
      if (wd === "pon" || wd === "cet") expect(fixed).toEqual([["rehab", "Rehab podlaktice"]])
      else if (d.dayType === "noge") expect(fixed).toEqual([["prehab", "Prehab ramena"]])
      else expect(fixed).toEqual([])
    }
    const last = training[0].blocks[training[0].blocks.length - 1]
    expect(last).toMatchObject({ kind: "tekst", items: [], meta: { exerciseCode: "rehab_podlaktice", when: "uvece" } })
  })

  it("podešavanja: isključeno i prilagođen tekst", () => {
    const off = generateCycle(cycleInput({ goal: "izgled", settings: { rehabEnabled: false, rehabText: "x", prehabEnabled: true, prehabText: "Ramena: gume 10 min" } }))
    const fixed = blocksOf(off).filter((b) => b.meta.fixed)
    expect(fixed.every((b) => b.meta.fixed === "prehab" && b.text === "Ramena: gume 10 min")).toBe(true)
    expect(fixed.length).toBeGreaterThan(0)
  })

  it("ABS/HIIT nivo raste na svake 2 nedelje (Letnji ABS 1,1,2,2,3,3), deload lagano/pola", () => {
    const absLevels = plan.weeks
      .filter((w) => w.weekKind === "trening")
      .map((w) => plan.days.filter((d) => d.weekIndex === w.weekIndex).flatMap((d) => d.blocks).find((b) => b.kind === "abs")?.meta.level)
    expect(absLevels).toEqual([1, 1, 2, 2, 3, 3])
    const deload = plan.days.filter((d) => d.weekKind === "deload").flatMap((d) => d.blocks)
    expect(deload.filter((b) => b.kind === "abs").map((b) => b.label)).toEqual(["ABS 1"])
    expect(deload.filter((b) => b.kind === "hiit").map((b) => b.label)).toEqual(["HIIT 1 (pola)"])
    const next = generateCycle(cycleInput({ goal: "izgled", cycleOrdinal: 2 }))
    expect(blocksOf(next).find((b) => b.kind === "abs")?.meta.level).toBe(2)
  })

  it("Beast: ABS posle upper slota 1 i 2 i kad slot 2 rotira (2 upper slota), nikad na slotu 3+", () => {
    const two = generateCycle(cycleInput({ goal: "izdrzljivost", schedule: TWO_UPPER_ONE_LEG }))
    for (const d of two.days.filter((x) => x.weekKind === "trening" && x.dayType === "upper")) {
      expect(d.blocks.filter((b) => b.kind === "abs"), `${d.date} ${d.title}`).toHaveLength(1)
    }
    const four = generateCycle(cycleInput({ goal: "izdrzljivost", schedule: FOUR_UPPER }))
    for (const d of four.days.filter((x) => x.weekKind === "trening" && x.dayType === "upper")) {
      const wd = weekdayOf(d.date)
      // FOUR_UPPER: slot 1 = pet (posle odmora u čet), slot 2 = ned, slot 3 = pon, slot 4 = sre.
      expect(d.blocks.filter((b) => b.kind === "abs")).toHaveLength(wd === "pet" || wd === "ned" ? 1 : 0)
    }
  })

  it("Beast ned. 2–3: D12 na suboti bez AZ MAX (2 × 70%), pred-teški plafon", () => {
    const beast = generateCycle(cycleInput({ goal: "izdrzljivost" }))
    const sat = beast.days.filter((d) => d.weekKind === "trening" && d.templateWeek !== null && d.templateWeek <= 3 && weekdayOf(d.date) === "sub")
    expect(sat).toHaveLength(2)
    for (const d of sat) {
      expect(d.templateDay).toBe(5)
      expect(d.blocks[0]).toMatchObject({ kind: "ravne", sets: 2 })
      expect(d.blocks[0].items[0]).toMatchObject({ exerciseCode: "apsolutni_zgib", pct: 0.7, reps: 5 }) // AZ 7
      expect(d.notes).toMatch(/Pred-teški slot/)
    }
  })
})

// ---------------------------------------------------------------------------
// Lakat ulazna tačka
// ---------------------------------------------------------------------------

describe("lakat režim: kalendar, faze i ElbowPolicy", () => {
  const elbowInput = (over: Partial<CycleInput> = {}) => cycleInput({ goal: "izgled", elbowMode: true, ...over })

  const basic = { elbowPolicyFactory: basicElbowPolicy }

  it("dani nose faze; lakat deload nedelja je označena i nosi nedelju šablona (basicElbowPolicy)", () => {
    const plan = generateCycle(elbowInput({ startPhases: { elbow: "L2", dips: "P1" } }), basic)
    expect(plan.days.every((d) => d.elbowPhase !== null && d.dipsPhase === "P1")).toBe(true)
    const ld = plan.days.filter((d) => d.weekKind === "lakat_deload")
    expect(ld).toHaveLength(7)
    expect(ld.every((d) => d.templateWeek === 5 && d.elbowPhase === "L1")).toBe(true)
    const after = plan.days.filter((d) => d.weekIndex === ld[0].weekIndex + 1)
    expect(after.every((d) => d.weekKind === "trening" && d.templateWeek === 5 && d.elbowPhase === "L2")).toBe(true)
    // Lakat deload nedelja i ista nedelja šablona posle nje imaju isti ABS nivo (nedelja šablona se ne pomera).
    const lvl = (days: GeneratedDay[]) => days.flatMap((d) => d.blocks).find((b) => b.kind === "abs")?.meta.level
    expect(lvl(ld)).toBe(lvl(after))
    expect(plan.trainingWeeks).toBe(6)
    expect(plan.days).toHaveLength(7 * 10)
  })

  it("basicElbowPolicy: L0/P0 bez projekcije, lakat deload nikad teži od trenutne faze", () => {
    const plan = generateCycle(elbowInput(), basic)
    expect(new Set(plan.days.map((d) => `${d.elbowPhase}/${d.dipsPhase}`))).toEqual(new Set(["L0/P0"]))
  })

  it("lakat: AZ se ne koristi, raspored sa dva upper dana zaredom se odbija (F)", () => {
    const plan = generateCycle(elbowInput())
    expect(exercisesOf(plan.days)).not.toContain("apsolutni_zgib")
    expect(() => generateCycle(elbowInput({ schedule: FOUR_UPPER }))).toThrow(/zaredom/)
  })

  it("politika: modifikatori, transformacija dana, opcije rasporeda i min EMOM se primenjuju", () => {
    const seen: string[] = []
    const factory: ElbowPolicyFactory = (input, history) => {
      const base = basicElbowPolicy(input, history)
      const policy: ElbowPolicy = {
        ...base,
        scheduleOptions: () => ({ elbowSlot3EmomOnly: true }),
        transformDay: (day, ctx) => {
          seen.push(`${ctx.date}:${ctx.slot}:${ctx.role}`)
          return { ...day, title: `${day.title} [L]` }
        },
        modifiers: () => ({ capPct: (q) => (q.pattern === "vuca" ? Math.min(q.pct, 0.6) : q.pct) }),
        minEmomIntervalSec: () => 60,
      }
      return policy
    }
    const plan = generateCycle(elbowInput(), { elbowPolicyFactory: factory })
    const training = plan.days.filter((d) => d.weekKind === "trening" || d.weekKind === "lakat_deload" || d.weekKind === "deload")
    expect(seen).toHaveLength(training.filter((d) => d.dayType !== "odmor").length)
    for (const d of training.filter((x) => x.dayType !== "odmor")) expect(d.title).toMatch(/\[L\]$/)
    for (const b of training.flatMap((d) => d.blocks)) {
      if (b.kind === "emom") expect(b.emomIntervalSec).toBeGreaterThanOrEqual(60)
      for (const it of b.items) {
        if (it.pct !== null && getExercise(it.exerciseCode).pattern === "vuca") expect(it.pct).toBeLessThanOrEqual(0.6)
      }
    }
    // Slot 3 (subota) u trening nedeljama: samo EMOM (+ ABS) i uvek D6.
    for (const d of plan.days.filter((x) => x.weekKind === "trening" && weekdayOf(x.date) === "sub")) {
      expect(d.templateDay).toBe(6)
      expect(d.blocks.every((b) => b.kind === "emom" || b.kind === "abs")).toBe(true)
    }
  })

  it("NO_ELBOW_POLICY je identitet; basicElbowPolicy van lakat režima je NO_ELBOW_POLICY", () => {
    expect(basicElbowPolicy({ elbowMode: false }, [])).toBe(NO_ELBOW_POLICY)
    const day = getTemplate("letnji")[0].days[0]
    expect(NO_ELBOW_POLICY.transformDay(day, {} as never)).toBe(day)
    expect(NO_ELBOW_POLICY.modifiers({} as never)).toEqual({})
    expect(NO_ELBOW_POLICY.scheduleOptions({} as never, null)).toEqual({})
    expect(NO_ELBOW_POLICY.minEmomIntervalSec({} as never)).toBeNull()
    expect(NO_ELBOW_POLICY.phasesFor({} as never, START)).toBeNull()
    const basic = basicElbowPolicy({ elbowMode: true }, [])
    expect(basic.scheduleOptions({} as never, null)).toEqual({})
    expect(basic.modifiers({} as never)).toEqual({})
    expect(basic.minEmomIntervalSec({} as never)).toBeNull()
    expect(basic.transformDay(day, {} as never)).toBe(day)
  })

  it("phasesAt: poslednja potvrđena promena svake vrste do datuma", () => {
    const start = { elbow: "L0", dips: "P0" } as const
    const h = [
      { kind: "L", phase: "L1", effectiveFrom: "2026-12-01" },
      { kind: "P", phase: "P1", effectiveFrom: "2026-12-10" },
      { kind: "L", phase: "L2", effectiveFrom: "2026-12-15" },
      { kind: "L", phase: "L1", effectiveFrom: "2026-12-15" },
    ] as const
    expect(phasesAt(start, h, "2026-11-30")).toEqual(start)
    expect(phasesAt(start, h, "2026-12-01")).toEqual({ elbow: "L1", dips: "P0" })
    expect(phasesAt(start, h, "2026-12-12")).toEqual({ elbow: "L1", dips: "P1" })
    expect(phasesAt(start, h, "2027-01-01")).toEqual({ elbow: "L1", dips: "P1" })
  })
})

// ---------------------------------------------------------------------------
// Determinizam, preračun, greške, performanse
// ---------------------------------------------------------------------------

describe("determinizam (F3.8, TECH §9.1)", () => {
  it.each(GOALS)("%s: isti ulaz → isti hash i identičan izlaz", (goal) => {
    const a = generateCycle(cycleInput({ goal }))
    const b = generateCycle(cycleInput({ goal }))
    expect(b).toEqual(a)
    expect(canonicalJson(b)).toBe(canonicalJson(a))
    expect(a.engineVersion).toBe(ENGINE_VERSION)
    expect(a.inputsHash).toMatch(/^[0-9a-f]{64}$/)
  })

  it("hash zavisi od ulaza (raspored, maxevi, cilj sledećeg ciklusa) ali ne od redosleda ključeva", () => {
    const base = cycleInput({ goal: "izgled" })
    const h = generateCycle(base).inputsHash
    expect(generateCycle({ ...base, schedule: TWO_UPPER_ONE_LEG }).inputsHash).not.toBe(h)
    expect(generateCycle({ ...base, nextGoal: "max" }).inputsHash).not.toBe(h)
    expect(generateCycle({ ...base, tests: base.tests.map((t) => (t.code === "Z" ? { ...t, value: 46 } : t)) }).inputsHash).not.toBe(h)
    const reordered = Object.fromEntries(Object.entries(base).reverse()) as unknown as CycleInput
    expect(generateCycle(reordered).inputsHash).toBe(h)
    expect(generateCycle({ ...base, template: "letnji" }).inputsHash).toBe(h)
  })

  it("snapshot", () => {
    const snap = Object.fromEntries(
      GOALS.map((goal) => {
        const p = generateCycle(cycleInput({ goal }))
        return [goal, { inputsHash: p.inputsHash, output: sha256Hex(canonicalJson(p)), days: p.days.length, endDate: p.endDate }]
      })
    )
    expect(snap).toMatchSnapshot()
  })
})

describe("recomputeFrom (TECH §4.5)", () => {
  it.each(GOALS)("%s: bez promene faza vraća iste dane kao generateCycle za >= fromDate", (goal) => {
    const input = cycleInput({ goal })
    const full = generateCycle(input)
    for (const k of [0, 17, 40]) {
      const from = full.days[k].date
      const r = recomputeFrom(input, from, [])
      expect(r.days).toEqual(full.days.filter((d) => d.date >= from))
      expect(r.endDate).toBe(full.endDate)
      expect(r.weeks).toEqual(full.weeks.filter((w) => w.endDate >= from))
      expect(r.inputsHash).not.toBe(full.inputsHash)
      expect(recomputeFrom(input, from, []).inputsHash).toBe(r.inputsHash)
    }
  })

  it("lakat (basicElbowPolicy): potvrđena faza važi od datuma, nedelja šablona se nastavlja", () => {
    const input = cycleInput({ goal: "izgled", elbowMode: true })
    const opts = { elbowPolicyFactory: basicElbowPolicy }
    const full = generateCycle(input, opts)
    const from = full.days[24].date
    const r = recomputeFrom(input, from, [{ kind: "L", phase: "L1", effectiveFrom: addDays(from, 3) }], opts)
    expect(r.days[0].date).toBe(from)
    r.days.forEach((d, i) => {
      const orig = full.days[24 + i]
      expect([d.date, d.weekIndex, d.weekKind, d.templateWeek, d.templateDay]).toEqual([orig.date, orig.weekIndex, orig.weekKind, orig.templateWeek, orig.templateDay])
      expect(d.elbowPhase).toBe(d.date < addDays(from, 3) ? "L0" : "L1")
    })
  })

  it("odbija neispravan datum", () => {
    const input = cycleInput({ goal: "izgled" })
    expect(() => recomputeFrom(input, "2026-13-01", [])).toThrow(EngineError)
    expect(() => recomputeFrom(input, START, [{ kind: "P", phase: "P1", effectiveFrom: "bad" }])).toThrow(EngineError)
  })
})

describe("greške ulaza", () => {
  it("nedostaje obavezan max", () => {
    expect(() => generateCycle(cycleInput({ goal: "izgled", tests: testsFrom({ Z: 20, A: 30, S: 40 }) }))).toThrow(/Nedostaju maxevi: P, B/)
  })

  it("cycleOrdinal i datum", () => {
    expect(() => generateCycle(cycleInput({ goal: "izgled", cycleOrdinal: 0 }))).toThrow(EngineError)
    expect(() => generateCycle(cycleInput({ goal: "izgled", startDate: "16.11.2026" }))).toThrow(/YYYY-MM-DD/)
  })

  it("lakat: netestirana vuča se izvodi iz starih maxeva (Sistem 13.3)", () => {
    const tests = testsFrom({ P: 30, S: 40, B: 20 })
    const plan = generateCycle(cycleInput({ goal: "izgled", elbowMode: true, tests, previousMaxes: { Z: 20, A: 30, N: 16 } }))
    const z = plan.days.flatMap((d) => d.blocks).flatMap((b) => b.items).find((i) => i.baseCode === "Z")
    expect(z?.baseValue).toBe(16)
  })
})

describe("performanse", () => {
  it.each(GOALS)("%s: ciklus < 200 ms", (goal) => {
    const input = cycleInput({ goal, elbowMode: goal !== "max" })
    generateCycle(input)
    const t0 = performance.now()
    generateCycle(input)
    expect(performance.now() - t0).toBeLessThan(200)
  })
})

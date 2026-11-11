// Generisanje ciklusa (TECH §4.4, Sistem 14; PRD F3):
//  1. resolveMaxes(testovi)
//  2. šablon po cilju (bez AZ kad je AZ < 5, prazan ili lakat režim)
//  3. kalendar: test 7d → trening nedelje (+ lakat deload posle svake 3) → deload 1 → deload 2 → retest 7d
//  4. mapWeek (raspored, naizmenični slot, izostavljeni dani, najteži hvat / pred-teški slot)
//  5–11. expandBlock (I plafon slota i lakta, V, pauze, zamene, ceil) kroz `ElbowPolicy`
//  12. fiksne stavke (rehab/prehab) i ABS/HIIT
//  13. GeneratedPlan { days, engineVersion, inputsHash, endDate, trainingWeeks, weeks }

import { expandAbsHiit } from "./abs-hiit"
import { type ResolvedMaxes, resolveMaxes, type TestInput } from "./bases"
import { expandBlock, expandBlocks } from "./blocks"
import { addDays, toDayNumber, weekdayOf } from "./calendar"
import { defaultElbowPolicyFactory } from "./elbow/policy"
import {
  type DayExpander,
  type ElbowDayContext,
  type ElbowPhases,
  type ElbowPolicy,
  type ElbowPolicyFactory,
  type ElbowWeekContext,
  DEFAULT_START_PHASES,
  type PhaseHistoryEntry,
  type ToleratedVolume,
} from "./elbow-policy"
import { EngineError } from "./errors"
import { inputsHash } from "./hash"
import {
  composeModifiers,
  enforceMinEmom,
  type MappedDay,
  mapWeek,
  slotModifiers,
  validateSchedule,
} from "./schedule"
import { getDeload, getTemplate, getTestWeek, TEMPLATE_BY_GOAL, TRAINING_WEEKS } from "./templates"
import { absPlaceholder, isPlaceholder } from "./templates/common"
import { withoutAZ } from "./templates/helpers"
import {
  type BlockSpec,
  type GeneratedBlock,
  type GeneratedDay,
  type GeneratedPlan,
  type GeneratedWeek,
  type Goal,
  type MaxTable,
  type Schedule,
  type TemplateDay,
  type TemplateId,
  type TemplateWeek,
  type TestCode,
  type WeekKind,
} from "./types"
import { ENGINE_VERSION } from "./version"

// ---------------------------------------------------------------------------
// Ulaz
// ---------------------------------------------------------------------------

/** PRD F3.5, F9, F11 (DB `user_settings`). */
export interface FixedItemSettings {
  rehabEnabled: boolean
  rehabText: string
  prehabEnabled: boolean
  prehabText: string
}

export const DEFAULT_FIXED_ITEMS: Readonly<FixedItemSettings> = Object.freeze({
  rehabEnabled: true,
  rehabText: "Rehab podlaktice",
  prehabEnabled: true,
  prehabText: "Prehab ramena",
})

/** Ulaz generatora: čist podatak (kopira se u `cycle.inputs`, hešira se za `inputsHash`). */
export interface CycleInput {
  goal: Goal
  /** Podrazumevano `TEMPLATE_BY_GOAL[goal]`. */
  template?: TemplateId
  elbowMode: boolean
  /** Prvi dan test nedelje (`YYYY-MM-DD`). */
  startDate: string
  schedule: Schedule
  /** Rezultati test nedelje (korak 1: `resolveMaxes`). */
  tests: TestInput[]
  /** Lakat: stari efektivni maxevi (⌈0.8 × stari⌉ za netestiranu vuču, Sistem 13.3). */
  previousMaxes?: Partial<Record<TestCode, number>>
  settings?: FixedItemSettings
  tolerated?: ToleratedVolume[]
  /** Lakat: početne faze (F7.2; podrazumevano L0/P0). */
  startPhases?: ElbowPhases
  /** Sledeći cilj (retest: burpi samo za izdržljivost); podrazumevano isti cilj (F3.3). */
  nextGoal?: Goal
  /** Redni broj ciklusa korisnika (1 = prvi; ABS/HIIT nivo F8.3). */
  cycleOrdinal: number
}

export interface GenerateOptions {
  /** Lakat politika (podrazumevano `defaultElbowPolicyFactory`). Nije deo ulaza za heš. */
  elbowPolicyFactory?: ElbowPolicyFactory
}

/** Ulaz za dane test nedelje (upisuju se pri kreiranju ciklusa, DB §5.3). */
export interface TestWeekInput {
  goal: Goal
  elbowMode: boolean
  startDate: string
  schedule: Schedule
  startPhases?: ElbowPhases
}

export interface TestWeekPlan {
  engineVersion: string
  inputsHash: string
  days: GeneratedDay[]
  endDate: string
}

// ---------------------------------------------------------------------------
// Kalendar
// ---------------------------------------------------------------------------

/** PRD F7.10: lakat deload posle svake 3 trening nedelje. */
export const ELBOW_DELOAD_EVERY = 3

export interface CalendarWeek {
  weekIndex: number
  weekKind: WeekKind
  /** Nedelja šablona (trening, lakat deload) ili deload 1/2. */
  templateWeek: TemplateWeek | null
  /** Redni broj nedelje šablona (0…) za trening i lakat deload. */
  trainingOrdinal: number | null
  startDate: string
}

/**
 * Kalendar ciklusa (PRD §3.1, F7.10): test → trening (u lakat režimu posle svake 3 trening nedelje
 * ubacuje se lakat deload sa sledećom nedeljom šablona, pa ista nedelja normalno) → deload 1, 2 → retest.
 */
export function buildCalendar(opts: {
  startDate: string
  weeks: readonly TemplateWeek[]
  deload: readonly TemplateWeek[]
  elbowMode: boolean
}): CalendarWeek[] {
  toDayNumber(opts.startDate)
  const out: CalendarWeek[] = []
  const push = (w: Omit<CalendarWeek, "weekIndex" | "startDate">) =>
    out.push({ ...w, weekIndex: out.length, startDate: addDays(opts.startDate, 7 * out.length) })
  push({ weekKind: "test", templateWeek: null, trainingOrdinal: null })
  opts.weeks.forEach((tw, i) => {
    if (opts.elbowMode && i > 0 && i % ELBOW_DELOAD_EVERY === 0) {
      push({ weekKind: "lakat_deload", templateWeek: tw, trainingOrdinal: i })
    }
    push({ weekKind: "trening", templateWeek: tw, trainingOrdinal: i })
  })
  for (const dw of opts.deload) push({ weekKind: "deload", templateWeek: dw, trainingOrdinal: null })
  push({ weekKind: "retest", templateWeek: null, trainingOrdinal: null })
  return out
}

// ---------------------------------------------------------------------------
// Pomoćne
// ---------------------------------------------------------------------------

function resolveTemplate(input: { goal: Goal; template?: TemplateId }): TemplateId {
  return input.template ?? TEMPLATE_BY_GOAL[input.goal]
}

function assertCycleOrdinal(n: number): void {
  if (!Number.isInteger(n) || n < 1) {
    throw new EngineError("invalid_input", `cycleOrdinal mora biti ceo broj ≥ 1, dobijeno ${n}`)
  }
}

/** Korak 1: efektivni maxevi; nedostajuće obavezne baze su greška ulaza. */
function cycleMaxes(input: CycleInput, template: TemplateId): ResolvedMaxes {
  const resolved = resolveMaxes(input.tests, {
    template,
    elbowMode: input.elbowMode,
    ...(input.previousMaxes ? { previous: input.previousMaxes } : {}),
  })
  if (resolved.missing.length) {
    throw new EngineError("missing_max", `Nedostaju maxevi: ${resolved.missing.join(", ")}`)
  }
  return resolved
}

/** Beast (PRD F8.2): ABS posle upper slota 1 i 2, bez obzira koji je dan mapiran. */
function beastAbsBySlot(day: TemplateDay, slot: number, tw: TemplateWeek): TemplateDay {
  const isAbs = (b: BlockSpec) => b.kind === "abs" && isPlaceholder(b)
  const has = day.blocks.some(isAbs)
  if (slot <= 2) {
    if (has) return day
    return {
      ...day,
      blocks: [...day.blocks, absPlaceholder(0, { template: "beast", templateWeek: tw.index })],
    }
  }
  return has ? { ...day, blocks: day.blocks.filter((b) => !isAbs(b)) } : day
}

/** PRD F3.5: rehab posle upper slota 1 i 2 (uveče), prehab uz dane nogu. */
function fixedItems(md: MappedDay, settings: FixedItemSettings): BlockSpec[] {
  if (md.role === "upper" && md.slot !== null && md.slot <= 2 && settings.rehabEnabled) {
    return [
      {
        kind: "tekst",
        text: settings.rehabText,
        exercise: "rehab_podlaktice",
        label: "Uveče",
        meta: { fixed: "rehab", when: "uvece" },
      },
    ]
  }
  if (md.role === "noge" && settings.prehabEnabled) {
    return [
      {
        kind: "tekst",
        text: settings.prehabText,
        exercise: "prehab_ramena",
        meta: { fixed: "prehab" },
      },
    ]
  }
  return []
}

interface CoreContext {
  template: TemplateId
  maxes: MaxTable
  schedule: Schedule
  settings: FixedItemSettings
  cycleOrdinal: number
  policy: ElbowPolicy
  elbowMode: boolean
}

function weekContext(core: CoreContext, cw: CalendarWeek): ElbowWeekContext {
  return {
    template: core.template,
    weekIndex: cw.weekIndex,
    weekKind: cw.weekKind,
    templateWeek: cw.templateWeek?.index ?? null,
    trainingOrdinal: cw.trainingOrdinal,
    weekStart: cw.startDate,
  }
}

/** Faze dana: politika; u lakat režimu bez odgovora politike → početne (D32-engine). */
function phasesOf(core: CoreContext, wctx: ElbowWeekContext, date: string): ElbowPhases | null {
  if (!core.elbowMode) return null
  return core.policy.phasesFor(wctx, date) ?? DEFAULT_START_PHASES
}

/** Trening, lakat deload ili deload nedelja → 7 dana (koraci 4–12). */
function trainingWeekDays(core: CoreContext, cw: CalendarWeek): { days: GeneratedDay[]; week: GeneratedWeek } {
  /* v8 ignore next -- kalendar garantuje šablon za ove nedelje */
  if (!cw.templateWeek) throw new EngineError("invalid_spec", "Nedelja bez šablona")
  const tw = cw.templateWeek
  const wctx = weekContext(core, cw)
  const weekPhases = phasesOf(core, wctx, cw.startDate)
  const mapped = mapWeek(tw, core.schedule, cw.weekIndex, {
    weekStart: weekdayOf(cw.startDate),
    ...core.policy.scheduleOptions(wctx, weekPhases),
  })
  const days: GeneratedDay[] = []
  for (let i = 0; i < 7; i++) {
    const date = addDays(cw.startDate, i)
    const weekday = weekdayOf(date)
    const md = mapped.days.find((d) => d.weekday === weekday)
    /* v8 ignore next -- mapWeek vraća svih 7 dana */
    if (!md) throw new EngineError("invalid_schedule", `Nema dana ${weekday}`)
    const phases = phasesOf(core, wctx, date)
    const base: Omit<GeneratedDay, "templateDay" | "dayType" | "title" | "blocks" | "notes"> = {
      date,
      weekIndex: cw.weekIndex,
      weekKind: cw.weekKind,
      templateWeek: tw.index,
      elbowPhase: phases?.elbow ?? null,
      dipsPhase: phases?.dips ?? null,
    }
    if (!md.templateDay || md.role === null || md.slot === null) {
      days.push({ ...base, templateDay: null, dayType: "odmor", title: "Odmor", notes: md.notes, blocks: [] })
      continue
    }
    let tday = md.templateDay
    if (core.template === "beast" && cw.weekKind !== "deload" && md.role === "upper") {
      tday = beastAbsBySlot(tday, md.slot, tw)
    }
    const dctx: ElbowDayContext | null = phases
      ? { ...wctx, date, weekday, role: md.role, slot: md.slot, templateDay: tday.day, phases }
      : null
    if (dctx) tday = core.policy.transformDay(tday, dctx)
    const slotMods = slotModifiers(md.caps)
    const minEmom = Math.max(
      md.minEmomIntervalSec ?? 0,
      (dctx ? core.policy.minEmomIntervalSec(dctx) : null) ?? 0
    )
    const specs = [...tday.blocks, ...fixedItems(md, core.settings)]
    // Koraci 5–12 sa modifikatorima po bloku (plafon slota + lakat politika).
    const expand: DayExpander = (modsFor) =>
      specs.map((spec, position) => {
        const ectx = { template: core.template, position, modifiers: composeModifiers(slotMods, modsFor(position, spec)) }
        const block = isPlaceholder(spec)
          ? expandAbsHiit(
              spec,
              core.maxes,
              {
                weekOrdinal: cw.trainingOrdinal ?? 0,
                cycleOrdinal: core.cycleOrdinal,
                elbowPhase: phases?.elbow ?? null,
              },
              ectx
            )
          : expandBlock(spec, core.maxes, ectx)
        return minEmom > 0 ? enforceMinEmom(block, minEmom) : block
      })
    let blocks: GeneratedBlock[]
    if (dctx && core.policy.expandDay) blocks = core.policy.expandDay(dctx, specs, expand)
    else {
      const dayMods = dctx ? core.policy.modifiers(dctx) : {}
      blocks = expand(() => dayMods)
    }
    days.push({
      ...base,
      templateDay: tday.day,
      dayType: md.role,
      title: tday.title,
      notes: md.notes,
      blocks,
    })
  }
  return {
    days,
    week: {
      weekIndex: cw.weekIndex,
      weekKind: cw.weekKind,
      templateWeek: tw.index,
      startDate: cw.startDate,
      endDate: addDays(cw.startDate, 6),
      omitted: mapped.omitted,
    },
  }
}

/** Test ili retest nedelja (Sistem 2.2, 9.5; PRD F2.1, F2.6). */
function testWeekDays(opts: {
  kind: "test" | "retest"
  weekIndex: number
  startDate: string
  goal: Goal
  elbowMode: boolean
  schedule: Schedule
  maxes: MaxTable
  phasesFor: (date: string) => ElbowPhases | null
}): { days: GeneratedDay[]; week: GeneratedWeek } {
  const specs = getTestWeek({
    kind: opts.kind,
    ...(opts.kind === "test" ? { goal: opts.goal } : { nextGoal: opts.goal }),
    elbowMode: opts.elbowMode,
    schedule: opts.schedule,
  })
  const days: GeneratedDay[] = []
  for (let i = 0; i < 7; i++) {
    const date = addDays(opts.startDate, i)
    const weekday = weekdayOf(date)
    // Normalna varijanta: dan i testa je i-ti dan nedelje; lakat varijanta je vezana za dan rasporeda.
    const spec = specs.find((s) => (s.weekday ? s.weekday === weekday : s.day === i + 1))
    /* v8 ignore next -- getTestWeek vraća 7 dana */
    if (!spec) throw new EngineError("invalid_spec", `Nema test dana za ${date}`)
    const phases = opts.phasesFor(date)
    days.push({
      date,
      weekIndex: opts.weekIndex,
      weekKind: opts.kind,
      templateWeek: null,
      templateDay: spec.day,
      dayType: spec.dayType,
      title: spec.title,
      elbowPhase: phases?.elbow ?? null,
      dipsPhase: phases?.dips ?? null,
      notes: null,
      blocks: expandBlocks(spec.blocks, opts.maxes),
    })
  }
  return {
    days,
    week: {
      weekIndex: opts.weekIndex,
      weekKind: opts.kind,
      templateWeek: null,
      startDate: opts.startDate,
      endDate: addDays(opts.startDate, 6),
      omitted: [],
    },
  }
}

interface CoreResult {
  days: GeneratedDay[]
  weeks: GeneratedWeek[]
  endDate: string
  trainingWeeks: number
}

function generateCore(
  input: CycleInput,
  history: readonly PhaseHistoryEntry[],
  options: GenerateOptions
): CoreResult {
  assertCycleOrdinal(input.cycleOrdinal)
  const template = resolveTemplate(input)
  validateSchedule(input.schedule, { elbowMode: input.elbowMode }) // korak 8 (F)
  const resolved = cycleMaxes(input, template)
  const trainingTemplate = getTemplate(template)
  const weeks = resolved.bezAZ ? withoutAZ(trainingTemplate) : trainingTemplate
  const deloadWeeks = getDeload(template)
  const deload = resolved.bezAZ ? withoutAZ(deloadWeeks) : deloadWeeks
  const calendar = buildCalendar({
    startDate: input.startDate,
    weeks,
    deload,
    elbowMode: input.elbowMode,
  })
  // Politika ima stanje (rast ≤ 15%): nova za svako generisanje, dani se računaju hronološki.
  const factory = options.elbowPolicyFactory ?? defaultElbowPolicyFactory
  const policy = factory(
    {
      elbowMode: input.elbowMode,
      ...(input.startPhases ? { startPhases: input.startPhases } : {}),
      ...(input.tolerated ? { tolerated: input.tolerated } : {}),
      maxes: resolved.values,
      trainingStart: addDays(input.startDate, 7),
      calendar: calendar.map((w) => ({ weekStart: w.startDate, weekKind: w.weekKind })),
    },
    history
  )
  const core: CoreContext = {
    template,
    maxes: resolved.values,
    schedule: input.schedule,
    settings: input.settings ?? DEFAULT_FIXED_ITEMS,
    cycleOrdinal: input.cycleOrdinal,
    policy,
    elbowMode: input.elbowMode,
  }
  const days: GeneratedDay[] = []
  const out: GeneratedWeek[] = []
  for (const cw of calendar) {
    if (cw.weekKind === "test") continue // dani test nedelje: `generateTestWeek`
    const r =
      cw.weekKind === "retest"
        ? testWeekDays({
            kind: "retest",
            weekIndex: cw.weekIndex,
            startDate: cw.startDate,
            goal: input.nextGoal ?? input.goal,
            elbowMode: input.elbowMode,
            schedule: input.schedule,
            maxes: resolved.values,
            phasesFor: (date) => phasesOf(core, weekContext(core, cw), date),
          })
        : trainingWeekDays(core, cw)
    days.push(...r.days)
    out.push(r.week)
  }
  const last = calendar[calendar.length - 1]
  return {
    days,
    weeks: out,
    endDate: addDays(last.startDate, 6),
    trainingWeeks: TRAINING_WEEKS[template],
  }
}

// ---------------------------------------------------------------------------
// Javni API
// ---------------------------------------------------------------------------

/**
 * Generiše ciklus od prvog dana posle test nedelje do kraja retesta (DB §5.3).
 * Determinističan: isti ulaz → isti `inputsHash` i identični dani.
 */
export function generateCycle(input: CycleInput, options: GenerateOptions = {}): GeneratedPlan {
  const template = resolveTemplate(input)
  const r = generateCore(input, [], options)
  return {
    engineVersion: ENGINE_VERSION,
    inputsHash: inputsHash({ kind: "cycle", engineVersion: ENGINE_VERSION, input: { ...input, template } }),
    ...r,
  }
}

/**
 * Preračun od `fromDate` (TECH §4.5, DB §5.2): isti ulaz + istorija potvrđenih faza,
 * vraća samo dane `>= fromDate`. Kalendar i indeks nedelje šablona se nastavljaju (ne resetuju).
 */
export function recomputeFrom(
  input: CycleInput,
  fromDate: string,
  history: readonly PhaseHistoryEntry[],
  options: GenerateOptions = {}
): GeneratedPlan {
  toDayNumber(fromDate)
  for (const h of history) toDayNumber(h.effectiveFrom)
  const template = resolveTemplate(input)
  const r = generateCore(input, history, options)
  return {
    engineVersion: ENGINE_VERSION,
    inputsHash: inputsHash({
      kind: "recompute",
      engineVersion: ENGINE_VERSION,
      input: { ...input, template },
      fromDate,
      history: [...history],
    }),
    days: r.days.filter((d) => d.date >= fromDate),
    endDate: r.endDate,
    trainingWeeks: r.trainingWeeks,
    weeks: r.weeks.filter((w) => w.endDate >= fromDate),
  }
}

/** Dani test nedelje (pri kreiranju ciklusa, DB §5.3): normalna ili lakat varijanta. */
export function generateTestWeek(input: TestWeekInput): TestWeekPlan {
  toDayNumber(input.startDate)
  validateSchedule(input.schedule, { elbowMode: input.elbowMode })
  const phases = input.elbowMode ? (input.startPhases ?? DEFAULT_START_PHASES) : null
  const r = testWeekDays({
    kind: "test",
    weekIndex: 0,
    startDate: input.startDate,
    goal: input.goal,
    elbowMode: input.elbowMode,
    schedule: input.schedule,
    maxes: {},
    phasesFor: () => phases,
  })
  return {
    engineVersion: ENGINE_VERSION,
    inputsHash: inputsHash({ kind: "test_week", engineVersion: ENGINE_VERSION, input }),
    days: r.days,
    endDate: r.week.endDate,
  }
}

/** Kalendar ciklusa bez računanja dana (za prikaz čarobnjaka i `cycle.end_date`). */
export function cycleCalendar(input: {
  goal: Goal
  template?: TemplateId
  startDate: string
  elbowMode: boolean
}): { weekIndex: number; weekKind: WeekKind; templateWeek: number | null; startDate: string; endDate: string }[] {
  const template = resolveTemplate(input)
  return buildCalendar({
    startDate: input.startDate,
    weeks: getTemplate(template),
    deload: getDeload(template),
    elbowMode: input.elbowMode,
  }).map((w) => ({
    weekIndex: w.weekIndex,
    weekKind: w.weekKind,
    templateWeek: w.templateWeek?.index ?? null,
    startDate: w.startDate,
    endDate: addDays(w.startDate, 6),
  }))
}

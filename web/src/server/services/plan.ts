import { and, asc, eq, isNull, max, min } from "drizzle-orm"

import { planDay } from "@/lib/db/schema"
import type { DayStatus, WeekKind } from "@/lib/db/schema/enums"
import {
  cycleCalendar,
  getDeload,
  getTemplate,
  type TemplateId,
} from "@/lib/engine"
import { addDaysIso } from "@/lib/format/date"

import type { CycleRow } from "./cycle-inputs"
import { findActiveCycle, getOwnedCycle, syncCycleStatus } from "./cycle-status"
import {
  resolveContext,
  type ResolvedContext,
  type ServiceContext,
} from "./context"
import { loadPlanDays, type PlanDayView } from "./plan-mapper"
import { cycleSummary, type CycleSummary } from "./today"

// Prikaz plana (PRD F4.2–F4.3): nedelja, dan i pregled ciklusa. Samo čitanje sačuvanog plana;
// engine se koristi jedino za statične nazive faza šablona i kalendar pre generisanja.

async function cycleFor(
  ctx: ResolvedContext,
  userId: string,
  cycleId?: string
): Promise<CycleRow | null> {
  const c = cycleId
    ? await getOwnedCycle(ctx.db, userId, cycleId)
    : await findActiveCycle(ctx.db, userId)
  return c ? syncCycleStatus(ctx.db, c, ctx.today) : null
}

/** Kodovi faza Zimskog (šablon) → naziv za prikaz. */
const PHASE_NAMES: Record<string, string> = {
  adaptation: "Adaptation",
  endurance: "Endurance",
  maxxing: "MAXXING",
}

/** Naziv faze nedelje (npr. "Blok 2: trojke i pune piramide", "Deload 1", "MAXXING"). */
export function phaseLabel(
  template: TemplateId,
  weekKind: WeekKind,
  templateWeek: number | null
): string | null {
  switch (weekKind) {
    case "test":
      return "Test nedelja"
    case "retest":
      return "Retest"
    case "deload":
      return (
        getDeload(template).find((w) => w.index === templateWeek)?.phase ??
        "Deload"
      )
    case "lakat_deload":
    case "trening": {
      const code = getTemplate(template).find(
        (w) => w.index === templateWeek
      )?.phase
      const phase = code ? (PHASE_NAMES[code] ?? code) : undefined
      return weekKind === "lakat_deload"
        ? `Lakat deload${phase ? ` (${phase})` : ""}`
        : (phase ?? null)
    }
  }
}

export interface WeekInfo {
  weekIndex: number
  weekKind: WeekKind
  templateWeek: number | null
  phase: string | null
  startDate: string
  endDate: string
}

export interface WeekData {
  cycle: CycleSummary
  week: WeekInfo
  days: PlanDayView[]
}

/** Nedelja ciklusa (F4.2): 7 dana sa blokovima, stavkama i serijama. */
export async function getWeek(
  userId: string,
  weekIndex: number,
  opts: { cycleId?: string } = {},
  context?: ServiceContext
): Promise<WeekData | null> {
  const ctx = resolveContext(context)
  const c = await cycleFor(ctx, userId, opts.cycleId)
  if (!c) return null
  const days = await loadPlanDays(
    ctx.db,
    userId,
    and(eq(planDay.cycleId, c.id), eq(planDay.weekIndex, weekIndex))
  )
  if (!days.length) return null
  const first = days[0]
  return {
    cycle: cycleSummary(c),
    week: {
      weekIndex,
      weekKind: first.weekKind,
      templateWeek: first.templateWeek,
      phase: phaseLabel(c.template, first.weekKind, first.templateWeek),
      startDate: first.date,
      endDate: days[days.length - 1].date,
    },
    days,
  }
}

/** Jedan dan (plan/dan/[datum]) aktivnog ili zadatog ciklusa. */
export async function getDay(
  userId: string,
  date: string,
  opts: { cycleId?: string } = {},
  context?: ServiceContext
): Promise<PlanDayView | null> {
  const ctx = resolveContext(context)
  const c = await cycleFor(ctx, userId, opts.cycleId)
  if (!c) return null
  const [day] = await loadPlanDays(
    ctx.db,
    userId,
    and(eq(planDay.cycleId, c.id), eq(planDay.date, date))
  )
  return day ?? null
}

/**
 * Prvi i poslednji upisan (važeći) dan ciklusa, za navigaciju prethodni/sledeći dan. Ciklus nastao
 * iz retesta nema sopstvenu test nedelju (D35), pa `start_date` nije prvi dan sa planom.
 */
export async function getCycleDayBounds(
  userId: string,
  cycleId: string,
  context?: ServiceContext
): Promise<{ first: string; last: string } | null> {
  const ctx = resolveContext(context)
  const c = await getOwnedCycle(ctx.db, userId, cycleId)
  if (!c) return null
  const [row] = await ctx.db
    .select({ first: min(planDay.date), last: max(planDay.date) })
    .from(planDay)
    .where(and(eq(planDay.cycleId, c.id), isNull(planDay.supersededAt)))
  return row?.first && row.last ? { first: row.first, last: row.last } : null
}

export interface DaySummary {
  id: string
  date: string
  dayType: PlanDayView["dayType"]
  title: string
  status: DayStatus
  elbowPhase: PlanDayView["elbowPhase"]
  dipsPhase: PlanDayView["dipsPhase"]
  notes: string | null
}

export interface WeekProgress {
  /** Dani sa treningom ili testom (bez odmora). */
  workDays: number
  completed: number
  partial: number
  skipped: number
  /** Završeni / dani sa treningom, 0–100 (za sada iz statusa dana). */
  percent: number
}

export interface WeekOverview extends WeekInfo {
  /** Da li su dani nedelje upisani (pre zaključavanja maxeva postoji samo test nedelja). */
  generated: boolean
  days: DaySummary[]
  progress: WeekProgress
}

export interface CycleOverview {
  cycle: CycleSummary
  weeks: WeekOverview[]
  /** Indeks nedelje u kojoj je `today` (ili null van ciklusa). */
  currentWeekIndex: number | null
}

function progressOf(days: readonly DaySummary[]): WeekProgress {
  const work = days.filter((d) => d.dayType !== "odmor")
  const completed = work.filter((d) => d.status === "zavrsen").length
  return {
    workDays: work.length,
    completed,
    partial: work.filter((d) => d.status === "delimicno").length,
    skipped: work.filter((d) => d.status === "preskocen").length,
    percent: work.length ? Math.round((100 * completed) / work.length) : 0,
  }
}

/** Pregled ciklusa (F4.3): sve nedelje (test, trening, lakat deload, deload, retest) sa napretkom. */
export async function getCycleOverview(
  userId: string,
  opts: { cycleId?: string } = {},
  context?: ServiceContext
): Promise<CycleOverview | null> {
  const ctx = resolveContext(context)
  const c = await cycleFor(ctx, userId, opts.cycleId)
  if (!c) return null
  const rows = await ctx.db
    .select({
      id: planDay.id,
      date: planDay.date,
      weekIndex: planDay.weekIndex,
      weekKind: planDay.weekKind,
      templateWeek: planDay.templateWeek,
      dayType: planDay.dayType,
      title: planDay.title,
      status: planDay.status,
      elbowPhase: planDay.elbowPhase,
      dipsPhase: planDay.dipsPhase,
      notes: planDay.notes,
    })
    .from(planDay)
    .where(and(eq(planDay.cycleId, c.id), isNull(planDay.supersededAt)))
    .orderBy(asc(planDay.date))

  const byWeek = new Map<number, WeekOverview>()
  for (const r of rows) {
    let w = byWeek.get(r.weekIndex)
    if (!w) {
      w = {
        weekIndex: r.weekIndex,
        weekKind: r.weekKind,
        templateWeek: r.templateWeek,
        phase: phaseLabel(c.template, r.weekKind, r.templateWeek),
        startDate: r.date,
        endDate: r.date,
        generated: true,
        days: [],
        progress: progressOf([]),
      }
      byWeek.set(r.weekIndex, w)
    }
    w.endDate = r.date
    w.days.push({
      id: r.id,
      date: r.date,
      dayType: r.dayType,
      title: r.title,
      status: r.status,
      elbowPhase: r.elbowPhase,
      dipsPhase: r.dipsPhase,
      notes: r.notes,
    })
  }
  // Pre generisanja: ostatak kalendara (bez dana) da pregled pokaže ceo ciklus.
  if (!c.maxesLockedAt) {
    for (const w of cycleCalendar({
      goal: c.goal,
      template: c.template,
      startDate: c.startDate,
      elbowMode: c.elbowMode,
    })) {
      if (byWeek.has(w.weekIndex)) continue
      byWeek.set(w.weekIndex, {
        ...w,
        phase: phaseLabel(c.template, w.weekKind, w.templateWeek),
        generated: false,
        days: [],
        progress: progressOf([]),
      })
    }
  }
  const weeks = [...byWeek.values()].sort((a, b) => a.weekIndex - b.weekIndex)
  for (const w of weeks) {
    w.progress = progressOf(w.days)
    // Nedelja uvek traje 7 dana od prvog dana (dani se upisuju za svaki datum).
    if (w.generated) w.endDate = addDaysIso(w.startDate, 6)
  }
  const current = weeks.find(
    (w) => ctx.today >= w.startDate && ctx.today <= w.endDate
  )
  return {
    cycle: cycleSummary(c),
    weeks,
    currentWeekIndex: current?.weekIndex ?? null,
  }
}

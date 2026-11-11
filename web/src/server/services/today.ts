import { and, asc, eq, gt, isNull, ne } from "drizzle-orm"

import { planDay } from "@/lib/db/schema"
import { addDaysIso, APP_TIMEZONE } from "@/lib/format/date"

import type { CycleRow } from "./cycle-inputs"
import { findActiveCycle, syncCycleStatus } from "./cycle-status"
import { resolveContext, type ServiceContext } from "./context"
import { loadPlanDaysByDates, type PlanDayView } from "./plan-mapper"

// "Danas" (DB.md §5.1, PRD F4.1): današnji i sutrašnji dan iz sačuvanog plana. Ništa se ne računa
// (PRD F4 PK) — ovaj modul namerno ne uvozi engine.

export interface CycleSummary {
  id: string
  goal: CycleRow["goal"]
  template: CycleRow["template"]
  elbowMode: boolean
  status: CycleRow["status"]
  startDate: string
  endDate: string | null
  trainingWeeks: number
  maxesLockedAt: string | null
  startElbowPhase: CycleRow["startElbowPhase"]
  startDipsPhase: CycleRow["startDipsPhase"]
  /** Sledeći cilj (F3.3) ako je izabran; inače isti cilj. */
  nextGoal: CycleRow["goal"] | null
}

export function cycleSummary(c: CycleRow): CycleSummary {
  return {
    id: c.id,
    goal: c.goal,
    template: c.template,
    elbowMode: c.elbowMode,
    status: c.status,
    startDate: c.startDate,
    endDate: c.endDate,
    trainingWeeks: c.trainingWeeks,
    maxesLockedAt: c.maxesLockedAt?.toISOString() ?? null,
    startElbowPhase: c.startElbowPhase,
    startDipsPhase: c.startDipsPhase,
    // Čita se direktno iz `cycle.inputs` (bez engine-a, "Danas" ne računa).
    nextGoal: (c.inputs as { nextGoal?: CycleRow["goal"] }).nextGoal ?? null,
  }
}

export interface NextTraining {
  date: string
  title: string
  dayType: PlanDayView["dayType"]
  weekKind: PlanDayView["weekKind"]
}

export interface TodayData {
  timezone: string
  today: string
  tomorrow: string
  /** Aktivan ciklus ili null (UI nudi "Novi ciklus"). */
  cycle: CycleSummary | null
  days: { today: PlanDayView | null; tomorrow: PlanDayView | null }
  /** Prvi sledeći dan koji nije odmor (za "Odmor" prikaz, F4.1). */
  nextTraining: NextTraining | null
}

/** Današnji i sutrašnji dan aktivnog ciklusa + lenji prelaz statusa (DB §5.4). */
export async function getToday(
  userId: string,
  today?: string,
  context?: ServiceContext
): Promise<TodayData> {
  const ctx = resolveContext({ ...context, ...(today ? { today } : {}) })
  const { db } = ctx
  const tomorrow = addDaysIso(ctx.today, 1)
  const base = { timezone: APP_TIMEZONE, today: ctx.today, tomorrow }
  const active = await findActiveCycle(db, userId)
  if (!active) {
    return {
      ...base,
      cycle: null,
      days: { today: null, tomorrow: null },
      nextTraining: null,
    }
  }
  const c = await syncCycleStatus(db, active, ctx.today)
  const days = await loadPlanDaysByDates(db, userId, c.id, [
    ctx.today,
    tomorrow,
  ])
  const [next] = await db
    .select({
      date: planDay.date,
      title: planDay.title,
      dayType: planDay.dayType,
      weekKind: planDay.weekKind,
    })
    .from(planDay)
    .where(
      and(
        eq(planDay.cycleId, c.id),
        isNull(planDay.supersededAt),
        gt(planDay.date, ctx.today),
        ne(planDay.dayType, "odmor")
      )
    )
    .orderBy(asc(planDay.date))
    .limit(1)
  return {
    ...base,
    cycle: cycleSummary(c),
    days: {
      today: days.find((d) => d.date === ctx.today) ?? null,
      tomorrow: days.find((d) => d.date === tomorrow) ?? null,
    },
    nextTraining: next ?? null,
  }
}

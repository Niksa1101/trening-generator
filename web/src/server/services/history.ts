import { and, asc, desc, eq, inArray, isNull } from "drizzle-orm"

import type { Db } from "@/lib/db"
import {
  cycle,
  phaseDecision,
  planBlock,
  planDay,
  planItem,
  planVersion,
  setLog,
  testResult,
} from "@/lib/db/schema"
import {
  CLOSED_CYCLE_STATUSES,
  TEST_CODES,
  type TestCode,
} from "@/lib/db/schema/enums"
import { type SetCountBlock, statusSetCount } from "@/lib/plan/set-count"

import type { CycleRow } from "./cycle-inputs"
import { getOwnedCycle } from "./cycle-status"
import { resolveContext, type ServiceContext } from "./context"
import { ServiceError } from "./errors"
import {
  blockViewFromRow,
  dayViewFromRow,
  itemViewFromRow,
  type PlanBlockView,
  type PlanDayView,
  type PlanItemView,
} from "./plan-mapper"
import { cycleSummary, type CycleSummary } from "./today"

// Istorija (PRD F10): završeni ciklusi sa maxevima pre/posle i procentom odrađenih serija,
// ciklus samo za čitanje i verzije plana (zamenjeni dani posle potvrde faze, DB §5.2).
// Samo čitanje; engine se ne poziva.

export interface MaxComparison {
  code: TestCode
  /** Efektivni max na početku ciklusa (test nedelja ili preneti). */
  before: number | null
  /** Efektivni max na retestu (null = nije testirano). */
  after: number | null
  diff: number | null
  /** Promena u % od `before`, jedna decimala (null bez obe vrednosti ili kad je `before` 0). */
  pct: number | null
}

export interface SetCompletion {
  done: number
  total: number
  /** Procenat odrađenih serija, jedna decimala (null kad plan nema serija). */
  pct: number | null
}

export interface CycleHistoryItem {
  cycle: CycleSummary
  completedAt: string | null
  maxes: MaxComparison[]
  sets: SetCompletion
}

const round1 = (x: number) => Math.round(x * 10) / 10

function completion(done: number, total: number): SetCompletion {
  return { done, total, pct: total > 0 ? round1((done / total) * 100) : null }
}

/** Poređenje maxeva pre/posle (F10) iz `test_result` više ciklusa. */
async function maxComparisons(
  db: Db,
  cycleIds: readonly string[]
): Promise<Map<string, MaxComparison[]>> {
  const out = new Map<string, MaxComparison[]>()
  if (!cycleIds.length) return out
  const rows = await db
    .select({
      cycleId: testResult.cycleId,
      kind: testResult.kind,
      code: testResult.testCode,
      value: testResult.effectiveValue,
    })
    .from(testResult)
    .where(inArray(testResult.cycleId, [...cycleIds]))
  for (const id of cycleIds) {
    const mine = rows.filter((r) => r.cycleId === id)
    const list: MaxComparison[] = []
    for (const code of TEST_CODES) {
      const before =
        mine.find((r) => r.code === code && r.kind === "pocetni")?.value ?? null
      const after =
        mine.find((r) => r.code === code && r.kind === "retest")?.value ?? null
      if (before === null && after === null) continue
      const diff = before !== null && after !== null ? after - before : null
      list.push({
        code,
        before,
        after,
        diff,
        pct: diff !== null && before ? round1((diff / before) * 100) : null,
      })
    }
    out.set(id, list)
  }
  return out
}

/** Odrađene / ukupne serije važećeg plana po ciklusu (ista definicija kao status dana, F5.3). */
export async function cycleSetTotals(
  db: Db,
  cycleIds: readonly string[]
): Promise<Map<string, { done: number; total: number }>> {
  const out = new Map<string, { done: number; total: number }>()
  for (const id of cycleIds) out.set(id, { done: 0, total: 0 })
  if (!cycleIds.length) return out
  const current = and(
    inArray(planDay.cycleId, [...cycleIds]),
    isNull(planDay.supersededAt)
  )
  const rows = await db
    .select({
      cycleId: planDay.cycleId,
      block: {
        id: planBlock.id,
        kind: planBlock.kind,
        sets: planBlock.sets,
        meta: planBlock.meta,
      },
      item: {
        id: planItem.id,
        position: planItem.position,
        reps: planItem.reps,
        repsScheme: planItem.repsScheme,
        durationSec: planItem.durationSec,
      },
    })
    .from(planItem)
    .innerJoin(planBlock, eq(planBlock.id, planItem.planBlockId))
    .innerJoin(planDay, eq(planDay.id, planBlock.planDayId))
    .where(current)
  const perBlock = new Map<string, number>()
  for (const r of rows)
    perBlock.set(r.block.id, (perBlock.get(r.block.id) ?? 0) + 1)
  const limits = new Map<string, { cycleId: string; n: number }>()
  for (const r of rows) {
    const n = statusSetCount(
      r.block as SetCountBlock,
      r.item,
      perBlock.get(r.block.id) ?? 0
    )
    limits.set(r.item.id, { cycleId: r.cycleId, n })
    out.get(r.cycleId)!.total += n
  }
  const logs = await db
    .select({ planItemId: setLog.planItemId, setIndex: setLog.setIndex })
    .from(setLog)
    .innerJoin(planItem, eq(planItem.id, setLog.planItemId))
    .innerJoin(planBlock, eq(planBlock.id, planItem.planBlockId))
    .innerJoin(planDay, eq(planDay.id, planBlock.planDayId))
    .where(and(current, eq(setLog.done, true)))
  for (const l of logs) {
    const lim = limits.get(l.planItemId)
    if (lim && l.setIndex < lim.n) out.get(lim.cycleId)!.done += 1
  }
  return out
}

async function historyItems(
  db: Db,
  cycles: readonly CycleRow[]
): Promise<CycleHistoryItem[]> {
  const ids = cycles.map((c) => c.id)
  const maxes = await maxComparisons(db, ids)
  const sets = await cycleSetTotals(db, ids)
  return cycles.map((c) => {
    const s = sets.get(c.id) ?? { done: 0, total: 0 }
    return {
      cycle: cycleSummary(c),
      completedAt: c.completedAt?.toISOString() ?? null,
      maxes: maxes.get(c.id) ?? [],
      sets: completion(s.done, s.total),
    }
  })
}

/**
 * Lista zatvorenih ciklusa (F10), najnoviji prvi: `zavrsen` i `prekinut` (status je u `cycle`),
 * cilj, šablon, datumi, lakat režim, maxevi pre/posle (razlika i %) i procenat odrađenih serija.
 */
export async function listCycleHistory(
  userId: string,
  context?: ServiceContext
): Promise<CycleHistoryItem[]> {
  const { db } = resolveContext(context)
  const rows = await db
    .select()
    .from(cycle)
    .where(
      and(
        eq(cycle.userId, userId),
        inArray(cycle.status, [...CLOSED_CYCLE_STATUSES])
      )
    )
    .orderBy(desc(cycle.createdAt))
  return historyItems(db, rows)
}

export interface PlanVersionView {
  id: string
  version: number
  reason: "inicijalno" | "promena_faze"
  fromDate: string
  engineVersion: string
  createdAt: string
  /** Potvrđena odluka koja je pokrenula preračun (null za v1). */
  decision: {
    id: string
    kind: "L" | "P"
    from: string
    to: string
    decision: "napred" | "ponovi" | "nazad"
  } | null
  /** Dani ove verzije koji su i dalje važeći. */
  currentDays: number
  /** Dani ove verzije koje je zamenila kasnija verzija. */
  supersededDays: {
    id: string
    date: string
    title: string
    weekKind: PlanDayView["weekKind"]
    supersededAt: string
  }[]
}

/** Verzije plana ciklusa (DB §5.2, "Istorija → verzije plana"), najnovija prva. */
export async function listPlanVersions(
  userId: string,
  cycleId: string,
  context?: ServiceContext
): Promise<PlanVersionView[]> {
  const { db } = resolveContext(context)
  const c = await getOwnedCycle(db, userId, cycleId)
  const versions = await db
    .select({ v: planVersion, d: phaseDecision })
    .from(planVersion)
    .leftJoin(phaseDecision, eq(phaseDecision.id, planVersion.phaseDecisionId))
    .where(eq(planVersion.cycleId, c.id))
    .orderBy(desc(planVersion.version))
  const days = await db
    .select({
      id: planDay.id,
      versionId: planDay.planVersionId,
      date: planDay.date,
      title: planDay.title,
      weekKind: planDay.weekKind,
      supersededAt: planDay.supersededAt,
    })
    .from(planDay)
    .where(eq(planDay.cycleId, c.id))
    .orderBy(asc(planDay.date))
  return versions.map(({ v, d }) => {
    const mine = days.filter((x) => x.versionId === v.id)
    return {
      id: v.id,
      version: v.version,
      reason: v.reason,
      fromDate: v.fromDate,
      engineVersion: v.engineVersion,
      createdAt: v.createdAt.toISOString(),
      decision: d
        ? {
            id: d.id,
            kind: d.phaseKind,
            from: d.fromPhase,
            to: d.toPhase,
            decision: d.decision,
          }
        : null,
      currentDays: mine.filter((x) => !x.supersededAt).length,
      supersededDays: mine
        .filter((x) => x.supersededAt)
        .map((x) => ({
          id: x.id,
          date: x.date,
          title: x.title,
          weekKind: x.weekKind,
          supersededAt: x.supersededAt!.toISOString(),
        })),
    }
  })
}

export interface VersionDayView extends PlanDayView {
  /** ISO trenutak zamene ili null (dan je i dalje važeći). */
  supersededAt: string | null
}

/** Svi dani jedne verzije plana (i zamenjeni), sa blokovima, stavkama i serijama, samo za čitanje. */
export async function getPlanVersionDays(
  userId: string,
  cycleId: string,
  versionId: string,
  context?: ServiceContext
): Promise<VersionDayView[]> {
  const { db } = resolveContext(context)
  const c = await getOwnedCycle(db, userId, cycleId)
  const [v] = await db
    .select({ id: planVersion.id })
    .from(planVersion)
    .where(and(eq(planVersion.id, versionId), eq(planVersion.cycleId, c.id)))
    .limit(1)
  if (!v) throw new ServiceError("not_found", "Verzija plana ne postoji")
  const rows = await db
    .select({ day: planDay, block: planBlock, item: planItem, log: setLog })
    .from(planDay)
    .leftJoin(planBlock, eq(planBlock.planDayId, planDay.id))
    .leftJoin(planItem, eq(planItem.planBlockId, planBlock.id))
    .leftJoin(setLog, eq(setLog.planItemId, planItem.id))
    .where(and(eq(planDay.cycleId, c.id), eq(planDay.planVersionId, v.id)))
    .orderBy(
      asc(planDay.date),
      asc(planDay.supersededAt),
      asc(planBlock.position),
      asc(planItem.position),
      asc(setLog.setIndex)
    )
  const days = new Map<string, VersionDayView>()
  const blocks = new Map<string, PlanBlockView>()
  const items = new Map<string, PlanItemView>()
  for (const r of rows) {
    let day = days.get(r.day.id)
    if (!day) {
      day = {
        ...dayViewFromRow(r.day),
        supersededAt: r.day.supersededAt?.toISOString() ?? null,
      }
      days.set(r.day.id, day)
    }
    if (!r.block) continue
    let block = blocks.get(r.block.id)
    if (!block) {
      block = blockViewFromRow(r.block)
      blocks.set(r.block.id, block)
      day.blocks.push(block)
    }
    if (!r.item) continue
    let item = items.get(r.item.id)
    if (!item) {
      item = itemViewFromRow(r.item)
      items.set(r.item.id, item)
      block.items.push(item)
    }
    if (r.log)
      item.logs.push({
        setIndex: r.log.setIndex,
        targetReps: r.log.targetReps,
        actualReps: r.log.actualReps,
        actualDurationSec: r.log.actualDurationSec,
        done: r.log.done,
        clientId: r.log.clientId,
        clientUpdatedAt: r.log.clientUpdatedAt.toISOString(),
      })
  }
  return [...days.values()]
}

export interface HistoryCycleDetail extends CycleHistoryItem {
  versions: PlanVersionView[]
}

/**
 * Ciklus samo za čitanje (F10): sažetak, maxevi pre/posle, odrađene serije i verzije plana.
 * Nedelje i dani se čitaju postojećim `getCycleOverview` / `getWeek` / `getDay` sa `cycleId`;
 * upis u zatvoren ciklus servisi odbijaju (`locked`).
 */
export async function getHistoryCycle(
  userId: string,
  cycleId: string,
  context?: ServiceContext
): Promise<HistoryCycleDetail> {
  const ctx = resolveContext(context)
  const c = await getOwnedCycle(ctx.db, userId, cycleId)
  const [item] = await historyItems(ctx.db, [c])
  return { ...item, versions: await listPlanVersions(userId, c.id, ctx) }
}

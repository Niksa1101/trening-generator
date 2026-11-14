import { and, asc, eq, inArray, isNull, sql } from "drizzle-orm"

import type { Db } from "@/lib/db"
import { cycle, planBlock, planDay, planItem, setLog } from "@/lib/db/schema"
import {
  CLOSED_CYCLE_STATUSES,
  type DayStatus,
  type WeekKind,
} from "@/lib/db/schema/enums"
import { EXERCISES } from "@/lib/engine/exercises"
import type { ExerciseCode, Pattern } from "@/lib/engine/types"
import {
  autoDayStatus,
  isOptionalItem,
  itemSetCount,
  type SetCountBlock,
  setTarget,
  statusSetCount,
} from "@/lib/plan/set-count"

import type { CycleRow } from "./cycle-inputs"
import { findActiveCycle, getOwnedCycle } from "./cycle-status"
import { resolveContext, type ServiceContext } from "./context"
import { isUniqueViolation, ServiceError } from "./errors"
import { loadPlanDays, type SetLogView } from "./plan-mapper"

// Izvršenje (PRD F5, DB §3.6): čekiranje serija sa upsertom po prirodnom ključu
// (last-write-wins po `client_updated_at`, idempotentno po `client_id`), automatski status dana
// i napredak po obrascu. Broj serija po stavci: `src/lib/plan/set-count.ts`.

/** Rezultat upisa iz outboxa ili akcije (`/api/sync` ga vraća po stavci). */
export type WriteStatus = "prihvaceno" | "zastarelo"

export const SET_NOT_FOUND = "Serija ne postoji u važećem planu"
export const CYCLE_READ_ONLY = "Ciklus je završen i može samo da se pregleda"
export const CLIENT_ID_REUSED =
  "Identifikator izmene je već iskorišćen za drugi unos"

const isClosed = (status: CycleRow["status"]) =>
  (CLOSED_CYCLE_STATUSES as readonly string[]).includes(status)

/** Vreme izmene sa uređaja; vreme iz budućnosti (pogrešan sat) se svodi na `now`. */
export function clampClientTime(clientUpdatedAt: Date, now: Date): Date {
  return clientUpdatedAt.getTime() > now.getTime() ? now : clientUpdatedAt
}

export interface DayStatusView {
  id: string
  status: DayStatus
  /** ISO trenutak ili null. */
  completedAt: string | null
  doneSets: number
  totalSets: number
}

export interface SetLogRecord extends SetLogView {
  planItemId: string
}

export interface UpsertSetLogInput {
  clientId: string
  planItemId: string
  setIndex: number
  actualReps?: number | null
  actualDurationSec?: number | null
  done: boolean
  clientUpdatedAt: Date
}

export interface UpsertSetLogResult {
  status: WriteStatus
  /** Stanje serije u bazi posle upisa (kod `zastarelo` noviji unos sa servera). */
  log: SetLogRecord
  day: DayStatusView
}

type LogRow = typeof setLog.$inferSelect

function recordFromRow(l: LogRow): SetLogRecord {
  return {
    planItemId: l.planItemId,
    setIndex: l.setIndex,
    targetReps: l.targetReps,
    actualReps: l.actualReps,
    actualDurationSec: l.actualDurationSec,
    done: l.done,
    clientId: l.clientId,
    clientUpdatedAt: l.clientUpdatedAt.toISOString(),
  }
}

// ---------------------------------------------------------------------------
// Status dana (F5.2)
// ---------------------------------------------------------------------------

interface DayCount {
  done: number
  total: number
}

/** Broj čekiranih i ukupnih serija dana (serije van opsega plana i penalty serije se ne broje). */
export async function countDaySets(
  db: Db,
  planDayId: string
): Promise<DayCount> {
  const rows = await db
    .select({ block: planBlock, item: planItem })
    .from(planBlock)
    .leftJoin(planItem, eq(planItem.planBlockId, planBlock.id))
    .where(eq(planBlock.planDayId, planDayId))
    .orderBy(asc(planBlock.position), asc(planItem.position))
  const itemsPerBlock = new Map<string, number>()
  for (const r of rows)
    if (r.item)
      itemsPerBlock.set(r.block.id, (itemsPerBlock.get(r.block.id) ?? 0) + 1)
  const limits = new Map<string, number>()
  let total = 0
  for (const r of rows) {
    if (!r.item) continue
    const n = statusSetCount(
      r.block as SetCountBlock,
      r.item,
      itemsPerBlock.get(r.block.id) ?? 0
    )
    limits.set(r.item.id, n)
    total += n
  }
  if (limits.size === 0) return { done: 0, total: 0 }
  const logs = await db
    .select({ planItemId: setLog.planItemId, setIndex: setLog.setIndex })
    .from(setLog)
    .where(
      and(inArray(setLog.planItemId, [...limits.keys()]), eq(setLog.done, true))
    )
  const done = logs.filter(
    (l) => l.setIndex < (limits.get(l.planItemId) ?? 0)
  ).length
  return { done, total }
}

/**
 * Automatski status (`delimicno` / `zavrsen`, F5.2) posle izmene serija. `preskocen` ostaje dok nema
 * nijedne čekirane serije; čekirana serija na preskočenom danu ga vraća u automatski status
 * (trening se ipak desio). Dan bez serija (odmor, test, samo tekst) se ne menja.
 */
async function refreshDayStatus(
  db: Db,
  day: { id: string; status: DayStatus; completedAt: Date | null },
  now: Date,
  opts: { unskip?: boolean } = {}
): Promise<DayStatusView> {
  const { done, total } = await countDaySets(db, day.id)
  const auto = autoDayStatus(done, total)
  let status = day.status
  if (day.status === "preskocen" && !opts.unskip) {
    if (auto && done > 0) status = auto
  } else if (auto) {
    status = auto
  } else if (opts.unskip) {
    status = "planiran"
  }
  const completedAt = status === "zavrsen" ? (day.completedAt ?? now) : null
  if (
    status !== day.status ||
    completedAt?.getTime() !== day.completedAt?.getTime()
  ) {
    await db
      .update(planDay)
      .set({ status, completedAt })
      .where(eq(planDay.id, day.id))
  }
  return {
    id: day.id,
    status,
    completedAt: completedAt?.toISOString() ?? null,
    doneSets: done,
    totalSets: total,
  }
}

// ---------------------------------------------------------------------------
// upsertSetLog
// ---------------------------------------------------------------------------

/**
 * Čekiranje serije (F5.1, DB §3.6). Vlasništvo kroz plan_item → block → day → cycle, samo važeći
 * (nezamenjen) dan aktivnog ciklusa. Cilj (`target_reps`) se uzima iz plana. Upis:
 * `ON CONFLICT (plan_item_id, set_index) DO UPDATE ... WHERE excluded.client_updated_at >
 * set_log.client_updated_at`; isti `client_id` ponovo poslat je idempotentan (`prihvaceno`, bez
 * upisa). Red dana se zaključava (`FOR UPDATE`), pa se upis ne preklapa sa preračunom faze.
 */
export async function upsertSetLog(
  userId: string,
  input: UpsertSetLogInput,
  context?: ServiceContext
): Promise<UpsertSetLogResult> {
  const ctx = resolveContext(context)
  const clientUpdatedAt = clampClientTime(input.clientUpdatedAt, ctx.now)
  try {
    return await ctx.db.transaction(async (tx) => {
      const [row] = await tx
        .select({
          item: planItem,
          block: planBlock,
          day: planDay,
          cycleStatus: cycle.status,
        })
        .from(planItem)
        .innerJoin(planBlock, eq(planBlock.id, planItem.planBlockId))
        .innerJoin(planDay, eq(planDay.id, planBlock.planDayId))
        .innerJoin(cycle, eq(cycle.id, planDay.cycleId))
        .where(
          and(
            eq(planItem.id, input.planItemId),
            eq(cycle.userId, userId),
            isNull(planDay.supersededAt)
          )
        )
        .limit(1)
        .for("update", { of: planDay })
      if (!row) throw new ServiceError("not_found", SET_NOT_FOUND)
      if (isClosed(row.cycleStatus))
        throw new ServiceError("locked", CYCLE_READ_ONLY)

      const siblings = await tx
        .select({ id: planItem.id })
        .from(planItem)
        .where(eq(planItem.planBlockId, row.block.id))
      const count = itemSetCount(
        row.block as SetCountBlock,
        row.item,
        siblings.length
      )
      if (input.setIndex >= count)
        throw new ServiceError("not_found", SET_NOT_FOUND)
      const target = setTarget(row.item, input.setIndex)
      const timed = target.durationSec !== null
      if (timed && input.actualReps != null) {
        throw new ServiceError("invalid", "Ova serija se meri vremenom")
      }
      if (!timed && input.actualDurationSec != null) {
        throw new ServiceError("invalid", "Ova serija se meri ponavljanjima")
      }

      // Isti `client_id`: ponovljeno slanje (idempotentno) ili zloupotreba za drugu seriju.
      const [byClient] = await tx
        .select()
        .from(setLog)
        .where(eq(setLog.clientId, input.clientId))
        .limit(1)
      if (byClient) {
        if (
          byClient.planItemId !== input.planItemId ||
          byClient.setIndex !== input.setIndex
        ) {
          throw new ServiceError("conflict", CLIENT_ID_REUSED)
        }
        return {
          status: "prihvaceno" as const,
          log: recordFromRow(byClient),
          day: await refreshDayStatus(tx, row.day, ctx.now),
        }
      }

      const [written] = await tx
        .insert(setLog)
        .values({
          planItemId: input.planItemId,
          setIndex: input.setIndex,
          targetReps: target.reps,
          actualReps: timed ? null : (input.actualReps ?? null),
          actualDurationSec: timed ? (input.actualDurationSec ?? null) : null,
          done: input.done,
          clientId: input.clientId,
          clientUpdatedAt,
        })
        .onConflictDoUpdate({
          target: [setLog.planItemId, setLog.setIndex],
          set: {
            targetReps: sql`excluded.target_reps`,
            actualReps: sql`excluded.actual_reps`,
            actualDurationSec: sql`excluded.actual_duration_sec`,
            done: sql`excluded.done`,
            clientId: sql`excluded.client_id`,
            clientUpdatedAt: sql`excluded.client_updated_at`,
            updatedAt: ctx.now,
          },
          setWhere: sql`excluded.client_updated_at > ${setLog.clientUpdatedAt}`,
        })
        .returning()
      let log = written
      let status: WriteStatus = "prihvaceno"
      if (!log) {
        // Na serveru je noviji (ili isto star) unos: ništa se ne menja.
        const [current] = await tx
          .select()
          .from(setLog)
          .where(
            and(
              eq(setLog.planItemId, input.planItemId),
              eq(setLog.setIndex, input.setIndex)
            )
          )
          .limit(1)
        log = current
        status = "zastarelo"
      }
      return {
        status,
        log: recordFromRow(log),
        day: await refreshDayStatus(tx, row.day, ctx.now),
      }
    })
  } catch (error) {
    if (isUniqueViolation(error, "set_log_client_id_uq")) {
      throw new ServiceError("conflict", CLIENT_ID_REUSED)
    }
    throw error
  }
}

// ---------------------------------------------------------------------------
// setDaySkipped
// ---------------------------------------------------------------------------

/** Ručno `preskocen` (F5.2) ili vraćanje u automatski status. Serije dana ostaju. */
export async function setDaySkipped(
  userId: string,
  planDayId: string,
  skipped: boolean,
  context?: ServiceContext
): Promise<DayStatusView> {
  const ctx = resolveContext(context)
  return ctx.db.transaction(async (tx) => {
    const [row] = await tx
      .select({ day: planDay, cycleStatus: cycle.status })
      .from(planDay)
      .innerJoin(cycle, eq(cycle.id, planDay.cycleId))
      .where(
        and(
          eq(planDay.id, planDayId),
          eq(cycle.userId, userId),
          isNull(planDay.supersededAt)
        )
      )
      .limit(1)
      .for("update", { of: planDay })
    if (!row)
      throw new ServiceError("not_found", "Dan ne postoji u važećem planu")
    if (isClosed(row.cycleStatus))
      throw new ServiceError("locked", CYCLE_READ_ONLY)
    if (row.day.dayType === "odmor")
      throw new ServiceError("invalid", "Dan odmora se ne preskače")
    if (!skipped) {
      return refreshDayStatus(tx, row.day, ctx.now, { unskip: true })
    }
    const { done, total } = await countDaySets(tx, row.day.id)
    if (row.day.status !== "preskocen" || row.day.completedAt) {
      await tx
        .update(planDay)
        .set({ status: "preskocen", completedAt: null })
        .where(eq(planDay.id, row.day.id))
    }
    return {
      id: row.day.id,
      status: "preskocen",
      completedAt: null,
      doneSets: done,
      totalSets: total,
    }
  })
}

// ---------------------------------------------------------------------------
// Napredak (F5.4)
// ---------------------------------------------------------------------------

/** Obrasci za pregled napretka (Sistem 12.1); core (ABS/HIIT/burpi) se ne prikazuje. */
export const PROGRESS_PATTERNS = ["vuca", "potisak", "noge"] as const
export type ProgressPattern = (typeof PROGRESS_PATTERNS)[number]
export type PatternVolume = Record<ProgressPattern, number>

export interface ProgressWeek {
  weekIndex: number
  weekKind: WeekKind
  startDate: string
  endDate: string
  /** Planirana ponavljanja po obrascu (zbir ciljeva svih serija važećeg plana). */
  planned: PatternVolume
  /** Urađena ponavljanja: čekirane serije, stvarni broj ili cilj ako nije izmenjen. */
  actual: PatternVolume
  sets: { done: number; total: number }
}

export interface ProgressData {
  cycleId: string
  weeks: ProgressWeek[]
  totals: {
    planned: PatternVolume
    actual: PatternVolume
    sets: { done: number; total: number }
  }
}

const zeroVolume = (): PatternVolume => ({ vuca: 0, potisak: 0, noge: 0 })

function progressPattern(code: string): ProgressPattern | null {
  const pattern: Pattern | null | undefined =
    EXERCISES[code as ExerciseCode]?.pattern
  return pattern && (PROGRESS_PATTERNS as readonly string[]).includes(pattern)
    ? (pattern as ProgressPattern)
    : null
}

/**
 * Napredak ciklusa (F5.4): volumen (ponavljanja) po obrascu vuča / potisak / noge po nedeljama,
 * plan naspram stvarnog. Vremenske stavke (zadržaji, wall sit) nemaju ponavljanja i ne ulaze u
 * volumen, ali ulaze u broj serija. Stavke "/n" se broje kako su zapisane (po nozi).
 */
export async function getProgress(
  userId: string,
  cycleId?: string,
  context?: ServiceContext
): Promise<ProgressData | null> {
  const ctx = resolveContext(context)
  const c = cycleId
    ? await getOwnedCycle(ctx.db, userId, cycleId)
    : await findActiveCycle(ctx.db, userId)
  if (!c) return null
  const days = await loadPlanDays(ctx.db, userId, eq(planDay.cycleId, c.id))
  const weeks = new Map<number, ProgressWeek>()
  const totals = {
    planned: zeroVolume(),
    actual: zeroVolume(),
    sets: { done: 0, total: 0 },
  }
  for (const d of days) {
    let w = weeks.get(d.weekIndex)
    if (!w) {
      w = {
        weekIndex: d.weekIndex,
        weekKind: d.weekKind,
        startDate: d.date,
        endDate: d.date,
        planned: zeroVolume(),
        actual: zeroVolume(),
        sets: { done: 0, total: 0 },
      }
      weeks.set(d.weekIndex, w)
    }
    if (d.date < w.startDate) w.startDate = d.date
    if (d.date > w.endDate) w.endDate = d.date
    for (const b of d.blocks) {
      for (const it of b.items) {
        const n = itemSetCount(b, it, b.items.length)
        if (n === 0) continue
        const pattern = progressPattern(it.exerciseCode)
        if (isOptionalItem(b, it)) {
          // Penalty serija (D70-ui): nije planirana i ne ulazi u broj serija; urađeno =
          // broj kaznenih serija (`actual_reps`) × ponavljanja jedne kaznene serije.
          if (!pattern) continue
          for (const l of it.logs) {
            if (!l.done || l.setIndex >= n) continue
            const reps = (l.actualReps ?? 0) * (it.reps ?? 0)
            w.actual[pattern] += reps
            totals.actual[pattern] += reps
          }
          continue
        }
        w.sets.total += n
        totals.sets.total += n
        for (let i = 0; i < n; i++) {
          const reps = setTarget(it, i).reps ?? 0
          if (pattern) {
            w.planned[pattern] += reps
            totals.planned[pattern] += reps
          }
        }
        for (const l of it.logs) {
          if (!l.done || l.setIndex >= n) continue
          w.sets.done += 1
          totals.sets.done += 1
          if (!pattern) continue
          const reps = l.actualReps ?? l.targetReps ?? 0
          w.actual[pattern] += reps
          totals.actual[pattern] += reps
        }
      }
    }
  }
  return {
    cycleId: c.id,
    weeks: [...weeks.values()].sort((a, b) => a.weekIndex - b.weekIndex),
    totals,
  }
}

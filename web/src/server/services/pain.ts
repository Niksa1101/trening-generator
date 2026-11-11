import { and, asc, eq, gte, inArray, isNull, lte, sql } from "drizzle-orm"

import { cycle, painLog, planDay } from "@/lib/db/schema"
import type {
  Arm,
  DayStatus,
  DayType,
  ElbowSide,
  PainMoment,
} from "@/lib/db/schema/enums"
import { isExerciseCode } from "@/lib/engine/exercises"
import { addDaysIso } from "@/lib/format/date"

import { findActiveCycle, getOwnedCycle } from "./cycle-status"
import { resolveContext, type ServiceContext } from "./context"
import { isUniqueViolation, ServiceError } from "./errors"
import {
  clampClientTime,
  CLIENT_ID_REUSED,
  CYCLE_READ_ONLY,
  type WriteStatus,
} from "./sets"

// Bol log (PRD F7.7, DB §3.7): unos posle treninga (`tokom`) i sutradan ujutru (`sutradan`), po
// ruci i strani. Isti LWW/idempotentni obrazac kao serije, prirodni ključ
// `(plan_day_id, moment, arm, side)`.

export interface UpsertPainLogInput {
  clientId: string
  planDayId: string
  moment: PainMoment
  arm: Arm
  side: ElbowSide
  score: number
  exerciseCode?: string | null
  note?: string | null
  clientUpdatedAt: Date
}

export interface PainLogView {
  id: string
  cycleId: string
  planDayId: string
  /** Datum treninga (`plan_day.date`). */
  date: string
  moment: PainMoment
  arm: Arm
  side: ElbowSide
  score: number
  exerciseCode: string | null
  note: string | null
  clientId: string
  clientUpdatedAt: string
  loggedAt: string
}

export interface UpsertPainLogResult {
  status: WriteStatus
  log: PainLogView
}

type PainRow = typeof painLog.$inferSelect

function viewFromRow(r: PainRow, date: string): PainLogView {
  return {
    id: r.id,
    cycleId: r.cycleId,
    planDayId: r.planDayId,
    date,
    moment: r.moment,
    arm: r.arm,
    side: r.side,
    score: r.score,
    exerciseCode: r.exerciseCode,
    note: r.note,
    clientId: r.clientId,
    clientUpdatedAt: r.clientUpdatedAt.toISOString(),
    loggedAt: r.loggedAt.toISOString(),
  }
}

const DAY_NOT_FOUND = "Trening ne postoji u važećem planu"

/**
 * Upis bola (F7.7). Samo lakat ciklus, važeći dan treninga (ne odmor) koji je već počeo:
 * `tokom` od dana treninga, `sutradan` od narednog dana. `logged_at` je trenutak prvog unosa.
 */
export async function upsertPainLog(
  userId: string,
  input: UpsertPainLogInput,
  context?: ServiceContext
): Promise<UpsertPainLogResult> {
  const ctx = resolveContext(context)
  if (input.exerciseCode && !isExerciseCode(input.exerciseCode)) {
    throw new ServiceError("invalid", "Nepoznata vežba")
  }
  const clientUpdatedAt = clampClientTime(input.clientUpdatedAt, ctx.now)
  try {
    return await ctx.db.transaction(async (tx) => {
      const [row] = await tx
        .select({ day: planDay, cycle })
        .from(planDay)
        .innerJoin(cycle, eq(cycle.id, planDay.cycleId))
        .where(
          and(
            eq(planDay.id, input.planDayId),
            eq(cycle.userId, userId),
            isNull(planDay.supersededAt)
          )
        )
        .limit(1)
        .for("update", { of: planDay })
      if (!row) throw new ServiceError("not_found", DAY_NOT_FOUND)
      const { day, cycle: c } = row
      if (c.status === "zavrsen" || c.status === "prekinut")
        throw new ServiceError("locked", CYCLE_READ_ONLY)
      if (!c.elbowMode)
        throw new ServiceError("invalid", "Bol log postoji samo u lakat režimu")
      if (day.dayType === "odmor")
        throw new ServiceError("invalid", "Bol se beleži za dan treninga")
      const earliest =
        input.moment === "sutradan" ? addDaysIso(day.date, 1) : day.date
      if (ctx.today < earliest) {
        throw new ServiceError(
          "invalid",
          input.moment === "sutradan"
            ? "Unos za sutradan je moguć od jutra posle treninga"
            : "Trening još nije počeo"
        )
      }

      const [byClient] = await tx
        .select()
        .from(painLog)
        .where(eq(painLog.clientId, input.clientId))
        .limit(1)
      if (byClient) {
        if (
          byClient.planDayId !== input.planDayId ||
          byClient.moment !== input.moment ||
          byClient.arm !== input.arm ||
          byClient.side !== input.side
        ) {
          throw new ServiceError("conflict", CLIENT_ID_REUSED)
        }
        return {
          status: "prihvaceno" as const,
          log: viewFromRow(byClient, day.date),
        }
      }

      const [written] = await tx
        .insert(painLog)
        .values({
          userId,
          cycleId: c.id,
          planDayId: day.id,
          moment: input.moment,
          arm: input.arm,
          side: input.side,
          score: input.score,
          exerciseCode: input.exerciseCode ?? null,
          note: input.note ?? null,
          clientId: input.clientId,
          clientUpdatedAt,
          loggedAt: ctx.now,
        })
        .onConflictDoUpdate({
          target: [
            painLog.planDayId,
            painLog.moment,
            painLog.arm,
            painLog.side,
          ],
          set: {
            score: sql`excluded.score`,
            exerciseCode: sql`excluded.exercise_code`,
            note: sql`excluded.note`,
            clientId: sql`excluded.client_id`,
            clientUpdatedAt: sql`excluded.client_updated_at`,
          },
          setWhere: sql`excluded.client_updated_at > ${painLog.clientUpdatedAt}`,
        })
        .returning()
      if (written)
        return {
          status: "prihvaceno" as const,
          log: viewFromRow(written, day.date),
        }
      const [current] = await tx
        .select()
        .from(painLog)
        .where(
          and(
            eq(painLog.planDayId, input.planDayId),
            eq(painLog.moment, input.moment),
            eq(painLog.arm, input.arm),
            eq(painLog.side, input.side)
          )
        )
        .limit(1)
      return {
        status: "zastarelo" as const,
        log: viewFromRow(current, day.date),
      }
    })
  } catch (error) {
    if (isUniqueViolation(error, "pain_log_client_id_uq")) {
      throw new ServiceError("conflict", CLIENT_ID_REUSED)
    }
    throw error
  }
}

/** Svi unosi bola ciklusa (i za zamenjene dane), po datumu treninga. */
export async function listPainLogs(
  userId: string,
  cycleId: string,
  context?: ServiceContext
): Promise<PainLogView[]> {
  const ctx = resolveContext(context)
  const c = await getOwnedCycle(ctx.db, userId, cycleId)
  const rows = await ctx.db
    .select({ log: painLog, date: planDay.date })
    .from(painLog)
    .innerJoin(planDay, eq(planDay.id, painLog.planDayId))
    .where(and(eq(painLog.cycleId, c.id), eq(painLog.userId, userId)))
    .orderBy(
      asc(planDay.date),
      asc(painLog.moment),
      asc(painLog.arm),
      asc(painLog.side)
    )
  return rows.map((r) => viewFromRow(r.log, r.date))
}

export interface PainReminder {
  planDayId: string
  date: string
  title: string
  dayType: DayType
  status: DayStatus
  /** Momenti bez ijednog unosa (`sutradan` tek od dana posle treninga). */
  missing: PainMoment[]
}

/** Koliko dana unazad "Danas" podseća na unos bola (trening juče i prekjuče). */
export const PAIN_REMINDER_DAYS = 2

/**
 * Podsetnik za baner na "Danas" (F7.7): treninzi aktivnog lakat ciklusa iz poslednjih
 * `PAIN_REMINDER_DAYS` dana i danas, koji su odrađeni (status `delimicno` / `zavrsen`), a nemaju
 * unos `tokom` ili (od sledećeg dana) `sutradan`. Preskočeni i neodrađeni dani se ne traže.
 */
export async function getPainReminders(
  userId: string,
  context?: ServiceContext
): Promise<PainReminder[]> {
  const ctx = resolveContext(context)
  const c = await findActiveCycle(ctx.db, userId)
  if (!c?.elbowMode) return []
  const days = await ctx.db
    .select({
      id: planDay.id,
      date: planDay.date,
      title: planDay.title,
      dayType: planDay.dayType,
      status: planDay.status,
    })
    .from(planDay)
    .where(
      and(
        eq(planDay.cycleId, c.id),
        isNull(planDay.supersededAt),
        gte(planDay.date, addDaysIso(ctx.today, -PAIN_REMINDER_DAYS)),
        lte(planDay.date, ctx.today),
        inArray(planDay.status, ["delimicno", "zavrsen"])
      )
    )
    .orderBy(asc(planDay.date))
  if (!days.length) return []
  const logs = await ctx.db
    .select({ planDayId: painLog.planDayId, moment: painLog.moment })
    .from(painLog)
    .where(
      inArray(
        painLog.planDayId,
        days.map((d) => d.id)
      )
    )
  const out: PainReminder[] = []
  for (const d of days) {
    if (d.dayType === "odmor") continue
    const has = new Set(
      logs.filter((l) => l.planDayId === d.id).map((l) => l.moment)
    )
    const missing: PainMoment[] = []
    if (!has.has("tokom")) missing.push("tokom")
    if (d.date < ctx.today && !has.has("sutradan")) missing.push("sutradan")
    if (missing.length)
      out.push({
        planDayId: d.id,
        date: d.date,
        title: d.title,
        dayType: d.dayType,
        status: d.status,
        missing,
      })
  }
  return out
}

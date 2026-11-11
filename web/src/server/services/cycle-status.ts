import { and, desc, eq, inArray, isNull, min, notInArray } from "drizzle-orm"

import type { Db } from "@/lib/db"
import { cycle, planDay } from "@/lib/db/schema"
import { CLOSED_CYCLE_STATUSES, type CycleStatus } from "@/lib/db/schema/enums"

import type { CycleRow } from "./cycle-inputs"
import { CYCLE_NOT_FOUND, ServiceError } from "./errors"

// Čitanje ciklusa i lenji prelazi statusa `trening → deload → retest` (DB.md §5.4).
// Bez engine-a: status se izvodi iz datuma već upisanih dana.

/** Aktivan ciklus korisnika (najviše jedan, `cycle_one_active`). */
export async function findActiveCycle(
  db: Db,
  userId: string
): Promise<CycleRow | null> {
  const [row] = await db
    .select()
    .from(cycle)
    .where(
      and(
        eq(cycle.userId, userId),
        notInArray(cycle.status, [...CLOSED_CYCLE_STATUSES])
      )
    )
    .limit(1)
  return row ?? null
}

/** Ciklus korisnika po id-u (uvek filtrirano po vlasniku); baca `not_found`. */
export async function getOwnedCycle(
  db: Db,
  userId: string,
  cycleId: string,
  opts: { forUpdate?: boolean } = {}
): Promise<CycleRow> {
  const q = db
    .select()
    .from(cycle)
    .where(and(eq(cycle.id, cycleId), eq(cycle.userId, userId)))
    .limit(1)
  const [row] = opts.forUpdate ? await q.for("update") : await q
  if (!row) throw new ServiceError("not_found", CYCLE_NOT_FOUND)
  return row
}

/** Poslednji zatvoren ciklus korisnika (za F7.2 i redni broj). */
export async function findPreviousCycle(
  db: Db,
  userId: string
): Promise<CycleRow | null> {
  const [row] = await db
    .select()
    .from(cycle)
    .where(
      and(
        eq(cycle.userId, userId),
        inArray(cycle.status, [...CLOSED_CYCLE_STATUSES])
      )
    )
    .orderBy(desc(cycle.createdAt))
    .limit(1)
  return row ?? null
}

export interface PhaseStarts {
  deload: string | null
  retest: string | null
}

/** Prvi dan deload i retest nedelje važeće verzije plana. */
export async function phaseStarts(
  db: Db,
  cycleId: string
): Promise<PhaseStarts> {
  const rows = await db
    .select({ kind: planDay.weekKind, first: min(planDay.date) })
    .from(planDay)
    .where(
      and(
        eq(planDay.cycleId, cycleId),
        isNull(planDay.supersededAt),
        inArray(planDay.weekKind, ["deload", "retest"])
      )
    )
    .groupBy(planDay.weekKind)
  const out: PhaseStarts = { deload: null, retest: null }
  for (const r of rows) {
    if (r.kind === "deload") out.deload = r.first
    if (r.kind === "retest") out.retest = r.first
  }
  return out
}

const ORDER: readonly CycleStatus[] = ["trening", "deload", "retest"]

/** Status koji ciklus treba da ima na dan `today` (samo napred, nikad nazad). */
export function statusByDate(
  current: CycleStatus,
  starts: PhaseStarts,
  today: string
): CycleStatus {
  if (!ORDER.includes(current)) return current
  let target: CycleStatus = "trening"
  if (starts.deload && today >= starts.deload) target = "deload"
  if (starts.retest && today >= starts.retest) target = "retest"
  return ORDER.indexOf(target) > ORDER.indexOf(current) ? target : current
}

/**
 * Lenji prelaz statusa (DB §5.4): upisuje se pri čitanju ako je datum prešao početak deloada ili
 * retesta. Uslovni UPDATE (`status = stari`) je bezbedan za istovremene zahteve.
 */
export async function syncCycleStatus(
  db: Db,
  c: CycleRow,
  today: string
): Promise<CycleRow> {
  if (c.status !== "trening" && c.status !== "deload") return c
  const target = statusByDate(c.status, await phaseStarts(db, c.id), today)
  if (target === c.status) return c
  await db
    .update(cycle)
    .set({ status: target })
    .where(and(eq(cycle.id, c.id), eq(cycle.status, c.status)))
  return { ...c, status: target }
}

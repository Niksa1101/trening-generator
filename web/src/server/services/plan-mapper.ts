import { and, asc, eq, inArray, isNull, type SQL } from "drizzle-orm"

import type { Db } from "@/lib/db"
import { cycle, planBlock, planDay, planItem, setLog } from "@/lib/db/schema"
import type { DayStatus } from "@/lib/db/schema/enums"
import type {
  BlockMeta,
  ExerciseCode,
  GeneratedBlock,
  GeneratedDay,
  GeneratedItem,
} from "@/lib/engine"

// Mapiranje engine izlaza (GeneratedDay → blokovi → stavke) na `plan_day` / `plan_block` / `plan_item`
// (DB.md §3.5) i nazad za prikaz. Plan se samo upisuje i čita, ništa se ne računa (PRD F3.7, F4).
// Uvozi samo tipove iz engine-a: čitanje plana ne sme da pokrene engine.

type DayInsert = typeof planDay.$inferInsert
type BlockInsert = typeof planBlock.$inferInsert
type ItemInsert = typeof planItem.$inferInsert

export interface PlanRows {
  days: DayInsert[]
  blocks: BlockInsert[]
  items: ItemInsert[]
}

export interface PlanTarget {
  cycleId: string
  planVersionId: string
}

const newId = (): string => globalThis.crypto.randomUUID()

function assertOneTarget(item: GeneratedItem, where: string): void {
  const n =
    Number(item.reps !== null) +
    Number(item.repsScheme !== null) +
    Number(item.durationSec !== null)
  if (n !== 1) {
    throw new Error(
      `Stavka ${item.exerciseCode} (${where}) mora imati tačno jedno od reps/repsScheme/durationSec`
    )
  }
}

/**
 * Engine dani → redovi za upis. Id-jevi se prave unapred (UUID), pa tri tabele mogu da se upišu
 * višerednim INSERT-ima bez povratnih upita.
 */
export function planRowsFromDays(
  days: readonly GeneratedDay[],
  target: PlanTarget,
  makeId: () => string = newId
): PlanRows {
  const rows: PlanRows = { days: [], blocks: [], items: [] }
  for (const d of days) {
    const dayId = makeId()
    rows.days.push({
      id: dayId,
      cycleId: target.cycleId,
      planVersionId: target.planVersionId,
      date: d.date,
      weekIndex: d.weekIndex,
      weekKind: d.weekKind,
      templateWeek: d.templateWeek,
      templateDay: d.templateDay,
      dayType: d.dayType,
      title: d.title,
      elbowPhase: d.elbowPhase,
      dipsPhase: d.dipsPhase,
      notes: d.notes,
    })
    for (const b of d.blocks) {
      const blockId = makeId()
      rows.blocks.push({
        id: blockId,
        planDayId: dayId,
        position: b.position,
        kind: b.kind,
        label: b.label,
        sets: b.sets,
        restKind: b.restKind,
        restSec: b.restSec,
        restPerRepSec: b.restPerRepSec,
        emomIntervalSec: b.emomIntervalSec,
        text: b.text,
        // `meta` nosi setFormulas, peak, myoTail, testCode… (D10, D18-engine).
        meta: { ...b.meta },
      })
      for (const it of b.items) {
        assertOneTarget(it, `${d.date} blok ${b.position}`)
        rows.items.push({
          id: makeId(),
          planBlockId: blockId,
          position: it.position,
          exerciseCode: it.exerciseCode,
          baseCode: it.baseCode,
          baseValue: it.baseValue,
          pct: it.pct,
          plannedPct: it.plannedPct,
          reps: it.reps,
          repsScheme: it.repsScheme,
          durationSec: it.durationSec,
          perLeg: it.perLeg,
          band: it.band,
          substitutedFrom: it.substitutedFrom,
          note: it.note,
        })
      }
    }
  }
  return rows
}

/** Najviše redova po INSERT-u (Postgres limit je 65535 parametara; stavka ima 16 kolona). */
export const INSERT_CHUNK = 1000

async function insertChunked<T>(
  rows: readonly T[],
  insert: (chunk: T[]) => Promise<unknown>
): Promise<void> {
  for (let i = 0; i < rows.length; i += INSERT_CHUNK) {
    await insert(rows.slice(i, i + INSERT_CHUNK))
  }
}

/** Upis dana plana (u transakciji pozivaoca): po jedan višeredni INSERT za dane, blokove i stavke. */
export async function insertPlanDays(
  db: Db,
  days: readonly GeneratedDay[],
  target: PlanTarget
): Promise<PlanRows> {
  const rows = planRowsFromDays(days, target)
  await insertChunked(rows.days, (c) => db.insert(planDay).values(c))
  await insertChunked(rows.blocks, (c) => db.insert(planBlock).values(c))
  await insertChunked(rows.items, (c) => db.insert(planItem).values(c))
  return rows
}

// ---------------------------------------------------------------------------
// Čitanje (prikaz)
// ---------------------------------------------------------------------------

export interface SetLogView {
  setIndex: number
  targetReps: number | null
  actualReps: number | null
  actualDurationSec: number | null
  done: boolean
  clientId: string
  /** ISO trenutak (last-write-wins, offline sync). */
  clientUpdatedAt: string
}

export interface PlanItemView extends GeneratedItem {
  id: string
  logs: SetLogView[]
}

export interface PlanBlockView extends Omit<GeneratedBlock, "items"> {
  id: string
  items: PlanItemView[]
}

export interface PlanDayView extends Omit<GeneratedDay, "blocks"> {
  id: string
  cycleId: string
  planVersionId: string
  status: DayStatus
  /** ISO trenutak ili null. */
  completedAt: string | null
  blocks: PlanBlockView[]
}

type DayRow = typeof planDay.$inferSelect
type BlockRow = typeof planBlock.$inferSelect
type ItemRow = typeof planItem.$inferSelect
type LogRow = typeof setLog.$inferSelect

export function dayViewFromRow(d: DayRow): PlanDayView {
  return {
    id: d.id,
    cycleId: d.cycleId,
    planVersionId: d.planVersionId,
    date: d.date,
    weekIndex: d.weekIndex,
    weekKind: d.weekKind,
    templateWeek: d.templateWeek,
    templateDay: d.templateDay,
    dayType: d.dayType,
    title: d.title,
    elbowPhase: d.elbowPhase,
    dipsPhase: d.dipsPhase,
    notes: d.notes,
    status: d.status,
    completedAt: d.completedAt?.toISOString() ?? null,
    blocks: [],
  }
}

export function blockViewFromRow(b: BlockRow): PlanBlockView {
  return {
    id: b.id,
    position: b.position,
    kind: b.kind,
    label: b.label,
    sets: b.sets,
    restKind: b.restKind,
    restSec: b.restSec,
    restPerRepSec: b.restPerRepSec,
    emomIntervalSec: b.emomIntervalSec,
    text: b.text,
    meta: b.meta as BlockMeta,
    items: [],
  }
}

export function itemViewFromRow(i: ItemRow): PlanItemView {
  return {
    id: i.id,
    position: i.position,
    // Katalog vežbi je u kodu; u bazu upisuje samo engine.
    exerciseCode: i.exerciseCode as ExerciseCode,
    baseCode: i.baseCode,
    baseValue: i.baseValue,
    pct: i.pct,
    plannedPct: i.plannedPct,
    reps: i.reps,
    repsScheme: i.repsScheme,
    durationSec: i.durationSec,
    perLeg: i.perLeg,
    band: i.band,
    substitutedFrom: i.substitutedFrom as ExerciseCode | null,
    note: i.note,
    logs: [],
  }
}

function logViewFromRow(l: LogRow): SetLogView {
  return {
    setIndex: l.setIndex,
    targetReps: l.targetReps,
    actualReps: l.actualReps,
    actualDurationSec: l.actualDurationSec,
    done: l.done,
    clientId: l.clientId,
    clientUpdatedAt: l.clientUpdatedAt.toISOString(),
  }
}

/**
 * Važeći (nezamenjeni) dani korisnika sa blokovima, stavkama i serijama, jednim upitom (DB.md §5.1).
 * `where` sužava dane (npr. datumi, nedelja); uvek se filtrira po vlasniku ciklusa.
 */
export async function loadPlanDays(
  db: Db,
  userId: string,
  where: SQL | undefined
): Promise<PlanDayView[]> {
  const rows = await db
    .select({ day: planDay, block: planBlock, item: planItem, log: setLog })
    .from(planDay)
    .innerJoin(cycle, eq(cycle.id, planDay.cycleId))
    .leftJoin(planBlock, eq(planBlock.planDayId, planDay.id))
    .leftJoin(planItem, eq(planItem.planBlockId, planBlock.id))
    .leftJoin(setLog, eq(setLog.planItemId, planItem.id))
    .where(and(eq(cycle.userId, userId), isNull(planDay.supersededAt), where))
    .orderBy(
      asc(planDay.date),
      asc(planBlock.position),
      asc(planItem.position),
      asc(setLog.setIndex)
    )

  const days = new Map<string, PlanDayView>()
  const blocks = new Map<string, PlanBlockView>()
  const items = new Map<string, PlanItemView>()
  for (const r of rows) {
    let day = days.get(r.day.id)
    if (!day) {
      day = dayViewFromRow(r.day)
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
    if (r.log) item.logs.push(logViewFromRow(r.log))
  }
  return [...days.values()]
}

/** Dani po datumima (npr. danas + sutra) u jednom ciklusu. */
export function loadPlanDaysByDates(
  db: Db,
  userId: string,
  cycleId: string,
  dates: readonly string[]
): Promise<PlanDayView[]> {
  return loadPlanDays(
    db,
    userId,
    and(eq(planDay.cycleId, cycleId), inArray(planDay.date, [...dates]))
  )
}

/** Prikaz → čist engine oblik (bez id-jeva, statusa i serija), npr. za poređenje sa engine-om. */
export function toGeneratedDay(view: PlanDayView): GeneratedDay {
  return {
    date: view.date,
    weekIndex: view.weekIndex,
    weekKind: view.weekKind,
    templateWeek: view.templateWeek,
    templateDay: view.templateDay,
    dayType: view.dayType,
    title: view.title,
    elbowPhase: view.elbowPhase,
    dipsPhase: view.dipsPhase,
    notes: view.notes,
    blocks: view.blocks.map((b) => ({
      position: b.position,
      kind: b.kind,
      label: b.label,
      sets: b.sets,
      restKind: b.restKind,
      restSec: b.restSec,
      restPerRepSec: b.restPerRepSec,
      emomIntervalSec: b.emomIntervalSec,
      text: b.text,
      meta: b.meta,
      items: b.items.map((i) => ({
        position: i.position,
        exerciseCode: i.exerciseCode,
        baseCode: i.baseCode,
        baseValue: i.baseValue,
        pct: i.pct,
        plannedPct: i.plannedPct,
        reps: i.reps,
        repsScheme: i.repsScheme,
        durationSec: i.durationSec,
        perLeg: i.perLeg,
        band: i.band,
        substitutedFrom: i.substitutedFrom,
        note: i.note,
      })),
    })),
  }
}

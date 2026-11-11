import { and, eq, isNull, sql } from "drizzle-orm"

import type { Db } from "@/lib/db"
import { planBlock, planDay, testResult } from "@/lib/db/schema"
import type { TestKind } from "@/lib/db/schema/enums"
import {
  type BandRequirement,
  bandRetestRequired,
  type MaxTable,
  resolveMaxes,
  TEST_DEFS,
  type TestCode,
  testedCodes,
} from "@/lib/engine"

import {
  type CycleRow,
  parseCycleInputs,
  type TestResultRow,
  testInputsFromRows,
} from "./cycle-inputs"
import { findActiveCycle, getOwnedCycle, syncCycleStatus } from "./cycle-status"
import { resolveContext, type ServiceContext } from "./context"
import { runEngine, ServiceError } from "./errors"

// Rezultati test nedelje i retesta (PRD F2). Početni se menjaju samo pre `maxes_locked_at`,
// retest samo dok je ciklus u retestu (posle toga ide u sledeći ciklus kao `prenet`).

export interface SaveTestResultInput {
  code: TestCode
  /** Upisani rezultat (0–500); u lakat režimu engine dodaje +2 za vuču (Sistem 13.3). */
  rawValue: number
  /** Oznaka gume (PRD F2.4). */
  band?: string | null
}

export interface TestResultView {
  code: TestCode
  kind: TestKind
  rawValue: number | null
  effectiveValue: number
  source: TestResultRow["source"]
  band: string | null
  planDayId: string | null
  testedOn: string | null
}

export interface SaveTestResultResult {
  result: TestResultView
  /** Baze ispod minimuma bez gume (UI traži ponovni test sa gumom, F2.4). */
  bandRetest: BandRequirement[]
}

function toView(r: TestResultRow): TestResultView {
  return {
    code: r.testCode,
    kind: r.kind,
    rawValue: r.rawValue,
    effectiveValue: r.effectiveValue,
    source: r.source,
    band: r.band,
    planDayId: r.planDayId,
    testedOn: r.testedOn,
  }
}

/** Koja vrsta rezultata se sada upisuje; baca ako ciklus ne prima rezultate. */
async function writableKind(
  db: Db,
  c: CycleRow,
  today: string
): Promise<TestKind> {
  if (!c.maxesLockedAt) {
    if (c.status !== "testiranje")
      throw new ServiceError("invalid", "Ciklus nije u test nedelji")
    return "pocetni"
  }
  const synced = await syncCycleStatus(db, c, today)
  if (synced.status !== "retest") {
    throw new ServiceError(
      "locked",
      "Maxevi su zaključani. Novi rezultati se upisuju u retest nedelji."
    )
  }
  return "retest"
}

async function rowsOfKind(
  db: Db,
  cycleId: string,
  kind: TestKind
): Promise<TestResultRow[]> {
  return db
    .select()
    .from(testResult)
    .where(and(eq(testResult.cycleId, cycleId), eq(testResult.kind, kind)))
}

function bandRetestOf(
  c: CycleRow,
  rows: readonly TestResultRow[]
): BandRequirement[] {
  return bandRetestRequired(testInputsFromRows(rows), {
    elbowMode: c.elbowMode,
  })
}

/** Test dan (test nedelja ili retest) na kom je dati test, za `plan_day_id` i `tested_on`. */
async function findTestDay(
  db: Db,
  cycleId: string,
  kind: TestKind,
  code: TestCode
): Promise<{ id: string; date: string } | null> {
  const [row] = await db
    .select({ id: planDay.id, date: planDay.date })
    .from(planDay)
    .innerJoin(planBlock, eq(planBlock.planDayId, planDay.id))
    .where(
      and(
        eq(planDay.cycleId, cycleId),
        isNull(planDay.supersededAt),
        eq(planDay.weekKind, kind === "pocetni" ? "test" : "retest"),
        eq(planBlock.kind, "test"),
        sql`${planBlock.meta}->>'testCode' = ${code}`
      )
    )
    .limit(1)
  return row ?? null
}

/** Upis ili izmena rezultata testa (F2.2). `effective_value`/`source` računa engine. */
export async function saveTestResult(
  userId: string,
  cycleId: string,
  input: SaveTestResultInput,
  context?: ServiceContext
): Promise<SaveTestResultResult> {
  const ctx = resolveContext(context)
  if (
    !Number.isInteger(input.rawValue) ||
    input.rawValue < 0 ||
    input.rawValue > 500
  ) {
    throw new ServiceError("invalid", "Rezultat mora biti ceo broj 0–500")
  }
  const band = input.band?.trim() || null
  return ctx.db.transaction(async (tx) => {
    const c = await getOwnedCycle(tx, userId, cycleId, { forUpdate: true })
    const kind = await writableKind(tx, c, ctx.today)
    const resolved = runEngine(() =>
      resolveMaxes([{ code: input.code, value: input.rawValue, band }], {
        template: c.template,
        elbowMode: c.elbowMode,
      })
    )
    const value = resolved.values[input.code]
    if (!value || resolved.ignored.includes(input.code)) {
      throw new ServiceError(
        "invalid",
        `U lakat režimu se ${TEST_DEFS[input.code].name} ne testira`
      )
    }
    const day = await findTestDay(tx, c.id, kind, input.code)
    const values = {
      rawValue: input.rawValue,
      effectiveValue: value.value,
      source: value.source,
      band,
      planDayId: day?.id ?? null,
      testedOn: day?.date ?? null,
    }
    const [saved] = await tx
      .insert(testResult)
      .values({ cycleId: c.id, kind, testCode: input.code, ...values })
      .onConflictDoUpdate({
        target: [testResult.cycleId, testResult.kind, testResult.testCode],
        set: { ...values, updatedAt: ctx.now },
      })
      .returning()
    const rows = await rowsOfKind(tx, c.id, kind)
    return { result: toView(saved), bandRetest: bandRetestOf(c, rows) }
  })
}

/** Brisanje rezultata (pod istim uslovima kao izmena). */
export async function deleteTestResult(
  userId: string,
  cycleId: string,
  code: TestCode,
  context?: ServiceContext
): Promise<{ bandRetest: BandRequirement[] }> {
  const ctx = resolveContext(context)
  return ctx.db.transaction(async (tx) => {
    const c = await getOwnedCycle(tx, userId, cycleId, { forUpdate: true })
    const kind = await writableKind(tx, c, ctx.today)
    await tx
      .delete(testResult)
      .where(
        and(
          eq(testResult.cycleId, c.id),
          eq(testResult.kind, kind),
          eq(testResult.testCode, code)
        )
      )
    return { bandRetest: bandRetestOf(c, await rowsOfKind(tx, c.id, kind)) }
  })
}

export interface TestOverview {
  cycleId: string
  kind: TestKind
  /** Da li se rezultati trenutno mogu menjati. */
  editable: boolean
  /** Testovi koje ova test nedelja traži (redosled Sistema 2.2). */
  expected: TestCode[]
  results: TestResultView[]
  /** Pregled efektivnih maxeva (izvedeni označeni), nedostajuće baze i guma (F2.4–F2.6). */
  preview: {
    values: MaxTable
    missing: TestCode[]
    bandRetest: BandRequirement[]
    bezAZ: boolean
    noDipsMax: boolean
  }
}

/** Stanje test nedelje (ili retesta) aktivnog ciklusa za vođeni unos (F2). */
export async function getTestOverview(
  userId: string,
  cycleId?: string,
  context?: ServiceContext
): Promise<TestOverview | null> {
  const ctx = resolveContext(context)
  let c = cycleId
    ? await getOwnedCycle(ctx.db, userId, cycleId)
    : await findActiveCycle(ctx.db, userId)
  if (!c) return null
  c = await syncCycleStatus(ctx.db, c, ctx.today)
  const kind: TestKind = c.maxesLockedAt ? "retest" : "pocetni"
  const editable =
    kind === "pocetni" ? c.status === "testiranje" : c.status === "retest"
  const rows = await rowsOfKind(ctx.db, c.id, kind)
  const inputs = parseCycleInputs(c.inputs)
  const goal = kind === "pocetni" ? c.goal : (inputs.nextGoal ?? c.goal)
  const resolved = runEngine(() =>
    resolveMaxes(testInputsFromRows(rows), {
      template: c.template,
      elbowMode: c.elbowMode,
      ...(inputs.previousMaxes ? { previous: inputs.previousMaxes } : {}),
    })
  )
  return {
    cycleId: c.id,
    kind,
    editable,
    expected: testedCodes({
      elbowMode: c.elbowMode,
      includeBurpi: goal === "izdrzljivost",
    }),
    results: rows.map(toView),
    preview: {
      values: resolved.values,
      missing: resolved.missing,
      bandRetest: resolved.bandRetest,
      bezAZ: resolved.bezAZ,
      noDipsMax: resolved.noDipsMax,
    },
  }
}

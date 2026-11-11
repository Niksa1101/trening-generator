import { and, count, desc, eq, gte, isNull, notInArray } from "drizzle-orm"

import type { Db } from "@/lib/db"
import {
  cycle,
  planDay,
  planVersion,
  testResult,
  toleratedVolume,
  userSettings,
} from "@/lib/db/schema"
import {
  CLOSED_CYCLE_STATUSES,
  type Schedule,
  type TestKind,
} from "@/lib/db/schema/enums"
import {
  DEFAULT_FIXED_ITEMS,
  DEFAULT_START_PHASES,
  type ElbowPhases,
  type FixedItemSettings,
  generateCycle,
  generateTestWeek,
  type Goal,
  type MaxTable,
  recomputeFrom,
  resolveMaxes,
  type ResolvedMaxes,
  TEMPLATE_BY_GOAL,
  type TestCode,
  type ToleratedVolume,
  TRAINING_WEEKS,
} from "@/lib/engine"
import { addDaysIso, isIsoDate } from "@/lib/format/date"
import { audit } from "@/lib/security/audit"
import { scheduleSchemaFor } from "@/lib/validation/schedule"

import {
  buildCycleInput,
  currentPhases,
  type CycleInputs,
  parseCycleInputs,
  phaseHistory,
  type TestResultRow,
  type TestRowSource,
  testInputsFromRows,
} from "./cycle-inputs"
import {
  findActiveCycle,
  findPreviousCycle,
  getOwnedCycle,
  phaseStarts,
  syncCycleStatus,
} from "./cycle-status"
import { resolveContext, type ServiceContext } from "./context"
import { isUniqueViolation, runEngine, ServiceError, testList } from "./errors"
import { insertPlanDays } from "./plan-mapper"

// Servisi ciklusa (TECH §5, DB §5.3–5.4). Svaki prima `userId` i filtrira po vlasniku.

const ACTIVE_EXISTS =
  "Već postoji aktivan ciklus. Završi ga ili prekini pre novog."

// ---------------------------------------------------------------------------
// Pomoćne
// ---------------------------------------------------------------------------

async function loadSettings(db: Db, userId: string) {
  const [row] = await db
    .select()
    .from(userSettings)
    .where(eq(userSettings.userId, userId))
    .limit(1)
  const settings: FixedItemSettings = row
    ? {
        rehabEnabled: row.rehabEnabled,
        rehabText: row.rehabText,
        prehabEnabled: row.prehabEnabled,
        prehabText: row.prehabText,
      }
    : { ...DEFAULT_FIXED_ITEMS }
  return { schedule: row?.schedule ?? null, settings }
}

async function loadTolerated(
  db: Db,
  userId: string
): Promise<ToleratedVolume[]> {
  const rows = await db
    .select()
    .from(toleratedVolume)
    .where(eq(toleratedVolume.userId, userId))
  return rows
    .map((r) => ({
      exercise: r.exerciseCode as ToleratedVolume["exercise"],
      repsPerSet: r.repsPerSet,
      totalPerSession: r.totalPerSession,
    }))
    .sort((a, b) => a.exercise.localeCompare(b.exercise))
}

async function saveTolerated(
  db: Db,
  userId: string,
  list: readonly ToleratedVolume[]
): Promise<void> {
  for (const t of list) {
    const values = {
      repsPerSet: t.repsPerSet ?? null,
      totalPerSession: t.totalPerSession ?? null,
    }
    await db
      .insert(toleratedVolume)
      .values({ userId, exerciseCode: t.exercise, ...values })
      .onConflictDoUpdate({
        target: [toleratedVolume.userId, toleratedVolume.exerciseCode],
        set: values,
      })
  }
}

async function finishedCycles(db: Db, userId: string): Promise<number> {
  const [row] = await db
    .select({ n: count() })
    .from(cycle)
    .where(and(eq(cycle.userId, userId), eq(cycle.status, "zavrsen")))
  return row?.n ?? 0
}

async function testRows(
  db: Db,
  cycleId: string,
  kind?: TestKind
): Promise<TestResultRow[]> {
  return db
    .select()
    .from(testResult)
    .where(
      kind
        ? and(eq(testResult.cycleId, cycleId), eq(testResult.kind, kind))
        : eq(testResult.cycleId, cycleId)
    )
}

/** Efektivni maxevi ciklusa (retest ako postoji, inače početni) kao prosti brojevi. */
async function effectiveMaxes(
  db: Db,
  cycleId: string
): Promise<Partial<Record<TestCode, number>>> {
  const rows = await testRows(db, cycleId)
  const kind: TestKind = rows.some((r) => r.kind === "retest")
    ? "retest"
    : "pocetni"
  const out: Partial<Record<TestCode, number>> = {}
  for (const r of rows) if (r.kind === kind) out[r.testCode] = r.effectiveValue
  return out
}

function assertSchedule(schedule: Schedule, elbowMode: boolean): void {
  const parsed = scheduleSchemaFor(elbowMode).safeParse(schedule)
  if (!parsed.success) {
    throw new ServiceError(
      "invalid",
      parsed.error.issues.map((i) => i.message).join(" ")
    )
  }
}

/** Zaključavanje traži sve obavezne baze i gumu za rezultate ispod minimuma (PRD F2.4). */
function assertLockable(resolved: ResolvedMaxes): void {
  if (resolved.missing.length) {
    throw new ServiceError(
      "invalid",
      `Nedostaju rezultati: ${testList(resolved.missing)}. Unesi ih pre zaključavanja.`
    )
  }
  if (resolved.bandRetest.length) {
    throw new ServiceError(
      "invalid",
      `Potreban je ponovni test sa gumom (i oznaka gume) za: ${testList(
        resolved.bandRetest.map((b) => b.code)
      )}.`
    )
  }
}

/** Upis izvedenih maxeva (`source = 'izvedeno'`) koji još nemaju red (DB §5.3). */
async function writeDerivedRows(
  db: Db,
  cycleId: string,
  kind: TestKind,
  values: MaxTable,
  existing: ReadonlySet<TestCode>
): Promise<void> {
  const rows = Object.values(values)
    .filter((v) => v && !existing.has(v.code))
    .map((v) => ({
      cycleId,
      kind,
      testCode: v!.code,
      rawValue: v!.raw,
      effectiveValue: v!.value,
      source: v!.source,
      band: v!.band,
    }))
  if (rows.length) await db.insert(testResult).values(rows)
}

// ---------------------------------------------------------------------------
// createCycle
// ---------------------------------------------------------------------------

export interface CreateCycleInput {
  goal: Goal
  elbowMode: boolean
  /** Lakat: tolerisani volumen iz čarobnjaka (upisuje se i u podešavanja, F7.4). */
  tolerated?: ToleratedVolume[]
  schedule: Schedule
  /** Prvi dan test nedelje. */
  startDate: string
}

export interface CreateCycleResult {
  cycleId: string
  startPhases: ElbowPhases | null
  testDays: number
}

/** Novi ciklus u statusu `testiranje` + dani test nedelje u `plan_version` v1 (DB §5.3, PRD §5). */
export async function createCycle(
  userId: string,
  input: CreateCycleInput,
  context?: ServiceContext
): Promise<CreateCycleResult> {
  const ctx = resolveContext(context)
  const { db } = ctx
  if (!isIsoDate(input.startDate))
    throw new ServiceError("invalid", "Datum nije ispravan")
  if (input.startDate < ctx.today) {
    throw new ServiceError("invalid", "Datum početka ne može biti u prošlosti")
  }
  assertSchedule(input.schedule, input.elbowMode)
  if (await findActiveCycle(db, userId))
    throw new ServiceError("conflict", ACTIVE_EXISTS)

  const template = TEMPLATE_BY_GOAL[input.goal]
  const previous = await findPreviousCycle(db, userId)
  // PRD F7.2: L0/P0, ili poslednje potvrđene faze prethodnog lakat ciklusa.
  const startPhases = input.elbowMode
    ? ((previous && (await currentPhases(db, previous))) ?? {
        ...DEFAULT_START_PHASES,
      })
    : null
  const { settings } = await loadSettings(db, userId)
  const inputs: CycleInputs = {
    cycleOrdinal: (await finishedCycles(db, userId)) + 1,
    settings,
  }
  if (input.elbowMode && startPhases) {
    inputs.startPhases = startPhases
    inputs.tolerated = input.tolerated ?? (await loadTolerated(db, userId))
    if (previous) inputs.previousMaxes = await effectiveMaxes(db, previous.id)
  }

  const testWeek = runEngine(() =>
    generateTestWeek({
      goal: input.goal,
      elbowMode: input.elbowMode,
      startDate: input.startDate,
      schedule: input.schedule,
      ...(startPhases ? { startPhases } : {}),
    })
  )

  let cycleId: string
  try {
    cycleId = await db.transaction(async (tx) => {
      if (input.elbowMode && input.tolerated) {
        await saveTolerated(tx, userId, input.tolerated)
      }
      const [created] = await tx
        .insert(cycle)
        .values({
          userId,
          goal: input.goal,
          template,
          elbowMode: input.elbowMode,
          status: "testiranje",
          startDate: input.startDate,
          trainingWeeks: TRAINING_WEEKS[template],
          scheduleSnapshot: input.schedule,
          inputs: { ...inputs },
          startElbowPhase: startPhases?.elbow ?? null,
          startDipsPhase: startPhases?.dips ?? null,
          previousCycleId: previous?.id ?? null,
        })
        .returning({ id: cycle.id })
      const [version] = await tx
        .insert(planVersion)
        .values({
          cycleId: created.id,
          version: 1,
          reason: "inicijalno",
          fromDate: input.startDate,
          engineVersion: testWeek.engineVersion,
          inputsHash: testWeek.inputsHash,
        })
        .returning({ id: planVersion.id })
      await insertPlanDays(tx, testWeek.days, {
        cycleId: created.id,
        planVersionId: version.id,
      })
      return created.id
    })
  } catch (error) {
    if (isUniqueViolation(error, "cycle_one_active")) {
      throw new ServiceError("conflict", ACTIVE_EXISTS)
    }
    throw error
  }

  await audit(
    "ciklus_kreiran",
    {
      userId,
      ...ctx.meta,
      metadata: {
        cycleId,
        goal: input.goal,
        template,
        elbowMode: input.elbowMode,
        startDate: input.startDate,
      },
    },
    db
  )
  return { cycleId, startPhases, testDays: testWeek.days.length }
}

// ---------------------------------------------------------------------------
// lockMaxes
// ---------------------------------------------------------------------------

export interface LockMaxesResult {
  cycleId: string
  engineVersion: string
  endDate: string
  days: number
}

/**
 * Zaključavanje maxeva (DB §5.3): `resolveMaxes` → `generateCycle` → u jednoj transakciji dani u
 * v1, izvedeni maxevi, `cycle.status = 'trening'`. Posle toga se početni rezultati ne menjaju.
 */
export async function lockMaxes(
  userId: string,
  cycleId: string,
  context?: ServiceContext
): Promise<LockMaxesResult> {
  const ctx = resolveContext(context)
  const result = await ctx.db.transaction(async (tx) => {
    const c = await getOwnedCycle(tx, userId, cycleId, { forUpdate: true })
    if (c.maxesLockedAt)
      throw new ServiceError("locked", "Maxevi su već zaključani")
    if (c.status !== "testiranje") {
      throw new ServiceError("invalid", "Ciklus nije u test nedelji")
    }
    const rows = await testRows(tx, c.id, "pocetni")
    const input = buildCycleInput(c, rows)
    const resolved = runEngine(() =>
      resolveMaxes(input.tests, {
        template: c.template,
        elbowMode: c.elbowMode,
        ...(input.previousMaxes ? { previous: input.previousMaxes } : {}),
      })
    )
    assertLockable(resolved)
    const plan = runEngine(() => generateCycle(input))

    const [version] = await tx
      .update(planVersion)
      .set({ engineVersion: plan.engineVersion, inputsHash: plan.inputsHash })
      .where(and(eq(planVersion.cycleId, c.id), eq(planVersion.version, 1)))
      .returning({ id: planVersion.id })
    if (!version) throw new Error(`Ciklus ${c.id} nema plan_version v1`)
    await insertPlanDays(tx, plan.days, {
      cycleId: c.id,
      planVersionId: version.id,
    })
    await writeDerivedRows(
      tx,
      c.id,
      "pocetni",
      resolved.values,
      new Set(rows.map((r) => r.testCode))
    )
    await tx
      .update(cycle)
      .set({
        status: "trening",
        maxesLockedAt: ctx.now,
        engineVersion: plan.engineVersion,
        endDate: plan.endDate,
      })
      .where(eq(cycle.id, c.id))
    return {
      cycleId: c.id,
      engineVersion: plan.engineVersion,
      endDate: plan.endDate,
      days: plan.days.length,
    }
  })
  await audit(
    "maxevi_zakljucani",
    {
      userId,
      ...ctx.meta,
      metadata: {
        cycleId,
        kind: "pocetni",
        days: result.days,
        endDate: result.endDate,
      },
    },
    ctx.db
  )
  return result
}

// ---------------------------------------------------------------------------
// completeRetest, abandonCycle, setNextGoal
// ---------------------------------------------------------------------------

export interface CompleteRetestInput {
  nextGoal: Goal
  elbowMode: boolean
  /** Prvi trening dan novog ciklusa; podrazumevano dan posle retesta (ili danas, ako je kasnije). */
  startDate?: string
}

export interface CompleteRetestResult {
  previousCycleId: string
  cycleId: string
  startDate: string
  firstTrainingDate: string
  endDate: string
  days: number
}

/**
 * Kraj ciklusa posle retesta (TECH §5, DB §5.4): stari ciklus `zavrsen`, novi ciklus sa retest
 * maxevima (`prenet`) bez test nedelje (retest je njegova test nedelja), odmah generisan.
 */
export async function completeRetest(
  userId: string,
  cycleId: string,
  input: CompleteRetestInput,
  context?: ServiceContext
): Promise<CompleteRetestResult> {
  const ctx = resolveContext(context)
  const { db } = ctx
  let old = await getOwnedCycle(db, userId, cycleId)
  old = await syncCycleStatus(db, old, ctx.today)
  if (old.status !== "retest" || !old.endDate) {
    throw new ServiceError("invalid", "Retest još nije počeo")
  }
  const all = await testRows(db, old.id)
  const retest = all.filter((r) => r.kind === "retest")
  if (!retest.some((r) => r.source !== "izvedeno")) {
    throw new ServiceError(
      "invalid",
      "Unesi rezultate retesta pre zaključavanja"
    )
  }
  const oldInputs = parseCycleInputs(old.inputs)

  // Retest maxevi starog ciklusa (isti režim kao stari ciklus).
  const oldResolved = runEngine(() =>
    resolveMaxes(testInputsFromRows(retest), {
      template: old.template,
      elbowMode: old.elbowMode,
      ...(oldInputs.previousMaxes ? { previous: oldInputs.previousMaxes } : {}),
    })
  )
  if (oldResolved.bandRetest.length)
    assertLockable({ ...oldResolved, missing: [] })

  // Preneti rezultati: retest (ne izvedeni); baze koje retest nema ostaju iz starog ciklusa.
  const carriedByCode = new Map<TestCode, TestRowSource>()
  for (const r of all.filter(
    (r) => r.kind === "pocetni" && r.source !== "izvedeno"
  )) {
    carriedByCode.set(r.testCode, r)
  }
  for (const code of Object.keys(oldResolved.values) as TestCode[]) {
    const v = oldResolved.values[code]!
    if (v.source === "izvedeno") continue
    const raw = retest.find((r) => r.testCode === code)?.rawValue ?? v.raw
    carriedByCode.set(code, {
      kind: "pocetni",
      testCode: code,
      rawValue: raw,
      effectiveValue: v.value,
      source: "prenet",
      band: v.band,
    })
  }
  const carried: TestRowSource[] = [...carriedByCode.values()].map((r) => ({
    ...r,
    kind: "pocetni",
    source: "prenet",
  }))

  const template = TEMPLATE_BY_GOAL[input.nextGoal]
  const { schedule: settingsSchedule, settings } = await loadSettings(
    db,
    userId
  )
  const schedule = settingsSchedule ?? old.scheduleSnapshot
  assertSchedule(schedule, input.elbowMode)

  const afterRetest = addDaysIso(old.endDate, 1)
  const firstTraining =
    input.startDate ?? (afterRetest >= ctx.today ? afterRetest : ctx.today)
  if (!isIsoDate(firstTraining))
    throw new ServiceError("invalid", "Datum nije ispravan")
  if (firstTraining < ctx.today) {
    throw new ServiceError("invalid", "Datum početka ne može biti u prošlosti")
  }
  // Kalendar novog ciklusa počinje (virtuelnom) test nedeljom = retestom starog.
  const startDate = addDaysIso(firstTraining, -7)

  const startPhases = input.elbowMode
    ? ((await currentPhases(db, old)) ?? { ...DEFAULT_START_PHASES })
    : null
  const inputs: CycleInputs = {
    cycleOrdinal: (await finishedCycles(db, userId)) + 2,
    settings,
  }
  if (input.elbowMode && startPhases) {
    inputs.startPhases = startPhases
    inputs.tolerated = await loadTolerated(db, userId)
    const prev: Partial<Record<TestCode, number>> = {}
    for (const v of Object.values(oldResolved.values))
      if (v) prev[v.code] = v.value
    inputs.previousMaxes = prev
  }
  const newCycle = {
    goal: input.nextGoal,
    template,
    elbowMode: input.elbowMode,
    startDate,
    scheduleSnapshot: schedule,
    inputs: { ...inputs } as Record<string, unknown>,
  }
  const engineInput = buildCycleInput(newCycle, carried)
  const resolved = runEngine(() =>
    resolveMaxes(engineInput.tests, {
      template,
      elbowMode: input.elbowMode,
      ...(engineInput.previousMaxes
        ? { previous: engineInput.previousMaxes }
        : {}),
    })
  )
  assertLockable(resolved)
  const plan = runEngine(() => generateCycle(engineInput))
  const carriedRows = carried.filter(
    (r) => resolved.values[r.testCode]?.source === "prenet"
  )

  const newId = await db.transaction(async (tx) => {
    const locked = await getOwnedCycle(tx, userId, old.id, { forUpdate: true })
    if (locked.status !== "retest") {
      throw new ServiceError("conflict", "Ciklus je već završen ili prekinut")
    }
    await writeDerivedRows(
      tx,
      old.id,
      "retest",
      oldResolved.values,
      new Set(retest.map((r) => r.testCode))
    )
    await tx
      .update(cycle)
      .set({ status: "zavrsen", completedAt: ctx.now })
      .where(eq(cycle.id, old.id))
    const [created] = await tx
      .insert(cycle)
      .values({
        userId,
        ...newCycle,
        status: "trening",
        trainingWeeks: TRAINING_WEEKS[template],
        startElbowPhase: startPhases?.elbow ?? null,
        startDipsPhase: startPhases?.dips ?? null,
        previousCycleId: old.id,
        engineVersion: plan.engineVersion,
        endDate: plan.endDate,
        maxesLockedAt: ctx.now,
      })
      .returning({ id: cycle.id })
    if (carriedRows.length) {
      await tx.insert(testResult).values(
        carriedRows.map((r) => ({
          cycleId: created.id,
          kind: "pocetni" as const,
          testCode: r.testCode,
          rawValue: r.rawValue,
          effectiveValue: r.effectiveValue,
          source: "prenet" as const,
          band: r.band,
        }))
      )
    }
    await writeDerivedRows(
      tx,
      created.id,
      "pocetni",
      resolved.values,
      new Set(carriedRows.map((r) => r.testCode))
    )
    const [version] = await tx
      .insert(planVersion)
      .values({
        cycleId: created.id,
        version: 1,
        reason: "inicijalno",
        fromDate: firstTraining,
        engineVersion: plan.engineVersion,
        inputsHash: plan.inputsHash,
      })
      .returning({ id: planVersion.id })
    await insertPlanDays(tx, plan.days, {
      cycleId: created.id,
      planVersionId: version.id,
    })
    return created.id
  })

  await audit(
    "maxevi_zakljucani",
    { userId, ...ctx.meta, metadata: { cycleId: old.id, kind: "retest" } },
    db
  )
  await audit(
    "ciklus_kreiran",
    {
      userId,
      ...ctx.meta,
      metadata: {
        cycleId: newId,
        previousCycleId: old.id,
        goal: input.nextGoal,
        template,
        elbowMode: input.elbowMode,
        startDate,
      },
    },
    db
  )
  return {
    previousCycleId: old.id,
    cycleId: newId,
    startDate,
    firstTrainingDate: firstTraining,
    endDate: plan.endDate,
    days: plan.days.length,
  }
}

/** Ručni prekid ciklusa (DB §5.4). Prošli dani i logovi ostaju. */
export async function abandonCycle(
  userId: string,
  cycleId: string,
  context?: ServiceContext
): Promise<void> {
  const ctx = resolveContext(context)
  const rows = await ctx.db
    .update(cycle)
    .set({ status: "prekinut", completedAt: ctx.now })
    .where(
      and(
        eq(cycle.id, cycleId),
        eq(cycle.userId, userId),
        notInArray(cycle.status, [...CLOSED_CYCLE_STATUSES])
      )
    )
    .returning({ id: cycle.id })
  if (!rows.length)
    throw new ServiceError("not_found", "Aktivan ciklus ne postoji")
}

export interface SetNextGoalResult {
  /** Da li su retest dani ponovo upisani (plan je već bio generisan). */
  retestRegenerated: boolean
}

/**
 * Sledeći cilj (PRD F3.3, bira se na kraju deloada): čuva se u `cycle.inputs.next_goal`. Ako je plan
 * već upisan, retest dani se računaju ponovo (`recomputeFrom` od prvog dana retesta), stari se
 * označavaju kao zamenjeni, a novi idu u važeću verziju plana. Posle početka retesta nije moguće.
 */
export async function setNextGoal(
  userId: string,
  cycleId: string,
  nextGoal: Goal,
  context?: ServiceContext
): Promise<SetNextGoalResult> {
  const ctx = resolveContext(context)
  return ctx.db.transaction(async (tx) => {
    const c = await getOwnedCycle(tx, userId, cycleId, { forUpdate: true })
    if ((CLOSED_CYCLE_STATUSES as readonly string[]).includes(c.status)) {
      throw new ServiceError("invalid", "Ciklus je završen")
    }
    const inputs = { ...parseCycleInputs(c.inputs), nextGoal }
    if (!c.maxesLockedAt) {
      await tx
        .update(cycle)
        .set({ inputs: { ...inputs } })
        .where(eq(cycle.id, c.id))
      return { retestRegenerated: false }
    }
    const { retest } = await phaseStarts(tx, c.id)
    if (!retest) throw new Error(`Ciklus ${c.id} nema retest dane`)
    if (ctx.today >= retest) {
      throw new ServiceError(
        "locked",
        "Retest je već počeo, sledeći cilj se bira pri zaključavanju"
      )
    }
    const input = buildCycleInput(c, await testRows(tx, c.id, "pocetni"), {
      nextGoal,
    })
    const history = await phaseHistory(tx, c.id)
    const plan = runEngine(() => recomputeFrom(input, retest, history))
    const days = plan.days.filter((d) => d.weekKind === "retest")
    const [latest] = await tx
      .select({ id: planVersion.id })
      .from(planVersion)
      .where(eq(planVersion.cycleId, c.id))
      .orderBy(desc(planVersion.version))
      .limit(1)
    await tx
      .update(planDay)
      .set({ supersededAt: ctx.now })
      .where(
        and(
          eq(planDay.cycleId, c.id),
          eq(planDay.weekKind, "retest"),
          gte(planDay.date, retest),
          isNull(planDay.supersededAt)
        )
      )
    await insertPlanDays(tx, days, {
      cycleId: c.id,
      planVersionId: latest.id,
    })
    await tx
      .update(cycle)
      .set({ inputs: { ...inputs } })
      .where(eq(cycle.id, c.id))
    return { retestRegenerated: true }
  })
}

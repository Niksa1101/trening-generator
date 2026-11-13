// IDOR (SECURITY_REVIEW.md): svaka grupa server akcija prosleđuje servisu `user.id` iz sesije, a
// servis filtrira po vlasniku. Ovde: tuđ `cycleId` / `planItemId` / `planDayId` / `decisionId` /
// `versionId` je odbijen (`not_found`, bez otkrivanja postojanja) ili ne vraća podatke, i ništa se
// ne upisuje u tuđi ciklus.
import { count, eq } from "drizzle-orm"
import { afterAll, beforeAll, beforeEach, describe, expect, it } from "vitest"

import {
  cycle,
  painLog,
  phaseDecision,
  planVersion,
  setLog,
  testResult,
} from "@/lib/db/schema"
import {
  abandonCycle,
  confirmPhase,
  deleteTestResult,
  dismissPhase,
  getCycleOverview,
  getDay,
  getHistoryCycle,
  getPlanVersionDays,
  getProgress,
  getTestOverview,
  getWeek,
  listPainLogs,
  listPlanVersions,
  lockMaxes,
  type PlanDayView,
  processSync,
  refreshPhaseProposals,
  saveTestResult,
  setDaySkipped,
  setNextGoal,
  upsertPainLog,
  upsertSetLog,
} from "@/server/services"

import {
  at,
  clientId,
  dayCtx,
  FIRST_TRAINING,
  lockedElbow,
  OTHER,
  seedUsers,
  START,
  USER,
} from "../helpers/cycles"
import {
  connectTestDb,
  migrateTestDb,
  testDatabaseUrl,
  truncateAll,
  type TestDbHandle,
} from "../helpers/db"

/** Odbijeno: `not_found` (ili `null`/prazno za čitanja koja ne bacaju). */
async function expectDenied(promise: Promise<unknown>): Promise<void> {
  try {
    const value = await promise
    expect(
      value === null ||
        value === undefined ||
        (Array.isArray(value) && value.length === 0)
    ).toBe(true)
  } catch (error) {
    expect(error).toMatchObject({ code: "not_found" })
  }
}

describe.skipIf(!testDatabaseUrl)("IDOR: tuđi id-jevi (integracija)", () => {
  let handle: TestDbHandle
  const ctx = (today: string) => dayCtx(handle.db, today)

  let cycleId: string
  let day: PlanDayView
  let decisionId: string
  let versionId: string

  beforeAll(async () => {
    handle = connectTestDb()
    await migrateTestDb(handle.db)
  })

  afterAll(async () => {
    await truncateAll(handle.db)
    await handle.close()
  })

  beforeEach(async () => {
    await truncateAll(handle.db)
    await seedUsers(handle.db)
    // Lakat ciklus vlasnika USER (ima i bol log i predloge faza).
    cycleId = await lockedElbow(handle.db)
    const found = await getDay(USER, FIRST_TRAINING, {}, ctx(FIRST_TRAINING))
    if (!found) throw new Error("nema prvog trening dana")
    day = found
    const [d] = await handle.db
      .insert(phaseDecision)
      .values({
        cycleId,
        phaseKind: "L",
        fromPhase: "L0",
        toPhase: "L1",
        decision: "napred",
        evidence: {
          painLogIds: [],
          worst: null,
          windowStart: START,
          trainings: 0,
          reason: "test",
        },
      })
      .returning({ id: phaseDecision.id })
    decisionId = d.id
    const [v] = await handle.db
      .select({ id: planVersion.id })
      .from(planVersion)
      .where(eq(planVersion.cycleId, cycleId))
      .limit(1)
    versionId = v.id
  })

  it("ciklus i testovi (cycle.ts, tests.ts): tuđ cycleId", async () => {
    const c = ctx(FIRST_TRAINING)
    await expectDenied(lockMaxes(OTHER, cycleId, c))
    await expectDenied(abandonCycle(OTHER, cycleId, c))
    await expectDenied(setNextGoal(OTHER, cycleId, "max", c))
    await expectDenied(
      saveTestResult(OTHER, cycleId, { code: "Z", rawValue: 99 }, c)
    )
    await expectDenied(deleteTestResult(OTHER, cycleId, "Z", c))
    await expectDenied(getTestOverview(OTHER, cycleId, c))
    const [{ n }] = await handle.db
      .select({ n: count() })
      .from(testResult)
      .where(eq(testResult.rawValue, 99))
    expect(n).toBe(0)
    const [own] = await handle.db
      .select({ status: cycle.status })
      .from(cycle)
      .where(eq(cycle.id, cycleId))
    expect(own.status).not.toBe("prekinut")
  })

  it("plan i istorija (plan, history): tuđ cycleId / versionId", async () => {
    const c = ctx(FIRST_TRAINING)
    await expectDenied(getCycleOverview(OTHER, { cycleId }, c))
    await expectDenied(getWeek(OTHER, 1, { cycleId }, c))
    await expectDenied(getDay(OTHER, FIRST_TRAINING, { cycleId }, c))
    await expectDenied(getHistoryCycle(OTHER, cycleId, c))
    await expectDenied(listPlanVersions(OTHER, cycleId, c))
    await expectDenied(getPlanVersionDays(OTHER, cycleId, versionId, c))
    await expectDenied(getProgress(OTHER, cycleId, c))
  })

  it("serije (sets.ts, /api/sync): tuđ planItemId / planDayId", async () => {
    const c = ctx(FIRST_TRAINING)
    const item = day.blocks.flatMap((b) => b.items)[0]
    const input = {
      clientId: clientId(),
      planItemId: item.id,
      setIndex: 0,
      done: true,
      clientUpdatedAt: at(1),
    }
    await expectDenied(upsertSetLog(OTHER, input, c))
    await expectDenied(setDaySkipped(OTHER, day.id, true, c))
    const sync = await processSync(
      OTHER,
      [
        {
          type: "set_log",
          clientId: clientId(),
          clientUpdatedAt: at(2).toISOString(),
          payload: { planItemId: item.id, setIndex: 0, done: true },
        },
      ],
      c
    )
    expect(sync.results[0]?.status).toBe("odbijeno")
    const [{ n }] = await handle.db.select({ n: count() }).from(setLog)
    expect(n).toBe(0)
  })

  it("bol i lakat (pain.ts, elbow.ts): tuđ planDayId / cycleId / decisionId", async () => {
    const c = ctx(FIRST_TRAINING)
    await expectDenied(
      upsertPainLog(
        OTHER,
        {
          clientId: clientId(),
          planDayId: day.id,
          moment: "tokom",
          arm: "levi",
          side: "spolja",
          score: 3,
          clientUpdatedAt: at(1),
        },
        c
      )
    )
    await expectDenied(listPainLogs(OTHER, cycleId, c))
    await expectDenied(refreshPhaseProposals(OTHER, cycleId, FIRST_TRAINING, c))
    await expectDenied(confirmPhase(OTHER, decisionId, FIRST_TRAINING, c))
    await expectDenied(dismissPhase(OTHER, decisionId, c))
    const [{ n }] = await handle.db.select({ n: count() }).from(painLog)
    expect(n).toBe(0)
    const [d] = await handle.db
      .select()
      .from(phaseDecision)
      .where(eq(phaseDecision.id, decisionId))
    expect(d.confirmedAt).toBeNull()
    expect(d.dismissedAt).toBeNull()
  })
})

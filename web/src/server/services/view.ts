import { and, eq } from "drizzle-orm"

import {
  cycle,
  testResult,
  toleratedVolume,
  userSettings,
} from "@/lib/db/schema"
import {
  DEFAULT_SCHEDULE,
  type Schedule,
  type TestKind,
} from "@/lib/db/schema/enums"
import type { ElbowPhases, ToleratedVolume } from "@/lib/engine/elbow-policy"
import type { MaxSource, TestCode } from "@/lib/engine/types"
import { nextMondayIso } from "@/lib/format/date"

import { currentPhases } from "./cycle-inputs"
import { findActiveCycle, findPreviousCycle } from "./cycle-status"
import { resolveContext, type ServiceContext } from "./context"
import { cycleSummary, type CycleSummary } from "./today"

// Podaci za prikaz (UI): sačuvani maxevi ciklusa (formula popover, F2.5) i podrazumevane vrednosti
// čarobnjaka (PRD §5). Samo čitanje iz baze; engine se ne poziva.

export interface CycleMaxView {
  code: TestCode
  value: number
  raw: number | null
  source: MaxSource
  band: string | null
}

/** Efektivni maxevi ciklusa (`test_result`) date vrste, uključujući izvedene redove posle zaključavanja. */
export async function getCycleMaxes(
  userId: string,
  cycleId: string,
  kind: TestKind = "pocetni",
  context?: ServiceContext
): Promise<CycleMaxView[]> {
  const { db } = resolveContext(context)
  const rows = await db
    .select({
      code: testResult.testCode,
      value: testResult.effectiveValue,
      raw: testResult.rawValue,
      source: testResult.source,
      band: testResult.band,
    })
    .from(testResult)
    .innerJoin(cycle, eq(cycle.id, testResult.cycleId))
    .where(
      and(
        eq(cycle.userId, userId),
        eq(testResult.cycleId, cycleId),
        eq(testResult.kind, kind)
      )
    )
  return rows
}

export interface WizardDefaults {
  today: string
  /** Podrazumevani početak: sledeći ponedeljak (PRD §3.1). */
  startDate: string
  schedule: Schedule
  tolerated: ToleratedVolume[]
  activeCycle: CycleSummary | null
  /** Lakat: početne faze (F7.2) i da li se nastavlja prethodni lakat ciklus. */
  elbowStart: { phases: ElbowPhases; continued: boolean }
}

export async function getWizardDefaults(
  userId: string,
  context?: ServiceContext
): Promise<WizardDefaults> {
  const ctx = resolveContext(context)
  const { db } = ctx
  const [settings] = await db
    .select({ schedule: userSettings.schedule })
    .from(userSettings)
    .where(eq(userSettings.userId, userId))
    .limit(1)
  const tolerated = await db
    .select()
    .from(toleratedVolume)
    .where(eq(toleratedVolume.userId, userId))
  const active = await findActiveCycle(db, userId)
  const previous = await findPreviousCycle(db, userId)
  const continuedPhases = previous ? await currentPhases(db, previous) : null
  return {
    today: ctx.today,
    startDate: nextMondayIso(ctx.today),
    schedule: settings?.schedule ?? DEFAULT_SCHEDULE,
    tolerated: tolerated
      .map((r) => ({
        exercise: r.exerciseCode as ToleratedVolume["exercise"],
        repsPerSet: r.repsPerSet,
        totalPerSession: r.totalPerSession,
      }))
      .sort((a, b) => a.exercise.localeCompare(b.exercise)),
    activeCycle: active ? cycleSummary(active) : null,
    elbowStart: continuedPhases
      ? { phases: continuedPhases, continued: true }
      : { phases: { elbow: "L0", dips: "P0" }, continued: false },
  }
}

/** Sažetak aktivnog ciklusa (bez lenjog prelaza statusa; za zaglavlja i navigaciju). */
export async function getActiveCycleSummary(
  userId: string,
  context?: ServiceContext
): Promise<CycleSummary | null> {
  const { db } = resolveContext(context)
  const c = await findActiveCycle(db, userId)
  return c ? cycleSummary(c) : null
}

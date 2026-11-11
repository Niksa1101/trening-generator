import { and, asc, eq, isNotNull } from "drizzle-orm"

import type { Db } from "@/lib/db"
import { cycle, phaseDecision, testResult } from "@/lib/db/schema"
import {
  type CycleInput,
  DEFAULT_FIXED_ITEMS,
  type DipsPhase,
  type ElbowPhase,
  type ElbowPhases,
  type FixedItemSettings,
  type Goal,
  type PhaseHistoryEntry,
  TEST_CODES,
  type TestCode,
  type TestInput,
  type ToleratedVolume,
} from "@/lib/engine"

// `cycle.inputs` (jsonb): sve što engine dobija osim rasporeda (schedule_snapshot) i testova
// (test_result). Isti ulaz → isti plan (F3.8), pa se generisanje i preračun grade odavde.

export interface CycleInputs {
  /** Redni broj ciklusa (ABS/HIIT nivo, F8.3). */
  cycleOrdinal: number
  /** Rehab/prehab u trenutku kreiranja (F3.5, F11). */
  settings: FixedItemSettings
  /** Lakat: početne faze (F7.2). */
  startPhases?: ElbowPhases
  /** Lakat: tolerisani volumen (F7.4). */
  tolerated?: ToleratedVolume[]
  /** Lakat: efektivni maxevi prethodnog ciklusa (Sistem 13.3, ⌈0.8 × stari⌉). */
  previousMaxes?: Partial<Record<TestCode, number>>
  /** Sledeći cilj (retest burpi, F3.3); podrazumevano isti cilj. */
  nextGoal?: Goal
}

export type CycleRow = typeof cycle.$inferSelect
export type TestResultRow = typeof testResult.$inferSelect

/** Polja ciklusa koja ulaze u engine. */
export type CycleInputSource = Pick<
  CycleRow,
  | "goal"
  | "template"
  | "elbowMode"
  | "startDate"
  | "scheduleSnapshot"
  | "inputs"
>
/** Polja rezultata testa koja ulaze u engine. */
export type TestRowSource = Pick<
  TestResultRow,
  "kind" | "testCode" | "rawValue" | "effectiveValue" | "source" | "band"
>

export function parseCycleInputs(raw: Record<string, unknown>): CycleInputs {
  const r = raw as Partial<CycleInputs>
  return {
    cycleOrdinal:
      typeof r.cycleOrdinal === "number" && r.cycleOrdinal >= 1
        ? r.cycleOrdinal
        : 1,
    settings: r.settings ?? { ...DEFAULT_FIXED_ITEMS },
    ...(r.startPhases ? { startPhases: r.startPhases } : {}),
    ...(r.tolerated ? { tolerated: r.tolerated } : {}),
    ...(r.previousMaxes ? { previousMaxes: r.previousMaxes } : {}),
    ...(r.nextGoal ? { nextGoal: r.nextGoal } : {}),
  }
}

const codeOrder = (c: TestCode) => TEST_CODES.indexOf(c)

/**
 * Redovi `test_result` jedne vrste → engine `TestInput[]` (stabilan redosled zbog heša).
 * Izvedeni redovi se ne šalju (engine ih ponovo izvodi); preneti nose već efektivnu vrednost.
 */
export function testInputsFromRows(
  rows: readonly TestRowSource[]
): TestInput[] {
  return rows
    .filter(
      (r) =>
        r.source !== "izvedeno" &&
        (r.source === "prenet" || r.rawValue !== null)
    )
    .sort((a, b) => codeOrder(a.testCode) - codeOrder(b.testCode))
    .map((r) =>
      r.source === "prenet"
        ? {
            code: r.testCode,
            value: r.effectiveValue,
            band: r.band,
            carried: true,
          }
        : { code: r.testCode, value: r.rawValue as number, band: r.band }
    )
}

/** Pun ulaz generatora za ciklus (lockMaxes, preračun, promena sledećeg cilja). */
export function buildCycleInput(
  c: CycleInputSource,
  rows: readonly TestRowSource[],
  override: Partial<CycleInputs> = {}
): CycleInput {
  const inputs = { ...parseCycleInputs(c.inputs), ...override }
  return {
    goal: c.goal,
    template: c.template,
    elbowMode: c.elbowMode,
    startDate: c.startDate,
    schedule: c.scheduleSnapshot,
    tests: testInputsFromRows(rows.filter((r) => r.kind === "pocetni")),
    settings: inputs.settings,
    cycleOrdinal: inputs.cycleOrdinal,
    ...(inputs.previousMaxes ? { previousMaxes: inputs.previousMaxes } : {}),
    ...(c.elbowMode && inputs.startPhases
      ? { startPhases: inputs.startPhases }
      : {}),
    ...(c.elbowMode && inputs.tolerated ? { tolerated: inputs.tolerated } : {}),
    ...(inputs.nextGoal ? { nextGoal: inputs.nextGoal } : {}),
  }
}

/** Potvrđene promene faza ciklusa (DB §3.7) → istorija za `recomputeFrom`. */
export async function phaseHistory(
  db: Db,
  cycleId: string
): Promise<PhaseHistoryEntry[]> {
  const rows = await db
    .select({
      kind: phaseDecision.phaseKind,
      to: phaseDecision.toPhase,
      from: phaseDecision.effectiveFrom,
    })
    .from(phaseDecision)
    .where(
      and(
        eq(phaseDecision.cycleId, cycleId),
        isNotNull(phaseDecision.confirmedAt),
        isNotNull(phaseDecision.effectiveFrom)
      )
    )
    .orderBy(asc(phaseDecision.confirmedAt))
  return rows.map((r) =>
    r.kind === "L"
      ? {
          kind: "L",
          phase: r.to as ElbowPhase,
          effectiveFrom: r.from as string,
        }
      : { kind: "P", phase: r.to as DipsPhase, effectiveFrom: r.from as string }
  )
}

/**
 * Trenutne faze ciklusa: `to_phase` poslednje potvrđene odluke svake vrste, inače početne
 * (DB §3.7). Null za ciklus van lakat režima.
 */
export async function currentPhases(
  db: Db,
  c: CycleRow
): Promise<ElbowPhases | null> {
  if (!c.elbowMode || !c.startElbowPhase || !c.startDipsPhase) return null
  const out: ElbowPhases = { elbow: c.startElbowPhase, dips: c.startDipsPhase }
  for (const h of await phaseHistory(db, c.id)) {
    if (h.kind === "L") out.elbow = h.phase
    else out.dips = h.phase
  }
  return out
}

import { and, asc, desc, eq, gte, inArray, isNull, max } from "drizzle-orm"

import type { Db } from "@/lib/db"
import {
  cycle,
  painLog,
  phaseDecision,
  planBlock,
  planDay,
  planItem,
  planVersion,
  setLog,
  testResult,
} from "@/lib/db/schema"
import type { PhaseDecisionEvidence } from "@/lib/db/schema/elbow"
import type { PhaseDecisionKind, PhaseKind } from "@/lib/db/schema/enums"
import {
  cycleCalendar,
  type DipsPhase,
  type ElbowPhase,
  type ElbowPhases,
  type ExerciseCode,
  type PainLogEntry,
  type PhaseHistoryEntry,
  type PhaseProposal,
  type ProjectedPhases,
  projectionTable,
  projectPhases,
  proposePhase,
  recomputeFrom,
} from "@/lib/engine"
import { addDaysIso } from "@/lib/format/date"
import { auditOrThrow } from "@/lib/security/audit"

import {
  buildCycleInput,
  currentPhases,
  type CycleRow,
  phaseHistory,
} from "./cycle-inputs"
import { findActiveCycle, getOwnedCycle } from "./cycle-status"
import { resolveContext, type ServiceContext } from "./context"
import { runEngine, ServiceError } from "./errors"
import { insertPlanDays } from "./plan-mapper"
import { listTolerated } from "./settings"
import { CYCLE_READ_ONLY } from "./sets"
import { cycleSummary, type CycleSummary } from "./today"

// Lakat faze (PRD F7.8–F7.9, DB §3.7, §5.2): predlozi iz bol loga (`proposePhase`), potvrda sa
// preračunom budućih dana u jednoj transakciji i pregled stanja (trenutne faze, projekcija, istorija).

/** `phase_decision.evidence`: id-jevi unosa + najgori trening, prozor i obrazloženje (F7.8). */
export interface ProposalEvidence extends PhaseDecisionEvidence {
  painLogIds: string[]
  worst: PhaseProposal["worst"]
  windowStart: string
  trainings: number
  reason: string
}

export interface PhaseDecisionView {
  id: string
  cycleId: string
  kind: PhaseKind
  from: string
  to: string
  decision: PhaseDecisionKind
  /** Obrazloženje na srpskom (F7.8). */
  reason: string
  evidence: ProposalEvidence
  proposedAt: string
  confirmedAt: string | null
  dismissedAt: string | null
  effectiveFrom: string | null
}

type DecisionRow = typeof phaseDecision.$inferSelect

function decisionView(r: DecisionRow): PhaseDecisionView {
  const evidence = r.evidence as ProposalEvidence
  return {
    id: r.id,
    cycleId: r.cycleId,
    kind: r.phaseKind,
    from: r.fromPhase,
    to: r.toPhase,
    decision: r.decision,
    reason: typeof evidence.reason === "string" ? evidence.reason : "",
    evidence,
    proposedAt: r.proposedAt.toISOString(),
    confirmedAt: r.confirmedAt?.toISOString() ?? null,
    dismissedAt: r.dismissedAt?.toISOString() ?? null,
    effectiveFrom: r.effectiveFrom,
  }
}

const isOpen = (r: DecisionRow) => !r.confirmedAt && !r.dismissedAt

const isClosed = (c: CycleRow) =>
  c.status === "zavrsen" || c.status === "prekinut"

function startPhasesOf(c: CycleRow): ElbowPhases {
  return {
    elbow: c.startElbowPhase ?? "L0",
    dips: c.startDipsPhase ?? "P0",
  }
}

/** Isti predlog (odluka, faze i dokaz): ne ponavlja se posle odbacivanja ili potvrde. */
function sameProposal(r: DecisionRow, p: PhaseProposal): boolean {
  const ids = [...((r.evidence as ProposalEvidence).painLogIds ?? [])].sort()
  const next = [...p.evidence].sort()
  return (
    r.decision === p.decision &&
    r.fromPhase === p.from &&
    r.toPhase === p.to &&
    ids.length === next.length &&
    ids.every((id, i) => id === next[i])
  )
}

function evidenceOf(p: PhaseProposal): ProposalEvidence {
  return {
    painLogIds: [...p.evidence],
    worst: p.worst,
    windowStart: p.windowStart,
    trainings: p.trainings,
    reason: p.reason,
  }
}

/** `pain_log` ciklusa + datum treninga → ulaz pravila bola. */
async function painEntries(db: Db, cycleId: string): Promise<PainLogEntry[]> {
  const rows = await db
    .select({ log: painLog, date: planDay.date })
    .from(painLog)
    .innerJoin(planDay, eq(planDay.id, painLog.planDayId))
    .where(eq(painLog.cycleId, cycleId))
    .orderBy(asc(planDay.date), asc(painLog.id))
  return rows.map((r) => ({
    id: r.log.id,
    planDayId: r.log.planDayId,
    date: r.date,
    moment: r.log.moment,
    arm: r.log.arm,
    side: r.log.side,
    score: r.log.score,
    exerciseCode: (r.log.exerciseCode as ExerciseCode | null) ?? null,
  }))
}

// ---------------------------------------------------------------------------
// refreshPhaseProposals
// ---------------------------------------------------------------------------

/**
 * Predlozi faza iz bol loga (F7.8): `proposePhase` za L i P, pa najviše jedan otvoren predlog po
 * vrsti (`phase_decision_one_open`). Otvoren predlog se ažurira kad se dokaz promeni, a briše kad
 * pravilo više ništa ne predlaže (nije bio odluka). Predlog identičan poslednjem odbačenom ili
 * potvrđenom iste vrste se ne pravi ponovo. `ponovi` (i "nazad" iz L0/P0) se upisuje kao predlog:
 * potvrda pravi novo sidro faze i resetuje projekciju (D46-server).
 */
export async function refreshPhaseProposals(
  userId: string,
  cycleId: string,
  today?: string,
  context?: ServiceContext
): Promise<PhaseDecisionView[]> {
  const ctx = resolveContext({ ...context, ...(today ? { today } : {}) })
  return ctx.db.transaction(async (tx) => {
    const c = await getOwnedCycle(tx, userId, cycleId, { forUpdate: true })
    if (!c.elbowMode) return []
    const decisions = await tx
      .select()
      .from(phaseDecision)
      .where(eq(phaseDecision.cycleId, c.id))
      .orderBy(asc(phaseDecision.proposedAt))
    if (isClosed(c)) return decisions.filter(isOpen).map(decisionView)

    const entries = await painEntries(tx, c.id)
    const history = await phaseHistory(tx, c.id)
    const next = runEngine(() =>
      proposePhase(entries, history, ctx.today, {
        startDate: c.startDate,
        startPhases: startPhasesOf(c),
      })
    )

    for (const kind of ["L", "P"] as const) {
      const p = next.find((x) => x.kind === kind)
      const ofKind = decisions.filter((d) => d.phaseKind === kind)
      const open = ofKind.find(isOpen)
      if (!p) {
        if (open)
          await tx.delete(phaseDecision).where(eq(phaseDecision.id, open.id))
        continue
      }
      if (open) {
        if (sameProposal(open, p)) continue
        await tx
          .update(phaseDecision)
          .set({
            fromPhase: p.from,
            toPhase: p.to,
            decision: p.decision,
            evidence: evidenceOf(p),
            proposedAt: ctx.now,
          })
          .where(eq(phaseDecision.id, open.id))
        continue
      }
      const lastClosed = ofKind
        .filter((d) => !isOpen(d))
        .sort(
          (a, b) =>
            (b.confirmedAt ?? b.dismissedAt ?? b.proposedAt).getTime() -
            (a.confirmedAt ?? a.dismissedAt ?? a.proposedAt).getTime()
        )[0]
      if (lastClosed && sameProposal(lastClosed, p)) continue
      await tx.insert(phaseDecision).values({
        cycleId: c.id,
        phaseKind: kind,
        fromPhase: p.from,
        toPhase: p.to,
        decision: p.decision,
        evidence: evidenceOf(p),
        proposedAt: ctx.now,
      })
    }

    const open = await tx
      .select()
      .from(phaseDecision)
      .where(
        and(
          eq(phaseDecision.cycleId, c.id),
          isNull(phaseDecision.confirmedAt),
          isNull(phaseDecision.dismissedAt)
        )
      )
      .orderBy(asc(phaseDecision.phaseKind))
    return open.map(decisionView)
  })
}

// ---------------------------------------------------------------------------
// getElbowState
// ---------------------------------------------------------------------------

export interface ProjectionRow {
  weekStart: string
  weekKind: string
  elbow: ElbowPhase
  dips: DipsPhase
}

export interface ElbowState {
  cycle: CycleSummary
  /** Trenutne faze (DB §3.7): poslednja potvrđena odluka svake vrste, inače početne. */
  current: ElbowPhases
  /** Projektovane faze na današnji dan (2 trening nedelje po fazi, D37-engine). */
  projected: ProjectedPhases
  /** Otvoreni predlozi (najviše jedan po vrsti) sa obrazloženjem. */
  proposals: PhaseDecisionView[]
  /** Projekcija po nedeljama ciklusa (prikaz F4.3 / F7). */
  projection: ProjectionRow[]
  /** Potvrđene i odbačene odluke, najnovije prve. */
  history: PhaseDecisionView[]
}

/**
 * Stanje lakat režima aktivnog (ili zadatog) ciklusa; null van lakat režima. Za aktivan ciklus
 * prvo osvežava predloge (`refreshPhaseProposals`), pa ga `/lakat` i baner na "Danas" čitaju direktno.
 */
export async function getElbowState(
  userId: string,
  cycleId?: string,
  context?: ServiceContext
): Promise<ElbowState | null> {
  const ctx = resolveContext(context)
  const { db } = ctx
  const c = cycleId
    ? await getOwnedCycle(db, userId, cycleId)
    : await findActiveCycle(db, userId)
  if (!c?.elbowMode) return null
  // Predlog zavisi i od datuma (≥ 14 dana u fazi), pa se osvežava pri svakom čitanju.
  if (!isClosed(c)) await refreshPhaseProposals(userId, c.id, undefined, ctx)
  const current = (await currentPhases(db, c)) ?? startPhasesOf(c)
  const history: PhaseHistoryEntry[] = await phaseHistory(db, c.id)
  const calendar = cycleCalendar({
    goal: c.goal,
    template: c.template,
    startDate: c.startDate,
    elbowMode: true,
  }).map((w) => ({ weekStart: w.startDate, weekKind: w.weekKind }))
  const projectionInput = {
    start: startPhasesOf(c),
    trainingStart: addDaysIso(c.startDate, 7),
    history,
    calendar,
  }
  const decisions = await db
    .select()
    .from(phaseDecision)
    .where(eq(phaseDecision.cycleId, c.id))
    .orderBy(desc(phaseDecision.proposedAt))
  return {
    cycle: cycleSummary(c),
    current,
    projected: runEngine(() => projectPhases(projectionInput, ctx.today)),
    proposals: decisions
      .filter(isOpen)
      .sort((a, b) => a.phaseKind.localeCompare(b.phaseKind))
      .map(decisionView),
    projection: runEngine(() => projectionTable(projectionInput)),
    history: decisions.filter((d) => !isOpen(d)).map(decisionView),
  }
}

// ---------------------------------------------------------------------------
// confirmPhase / dismissPhase
// ---------------------------------------------------------------------------

/**
 * Prvi dan preračuna (DB §5.2 korak 2): najraniji važeći dan `>= danas` sa `status = 'planiran'`,
 * bez `set_log` (i bez `pain_log`), i posle svakog već započetog dana `>= danas` (ako je korisnik
 * trenirao unapred, ti dani se ne zamenjuju). Null = nema budućih nezapočetih dana.
 */
export async function recomputeFromDate(
  db: Db,
  cycleId: string,
  today: string
): Promise<string | null> {
  const days = await db
    .select({ id: planDay.id, date: planDay.date, status: planDay.status })
    .from(planDay)
    .where(
      and(
        eq(planDay.cycleId, cycleId),
        isNull(planDay.supersededAt),
        gte(planDay.date, today)
      )
    )
    .orderBy(asc(planDay.date))
  if (!days.length) return null
  const ids = days.map((d) => d.id)
  const withSets = await db
    .selectDistinct({ id: planBlock.planDayId })
    .from(setLog)
    .innerJoin(planItem, eq(planItem.id, setLog.planItemId))
    .innerJoin(planBlock, eq(planBlock.id, planItem.planBlockId))
    .where(inArray(planBlock.planDayId, ids))
  const withPain = await db
    .selectDistinct({ id: painLog.planDayId })
    .from(painLog)
    .where(inArray(painLog.planDayId, ids))
  const touched = new Set([
    ...withSets.map((r) => r.id),
    ...withPain.map((r) => r.id),
  ])
  const started = days.filter(
    (d) => d.status !== "planiran" || touched.has(d.id)
  )
  const lastStarted = started.length ? started[started.length - 1].date : null
  const first = days.find(
    (d) =>
      d.status === "planiran" &&
      !touched.has(d.id) &&
      (lastStarted === null || d.date > lastStarted)
  )
  return first?.date ?? null
}

export interface ConfirmPhaseResult {
  decisionId: string
  kind: PhaseKind
  from: string
  to: string
  decision: PhaseDecisionKind
  /** Prvi preračunati dan (`phase_decision.effective_from`, `plan_version.from_date`). */
  effectiveFrom: string
  planVersionId: string
  version: number
  days: number
  endDate: string
}

/**
 * Potvrda predloga (F7.9, DB §5.2) u jednoj transakciji: (1) odluka potvrđena sa `effective_from`,
 * (2) `$from` = `recomputeFromDate`, (3) nova `plan_version` (`promena_faze`), (4) `superseded_at`
 * na važećim danima `>= $from`, (5) novi dani iz `recomputeFrom` sa istorijom potvrđenih faza,
 * (6) `cycle.end_date`, (7) audit `faza_potvrdjena`. Tolerisani volumen se čita iz podešavanja i
 * upisuje u `cycle.inputs` (F7.4, F11). Prošli dani, `set_log` i `pain_log` se ne diraju.
 */
export async function confirmPhase(
  userId: string,
  decisionId: string,
  today?: string,
  context?: ServiceContext
): Promise<ConfirmPhaseResult> {
  const ctx = resolveContext({ ...context, ...(today ? { today } : {}) })
  return ctx.db.transaction(async (tx) => {
    const [owned] = await tx
      .select({ cycleId: phaseDecision.cycleId })
      .from(phaseDecision)
      .innerJoin(cycle, eq(cycle.id, phaseDecision.cycleId))
      .where(and(eq(phaseDecision.id, decisionId), eq(cycle.userId, userId)))
      .limit(1)
    if (!owned) throw new ServiceError("not_found", "Predlog ne postoji")
    const c = await getOwnedCycle(tx, userId, owned.cycleId, {
      forUpdate: true,
    })
    const [d] = await tx
      .select()
      .from(phaseDecision)
      .where(eq(phaseDecision.id, decisionId))
      .limit(1)
      .for("update")
    if (!d || !isOpen(d))
      throw new ServiceError("conflict", "Predlog je već potvrđen ili odbačen")
    if (isClosed(c)) throw new ServiceError("locked", CYCLE_READ_ONLY)
    if (!c.elbowMode || !c.maxesLockedAt) {
      throw new ServiceError(
        "invalid",
        "Plan još nije generisan, potvrdi predlog posle zaključavanja maxeva"
      )
    }

    // Zaključaj važeće buduće dane: upis serije/bola čeka, pa vidi zamenjen dan.
    await tx
      .select({ id: planDay.id })
      .from(planDay)
      .where(
        and(
          eq(planDay.cycleId, c.id),
          isNull(planDay.supersededAt),
          gte(planDay.date, ctx.today)
        )
      )
      .for("update")
    const from = await recomputeFromDate(tx, c.id, ctx.today)
    if (!from) {
      throw new ServiceError(
        "invalid",
        "Nema budućih nezapočetih dana za preračun plana"
      )
    }

    const tolerated = await listTolerated(userId, { ...ctx, db: tx })
    const toleratedInput = tolerated.map((t) => ({
      exercise: t.exercise,
      repsPerSet: t.repsPerSet,
      totalPerSession: t.totalPerSession,
    }))
    const inputs = { ...c.inputs, tolerated: toleratedInput }
    const rows = await tx
      .select()
      .from(testResult)
      .where(and(eq(testResult.cycleId, c.id), eq(testResult.kind, "pocetni")))
    const input = buildCycleInput({ ...c, inputs }, rows)
    const entry: PhaseHistoryEntry =
      d.phaseKind === "L"
        ? { kind: "L", phase: d.toPhase as ElbowPhase, effectiveFrom: from }
        : { kind: "P", phase: d.toPhase as DipsPhase, effectiveFrom: from }
    const history = [...(await phaseHistory(tx, c.id)), entry]
    const plan = runEngine(() => recomputeFrom(input, from, history))

    await tx
      .update(phaseDecision)
      .set({ confirmedAt: ctx.now, effectiveFrom: from })
      .where(eq(phaseDecision.id, d.id))
    const [{ last }] = await tx
      .select({ last: max(planVersion.version) })
      .from(planVersion)
      .where(eq(planVersion.cycleId, c.id))
    const version = (last ?? 0) + 1
    const [created] = await tx
      .insert(planVersion)
      .values({
        cycleId: c.id,
        version,
        reason: "promena_faze",
        fromDate: from,
        engineVersion: plan.engineVersion,
        inputsHash: plan.inputsHash,
        phaseDecisionId: d.id,
      })
      .returning({ id: planVersion.id })
    await tx
      .update(planDay)
      .set({ supersededAt: ctx.now })
      .where(
        and(
          eq(planDay.cycleId, c.id),
          gte(planDay.date, from),
          isNull(planDay.supersededAt)
        )
      )
    await insertPlanDays(tx, plan.days, {
      cycleId: c.id,
      planVersionId: created.id,
    })
    await tx
      .update(cycle)
      .set({ endDate: plan.endDate, inputs })
      .where(eq(cycle.id, c.id))
    await auditOrThrow(
      "faza_potvrdjena",
      {
        userId,
        ...ctx.meta,
        metadata: {
          cycleId: c.id,
          decisionId: d.id,
          kind: d.phaseKind,
          from: d.fromPhase,
          to: d.toPhase,
          decision: d.decision,
          effectiveFrom: from,
          version,
        },
      },
      tx
    )
    return {
      decisionId: d.id,
      kind: d.phaseKind,
      from: d.fromPhase,
      to: d.toPhase,
      decision: d.decision,
      effectiveFrom: from,
      planVersionId: created.id,
      version,
      days: plan.days.length,
      endDate: plan.endDate,
    }
  })
}

/** Odbacivanje predloga (F7.9): plan ostaje, isti predlog se ne ponavlja dok se dokaz ne promeni. */
export async function dismissPhase(
  userId: string,
  decisionId: string,
  context?: ServiceContext
): Promise<void> {
  const ctx = resolveContext(context)
  const owned = ctx.db
    .select({ id: cycle.id })
    .from(cycle)
    .where(eq(cycle.userId, userId))
  const rows = await ctx.db
    .update(phaseDecision)
    .set({ dismissedAt: ctx.now })
    .where(
      and(
        eq(phaseDecision.id, decisionId),
        inArray(phaseDecision.cycleId, owned),
        isNull(phaseDecision.confirmedAt),
        isNull(phaseDecision.dismissedAt)
      )
    )
    .returning({ id: phaseDecision.id })
  if (!rows.length)
    throw new ServiceError("not_found", "Otvoren predlog ne postoji")
}

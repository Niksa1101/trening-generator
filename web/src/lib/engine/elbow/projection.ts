// Projekcija L/P faza po nedeljama (TECH §4.4, PRD F7.2, F7.10–F7.11; D37-engine).
// Iz početnih faza i potvrđene istorije: svaka faza traje PHASE_MIN_WEEKS trening nedelja, pa
// sledeća (bez skokova). Potvrđena promena je novo sidro od `effectiveFrom`. Broje se samo
// `trening` nedelje koje počinju na dan sidra ili posle njega (lakat deload, deload i retest
// zamrzavaju projekciju). Posle L4 / P4 faza ostaje, a broj nedelja u fazi raste (L4 plafon do 100%).

import { addDays, diffDays, toDayNumber } from "../calendar"
import type { ElbowPhases, PhaseHistoryEntry } from "../elbow-policy"
import { DIPS_PHASES, type DipsPhase, ELBOW_PHASES, type ElbowPhase, type WeekKind } from "../types"
import { PHASE_MIN_WEEKS } from "./phases"

export interface ProjectionWeek {
  weekStart: string
  weekKind: WeekKind
}

export interface ProjectionInput {
  start: ElbowPhases
  /** Prvi dan prve trening nedelje (sidro početnih faza). */
  trainingStart: string
  history: readonly PhaseHistoryEntry[]
  /** Nedelje ciklusa; bez kalendara svaka nedelja od `trainingStart` se broji kao trening. */
  calendar?: readonly ProjectionWeek[]
}

export interface ProjectedPhase<P> {
  phase: P
  /** Nedelja u fazi (0 = prva). */
  weekInPhase: number
  /** Sidro (početak potvrđene faze). */
  anchor: string
  anchorPhase: P
}

export interface ProjectedPhases {
  elbow: ProjectedPhase<ElbowPhase>
  dips: ProjectedPhase<DipsPhase>
}

interface Anchor<P> {
  phase: P
  from: string
}

function lastAnchor<P>(anchors: readonly Anchor<P>[], date: string): Anchor<P> {
  let out: Anchor<P> | null = null
  for (const a of anchors) {
    // Kod istog datuma važi kasniji unos (kao `phasesAt`).
    if (a.from <= date && (out === null || a.from >= out.from)) out = a
  }
  return out ?? anchors[0]
}

/** Početak nedelje kojoj `date` pripada (po kalendaru ili po 7 dana od `trainingStart`). */
function weekStartOf(input: ProjectionInput, date: string): string {
  if (input.calendar?.length) {
    let ws = input.calendar[0].weekStart
    for (const w of input.calendar) if (w.weekStart <= date) ws = w.weekStart
    return ws
  }
  const d = diffDays(input.trainingStart, date)
  return addDays(input.trainingStart, Math.floor(d / 7) * 7)
}

/** Broj trening nedelja sa početkom u [from, before). */
function countedWeeks(input: ProjectionInput, from: string, before: string): number {
  if (input.calendar?.length) {
    return input.calendar.filter((w) => w.weekKind === "trening" && w.weekStart >= from && w.weekStart < before).length
  }
  let n = 0
  for (let ws = input.trainingStart; ws < before; ws = addDays(ws, 7)) if (ws >= from) n++
  return n
}

function project<P extends string>(
  order: readonly P[],
  anchors: readonly Anchor<P>[],
  input: ProjectionInput,
  date: string
): ProjectedPhase<P> {
  const a = lastAnchor(anchors, date)
  const weeks = countedWeeks(input, a.from, weekStartOf(input, date))
  const start = order.indexOf(a.phase)
  const steps = Math.min(order.length - 1 - start, Math.floor(weeks / PHASE_MIN_WEEKS))
  return {
    phase: order[start + steps],
    weekInPhase: weeks - steps * PHASE_MIN_WEEKS,
    anchor: a.from || input.trainingStart,
    anchorPhase: a.phase,
  }
}

/** Projektovane faze na dan `date` (lakat deload `min(L, L1)` primenjuje politika). */
export function projectPhases(input: ProjectionInput, date: string): ProjectedPhases {
  toDayNumber(input.trainingStart)
  // Početno sidro je pre svake potvrđene promene (i one iz test nedelje); nedelje se broje od početka.
  const elbowAnchors: Anchor<ElbowPhase>[] = [{ phase: input.start.elbow, from: "" }]
  const dipsAnchors: Anchor<DipsPhase>[] = [{ phase: input.start.dips, from: "" }]
  for (const h of input.history) {
    if (h.kind === "L") elbowAnchors.push({ phase: h.phase, from: h.effectiveFrom })
    else dipsAnchors.push({ phase: h.phase, from: h.effectiveFrom })
  }
  return {
    elbow: project(ELBOW_PHASES, elbowAnchors, input, date),
    dips: project(DIPS_PHASES, dipsAnchors, input, date),
  }
}

/** Projekcija po nedeljama kalendara (za prikaz F4.3): faze prvog dana svake nedelje. */
export function projectionTable(
  input: ProjectionInput & { calendar: readonly ProjectionWeek[] }
): { weekStart: string; weekKind: WeekKind; elbow: ElbowPhase; dips: DipsPhase }[] {
  return input.calendar.map((w) => {
    const p = projectPhases(input, w.weekStart)
    const elbow =
      w.weekKind === "lakat_deload" && ELBOW_PHASES.indexOf(p.elbow.phase) > 1 ? "L1" : p.elbow.phase
    return { weekStart: w.weekStart, weekKind: w.weekKind, elbow, dips: p.dips.phase }
  })
}

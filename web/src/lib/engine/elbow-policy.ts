// Ulazna tačka lakat režima za `generate.ts` (PRD F7, Sistem 13; D32-engine).
// Generator ne zna pravila L/P faza: za svaki dan pita politiku za faze, modifikatore bloka
// (I plafon, V, pauze, zamene), transformaciju šablonskog dana (zabrane) i opcije rasporeda.
// Podrazumevana politika van lakat režima je identitet. Lakat modul (`elbow/`) daje pravu
// politiku kroz `ElbowPolicyFactory` (projekcija faza 2 ned./fazi, tabele 13.2, zamene 13.5–13.6);
// `basicElbowPolicy` ostaje kao jednostavna politika bez pravila (testovi, poređenje).

import type { BlockModifiers } from "./blocks"
import {
  type BlockSpec,
  type DayRole,
  type DipsPhase,
  ELBOW_PHASES,
  type ElbowPhase,
  type ExerciseCode,
  type GeneratedBlock,
  type MaxTable,
  type ScheduleDay,
  type TemplateDay,
  type TemplateId,
  type WeekKind,
} from "./types"

export interface ElbowPhases {
  elbow: ElbowPhase
  dips: DipsPhase
}

/** Potvrđena promena faze (DB `phase_decision`), važi od `effectiveFrom` (uključivo). */
export type PhaseHistoryEntry =
  | { kind: "L"; phase: ElbowPhase; effectiveFrom: string }
  | { kind: "P"; phase: DipsPhase; effectiveFrom: string }

/** Nedelja kalendara ciklusa za koju se pitaju faze. */
export interface ElbowWeekContext {
  template: TemplateId
  /** 0 = test, 1… kalendarske nedelje posle test nedelje (kao `plan_day.week_index`). */
  weekIndex: number
  weekKind: WeekKind
  /** Nedelja šablona (trening i lakat deload), deload 1/2, null za test/retest. */
  templateWeek: number | null
  /** Redni broj trening nedelje šablona (0…), null van trening/lakat deload nedelja. */
  trainingOrdinal: number | null
  /** Prvi dan nedelje (`YYYY-MM-DD`). */
  weekStart: string
}

export interface ElbowDayContext extends ElbowWeekContext {
  date: string
  weekday: ScheduleDay
  role: DayRole
  /** Upper/noge slot (1…). */
  slot: number
  templateDay: number
  /** Faze koje je politika dala za ovaj dan. */
  phases: ElbowPhases
}

export interface ElbowScheduleOptions {
  /** L0–L2: slot 3 samo EMOM ≥ 60s (Sistem 13.7). */
  elbowSlot3EmomOnly?: boolean
}

/**
 * Proširenje dana (koraci 5–12) sa modifikatorima po bloku; `generate.ts` ga daje politici.
 * `modsFor(position, spec)` se spaja sa plafonom slota (`composeModifiers`).
 */
export type DayExpander = (
  modsFor: (position: number, spec: BlockSpec) => Partial<BlockModifiers>
) => GeneratedBlock[]

export interface ElbowPolicy {
  readonly enabled: boolean
  /**
   * Faze za dan (L i P). `null` van lakat režima. Lakat deload nedelja (F7.10) vraća L1 modifikatore
   * kroz faze koje politika ovde odluči (podrazumevano `min(trenutna, L1)`).
   */
  phasesFor(week: ElbowWeekContext, date: string): ElbowPhases | null
  /** Opcije mapiranja nedelje (poziva se jednom po nedelji, sa fazama prvog dana nedelje). */
  scheduleOptions(week: ElbowWeekContext, phases: ElbowPhases | null): ElbowScheduleOptions
  /** Zabrane i strukturne izmene šablonskog dana pre proširenja (AZ/MAX/top/myo, EMOM < 60s…). */
  transformDay(day: TemplateDay, ctx: ElbowDayContext): TemplateDay
  /** Modifikatori bloka (koraci 6, 7, 9, 10). Spajaju se sa plafonom slota (`composeModifiers`). */
  modifiers(ctx: ElbowDayContext): Partial<BlockModifiers>
  /** Najmanji EMOM interval (s) posle faktora pauze; null = bez ograničenja (L0–L1: 60). */
  minEmomIntervalSec(ctx: ElbowDayContext): number | null
  /**
   * Opciono: proširenje dana pod kontrolom politike (tolerisano ukupno, rast ≤ 15%/ned.).
   * Bez njega `generate.ts` radi `expand(() => modifiers(ctx))`. Poziva se hronološki.
   */
  expandDay?(ctx: ElbowDayContext, specs: readonly BlockSpec[], expand: DayExpander): GeneratedBlock[]
}

/** Ulaz koji fabrika dobija (podskup `CycleInput`, bez zavisnosti od `generate.ts`). */
export interface ElbowPolicyInput {
  elbowMode: boolean
  startPhases?: ElbowPhases
  tolerated?: readonly ToleratedVolume[]
  /** Efektivni maxevi ciklusa (zamene od S kad nema P, tolerisano po seriji, zgib < 8). */
  maxes?: MaxTable
  /** Prvi dan prve trening nedelje (sidro početnih faza za projekciju). */
  trainingStart?: string
  /** Nedelje kalendara (projekcija broji samo `trening` nedelje). */
  calendar?: readonly { weekStart: string; weekKind: WeekKind }[]
}

/** PRD F7.4: tolerisani (bezbolni) volumen po vežbi. */
export interface ToleratedVolume {
  exercise: ExerciseCode
  repsPerSet?: number | null
  totalPerSession?: number | null
}

export type ElbowPolicyFactory = (
  input: ElbowPolicyInput,
  history: readonly PhaseHistoryEntry[]
) => ElbowPolicy

/** Van lakat režima: identitet. */
export const NO_ELBOW_POLICY: ElbowPolicy = Object.freeze({
  enabled: false,
  phasesFor: () => null,
  scheduleOptions: () => ({}),
  transformDay: (day: TemplateDay) => day,
  modifiers: () => ({}),
  minEmomIntervalSec: () => null,
})

/** PRD F7.2 / D5: lakat režim kreće od L0 i P0. */
export const DEFAULT_START_PHASES: Readonly<ElbowPhases> = Object.freeze({
  elbow: "L0",
  dips: "P0",
})

/** Faze koje važe na `date`: početne + poslednja potvrđena promena svake vrste (`effectiveFrom <= date`). */
export function phasesAt(
  start: ElbowPhases,
  history: readonly PhaseHistoryEntry[],
  date: string
): ElbowPhases {
  const out: ElbowPhases = { ...start }
  const from = { L: "", P: "" }
  for (const h of history) {
    // ISO datumi se porede leksikografski; kod istog datuma važi kasniji unos.
    if (h.effectiveFrom > date || h.effectiveFrom < from[h.kind]) continue
    from[h.kind] = h.effectiveFrom
    if (h.kind === "L") out.elbow = h.phase
    else out.dips = h.phase
  }
  return out
}

const minElbow = (a: ElbowPhase, b: ElbowPhase): ElbowPhase =>
  ELBOW_PHASES.indexOf(a) <= ELBOW_PHASES.indexOf(b) ? a : b

/**
 * Osnovna lakat politika (bez pravila 13.2–13.6): faze = početne + potvrđena istorija,
 * lakat deload = `min(faza, L1)`, modifikatori identitet. Lakat modul je zamenjuje pravom
 * politikom (projekcija faza, V/I/pauze, zamene, zabrane, slot 3 EMOM).
 */
export function basicElbowPolicy(
  input: ElbowPolicyInput,
  history: readonly PhaseHistoryEntry[]
): ElbowPolicy {
  if (!input.elbowMode) return NO_ELBOW_POLICY
  const start = input.startPhases ?? DEFAULT_START_PHASES
  return {
    enabled: true,
    phasesFor(week, date) {
      const p = phasesAt(start, history, date)
      return {
        elbow: week.weekKind === "lakat_deload" ? minElbow(p.elbow, "L1") : p.elbow,
        dips: p.dips,
      }
    },
    scheduleOptions: () => ({}),
    transformDay: (day) => day,
    modifiers: () => ({}),
    minEmomIntervalSec: () => null,
  }
}

// Podrazumevana fabrika (`defaultElbowPolicyFactory`) je prava lakat politika u `elbow/policy.ts`.

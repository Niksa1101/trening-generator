// Pravilo bola (Sistem 13.4, 13.6; PRD F7.7–F7.8; TECH §4.6; D39-engine).
//  - prozor: od poslednje potvrđene promene te vrste (ili početka ciklusa) do `today`,
//  - po treningu: gori lakat i gora strana (max skora), posebno `tokom` (T) i `sutradan` (S),
//  - trening: nazad ako T > 5, S > 5 ili S ≥ T + 3 ("gore ceo dan"); ponovi ako T ili S 4–5 ili
//    S > T ("malo gore, prođe do podne"); inače napred (≤ 3 tokom, isto ili bolje sutradan),
//  - odluka po najgorem treningu; napred i ponovi tek posle ≥ 14 dana i unosa za ≥ 3 treninga,
//    nazad odmah (bezbednost),
//  - L: nazad jednu fazu (najniže L0); P: jednu fazu nazad (iz P2–P4 nikad direktno na P0).
//  - unos sa vežbom iz porodice propadanja (ili pred-vežbe) važi samo za P, sa drugom vežbom
//    samo za L, bez vežbe za obe.

import { diffDays, toDayNumber } from "../calendar"
import type { ElbowPhases, PhaseHistoryEntry } from "../elbow-policy"
import { EngineError } from "../errors"
import { getExercise } from "../exercises"
import { DIPS_PHASES, type DipsPhase, ELBOW_PHASES, type ElbowPhase, type ExerciseCode } from "../types"
import { PHASE_MIN_DAYS } from "./phases"

export const PAIN_MOMENTS = ["tokom", "sutradan"] as const
export type PainMoment = (typeof PAIN_MOMENTS)[number]
export type Arm = "levi" | "desni"
export type ElbowSide = "spolja" | "unutra"
export type PhaseKind = "L" | "P"
export type PhaseDecision = "napred" | "ponovi" | "nazad"

/** Jedan `pain_log` unos (DB §3.6) + datum treninga na koji se odnosi. */
export interface PainLogEntry {
  id: string
  planDayId: string
  /** Datum treninga (`plan_day.date`). */
  date: string
  moment: PainMoment
  arm: Arm
  side: ElbowSide
  score: number
  exerciseCode?: ExerciseCode | null
}

/** Pragovi iz Sistema 13.4. */
export const PAIN_RULE = Object.freeze({
  /** ≤ 3 tokom → napred. */
  okMax: 3,
  /** 4–5 → ponovi; > 5 → nazad. */
  repeatMax: 5,
  /** Sutradan gore za ≥ 3 = "gore ceo dan" → nazad; 1–2 = "malo gore, prođe do podne" → ponovi. */
  worseAllDay: 3,
  minDays: PHASE_MIN_DAYS,
  minTrainings: 3,
})

export interface TrainingPain {
  planDayId: string
  date: string
  /** Gori lakat i gora strana tokom treninga (null = nema unosa). */
  during: number | null
  /** Gori lakat i gora strana sutradan ujutru. */
  nextDay: number | null
  decision: PhaseDecision
  ids: string[]
}

const SEVERITY: Record<PhaseDecision, number> = { napred: 0, ponovi: 1, nazad: 2 }

/** Odluka za jedan trening (Sistem 13.4). */
export function classifyTraining(during: number | null, nextDay: number | null): PhaseDecision {
  const t = during ?? nextDay ?? 0
  const s = nextDay
  const r = PAIN_RULE
  if (t > r.repeatMax || (s !== null && s > r.repeatMax)) return "nazad"
  if (during !== null && s !== null && s - during >= r.worseAllDay) return "nazad"
  if (t > r.okMax || (s !== null && s > r.okMax)) return "ponovi"
  if (during !== null && s !== null && s > during) return "ponovi"
  return "napred"
}

function relevant(kind: PhaseKind, e: ExerciseCode | null | undefined): boolean {
  if (!e) return true
  const fam = getExercise(e).family
  const dips = fam === "propadanje" || fam === "p_prevezba"
  return kind === "P" ? dips : !dips
}

/** Unosi grupisani po treningu, sa odlukom po treningu. */
export function trainingPains(logs: readonly PainLogEntry[], kind: PhaseKind): TrainingPain[] {
  const by = new Map<string, TrainingPain>()
  for (const l of logs) {
    if (!Number.isInteger(l.score) || l.score < 0 || l.score > 10) {
      throw new EngineError("invalid_input", `Skor bola mora biti 0–10, dobijeno ${l.score}`)
    }
    if (!relevant(kind, l.exerciseCode)) continue
    const t = by.get(l.planDayId) ?? { planDayId: l.planDayId, date: l.date, during: null, nextDay: null, decision: "napred", ids: [] }
    if (l.moment === "tokom") t.during = Math.max(t.during ?? 0, l.score)
    else t.nextDay = Math.max(t.nextDay ?? 0, l.score)
    if (l.date < t.date) t.date = l.date
    t.ids.push(l.id)
    by.set(l.planDayId, t)
  }
  const out = [...by.values()]
  for (const t of out) {
    t.decision = classifyTraining(t.during, t.nextDay)
    t.ids.sort()
  }
  return out.sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : a.planDayId < b.planDayId ? -1 : 1))
}

const peakScore = (t: TrainingPain) => Math.max(t.during ?? 0, t.nextDay ?? 0)

/** Najgori trening: težina odluke, pa najveći skor, pa najkasniji. */
export function worstTraining(ts: readonly TrainingPain[]): TrainingPain | null {
  let w: TrainingPain | null = null
  for (const t of ts) {
    if (
      !w ||
      SEVERITY[t.decision] > SEVERITY[w.decision] ||
      (SEVERITY[t.decision] === SEVERITY[w.decision] &&
        (peakScore(t) > peakScore(w) || (peakScore(t) === peakScore(w) && t.date >= w.date)))
    ) {
      w = t
    }
  }
  return w
}

interface ProposalBase<K extends PhaseKind, P> {
  kind: K
  from: P
  to: P
  decision: PhaseDecision
  /** `pain_log` id-jevi koji su odlučili (DB `phase_decision.evidence`). */
  evidence: string[]
  /** Najgori trening u prozoru. */
  worst: { planDayId: string; date: string; during: number | null; nextDay: number | null }
  /** Početak prozora (poslednja potvrđena promena ili početak ciklusa). */
  windowStart: string
  trainings: number
  /** Obrazloženje na srpskom (F7.8). */
  reason: string
}

export type PhaseProposal = ProposalBase<"L", ElbowPhase> | ProposalBase<"P", DipsPhase>

export interface ProposeOptions {
  /** Prvi dan ciklusa (od njega se broji ako nema potvrđene promene). */
  startDate: string
  /** Početne faze ciklusa (podrazumevano L0/P0, PRD D5). */
  startPhases?: ElbowPhases
}

const fmt = (iso: string) => {
  const [y, m, d] = iso.split("-")
  return `${Number(d)}. ${Number(m)}. ${y}.`
}

const scores = (t: TrainingPain) =>
  [t.during !== null ? `tokom ${t.during}/10` : null, t.nextDay !== null ? `sutradan ${t.nextDay}/10` : null]
    .filter(Boolean)
    .join(", ")

function why(t: TrainingPain): string {
  const r = PAIN_RULE
  switch (t.decision) {
    case "nazad":
      if ((t.during ?? 0) > r.repeatMax || (t.nextDay ?? 0) > r.repeatMax) return "bol preko 5/10"
      return "sutradan znatno gore (ne prolazi do podne)"
    case "ponovi":
      if ((t.during ?? t.nextDay ?? 0) > r.okMax || (t.nextDay ?? 0) > r.okMax) return "bol 4–5/10"
      return "sutradan malo gore, prolazi do podne"
    default:
      return "≤ 3/10 tokom i isto ili bolje sutradan"
  }
}

/** Predlog za jednu vrstu faze (L ili P); null = nema predloga. */
export function proposePhaseFor(
  kind: PhaseKind,
  painLogs: readonly PainLogEntry[],
  history: readonly PhaseHistoryEntry[],
  today: string,
  opts: ProposeOptions
): PhaseProposal | null {
  toDayNumber(today)
  toDayNumber(opts.startDate)
  const start = opts.startPhases ?? { elbow: "L0", dips: "P0" }
  let windowStart = opts.startDate
  let from: string = kind === "L" ? start.elbow : start.dips
  for (const h of history) {
    if (h.kind !== kind || h.effectiveFrom > today || h.effectiveFrom < windowStart) continue
    windowStart = h.effectiveFrom
    from = h.phase
  }
  const inWindow = painLogs.filter((l) => l.date >= windowStart && l.date <= today)
  const ts = trainingPains(inWindow, kind)
  const worst = worstTraining(ts)
  if (!worst) return null
  const days = diffDays(windowStart, today)
  const order: readonly string[] = kind === "L" ? ELBOW_PHASES : DIPS_PHASES
  const idx = order.indexOf(from)
  const decision = worst.decision
  if (decision !== "nazad" && (days < PAIN_RULE.minDays || ts.length < PAIN_RULE.minTrainings)) return null
  let to = from
  if (decision === "napred") {
    if (idx === order.length - 1) return null // posle L4 / P4 nema sledeće faze (F7.11)
    to = order[idx + 1]
  } else if (decision === "nazad") {
    to = order[Math.max(0, idx - 1)]
  }
  const decisive = decision === "napred" ? ts : ts.filter((t) => t.decision === decision)
  const evidence = decisive.flatMap((t) => t.ids).sort()
  const label = kind === "L" ? "L faza" : "P faza"
  const move =
    decision === "napred"
      ? `napred: ${from} → ${to}`
      : decision === "ponovi"
        ? `ponovi ${from}`
        : to === from
          ? `nazad: ostaje ${from} (najniža faza)`
          : `nazad: ${from} → ${to}`
  const reason =
    `${label}, ${move}. Najgori trening ${fmt(worst.date)}: ${scores(worst)} (${why(worst)}). ` +
    `Prozor od ${fmt(windowStart)} (${days} dana, ${ts.length} ${ts.length === 1 ? "trening" : "treninga"} sa unosom bola).`
  const base = {
    decision,
    evidence,
    worst: { planDayId: worst.planDayId, date: worst.date, during: worst.during, nextDay: worst.nextDay },
    windowStart,
    trainings: ts.length,
    reason,
  }
  return kind === "L"
    ? { kind: "L", from: from as ElbowPhase, to: to as ElbowPhase, ...base }
    : { kind: "P", from: from as DipsPhase, to: to as DipsPhase, ...base }
}

/** Predlozi za L i P (nezavisno, PRD F7.8). */
export function proposePhase(
  painLogs: readonly PainLogEntry[],
  history: readonly PhaseHistoryEntry[],
  today: string,
  opts: ProposeOptions
): PhaseProposal[] {
  return (["L", "P"] as const)
    .map((k) => proposePhaseFor(k, painLogs, history, today, opts))
    .filter((p): p is PhaseProposal => p !== null)
}

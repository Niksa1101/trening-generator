import type {
  Arm,
  ElbowSide,
  PainMoment,
  PhaseDecisionKind,
  PhaseKind,
} from "@/lib/db/schema/enums"

// Lakat režim u UI-ju (PRD F7.7–F7.9): nazivi i čiste funkcije forme bola. Bez engine-a i I/O,
// pa sme u klijentske komponente.

export const PAIN_MOMENT_LABEL: Record<PainMoment, string> = {
  tokom: "Posle treninga",
  sutradan: "Sutradan ujutru",
}

export const ARM_LABEL: Record<Arm, string> = {
  levi: "Levi",
  desni: "Desni",
}

export const ELBOW_SIDE_LABEL: Record<ElbowSide, string> = {
  spolja: "spolja (teniski)",
  unutra: "unutra (golferski)",
}

export const PHASE_KIND_LABEL: Record<PhaseKind, string> = {
  L: "L faza (lakat)",
  P: "P faza (propadanje)",
}

export const PHASE_DECISION_LABEL: Record<PhaseDecisionKind, string> = {
  napred: "Napred",
  ponovi: "Ponovi fazu",
  nazad: "Nazad",
}

/** Četiri merenja forme (F7.7): levi/desni × spolja/unutra, ovim redom. */
export const PAIN_CELLS = [
  { arm: "levi", side: "spolja" },
  { arm: "levi", side: "unutra" },
  { arm: "desni", side: "spolja" },
  { arm: "desni", side: "unutra" },
] as const satisfies readonly { arm: Arm; side: ElbowSide }[]

export type PainCellKey = `${Arm}-${ElbowSide}`
export type PainScores = Record<PainCellKey, number>

export const cellKey = (arm: Arm, side: ElbowSide): PainCellKey =>
  `${arm}-${side}`

export function emptyPainScores(): PainScores {
  return {
    "levi-spolja": 0,
    "levi-unutra": 0,
    "desni-spolja": 0,
    "desni-unutra": 0,
  }
}

/** Ograniči skor na ceo broj 0–10 (klizač, dugmad −/+). */
export function clampPainScore(n: number): number {
  if (!Number.isFinite(n)) return 0
  return Math.min(10, Math.max(0, Math.round(n)))
}

interface PainLogLike {
  planDayId: string
  moment: PainMoment
  arm: Arm
  side: ElbowSide
  score: number
  exerciseCode: string | null
  note: string | null
}

export interface PainFormInitial {
  scores: PainScores
  exerciseCode: string | null
  note: string
  /** Da li za ovaj trening i moment već postoji bar jedan unos. */
  existing: boolean
}

/** Postojeći unosi jednog treninga i momenta → početno stanje forme (nedostajuće ćelije = 0). */
export function painFormInitial(
  logs: readonly PainLogLike[],
  planDayId: string,
  moment: PainMoment
): PainFormInitial {
  const mine = logs.filter(
    (l) => l.planDayId === planDayId && l.moment === moment
  )
  const scores = emptyPainScores()
  for (const l of mine) scores[cellKey(l.arm, l.side)] = clampPainScore(l.score)
  return {
    scores,
    exerciseCode: mine.find((l) => l.exerciseCode)?.exerciseCode ?? null,
    note: mine.find((l) => l.note)?.note ?? "",
    existing: mine.length > 0,
  }
}

export interface PainFormState {
  planDayId: string
  moment: PainMoment
  scores: PainScores
  exerciseCode: string | null
  note: string
}

export interface PainPayloadShape {
  planDayId: string
  moment: PainMoment
  arm: Arm
  side: ElbowSide
  score: number
  exerciseCode: string | null
  note: string | null
}

/**
 * Stanje forme → 4 unosa `pain_log` (prirodni ključ dan × moment × ruka × strana). Vežba i beleška
 * idu uz svaki unos (D49-ui); prazna beleška je null.
 */
export function painFormToPayloads(state: PainFormState): PainPayloadShape[] {
  const note = state.note.trim() || null
  return PAIN_CELLS.map(({ arm, side }) => ({
    planDayId: state.planDayId,
    moment: state.moment,
    arm,
    side,
    score: clampPainScore(state.scores[cellKey(arm, side)]),
    exerciseCode: state.exerciseCode || null,
    note,
  }))
}

/** Gori lakat i gora strana (F7.7: odluka po gorem laktu); kod jednakih prvi po redu forme. */
export function worstPainCell(scores: PainScores): {
  arm: Arm
  side: ElbowSide
  score: number
} {
  let worst: { arm: Arm; side: ElbowSide; score: number } = {
    ...PAIN_CELLS[0],
    score: scores[cellKey(PAIN_CELLS[0].arm, PAIN_CELLS[0].side)],
  }
  for (const c of PAIN_CELLS) {
    const s = scores[cellKey(c.arm, c.side)]
    if (s > worst.score) worst = { arm: c.arm, side: c.side, score: s }
  }
  return worst
}

export type PainSeverity = "nizak" | "srednji" | "visok"

/** Sistem 13.4: ≤ 3 u redu, 4–5 oprez, > 5 previše. */
export function painSeverity(score: number): PainSeverity {
  if (score <= 3) return "nizak"
  if (score <= 5) return "srednji"
  return "visok"
}

/** "L1 → L2" ili "L1 (ponovo)". */
export function phaseChangeText(from: string, to: string): string {
  return from === to ? `${from} (ponovo)` : `${from} → ${to}`
}

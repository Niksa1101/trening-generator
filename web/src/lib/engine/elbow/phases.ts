// Tabele lakat režima: L0–L4 (Sistem 13.2) i P0–P4 (Sistem 13.6); PRD F7.2–F7.6, D5 (start L0/P0).
// Opsezi iz tabele ("65–70%", "20–30s", "3–5 pon.", "85% → 100% +5%/ned.") rastu po nedelji u fazi:
// prva vrednost u prvoj nedelji faze, sledeća u drugoj…, poslednja ostaje (D37-engine).

import { normalize } from "../formula"
import {
  DIPS_PHASES,
  type DipsPhase,
  ELBOW_PHASES,
  type ElbowPhase,
  type ExerciseCode,
  type Pct,
  type RestSpec,
  type TestCode,
} from "../types"

/** Minimalno trajanje svake L i P faze (nedelje, Sistem 13.2 / 13.6). */
export const PHASE_MIN_WEEKS = 2
/** Pravilo bola: minimalno trajanje u danima i broj treninga (TECH §4.6). */
export const PHASE_MIN_DAYS = 14

/** Vrednost opsega za nedelju u fazi (0…); poslednja vrednost ostaje. */
export function byWeek<T>(values: readonly T[], weekInPhase: number): T {
  return values[Math.max(0, Math.min(values.length - 1, weekInPhase))]
}

export interface ElbowForbidden {
  /** Apsolutni zgib (13.5: izbaciti do L4; L4: dok L4 ne prođe). */
  az: boolean
  /** "× MAX" i lestvice do otkaza. */
  max: boolean
  /** Top serije: sve (L0–L2) ili samo ≥ 90% (L3). */
  top: "sve" | "od90" | null
  myo: boolean
  chinUp: boolean
  skullcrusher: boolean
  /** EMOM interval < 60s (posle faktora pauze). */
  emomUnder60: boolean
  /** Minimalne pauze u blokovima sa vučom. */
  minRestOnPull: boolean
  /**
   * Bottom hold (BH) u visu između delova serije (Zimski MAXXING, D69-engine): pun opružen
   * lakat pod težinom tela + stisak; u L0–L1 postaje top hold (TH, izometrija, Sistem 13.5).
   */
  bottomHold: boolean
}

export interface ElbowPhaseParams {
  phase: ElbowPhase
  title: string
  /** V faktor po obrascu (serije × V, vrh × √V). Propadanje ide svojim tokom (P). */
  volume: { vuca: number; potisak: number; noge: number }
  /** I plafon vuče po nedelji u fazi. */
  pullCap: readonly Pct[]
  /** I plafon skleka (potisak bez porodice propadanja). */
  pushCap: Pct
  /** F vuča: najviše dana nedeljno (nikad 2 zaredom, `validateSchedule`). */
  maxPullDays: number
  /** Faktor pauze (i EMOM intervala). */
  restFactor: number
  forbidden: ElbowForbidden
  /** Zamene 13.5 (chin-up, široki, skullcrusher, zgib < 8 sa gumom) važe u L0–L2. */
  substitutions: boolean
  /** Bez otkaza: ponavljanja u rezervi (informativno). */
  reserve: string | null
}

const L01_FORBIDDEN: ElbowForbidden = {
  az: true,
  max: true,
  top: "sve",
  myo: true,
  chinUp: true,
  skullcrusher: true,
  emomUnder60: true,
  minRestOnPull: true,
  bottomHold: true,
}

const NONE: ElbowForbidden = {
  az: false,
  max: false,
  top: null,
  myo: false,
  chinUp: false,
  skullcrusher: false,
  emomUnder60: false,
  minRestOnPull: false,
  bottomHold: false,
}

/** Sistem 13.2 (tabela "Polazne vrednosti i faze"). */
export const ELBOW_PHASE_TABLE: Readonly<Record<ElbowPhase, ElbowPhaseParams>> = Object.freeze({
  L0: {
    phase: "L0",
    title: "Uvod",
    volume: { vuca: 0.5, potisak: 0.7, noge: 1 },
    pullCap: [0.6],
    pushCap: 0.7,
    maxPullDays: 3,
    restFactor: 1.5,
    forbidden: L01_FORBIDDEN,
    substitutions: true,
    reserve: "2–3 pon. u rezervi",
  },
  L1: {
    phase: "L1",
    title: "Frekvencija",
    volume: { vuca: 0.6, potisak: 0.8, noge: 1 },
    pullCap: [0.6],
    pushCap: 0.75,
    maxPullDays: 4,
    restFactor: 1.5,
    forbidden: L01_FORBIDDEN,
    substitutions: true,
    reserve: "2–3 pon. u rezervi",
  },
  L2: {
    phase: "L2",
    title: "Volumen",
    volume: { vuca: 0.8, potisak: 0.9, noge: 1 },
    pullCap: [0.65, 0.7],
    pushCap: 0.8,
    maxPullDays: 4,
    restFactor: 1.25,
    forbidden: { ...NONE, az: true, max: true, top: "sve", myo: true },
    substitutions: true,
    reserve: null,
  },
  L3: {
    phase: "L3",
    title: "Gustina",
    volume: { vuca: 0.9, potisak: 1, noge: 1 },
    pullCap: [0.7, 0.75],
    pushCap: 0.9,
    maxPullDays: 4,
    restFactor: 1,
    forbidden: { ...NONE, az: true, max: true, top: "od90" },
    substitutions: false,
    reserve: null,
  },
  L4: {
    phase: "L4",
    title: "Intenzitet",
    volume: { vuca: 1, potisak: 1, noge: 1 },
    // 85% → 100% (+5%/ned.); posle toga plafon 100% (PRD F7.11).
    pullCap: [0.85, 0.9, 0.95, 1],
    pushCap: 1,
    maxPullDays: 4,
    restFactor: 1,
    // AZ tek kad L4 prođe (min. trajanje bez vraćanja, `azAllowed`).
    forbidden: { ...NONE, az: true },
    substitutions: false,
    reserve: null,
  },
})

export function elbowParams(phase: ElbowPhase): ElbowPhaseParams {
  return ELBOW_PHASE_TABLE[phase]
}

/** I plafon vuče za nedelju u fazi. */
export function pullCapFor(phase: ElbowPhase, weekInPhase: number): Pct {
  return normalize(byWeek(ELBOW_PHASE_TABLE[phase].pullCap, weekInPhase))
}

/** AZ: zabranjen do L4 i u L4 dok faza ne prođe (min. trajanje), Sistem 13.2 / 13.5. */
export function azAllowed(phase: ElbowPhase, weekInPhase: number): boolean {
  return phase === "L4" && weekInPhase >= PHASE_MIN_WEEKS
}

// ---------------------------------------------------------------------------
// P faze (Sistem 13.6)
// ---------------------------------------------------------------------------

/** Doziranje zamene za samostalne serije propadanja (ravne/tempo/top/silazne/myo). */
export type StandaloneDose =
  | { kind: "sec"; values: readonly number[] }
  | { kind: "reps"; values: readonly number[] }
  | { kind: "formula" }

/** Zamena po formuli (% iz plana od baze × faktor), u kombinacijama i šemama. */
export interface FormulaReplacement {
  exercise: ExerciseCode
  base: TestCode
  pctFactor: number
}

export interface DipsPhaseParams {
  phase: DipsPhase
  title: string
  /** Samostalne serije propadanja → pred-vežba faze. */
  standalone: { exercise: ExerciseCode; dose: StandaloneDose; rest: RestSpec | null; note: string | null }
  /** Propadanje u supersetu, kompleksu, EMOM-u, talasu, piramidi, lestvici… */
  combined: FormulaReplacement
  /** Plafon za propadanje sa gumom (P3) / povratak propadanja (P4, po nedelji; posle toga L pravila). */
  cap: readonly Pct[] | null
  /** Faktor pauze samostalnog bloka propadanja (P3 ×1.25). */
  restFactor: number
}

/** P0–P2 kad nema maxa P (D5 / PRD F2.6): od S × 0.8. */
export const NARROW_INCLINE: FormulaReplacement = { exercise: "uski_incline_sklek", base: "S", pctFactor: 0.8 }
export const NARROW_PUSHUP: FormulaReplacement = { exercise: "uski_sklek", base: "S", pctFactor: 0.8 }

/** Sistem 13.6 (tabela "Tok za propadanje"). */
export const DIPS_PHASE_TABLE: Readonly<Record<DipsPhase, DipsPhaseParams>> = Object.freeze({
  P0: {
    phase: "P0",
    title: "bez propadanja",
    standalone: {
      exercise: "zadrzaj_gore_propadanje",
      dose: { kind: "sec", values: [20, 30] },
      rest: { kind: "fiksna", sec: 60, maxSec: 90 },
      note: "uz to: ekstenzija tricepsa sa gumom 3 × 15–20, lagano",
    },
    combined: NARROW_INCLINE,
    cap: null,
    restFactor: 1,
  },
  P1: {
    phase: "P1",
    title: "izometrija pod uglom",
    standalone: {
      exercise: "zadrzaj_pola_puta_propadanje",
      dose: { kind: "sec", values: [10, 20] },
      rest: { kind: "fiksna", sec: 90 },
      note: "lakat ~30–45° pregiba; uz to zadržaj gore 30–45s",
    },
    combined: NARROW_PUSHUP,
    cap: null,
    restFactor: 1,
  },
  P2: {
    phase: "P2",
    title: "negativi, kratak opseg",
    standalone: {
      exercise: "negativ_propadanje",
      dose: { kind: "reps", values: [3, 4, 5] },
      rest: { kind: "fiksna", sec: 120 },
      note: "spuštanje 3–4s do ~60–90° u laktu, gore uz pomoć nogu/gume",
    },
    combined: NARROW_PUSHUP,
    cap: null,
    restFactor: 1,
  },
  P3: {
    phase: "P3",
    title: "pun pokret sa gumom",
    standalone: { exercise: "propadanje_guma", dose: { kind: "formula" }, rest: null, note: "tempo 30X0, do 90° u laktu" },
    combined: { exercise: "propadanje_guma", base: "P_GUMA", pctFactor: 1 },
    cap: [0.5],
    restFactor: 1.25,
  },
  P4: {
    phase: "P4",
    title: "propadanje bez gume",
    standalone: { exercise: "propadanje", dose: { kind: "formula" }, rest: null, note: null },
    combined: { exercise: "propadanje", base: "P", pctFactor: 1 },
    // 60 → 70 → 80% → pun plan po L pravilima (plafon skleka).
    cap: [0.6, 0.7, 0.8],
    restFactor: 1,
  },
})

export function dipsParams(phase: DipsPhase): DipsPhaseParams {
  return DIPS_PHASE_TABLE[phase]
}

/** Bench dips i propadanje na šipci se vraćaju tek kad je P4 stabilan 2 nedelje. */
export function fullDipsAllowed(phase: DipsPhase, weekInPhase: number): boolean {
  return phase === "P4" && weekInPhase >= PHASE_MIN_WEEKS
}

export const elbowIndex = (p: ElbowPhase) => ELBOW_PHASES.indexOf(p)
export const dipsIndex = (p: DipsPhase) => DIPS_PHASES.indexOf(p)

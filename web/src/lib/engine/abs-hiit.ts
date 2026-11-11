// ABS / HIIT biblioteka (PRD F8, Sistem 4I; dizajnirano, nije iz podataka).
// Popunjava placeholdere iz šablona (D17-engine): nivo po F8.3, lakat ograničenja po F8.4.
// Brojevi su fiksni (ne računaju se iz maxeva); vežbe su bez opreme ili sa šipkom.

import { expandBlock, type ExpandContext } from "./blocks"
import { EngineError } from "./errors"
import { getExercise } from "./exercises"
import { isPlaceholder } from "./templates/common"
import {
  ELBOW_PHASES,
  type BlockMeta,
  type BlockSpec,
  type ElbowPhase,
  type ExerciseCode,
  type GeneratedBlock,
  type ItemSpec,
  type MaxTable,
} from "./types"

// ---------------------------------------------------------------------------
// Biblioteka
// ---------------------------------------------------------------------------

/** Doziranje stavke: ponavljanja ili sekunde. */
type Dose = { reps: number } | { sec: number }

interface LibItem {
  exercise: ExerciseCode
  dose: Dose
  /** Zamena bez visa (PRD F8.4: pre L3). Obavezna za vežbe u visu. */
  noHang?: { exercise: ExerciseCode; dose: Dose }
  note?: string
}

export interface AbsLevel {
  level: number
  /** Krugovi (2–3). */
  rounds: number
  /** Pauza između krugova (s); između vežbi nema pauze. */
  roundRestSec: number
  items: readonly LibItem[]
}

export interface HiitLevel {
  level: number
  /** Rad / odmor po intervalu (s). */
  workSec: number
  restSec: number
  /** Broj rundi (intervala); vežbe se smenjuju redom. */
  rounds: number
  exercises: readonly ExerciseCode[]
}

export const ABS_MAX_LEVEL = 6
export const HIIT_MAX_LEVEL = 3

const r = (reps: number): Dose => ({ reps })
const s = (sec: number): Dose => ({ sec })

/** PRD F8.1: ABS 1–6, 4–6 vežbi u krugu, 2–3 kruga; nivo podiže ponavljanja/vreme i krugove. */
export const ABS_LEVELS: readonly AbsLevel[] = Object.freeze([
  {
    level: 1,
    rounds: 2,
    roundRestSec: 60,
    items: [
      { exercise: "crunch", dose: r(12) },
      { exercise: "reverse_crunch", dose: r(10) },
      { exercise: "plank_podlaktice", dose: s(30) },
      { exercise: "dead_bug", dose: r(10), note: "po strani" },
    ],
  },
  {
    level: 2,
    rounds: 2,
    roundRestSec: 60,
    items: [
      { exercise: "crunch", dose: r(15) },
      { exercise: "reverse_crunch", dose: r(12) },
      { exercise: "plank_podlaktice", dose: s(40) },
      { exercise: "dead_bug", dose: r(12), note: "po strani" },
      { exercise: "russian_twist", dose: r(20), note: "ukupno" },
    ],
  },
  {
    level: 3,
    rounds: 2,
    roundRestSec: 60,
    items: [
      { exercise: "crunch", dose: r(20) },
      { exercise: "reverse_crunch", dose: r(15) },
      { exercise: "plank_podlaktice", dose: s(45) },
      { exercise: "hollow_hold", dose: s(20) },
      { exercise: "russian_twist", dose: r(24), note: "ukupno" },
    ],
  },
  {
    level: 4,
    rounds: 3,
    roundRestSec: 60,
    items: [
      { exercise: "crunch", dose: r(20) },
      { exercise: "reverse_crunch", dose: r(15) },
      { exercise: "plank_podlaktice", dose: s(45) },
      { exercise: "hollow_hold", dose: s(25) },
      {
        exercise: "podizanje_nogu_vis",
        dose: r(8),
        noHang: { exercise: "podizanje_nogu_lezeci", dose: r(12) },
      },
    ],
  },
  {
    level: 5,
    rounds: 3,
    roundRestSec: 60,
    items: [
      { exercise: "crunch", dose: r(25) },
      { exercise: "reverse_crunch", dose: r(20) },
      { exercise: "plank_podlaktice", dose: s(60) },
      { exercise: "hollow_hold", dose: s(30) },
      { exercise: "russian_twist", dose: r(30), note: "ukupno" },
      {
        exercise: "podizanje_nogu_vis",
        dose: r(10),
        noHang: { exercise: "podizanje_nogu_lezeci", dose: r(15) },
      },
    ],
  },
  {
    level: 6,
    rounds: 3,
    roundRestSec: 60,
    items: [
      { exercise: "crunch", dose: r(25) },
      { exercise: "reverse_crunch", dose: r(20) },
      { exercise: "plank_podlaktice", dose: s(60) },
      { exercise: "hollow_hold", dose: s(40) },
      {
        exercise: "toes_to_bar",
        dose: r(8),
        noHang: { exercise: "bocni_plank", dose: s(30) },
      },
      {
        exercise: "podizanje_nogu_vis",
        dose: r(12),
        noHang: { exercise: "podizanje_nogu_lezeci", dose: r(15) },
      },
    ],
  },
])

/** PRD F8.1: HIIT 1–3, 30/30 → 40/20 → 45/15 s, 6–10 rundi. */
export const HIIT_LEVELS: readonly HiitLevel[] = Object.freeze([
  {
    level: 1,
    workSec: 30,
    restSec: 30,
    rounds: 6,
    exercises: ["jumping_jacks", "high_knees", "mountain_climbers"],
  },
  {
    level: 2,
    workSec: 40,
    restSec: 20,
    rounds: 8,
    exercises: ["jumping_jacks", "mountain_climbers", "skater", "burpi"],
  },
  {
    level: 3,
    workSec: 45,
    restSec: 15,
    rounds: 10,
    exercises: [
      "high_knees",
      "mountain_climbers",
      "skater",
      "burpi",
      "jumping_jacks",
    ],
  },
])

/** Zimski "ABS-HIIT n" (D17-engine `combo`): ABS vežbe ubačene u HIIT runde (bez visa). */
const COMBO_ABS: readonly ExerciseCode[][] = [
  ["crunch", "reverse_crunch"],
  ["crunch", "dead_bug", "russian_twist"],
  ["reverse_crunch", "hollow_hold", "russian_twist"],
]

// ---------------------------------------------------------------------------
// Nivo (PRD F8.3)
// ---------------------------------------------------------------------------

export interface AbsHiitLevelInput {
  /** 0 = prva trening nedelja ciklusa (redni broj nedelje šablona, lakat deload ga ne pomera). */
  weekOrdinal: number
  /** Redni broj ciklusa korisnika (1 = prvi). */
  cycleOrdinal: number
}

/**
 * F8.3: nivo raste na svake 2 nedelje i resetuje se na 1–2 u novom ciklusu:
 * prvi ciklus kreće od 1, svaki sledeći od 2. ABS najviše 6, HIIT najviše 3.
 */
export function absHiitLevel(
  kind: "abs" | "hiit",
  input: AbsHiitLevelInput
): number {
  const { weekOrdinal, cycleOrdinal } = input
  if (!Number.isInteger(weekOrdinal) || weekOrdinal < 0) {
    throw new EngineError("invalid_spec", `weekOrdinal mora biti ≥ 0, dobijeno ${weekOrdinal}`)
  }
  if (!Number.isInteger(cycleOrdinal) || cycleOrdinal < 1) {
    throw new EngineError("invalid_spec", `cycleOrdinal mora biti ≥ 1, dobijeno ${cycleOrdinal}`)
  }
  const start = cycleOrdinal === 1 ? 1 : 2
  const cap = kind === "abs" ? ABS_MAX_LEVEL : HIIT_MAX_LEVEL
  return Math.min(cap, start + Math.floor(weekOrdinal / 2))
}

// ---------------------------------------------------------------------------
// Popunjavanje placeholdera
// ---------------------------------------------------------------------------

export interface AbsHiitContext extends AbsHiitLevelInput {
  /** Lakat faza (PRD F8.4); null/undefined = bez lakat režima. */
  elbowPhase?: ElbowPhase | null
}

const phaseIndex = (p: ElbowPhase) => ELBOW_PHASES.indexOf(p)

/** F8.4: bez visa pre L3. */
export function hangAllowed(phase: ElbowPhase | null | undefined): boolean {
  return !phase || phaseIndex(phase) >= phaseIndex("L3")
}

/** F8.4: u L0–L1 burpi postaje polu-burpi bez skleka. */
export function fullBurpiAllowed(phase: ElbowPhase | null | undefined): boolean {
  return !phase || phaseIndex(phase) >= phaseIndex("L2")
}

const BURPI_FAMILY: readonly ExerciseCode[] = [
  "burpi",
  "burpi_sa_sklekom",
  "polu_burpi",
]

function doseItem(exercise: ExerciseCode, dose: Dose, note?: string): ItemSpec {
  const base: ItemSpec =
    "reps" in dose
      ? { exercise, fixedReps: dose.reps }
      : { exercise, durationSec: dose.sec }
  return note ? { ...base, note } : base
}

function getAbsLevel(level: number): AbsLevel {
  const l = ABS_LEVELS.find((x) => x.level === level)
  if (!l) throw new EngineError("invalid_spec", `Nepoznat ABS nivo ${level}`)
  return l
}

function getHiitLevel(level: number): HiitLevel {
  const l = HIIT_LEVELS.find((x) => x.level === level)
  if (!l) throw new EngineError("invalid_spec", `Nepoznat HIIT nivo ${level}`)
  return l
}

function substitutedNote(from: ExerciseCode): string {
  return `umesto: ${getExercise(from).name} (lakat)`
}

/** HIIT vežba posle F8.4 (burpi → polu-burpi bez skleka u L0–L1). */
function hiitExercise(
  e: ExerciseCode,
  phase: ElbowPhase | null | undefined
): { exercise: ExerciseCode; from: ExerciseCode | null } {
  if (BURPI_FAMILY.includes(e) && !fullBurpiAllowed(phase)) {
    return { exercise: "polu_burpi_bez_skleka", from: e }
  }
  /* v8 ignore next 3 -- HIIT biblioteka nema vežbi u visu; zaštita ako se doda */
  if (getExercise(e).hang && !hangAllowed(phase)) {
    throw new EngineError("invalid_spec", `HIIT vežba u visu nema zamenu: ${e}`)
  }
  return { exercise: e, from: null }
}

function absBlock(
  spec: Extract<BlockSpec, { kind: "abs" | "hiit" }>,
  level: number,
  phase: ElbowPhase | null | undefined
): BlockSpec {
  const lib = getAbsLevel(level)
  const substitutedFrom: Record<string, ExerciseCode> = {}
  const items = lib.items.map((it, i) => {
    const e = getExercise(it.exercise)
    if (e.hang && !hangAllowed(phase)) {
      /* v8 ignore next 3 -- svaka vežba u visu u biblioteci ima `noHang` */
      if (!it.noHang) {
        throw new EngineError("invalid_spec", `ABS vežba u visu nema zamenu: ${it.exercise}`)
      }
      substitutedFrom[String(i)] = it.exercise
      return doseItem(it.noHang.exercise, it.noHang.dose, substitutedNote(it.exercise))
    }
    return doseItem(it.exercise, it.dose, it.note)
  })
  const meta: BlockMeta = {
    ...stripPlaceholder(spec.meta),
    level,
    description: `ABS ${level}: ${lib.items.length} vežbi u krugu redom bez pauze, ${lib.rounds} kruga, ${lib.roundRestSec}s između krugova.`,
  }
  if (Object.keys(substitutedFrom).length) meta.substitutedFrom = substitutedFrom
  return {
    kind: "abs",
    level,
    rounds: lib.rounds,
    items,
    rest: { kind: "fiksna", sec: lib.roundRestSec },
    label: `ABS ${level}`,
    meta,
  }
}

function hiitBlock(
  spec: Extract<BlockSpec, { kind: "abs" | "hiit" }>,
  level: number,
  phase: ElbowPhase | null | undefined,
  opts: { half: boolean; combo: boolean }
): BlockSpec {
  const lib = getHiitLevel(level)
  const substitutedFrom: Record<string, ExerciseCode> = {}
  let exercises = [...lib.exercises]
  if (opts.combo) {
    // ABS-HIIT: posle svake HIIT vežbe jedna ABS vežba (naizmenično), sve na isti interval.
    const abs = COMBO_ABS[level - 1]
    exercises = exercises.flatMap((e, i) => [e, abs[i % abs.length]])
  }
  const items: ItemSpec[] = exercises.map((e, i) => {
    const { exercise, from } = hiitExercise(e, phase)
    if (from) {
      substitutedFrom[String(i)] = from
      return { exercise, note: substitutedNote(from) }
    }
    return { exercise }
  })
  const rounds = opts.half ? Math.ceil(lib.rounds / 2) : lib.rounds
  const meta: BlockMeta = {
    ...stripPlaceholder(spec.meta),
    level,
    rotate: true,
  }
  if (Object.keys(substitutedFrom).length) meta.substitutedFrom = substitutedFrom
  const name = opts.combo ? "ABS-HIIT" : "HIIT"
  const circuits = typeof meta.circuits === "number" ? meta.circuits : 1
  const circuitText =
    circuits > 1
      ? ` ${circuits} kruga, između krugova ${String(meta.circuitRestSec ?? 120)}–${String(meta.circuitRestMaxSec ?? meta.circuitRestSec ?? 180)}s.`
      : ""
  meta.description =
    `${name} ${level}${opts.half ? " (pola)" : ""}: ${lib.workSec}s rad / ${lib.restSec}s odmor, ${rounds} rundi, vežbe se smenjuju redom.` +
    circuitText
  return {
    kind: "hiit",
    level,
    rounds,
    items,
    workSec: lib.workSec,
    restSec: lib.restSec,
    label: `${name} ${level}${opts.half ? " (pola)" : ""}`,
    meta,
  }
}

function stripPlaceholder(meta: BlockSpec["meta"]): BlockMeta {
  const rest: BlockMeta = { ...(meta ?? {}), filled: true }
  delete rest.placeholder
  return rest
}

/**
 * Zamenjuje ABS/HIIT placeholder (D17-engine) konkretnim blokom iz biblioteke.
 * Nivo: F8.3 (`absHiitLevel`); deload "lagano" = ABS 1, "pola" = HIIT 1 sa pola rundi (F8.2).
 * Zimski `combo` je HIIT nivo sa ABS vežbama između; `circuits` iz šablona ostaje u `meta`.
 * Lakat (F8.4): bez visa pre L3, burpi → polu-burpi bez skleka u L0–L1.
 * Blok koji nije placeholder se vraća nepromenjen.
 */
export function fillAbsHiit(spec: BlockSpec, ctx: AbsHiitContext): BlockSpec {
  if (!isPlaceholder(spec)) return spec
  /* v8 ignore next -- isPlaceholder garantuje abs/hiit */
  if (spec.kind !== "abs" && spec.kind !== "hiit") return spec
  const intensity = spec.meta?.intensity
  const phase = ctx.elbowPhase ?? null
  if (spec.kind === "abs") {
    const level = intensity === "lagano" ? 1 : absHiitLevel("abs", ctx)
    return absBlock(spec, level, phase)
  }
  const half = intensity === "pola"
  const level = half ? 1 : absHiitLevel("hiit", ctx)
  return hiitBlock(spec, level, phase, { half, combo: spec.meta?.combo === true })
}

/**
 * `fillAbsHiit` + `expandBlock`: `text` = opis nivoa, `substitutedFrom` iz `meta.substitutedFrom`.
 * Lakat modifikatori (`ctx.modifiers`) se primenjuju kao na svaki blok.
 */
export function expandAbsHiit(
  spec: BlockSpec,
  maxes: MaxTable,
  ctx: AbsHiitContext,
  expandCtx: ExpandContext = {}
): GeneratedBlock {
  const filled = fillAbsHiit(spec, ctx)
  const block = expandBlock(filled, maxes, expandCtx)
  const subs = (block.meta.substitutedFrom ?? {}) as Record<string, ExerciseCode>
  const description = block.meta.description
  return {
    ...block,
    text: typeof description === "string" ? description : block.text,
    items: block.items.map((it) => {
      const from = subs[String(it.position)]
      return from && it.substitutedFrom === null ? { ...it, substitutedFrom: from } : it
    }),
  }
}

// Primena L/P faza na formulu (Sistem 13.3, PRD F7.3–F7.4; D38-engine):
//  - serije: max(2, round(serije × V)), nikad više od plana; piramide/lestvice: vrh × √V;
//    EMOM: runde × V, interval × faktor pauze; procenat: min(%, plafon),
//  - V bloka = najmanji V obrazaca njegovih stavki (vuča, sklek varijante, noge); porodica
//    propadanja i njene zamene idu tokom P (struktura ostaje, V = 1),
//  - donja granica tolerisanog: po seriji kroz plafon (granica pobeđuje plafon, ali ne prelazi plan),
//    ukupno po treningu kroz V (najviše do punog plana),
//  - rast ≤ 15% nedeljno po vežbi (vuča i sklek varijante) u odnosu na isti slot prethodne
//    trening nedelje; tolerisano pobeđuje i ovo ograničenje.

import type { BlockModifiers, PctQuery, VolumeQuery } from "../blocks"
import type { ToleratedVolume } from "../elbow-policy"
import { getExercise, isDipsFamily } from "../exercises"
import { normalize, reps } from "../formula"
import { blockItems } from "../templates/helpers"
import type {
  BlockSpec,
  DipsPhase,
  ElbowPhase,
  ExerciseCode,
  GeneratedBlock,
  GeneratedItem,
  MaxTable,
  Pct,
} from "../types"
import { byWeek, dipsParams, elbowParams, pullCapFor } from "./phases"

/** PRD F7.4: najveći nedeljni rast po vežbi. */
export const MAX_WEEKLY_GROWTH = 0.15
/** Najmanji faktor volumena bloka kojim ograničenje rasta sme da spusti blok. */
export const MIN_VOLUME_FACTOR = 0.25

export interface ElbowModifierEnv {
  elbow: ElbowPhase
  elbowWeek: number
  dips: DipsPhase
  dipsWeek: number
  maxes?: MaxTable
  tolerated?: readonly ToleratedVolume[]
}

// ---------------------------------------------------------------------------
// V (serije, vrh)
// ---------------------------------------------------------------------------

/** Sistem 13.3: `max(2, round(s × V))`, ali nikad više od plana (1 serija ostaje 1). */
export function scaleSets(sets: number, v: number): number {
  if (v >= 1) return sets
  return Math.min(sets, Math.max(2, Math.round(normalize(sets * v))))
}

/** Sistem 13.3: vrh piramide × √V (ceil i poravnanje radi `blocks.ts`). */
export function scalePeak(peak: number, v: number): number {
  return v >= 1 ? peak : normalize(peak * Math.sqrt(v))
}

/** Da li stavka ide tokom P (porodica propadanja, pred-vežbe i njihove zamene). */
export function isDipsFlow(exercise: ExerciseCode, substitutedFrom?: ExerciseCode | null): boolean {
  const fam = getExercise(exercise).family
  return fam === "propadanje" || fam === "p_prevezba" || (!!substitutedFrom && isDipsFamily(substitutedFrom))
}

/** V faktor jedne vežbe po obrascu; null = ne utiče (P tok, core, tekst). */
export function exerciseVolume(
  env: Pick<ElbowModifierEnv, "elbow">,
  exercise: ExerciseCode,
  substitutedFrom?: ExerciseCode | null
): number | null {
  if (isDipsFlow(exercise, substitutedFrom)) return null
  const p = getExercise(exercise).pattern
  const v = elbowParams(env.elbow).volume
  if (p === "vuca") return v.vuca
  if (p === "potisak") return v.potisak
  if (p === "noge") return v.noge
  return null
}

function minVolume(env: Pick<ElbowModifierEnv, "elbow">, items: { exercise: ExerciseCode; substitutedFrom?: ExerciseCode | null }[]): number {
  let v = 1
  for (const i of items) {
    const x = exerciseVolume(env, i.exercise, i.substitutedFrom)
    if (x !== null) v = Math.min(v, x)
  }
  return v
}

/** Blokovi na koje V ne deluje (nemaju serije ni vrh iz šablona). */
const FIXED_VOLUME_KINDS: readonly string[] = ["active_rest", "tekst", "test", "abs", "hiit"]

export function volumeAdjustable(spec: BlockSpec): boolean {
  return !FIXED_VOLUME_KINDS.includes(spec.kind)
}

/** V bloka iz specifikacije (posle zamena): najmanji V njegovih stavki. */
export function blockVolumeFactor(env: Pick<ElbowModifierEnv, "elbow">, spec: BlockSpec): number {
  return volumeAdjustable(spec) ? minVolume(env, blockItems(spec)) : 1
}

/** V iz upita bloka (bez podatka o zameni; za `modifiers(ctx)` bez `expandDay`). */
export function queryVolumeFactor(env: Pick<ElbowModifierEnv, "elbow">, q: VolumeQuery): number {
  return minVolume(env, q.exercises.map((exercise) => ({ exercise })))
}

// ---------------------------------------------------------------------------
// I plafon i donja granica tolerisanog
// ---------------------------------------------------------------------------

/** I plafon za vežbu (13.2, 13.6); null = bez plafona. */
export function capFor(env: ElbowModifierEnv, exercise: ExerciseCode): Pct | null {
  const def = getExercise(exercise)
  const L = elbowParams(env.elbow)
  if (def.family === "propadanje") {
    // Propadanje (P4 i vraćene vežbe): 60 → 70 → 80%, pa plafon skleka po L pravilima.
    const P = dipsParams(env.dips)
    if (P.cap && env.dipsWeek < P.cap.length) return Math.min(byWeek(P.cap, env.dipsWeek), L.pushCap)
    return L.pushCap
  }
  if (def.family === "p_prevezba") {
    const P = dipsParams(env.dips)
    return P.cap ? byWeek(P.cap, env.dipsWeek) : null
  }
  if (def.pattern === "vuca") return pullCapFor(env.elbow, env.elbowWeek)
  if (def.pattern === "potisak") return L.pushCap
  return null
}

/** Najmanji procenat (2 decimale) za koji je ⌈p × max⌉ ≥ `target`. */
export function floorPct(target: number, max: number): Pct {
  return (Math.floor(normalize((100 * (target - 1)) / max)) + 1) / 100
}

const FLOOR_KINDS = ["ravne", "tempo", "superset", "kompleks", "emom", "top_backoff", "talas", "kruzni"]

export function toleratedFor(env: ElbowModifierEnv, exercise: ExerciseCode): ToleratedVolume | undefined {
  return env.tolerated?.find((t) => t.exercise === exercise)
}

/**
 * Korak 6: `min(%, plafon)`, pa donja granica tolerisanog po seriji (F7.4): ako plafon spusti seriju
 * ispod `min(tolerisano, plan)` ponavljanja, procenat se vraća na najmanji koji to daje.
 */
export function elbowCapPct(env: ElbowModifierEnv, q: PctQuery): Pct {
  const cap = capFor(env, q.exercise)
  const capped = cap === null ? q.pct : Math.min(q.pct, cap)
  const tol = toleratedFor(env, q.exercise)?.repsPerSet
  if (!tol || capped >= q.pct || !q.base || !FLOOR_KINDS.includes(q.blockKind)) return capped
  const max = env.maxes?.[q.base]?.value
  if (!max) return capped
  const target = Math.min(tol, reps(q.pct, max))
  return Math.max(capped, Math.min(q.pct, floorPct(target, max)))
}

// ---------------------------------------------------------------------------
// Pauze
// ---------------------------------------------------------------------------

/**
 * Korak 9: faktor pauze L faze za blokove sa vučom ili potiskom; samostalni P blokovi
 * (samo pred-vežbe / propadanje) imaju faktor P faze (P3 ×1.25), noge i core 1.
 */
export function elbowRestFactor(env: ElbowModifierEnv, q: VolumeQuery): number {
  if (q.exercises.length > 0 && q.exercises.every((e) => isDipsFlow(e))) return dipsParams(env.dips).restFactor
  if (q.patterns.includes("vuca") || q.patterns.includes("potisak")) return elbowParams(env.elbow).restFactor
  return 1
}

/** Modifikatori bloka; `factor` = V bloka (null → iz upita). */
export function elbowBlockModifiers(env: ElbowModifierEnv, factor: number | null): Partial<BlockModifiers> {
  const v = (q: VolumeQuery) => factor ?? queryVolumeFactor(env, q)
  return {
    capPct: (q) => elbowCapPct(env, q),
    sets: (n, q) => scaleSets(n, v(q)),
    peak: (p, q) => scalePeak(p, v(q)),
    restFactor: (q) => elbowRestFactor(env, q),
  }
}

// ---------------------------------------------------------------------------
// Volumen (rast ≤ 15%, tolerisano ukupno)
// ---------------------------------------------------------------------------

/** Blokovi čija je šema jedna serija (stepenici / delovi), × broj serija. */
const PER_SET_SCHEME_KINDS: readonly string[] = ["jr", "ladder", "th_bh"]

/** Ukupno ponavljanja stavke u bloku (vremenske stavke 0; penalty serija nije planirana, 0). */
export function itemVolume(block: GeneratedBlock, item: GeneratedItem): number {
  const sets = block.sets ?? 1
  if (block.meta.penalty?.position === item.position) return 0
  if (item.repsScheme) {
    const sum = item.repsScheme.reduce((a, b) => a + b, 0)
    return PER_SET_SCHEME_KINDS.includes(block.kind) ? sum * sets : sum
  }
  if (item.reps !== null) return item.reps * sets
  return 0
}

/** Vežbe na koje se odnosi ograničenje rasta: vuča i sklek varijante van P toka. */
export function isGrowthTracked(item: GeneratedItem): boolean {
  const def = getExercise(item.exerciseCode)
  if (isDipsFlow(item.exerciseCode, item.substitutedFrom)) return false
  return def.pattern === "vuca" || def.family === "sklek"
}

export type VolumeMap = Map<ExerciseCode, number>

export function dayVolumes(blocks: readonly GeneratedBlock[], filter: (i: GeneratedItem) => boolean = () => true): VolumeMap {
  const out: VolumeMap = new Map()
  for (const b of blocks) {
    for (const it of b.items) {
      if (!filter(it)) continue
      out.set(it.exerciseCode, (out.get(it.exerciseCode) ?? 0) + itemVolume(b, it))
    }
  }
  return out
}

const blocksWith = (blocks: readonly GeneratedBlock[], e: ExerciseCode, adjustable?: readonly boolean[]) =>
  blocks
    .filter((b) => b.items.some((i) => i.exerciseCode === e) && adjustable?.[b.position] !== false)
    .map((b) => b.position)

export interface VolumeControl {
  /** Nominalni V po bloku (pozicija). */
  nominal: readonly number[]
  /** Proširi dan sa V po bloku. */
  expand: (factors: readonly number[]) => GeneratedBlock[]
  /** Najviše ukupno po vežbi (rast ≤ 15%). */
  limits: ReadonlyMap<ExerciseCode, number>
  /** Tolerisano ukupno po treningu (pre poređenja sa punim planom). */
  floors: ReadonlyMap<ExerciseCode, number>
  /** Blokovi na koje V deluje (podrazumevano svi). */
  adjustable?: readonly boolean[]
}

export interface VolumeResult {
  blocks: GeneratedBlock[]
  factors: number[]
  limitedBy: ("rast" | "tolerisano" | null)[]
}

const MAX_ITER = 30

/**
 * Faktori V po bloku: nominalni → spušteni dok vežba ne pređe granicu rasta (najviše do
 * MIN_VOLUME_FACTOR) → podignuti dok ukupno ne dostigne `min(tolerisano, pun plan)` (najviše V = 1).
 */
export function controlVolume(c: VolumeControl): VolumeResult {
  const f = [...c.nominal]
  const limitedBy: VolumeResult["limitedBy"] = f.map(() => null)
  let blocks = c.expand(f)

  if (c.limits.size) {
    for (let iter = 0; iter < MAX_ITER; iter++) {
      const vol = dayVolumes(blocks, isGrowthTracked)
      let changed = false
      for (const [e, limit] of c.limits) {
        const v = vol.get(e) ?? 0
        if (v <= limit + 1e-9) continue
        const ratio = limit / v
        for (const pos of blocksWith(blocks, e, c.adjustable)) {
          const next = Math.max(MIN_VOLUME_FACTOR, Math.min(f[pos] * ratio, f[pos] - 0.02))
          if (next < f[pos]) {
            f[pos] = next
            limitedBy[pos] = "rast"
            changed = true
          }
        }
      }
      if (!changed) break
      blocks = c.expand(f)
    }
  }

  if (c.floors.size) {
    const full = dayVolumes(c.expand(c.nominal.map(() => 1)))
    for (let iter = 0; iter < MAX_ITER; iter++) {
      const vol = dayVolumes(blocks)
      let changed = false
      for (const [e, tol] of c.floors) {
        const target = Math.min(tol, full.get(e) ?? 0)
        const v = vol.get(e) ?? 0
        if (v >= target) continue
        const ratio = v > 0 ? target / v : 2
        for (const pos of blocksWith(blocks, e, c.adjustable)) {
          const next = Math.min(1, Math.max(f[pos] * ratio, f[pos] + 0.05))
          if (next > f[pos]) {
            f[pos] = next
            limitedBy[pos] = "tolerisano"
            changed = true
          }
        }
      }
      if (!changed) break
      blocks = c.expand(f)
    }
  }
  return { blocks, factors: f, limitedBy }
}

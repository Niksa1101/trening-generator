// Zajedničke pomoćne za šablone: kratke oznake pauza i ABS/HIIT placeholderi (D17-engine).

import type {
  BlockSpec,
  ExerciseCode,
  ItemSpec,
  Pct,
  RestSpec,
  TemplateId,
  TestCode,
} from "../types"

/** Fiksna pauza ili opseg ("120–150s"). */
export function sec(s: number, maxSec?: number): RestSpec {
  return maxSec === undefined
    ? { kind: "fiksna", sec: s }
    : { kind: "fiksna", sec: s, maxSec }
}

/** "Do Xs" */
export function upTo(s: number): RestSpec {
  return { kind: "do", sec: s }
}

export const MIN_REST: RestSpec = { kind: "minimalna" }

/** Stavka sa procentom (opciono druga baza). */
export function at(
  exercise: ExerciseCode,
  pct: Pct,
  base?: TestCode
): ItemSpec {
  return base === undefined ? { exercise, pct } : { exercise, pct, base }
}

/** Dodatni podaci ABS/HIIT placeholdera (D17-engine), prepisuju se u `meta`. */
export interface PlaceholderMeta {
  template?: TemplateId | "deload"
  templateWeek?: number
  /** Deload: "lagano" (ABS nivo 1), "pola" (½ HIIT-a). */
  intensity?: "lagano" | "pola"
  /** Zimski "ABS-HIIT n" (jedan `hiit` video sa oba dela). */
  combo?: boolean
  /** Broj krugova videa/bloka (Zimski od ned. 4: 2). */
  circuits?: number
  /** Pauza između krugova (Zimski: 2–3 min). */
  circuitRestSec?: number
  circuitRestMaxSec?: number
}

function placeholder(
  kind: "abs" | "hiit",
  level: number,
  extra: PlaceholderMeta
): BlockSpec {
  return {
    kind,
    level,
    rounds: 0,
    items: [],
    meta: {
      placeholder: true,
      ...(level > 0 ? { sourceLevel: level } : {}),
      ...extra,
    },
  }
}

/**
 * ABS placeholder (PRD F8, Sistem 4I). `level` = nivo iz podataka (npr. Letnji "Video ABS 3"),
 * 0 = bira `abs-hiit.ts` (F8.3); biblioteka sme da ga prepiše.
 */
export function absPlaceholder(
  level: number,
  extra: PlaceholderMeta = {}
): BlockSpec {
  return placeholder("abs", level, extra)
}

/** HIIT placeholder (PRD F8, Sistem 4I); `level` kao kod `absPlaceholder`. */
export function hiitPlaceholder(
  level: number,
  extra: PlaceholderMeta = {}
): BlockSpec {
  return placeholder("hiit", level, extra)
}

/** Da li je blok ABS/HIIT placeholder (D17-engine). */
export function isPlaceholder(spec: BlockSpec): boolean {
  return (
    (spec.kind === "abs" || spec.kind === "hiit") &&
    spec.items.length === 0 &&
    spec.meta?.placeholder === true
  )
}

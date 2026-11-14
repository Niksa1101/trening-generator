// Pauze po tipu bloka i procentu (Sistem 5) + faktor pauze (Sistem 13.3; lakat ga daje kasnije).

import { getExercise } from "./exercises"
import { normalize } from "./formula"
import type {
  BlockKind,
  ExerciseCode,
  RestKind,
  RestSpec,
  TemplateId,
} from "./types"

/** Razrešena pauza; mapira se na `plan_block.rest_*` (+ `meta.restMaxSec`, `meta.restExtraSec`). */
export interface RestValue {
  kind: RestKind
  /** `fiksna`, `do`, `active_rest` (prozor). */
  sec: number | null
  /** Gornja granica opsega ("120–150s"). */
  maxSec: number | null
  perRepSec: number | null
  extraSec: number | null
  text: string | null
}

export interface RestQuery {
  blockKind: BlockKind
  template?: TemplateId
  /** Najveći planirani procenat u bloku (top serija). */
  pct?: number | null
  exercises: readonly ExerciseCode[]
  /** Serije / krugovi. */
  sets?: number | null
  /** Blok ima "× MAX" ili lestvicu do otkaza. */
  max?: boolean
}

const fixed = (sec: number, maxSec?: number): RestSpec =>
  maxSec === undefined
    ? { kind: "fiksna", sec }
    : { kind: "fiksna", sec, maxSec }

/**
 * Pravila iz Sistema 5 (tabela "Tip serije → Pauza"). Šabloni uglavnom zadaju pauzu
 * iz podataka (Sistem 7); ovo je podrazumevano za `{ kind: "auto" }`.
 */
export function defaultRest(q: RestQuery): RestSpec {
  const defs = q.exercises.map(getExercise)
  const pct = q.pct ?? 0
  const hasAZ = q.exercises.includes("apsolutni_zgib")

  switch (q.blockKind) {
    case "emom":
      return { kind: "emom" }
    case "talas":
      return { kind: "po_ponavljanju", perRepSec: 5 }
    case "piramida_silazna":
      return { kind: "do", sec: 60 }
    case "lestvica":
      return hasAZ && q.max ? { kind: "do", sec: 150 } : { kind: "do", sec: 90 }
    case "piramida_puna":
    case "silazne":
    case "kruzni":
    case "abs":
    case "hiit":
      return { kind: "minimalna" }
    case "jr":
    case "ladder":
    case "active_rest":
      return { kind: "active_rest" }
    case "tekst":
    case "test":
      return { kind: "nema" }
    case "myo":
    case "th_bh":
      return fixed(180)
    case "penalty":
      return fixed(120)
    case "tempo":
      return fixed(120, 180)
    default:
      break
  }

  // Noge: 60s (glute bridge 45s).
  if (defs.length > 0 && defs.every((d) => d.pattern === "noge")) {
    return defs.every(
      (d) => d.code === "glute_bridge" || d.code === "glute_bridge_1n"
    )
      ? fixed(45)
      : fixed(60)
  }

  if (q.blockKind === "superset" || q.blockKind === "kompleks") {
    if (hasAZ) return fixed(150, 180)
    if (defs.length <= 2) return pct >= 0.45 ? fixed(180, 240) : fixed(180)
    return (q.sets ?? 0) >= 9 ? fixed(60, 120) : fixed(120, 180)
  }

  // ravne / top_backoff
  if (hasAZ) {
    if (q.max) return fixed(q.template === "beast" ? 240 : 150)
    return pct >= 0.9 ? fixed(150, 180) : fixed(120, 150)
  }
  if (
    q.template === "zimski" &&
    pct >= 0.4 &&
    pct <= 0.75 &&
    q.blockKind === "ravne"
  ) {
    return q.sets === 3 ? fixed(180) : fixed(120)
  }
  if (q.blockKind === "top_backoff" && q.template === "zimski")
    return fixed(180)
  if (q.template === "beast" && pct <= 0.4 && (q.sets ?? 0) >= 8)
    return fixed(90)
  if (pct >= 0.6) {
    const pull = defs.some((d) => d.family === "zgib")
    return pull && pct >= 0.9 ? fixed(360) : fixed(300)
  }
  // Lake pomoćne ravne (Beast D8: A 5×30% 90s, incline 5×30% 60s).
  return defs.every((d) => d.family === "sklek") ? fixed(60) : fixed(90)
}

/** RestSpec → RestValue (`auto` se razrešava po Sistemu 5). */
export function resolveRest(spec: RestSpec, q: RestQuery): RestValue {
  const s = spec.kind === "auto" ? defaultRest(q) : spec
  const base: RestValue = {
    kind: "nema",
    sec: null,
    maxSec: null,
    perRepSec: null,
    extraSec: null,
    text: null,
  }
  switch (s.kind) {
    case "fiksna":
    case "do":
      return { ...base, kind: s.kind, sec: s.sec, maxSec: s.maxSec ?? null }
    case "po_ponavljanju":
      return {
        ...base,
        kind: s.kind,
        perRepSec: s.perRepSec,
        extraSec: s.extraSec ?? null,
      }
    case "active_rest":
      return { ...base, kind: s.kind, sec: s.sec ?? null, text: s.text ?? null }
    case "minimalna":
    case "emom":
    case "nema":
      return { ...base, kind: s.kind }
    /* v8 ignore next 2 -- `auto` je razrešen iznad */
    default:
      return base
  }
}

/** Zaokruživanje produžene pauze nagore na 5s (npr. 30s × 1.5 = 45s, 45s × 1.25 = 60s). */
export function roundRestSec(sec: number): number {
  return Math.ceil(normalize(sec / 5)) * 5
}

/** Pauza × faktor (Sistem 13.3). Faktor 1 ne menja ništa. */
export function scaleSec(sec: number | null, factor: number): number | null {
  if (sec === null || factor === 1) return sec
  return roundRestSec(sec * factor)
}

/** Primena faktora pauze (Sistem 13.3) na pauzu bloka. EMOM interval: `scaleSec`. */
export function applyRestFactor(rest: RestValue, factor: number): RestValue {
  if (!(factor > 0))
    throw new RangeError(`Faktor pauze mora biti > 0, dobijeno ${factor}`)
  if (factor === 1) return rest
  return {
    ...rest,
    sec: scaleSec(rest.sec, factor),
    maxSec: scaleSec(rest.maxSec, factor),
    perRepSec:
      rest.perRepSec === null
        ? null
        : Math.ceil(normalize(rest.perRepSec * factor)),
    extraSec: scaleSec(rest.extraSec, factor),
  }
}

/** Prikaz pauze (PRD F4.5): "300s", "120–150s", "Do 90s", "min", "EMOM", "5s po pon.". */
export function formatRest(
  rest: RestValue,
  emomIntervalSec?: number | null
): string {
  const range = (sec: number | null, max: number | null) =>
    max !== null && max !== sec ? `${sec}–${max}s` : `${sec}s`
  switch (rest.kind) {
    case "fiksna":
      return range(rest.sec, rest.maxSec)
    case "do":
      return `Do ${range(rest.sec, rest.maxSec)}`
    case "minimalna":
      return "min"
    case "emom":
      return emomIntervalSec ? `EMOM ${emomIntervalSec}s` : "EMOM"
    case "po_ponavljanju":
      return `${rest.perRepSec}s po pon.`
    case "active_rest":
      return rest.sec ? `active rest ${rest.sec}s` : "active rest"
    case "nema":
      return ""
  }
}

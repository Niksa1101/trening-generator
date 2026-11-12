// Čista logika pauze, EMOM-a i beep testa (PRD F6.1–F6.3). Brojevi su samo iz sačuvanog plana
// (`plan_block.rest_*`, `meta`); ništa se ne računa iz maxeva.

import type { RestKind } from "@/lib/engine/types"

export interface RestBlock {
  kind: string
  restKind: RestKind
  restSec: number | null
  restPerRepSec: number | null
  emomIntervalSec: number | null
  sets: number | null
  meta: Record<string, unknown>
}

export type RestPlan =
  | {
      mode: "countdown"
      sec: number
      /** Gornja granica opsega ("120–150s"). */
      maxSec: number | null
      /** "Do Xs": X je najviše, ne tačno. */
      upTo: boolean
    }
  | { mode: "stopwatch" }

/** Vrste pauze koje se pokreću same posle čekiranja serije (F6.1). */
export const AUTO_REST_KINDS: ReadonlySet<RestKind> = new Set([
  "fiksna",
  "do",
  "minimalna",
  "po_ponavljanju",
])

const num = (v: unknown): number | null =>
  typeof v === "number" && Number.isFinite(v) ? v : null

/** Grupa talasa kojoj pripada serija `setIndex` (`meta.groups` = broj serija po grupi). */
export function groupOf(
  meta: Record<string, unknown>,
  setIndex: number
): number {
  const groups = Array.isArray(meta.groups) ? (meta.groups as unknown[]) : []
  let acc = 0
  for (let g = 0; g < groups.length; g++) {
    acc += num(groups[g]) ?? 0
    if (setIndex < acc) return g
  }
  return Math.max(0, groups.length - 1)
}

/** Dodatak na pauzu po ponavljanju (talas: broj ili niz po grupi). */
function extraSec(meta: Record<string, unknown>, setIndex: number): number {
  const e = meta.restExtraSec
  if (Array.isArray(e)) return num(e[groupOf(meta, setIndex)]) ?? 0
  return num(e) ?? 0
}

/**
 * Pauza posle serije `setIndex` (F6.1): `fiksna` i `do` odbrojavaju, `minimalna` meri proteklo
 * vreme, `po_ponavljanju` = ponavljanja × `rest_per_rep_sec` + dodatak (talas). `manual` dozvoljava
 * i `active_rest` (dugme tajmera); `emom` i `nema` nemaju pauzu (EMOM ima svoj tajmer).
 * `reps` = urađena ponavljanja (stvarni broj ili cilj); bez njih talas koristi `meta.groupRestSec`.
 */
export function restPlan(
  block: RestBlock,
  opts: { setIndex: number; reps: number | null; manual?: boolean }
): RestPlan | null {
  const maxSec = num(block.meta.restMaxSec)
  switch (block.restKind) {
    case "fiksna":
      return block.restSec !== null && block.restSec > 0
        ? {
            mode: "countdown",
            sec: block.restSec,
            maxSec: maxSec !== null && maxSec > block.restSec ? maxSec : null,
            upTo: false,
          }
        : null
    case "do":
      return block.restSec !== null && block.restSec > 0
        ? { mode: "countdown", sec: block.restSec, maxSec: null, upTo: true }
        : null
    case "minimalna":
      return { mode: "stopwatch" }
    case "po_ponavljanju": {
      const perRep = block.restPerRepSec
      let sec: number | null = null
      if (perRep !== null && opts.reps !== null) {
        sec = opts.reps * perRep + extraSec(block.meta, opts.setIndex)
      } else if (Array.isArray(block.meta.groupRestSec)) {
        sec = num(
          (block.meta.groupRestSec as unknown[])[
            groupOf(block.meta, opts.setIndex)
          ]
        )
      }
      return sec !== null && sec > 0
        ? { mode: "countdown", sec, maxSec: null, upTo: false }
        : null
    }
    case "active_rest":
      return opts.manual && block.restSec !== null && block.restSec > 0
        ? { mode: "countdown", sec: block.restSec, maxSec: null, upTo: false }
        : null
    case "emom":
    case "nema":
      return null
  }
}

/** Blokovi gde se krug završava tek kad su urađene sve stavke (pauza ide posle kruga). */
export const ROUND_BLOCK_KINDS: ReadonlySet<string> = new Set([
  "superset",
  "kompleks",
  "kruzni",
  "talas",
  "abs",
])

/** Stavka čija ponavljanja određuju pauzu "po pon." (talas: prva stavka sa šemom). */
export function perRepReferenceIndex(
  items: readonly { repsScheme: number[] | null }[]
): number {
  const i = items.findIndex((it) => it.repsScheme !== null)
  return i < 0 ? 0 : i
}

// ---------------------------------------------------------------------------
// EMOM (F6.2)
// ---------------------------------------------------------------------------

export interface EmomInterval {
  /** Indeksi stavki bloka koje se rade u ovom intervalu (vežba ili par). */
  items: number[]
  /** `set_index` za te stavke (krug). */
  setIndex: number
}

/**
 * Intervali EMOM bloka: bez rotacije svaki interval je ceo par/kompleks (serija = interval,
 * `sets` intervala); sa rotacijom (`meta.rotate`, deload) svaki interval je sledeća vežba,
 * `sets` krugova × broj vežbi (D44).
 */
export function emomIntervals(
  block: Pick<RestBlock, "sets" | "meta">,
  itemCount: number
): EmomInterval[] {
  const rounds = block.sets ?? 0
  if (itemCount <= 0 || rounds <= 0) return []
  const out: EmomInterval[] = []
  if (block.meta.rotate === true) {
    for (let k = 0; k < rounds * itemCount; k++)
      out.push({ items: [k % itemCount], setIndex: Math.floor(k / itemCount) })
  } else {
    const all = Array.from({ length: itemCount }, (_, i) => i)
    for (let k = 0; k < rounds; k++) out.push({ items: all, setIndex: k })
  }
  return out
}

// ---------------------------------------------------------------------------
// Beep test (F6.3)
// ---------------------------------------------------------------------------

/** Intervali beep testa (Sistem 2.3): zgib 60s, sklek 30s, propadanje 45s. */
export const BEEP_INTERVAL_SEC = { BEEP_Z: 60, BEEP_S: 30, BEEP_P: 45 } as const
export type BeepCode = keyof typeof BEEP_INTERVAL_SEC

export function isBeepCode(code: string): code is BeepCode {
  return code in BEEP_INTERVAL_SEC
}

/** Nivo koji je u toku za `completedRounds` završenih intervala: nivo n traži n ponavljanja. */
export function beepLevel(completedRounds: number): number {
  return Math.max(0, completedRounds) + 1
}

/** "Nisam stigao": rezultat je poslednji završeni nivo (nivo u toku nije završen). */
export function beepResult(completedRounds: number): number {
  return Math.max(0, completedRounds)
}

// Zajednički oblik golden fixture-a i poređenje sa izlazom `expandBlocks`.
// Fixture sadrži samo brojeve iz originalnih planova (Podaci se ne commituju).

import type { GeneratedBlock } from "@/lib/engine"

/** Jedna stavka: ponavljanja, šema po seriji, "MAX", lestvica "do otkaza" ili vreme. */
export type GoldenItem = number | number[] | "MAX" | "otkaz" | { sec: number }

export interface GoldenBlock {
  /** Broj serija/krugova/rundi; izostavljeno kad podaci pišu "/" (lestvice). */
  sets?: number
  /**
   * Pauza: "300", "60-90", "do 150", "min", "emom 60", "active", "active 120",
   * "talas 60/90/120/150/180" (Do Xs po grupi).
   */
  rest: string
  items: GoldenItem[]
  /** Myo rep (+3+2). */
  tail?: number[]
  /** Izdržaj između delova serije (Zimski MAXXING): "TH 5" / "BH 5". */
  hold?: string
}

export interface GoldenDay {
  /** Dan u podacima (D8 …). */
  abs: number
  /** Nedelja šablona (2 …). */
  week: number
  /** Dan u nedelji šablona (1–6). */
  day: number
  /** Blokovi bez ABS/HIIT placeholdera, istim redom kao u podacima. */
  blocks: GoldenBlock[]
}

/** Odstupanje podataka od ceil formule (Sistem 11) ili nova anomalija. */
export interface GoldenException {
  abs: number
  block: number
  /** Stavka (za brojeve); izostavljeno za pauzu. */
  item?: number
  /** Serija u šemi. */
  set?: number
  field?: "rest"
  /** Šta piše u podacima. */
  data: number | string
  /** Šta daje šablon (ceil). */
  generated: number | string
  reason: string
}

/** Talas: grupe serija × vrednost po grupi → niz po seriji. */
export function wave(groups: number[], values: number[]): number[] {
  return groups.flatMap((g, i) => Array<number>(g).fill(values[i]))
}

/** 1, 2, … n (korak 1 ili 2). */
export function up(peak: number, step = 1): number[] {
  const out: number[] = []
  for (let v = step; v <= peak; v += step) out.push(v)
  return out
}

/** n, …, 2, 1 */
export function down(peak: number): number[] {
  return up(peak).reverse()
}

function restOf(b: GeneratedBlock): string {
  switch (b.restKind) {
    case "fiksna": {
      const max = b.meta.restMaxSec
      return max !== undefined && max !== b.restSec
        ? `${b.restSec}-${max}`
        : `${b.restSec}`
    }
    case "do":
      return `do ${b.restSec}`
    case "minimalna":
      return "min"
    case "emom":
      return `emom ${b.emomIntervalSec}`
    case "po_ponavljanju":
      return `talas ${(b.meta.groupRestSec ?? []).join("/")}`
    case "active_rest":
      return b.restSec === null ? "active" : `active ${b.restSec}`
    default:
      return ""
  }
}

/** GeneratedBlock → oblik fixture-a. `withSets` = da li fixture navodi broj serija. */
export function normalizeBlock(
  b: GeneratedBlock,
  withSets: boolean
): GoldenBlock {
  const items: GoldenItem[] = b.items.map((i) => {
    if (i.durationSec !== null) return { sec: i.durationSec }
    if (i.note === "MAX") return "MAX"
    if (i.note === "do otkaza") return "otkaz"
    return i.reps ?? i.repsScheme ?? []
  })
  const out: GoldenBlock = { rest: restOf(b), items }
  if (withSets && b.sets !== null) out.sets = b.sets
  if (b.meta.myoTail) out.tail = b.meta.myoTail
  if (b.meta.holds) out.hold = `${b.meta.holds.code} ${b.meta.holds.sec}`
  return out
}

/** Primeni izuzetke na kopiju fixture-a (podatak → ceil vrednost), uz proveru da podatak odgovara. */
export function applyExceptions(
  day: GoldenDay,
  exceptions: readonly GoldenException[]
): GoldenDay {
  const blocks: GoldenBlock[] = structuredClone(day.blocks)
  for (const e of exceptions.filter((x) => x.abs === day.abs)) {
    const block = blocks[e.block]
    if (!block) throw new Error(`D${e.abs}: nema bloka ${e.block}`)
    if (e.field === "rest") {
      if (block.rest !== e.data)
        throw new Error(`D${e.abs}/${e.block}: pauza ${block.rest} ≠ ${e.data}`)
      block.rest = String(e.generated)
      continue
    }
    const idx = e.item ?? 0
    const cur = block.items[idx]
    if (Array.isArray(cur)) {
      const set = e.set ?? 0
      if (cur[set] !== e.data)
        throw new Error(
          `D${e.abs}/${e.block}/${idx}[${set}]: ${cur[set]} ≠ ${e.data}`
        )
      cur[set] = Number(e.generated)
    } else {
      if (cur !== e.data)
        throw new Error(
          `D${e.abs}/${e.block}/${idx}: ${String(cur)} ≠ ${e.data}`
        )
      block.items[idx] = Number(e.generated)
    }
  }
  return { ...day, blocks }
}

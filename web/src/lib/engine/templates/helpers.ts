// Pomoćne funkcije za šablone (Beast, Zimski; mogu i ostali): "najteži hvat" (PRD F3.4)
// i varijanta bez apsolutnog zgiba (PRD F2.5). Pauze i ABS/HIIT placeholderi su u `common.ts`.

import type {
  BlockSpec,
  ItemSpec,
  RestSpec,
  TemplateDay,
  TemplateWeek,
} from "../types"

/** Pauza popunjena laganom vežbom (Sistem 4G, Zimski). */
export const ACTIVE_REST: RestSpec = { kind: "active_rest" }

// ---------------------------------------------------------------------------
// Stavke bloka i "najteži hvat" (PRD F3.4)
// ---------------------------------------------------------------------------

/** Sve stavke bloka (top serija za top + back-off). */
export function blockItems(spec: BlockSpec): ItemSpec[] {
  switch (spec.kind) {
    case "ravne":
    case "tempo":
    case "silazne":
    case "myo":
    case "jr":
    case "ladder":
    case "th_bh":
      return [spec.item]
    case "penalty":
      return [spec.item, spec.penalty]
    case "top_backoff":
      return [spec.top]
    case "active_rest":
      return spec.exercise ? [{ exercise: spec.exercise }] : []
    case "tekst":
    case "test":
      return []
    default:
      return spec.items
  }
}

const HEAVY_TOP_PCT = 0.8

function isHeavyItem(item: ItemSpec): boolean {
  if (item.exercise === "apsolutni_zgib" || item.max === true) return true
  return (
    (item.base === "Zs" || item.base === "Ps") &&
    item.pct !== undefined &&
    item.pct >= HEAVY_TOP_PCT
  )
}

/**
 * PRD F3.4: dan sa najtežim hvatom = AZ (bilo koji), MAX (i lestvica do otkaza),
 * top serije ≥ 80% Zs/Ps, myo setovi ili penalty serije (iznad maxa, D69-engine).
 */
export function isHeavyGripBlock(spec: BlockSpec): boolean {
  if (spec.kind === "myo" || spec.kind === "penalty") return true
  if (spec.kind === "lestvica" && "toFailure" in spec.target) return true
  return blockItems(spec).some(isHeavyItem)
}

export function hasHeavyGrip(blocks: readonly BlockSpec[]): boolean {
  return blocks.some(isHeavyGripBlock)
}

/** Šablonski dan; `heavyGrip` se izvodi iz blokova (PRD F3.4). */
export function templateDay(
  role: TemplateDay["role"],
  priority: number,
  day: number,
  title: string,
  blocks: BlockSpec[]
): TemplateDay {
  return { role, priority, heavyGrip: hasHeavyGrip(blocks), day, title, blocks }
}

// ---------------------------------------------------------------------------
// Varijanta bez apsolutnog zgiba (PRD F2.5: AZ < 5, prazno ili lakat režim)
// ---------------------------------------------------------------------------

const isAZ = (i: ItemSpec) => i.exercise === "apsolutni_zgib"

/**
 * Uklanja AZ iz bloka: blok samo sa AZ nestaje (null), superset/kompleks sa jednom
 * preostalom vežbom postaje ravne serije (isti broj serija i pauza), talas/EMOM/
 * piramide gube AZ stavku. Blokovi bez AZ se vraćaju nepromenjeni.
 */
export function withoutAZBlock(spec: BlockSpec): BlockSpec | null {
  if (!blockItems(spec).some(isAZ)) return spec
  switch (spec.kind) {
    case "superset":
    case "kompleks": {
      const items = spec.items.filter((i) => !isAZ(i))
      if (items.length === 0) return null
      if (items.length === 1) {
        return {
          kind: "ravne",
          sets: spec.sets,
          item: items[0],
          rest: spec.rest,
          ...(spec.meta ? { meta: spec.meta } : {}),
        }
      }
      return { ...spec, items }
    }
    case "talas":
    case "emom":
    case "kruzni":
    case "piramida_silazna":
    case "piramida_puna":
    case "lestvica": {
      const items = spec.items.filter((i) => !isAZ(i))
      return items.length === 0 ? null : { ...spec, items }
    }
    default:
      // ravne, tempo, top + back-off, myo… sa AZ: ceo blok otpada.
      return null
  }
}

export function withoutAZDay(day: TemplateDay): TemplateDay {
  const blocks = day.blocks
    .map(withoutAZBlock)
    .filter((b): b is BlockSpec => b !== null)
  return { ...day, heavyGrip: hasHeavyGrip(blocks), blocks }
}

export function withoutAZ(weeks: readonly TemplateWeek[]): TemplateWeek[] {
  return weeks.map((w) => ({ ...w, days: w.days.map(withoutAZDay) }))
}

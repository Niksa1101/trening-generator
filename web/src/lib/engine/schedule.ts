// Mapiranje šablonske nedelje na raspored korisnika (PRD F3.4, D10; Sistem 13.7).
//  - slot 1 = prvi upper dan posle odmora (od početka kalendarske nedelje ciklusa),
//    ostali slotovi idu ciklično posle njega; isto za dane nogu,
//  - prioritetna lista po šablonu; poslednji slot naizmenično deli preostale dane
//    (neparne nedelje prvi, parne drugi…), izostavljeni dan se ne prebacuje,
//  - višak slotova = odmor,
//  - najteži hvat samo na slotu 1 (D30-engine): na ostalim slotovima AZ ×MAX i lestvice do otkaza
//    → 2 × 70%, myo → ravne 70/60/50%, penalty → ravne 70%, top ≥ 80% Zs/Ps → 75%;
//    pred-teški slot: plafon vuče 75%,
//  - lakat (L0–L2): slot 3 samo EMOM ≥ 60s (`elbowSlot3EmomOnly`, uključuje lakat politika).

import type { BlockModifiers, PctQuery } from "./blocks"
import { EngineError } from "./errors"
import { descendingCount } from "./formula"
import { blockItems } from "./templates/helpers"
import {
  type BlockSpec,
  type DayRole,
  type GeneratedBlock,
  type ItemSpec,
  type OmittedDay,
  type Pct,
  SCHEDULE_DAYS,
  type Schedule,
  type ScheduleDay,
  type ScheduleSlot,
  type TemplateDay,
  type TemplateWeek,
} from "./types"

/** PRD F3.4: plafon vuče na pred-teškom slotu i plafon "najtežeg hvata" van slota 1. */
export const PRE_HEAVY_PULL_CAP: Pct = 0.75
/** AZ ×MAX / lestvica do otkaza van slota 1 → 2 × 70%. */
export const DE_HEAVY_PCT: Pct = 0.7
export const DE_HEAVY_SETS = 2
/** Myo van slota 1 → ravne serije 70/60/50%. */
export const DE_HEAVY_MYO: readonly Pct[] = [0.7, 0.6, 0.5]
/** Penalty serije van slota 1 (i dok je MAX zabranjen u laktu) → ravne 70% iste baze, bez kaznenih serija (D69-engine). */
export const DE_HEAVY_PENALTY_PCT: Pct = 0.7
/** Pred-teški slot: najviše ovoliko dana pre slota 1 (D30-engine). */
export const PRE_HEAVY_MAX_GAP = 2
/** Sistem 13.7 / PRD F3.4: EMOM na slotu 3 u L0–L2. */
export const ELBOW_MIN_EMOM_SEC = 60

export const OMITTED_REASON = "izostavljeno zbog rasporeda"

export interface ScheduleRules {
  minUpper: number
  maxUpper: number
  minLegs: number
  maxLegs: number
}

/** PRD F3.4: 2–4 upper, 1–2 dana nogu. */
export const SCHEDULE_RULES: Readonly<ScheduleRules> = Object.freeze({
  minUpper: 2,
  maxUpper: 4,
  minLegs: 1,
  maxLegs: 2,
})

const dayIdx = (d: ScheduleDay) => SCHEDULE_DAYS.indexOf(d)
const at = (i: number): ScheduleDay => SCHEDULE_DAYS[((i % 7) + 7) % 7]

/**
 * Validacija rasporeda (PRD F3.4): 7 dana, 2–4 upper, 1–2 noge; u lakat režimu
 * dva upper dana nikad zaredom (i ned → pon), korak 8 (F) pipeline-a.
 */
export function validateSchedule(
  schedule: Schedule,
  opts: { elbowMode?: boolean } = {}
): void {
  for (const d of SCHEDULE_DAYS) {
    const v = schedule[d] as ScheduleSlot | undefined
    if (v !== "upper" && v !== "noge" && v !== "odmor") {
      throw new EngineError("invalid_schedule", `Raspored: nepoznata vrednost za ${d}`)
    }
  }
  const upper = SCHEDULE_DAYS.filter((d) => schedule[d] === "upper").length
  const legs = SCHEDULE_DAYS.filter((d) => schedule[d] === "noge").length
  const r = SCHEDULE_RULES
  if (upper < r.minUpper || upper > r.maxUpper) {
    throw new EngineError("invalid_schedule", `Raspored mora imati ${r.minUpper}–${r.maxUpper} upper dana (ima ${upper})`)
  }
  if (legs < r.minLegs || legs > r.maxLegs) {
    throw new EngineError("invalid_schedule", `Raspored mora imati ${r.minLegs}–${r.maxLegs} dana nogu (ima ${legs})`)
  }
  if (opts.elbowMode) {
    for (let i = 0; i < 7; i++) {
      if (schedule[at(i)] === "upper" && schedule[at(i + 1)] === "upper") {
        throw new EngineError(
          "invalid_schedule",
          `Lakat režim: dva upper dana zaredom (${at(i)}, ${at(i + 1)})`
        )
      }
    }
  }
}

export interface SlotOrder {
  /** Dan slota 1 (posle odmora). */
  anchor: ScheduleDay
  /** Upper dani redom: [slot 1, slot 2, …]. */
  upper: ScheduleDay[]
  /** Dani nogu redom (ciklično od slota 1). */
  legs: ScheduleDay[]
  /** Pred-teški upper slot (PRD F3.4: "dan pre" slota 1, uz najviše 1 dan odmora između), ako postoji. */
  preHeavy: ScheduleDay | null
}

/**
 * Redosled slotova (D30-engine). Slot 1 = prvi upper dan (od `weekStart`) kome je prethodni dan
 * odmor; ako takvog nema, prvi upper dan kome prethodni nije upper; inače prvi upper dan.
 */
export function slotOrder(
  schedule: Schedule,
  weekStart: ScheduleDay = "pon"
): SlotOrder {
  const s0 = dayIdx(weekStart)
  const scan = Array.from({ length: 7 }, (_, i) => s0 + i)
  const isUpper = (i: number) => schedule[at(i)] === "upper"
  const anchorIdx =
    scan.find((i) => isUpper(i) && schedule[at(i - 1)] === "odmor") ??
    scan.find((i) => isUpper(i) && !isUpper(i - 1)) ??
    scan.find(isUpper)
  if (anchorIdx === undefined) {
    throw new EngineError("invalid_schedule", "Raspored nema upper dan")
  }
  const cyc = Array.from({ length: 7 }, (_, i) => at(anchorIdx + i))
  const upper = cyc.filter((d) => schedule[d] === "upper")
  const legs = cyc.filter((d) => schedule[d] === "noge")
  // Pred-teški slot (D30-engine): poslednji upper slot pre slota 1, ako je najviše 2 dana pre njega
  // (Sistem 13.7: subota je "samo 1 dan" pre ponedeljka, uz nedelju odmora između).
  const last = upper[upper.length - 1]
  const gap = (((anchorIdx - dayIdx(last)) % 7) + 7) % 7
  const preHeavy = upper.length > 1 && gap <= PRE_HEAVY_MAX_GAP ? last : null
  return { anchor: at(anchorIdx), upper, legs, preHeavy }
}

// ---------------------------------------------------------------------------
// Najteži hvat van slota 1 (PRD F3.4, D30-engine)
// ---------------------------------------------------------------------------

const PAUSED_BASES = ["Zs", "Ps"] as const

/** Da li blok nosi "najteži hvat" koji sme samo na slot 1 (MAX, do otkaza, myo, penalty, top ≥ 80% Zs/Ps, AZ > 75%). */
export function isNearFailureBlock(spec: BlockSpec): boolean {
  if (spec.kind === "myo" || spec.kind === "penalty") return true
  if (spec.kind === "lestvica" && "toFailure" in spec.target) return true
  const items: ItemSpec[] =
    spec.kind === "top_backoff"
      ? [spec.top, ...spec.backoff.map((pct) => ({ exercise: spec.top.exercise, base: spec.backoffBase ?? spec.top.base, pct }))]
      : blockItems(spec)
  return items.some(
    (i) =>
      i.max === true ||
      (i.pct !== undefined &&
        ((i.base !== undefined && (PAUSED_BASES as readonly string[]).includes(i.base) && i.pct >= 0.8) ||
          (i.exercise === "apsolutni_zgib" && i.pct > PRE_HEAVY_PULL_CAP)))
  )
}

const deMax = (i: ItemSpec): ItemSpec => {
  if (i.max !== true) return i
  const out: ItemSpec = { ...i, pct: DE_HEAVY_PCT }
  delete out.max
  return out
}

/** Jedan blok van slota 1: MAX / do otkaza / myo se spuštaju (pct plafoni idu kroz `slotModifiers`). */
export function deHeavyBlock(spec: BlockSpec): BlockSpec {
  const meta = (reason: string) => ({ ...(spec.meta ?? {}), deHeavy: reason })
  if (spec.kind === "myo") {
    const base = spec.item.base
    return {
      kind: "top_backoff",
      label: "Ravne serije 70/60/50% (umesto myo)",
      top: {
        exercise: spec.item.exercise,
        ...(base ? { base } : {}),
        pct: DE_HEAVY_MYO[0],
      },
      backoff: DE_HEAVY_MYO.slice(1),
      ...(base ? { backoffBase: base } : {}),
      rest: spec.rest ?? { kind: "auto" },
      meta: meta("myo"),
    }
  }
  if (spec.kind === "penalty") {
    const sets = spec.sets ?? descendingCount(spec.to, spec.from, spec.stepPct ?? 0.05)
    const item: ItemSpec = { ...deMax(spec.item), pct: DE_HEAVY_PENALTY_PCT }
    return {
      kind: "ravne",
      sets,
      item,
      rest: spec.rest,
      label: "Ravne serije 70% (umesto penalty serija)",
      meta: meta("penalty"),
    }
  }
  if (spec.kind === "lestvica" && "toFailure" in spec.target) {
    const items = spec.items.map((i) => ({ ...deMax(i), pct: DE_HEAVY_PCT }))
    return items.length === 1
      ? {
          kind: "ravne",
          sets: DE_HEAVY_SETS,
          item: items[0],
          rest: spec.rest,
          label: "2 × 70% (umesto lestvice do otkaza)",
          meta: meta("do_otkaza"),
        }
      : {
          kind: "superset",
          sets: DE_HEAVY_SETS,
          items,
          rest: spec.rest,
          meta: meta("do_otkaza"),
        }
  }
  if (!blockItems(spec).some((i) => i.max === true)) return spec
  switch (spec.kind) {
    case "ravne":
      return {
        ...spec,
        sets: DE_HEAVY_SETS,
        item: deMax(spec.item),
        label: spec.label ?? "2 × 70% (umesto MAX)",
        meta: meta("max"),
      }
    case "tempo":
      return { ...spec, item: deMax(spec.item), meta: meta("max") }
    case "top_backoff":
      return { ...spec, top: deMax(spec.top), meta: meta("max") }
    case "superset":
    case "kompleks":
    case "emom":
    case "kruzni":
    case "talas":
      return { ...spec, items: spec.items.map(deMax), meta: meta("max") }
    /* v8 ignore next 2 -- ostali blokovi nemaju "× MAX" stavke */
    default:
      return spec
  }
}

export function deHeavyDay(day: TemplateDay): TemplateDay {
  const blocks = day.blocks.map(deHeavyBlock)
  return { ...day, heavyGrip: false, blocks }
}

export interface SlotCaps {
  /** Van slota 1: top ≥ 80% Zs/Ps i AZ > 75% → 75%. */
  heavyCap: boolean
  /** Pred-teški slot: svaka vuča ≤ 75%. */
  preHeavy: boolean
}

/** Korak 6 (I plafon) za slot: `capPct` hook (plannedPct ostaje iz šablona). */
export function slotModifiers(caps: SlotCaps): Partial<BlockModifiers> {
  if (!caps.heavyCap && !caps.preHeavy) return {}
  return {
    capPct(q: PctQuery): Pct {
      let pct = q.pct
      if (caps.preHeavy && q.pattern === "vuca") pct = Math.min(pct, PRE_HEAVY_PULL_CAP)
      if (caps.heavyCap) {
        const paused = q.base === "Zs" || q.base === "Ps"
        if ((paused && pct >= 0.8) || q.exercise === "apsolutni_zgib") {
          pct = Math.min(pct, PRE_HEAVY_PULL_CAP)
        }
      }
      return pct
    },
  }
}

/** Spaja dva skupa modifikatora: plafoni se uzimaju kao manji, ostali hook-ovi se ulančavaju. */
export function composeModifiers(
  a: Partial<BlockModifiers>,
  b: Partial<BlockModifiers>
): Partial<BlockModifiers> {
  const out: Partial<BlockModifiers> = { ...a, ...b }
  if (a.capPct && b.capPct) {
    const ca = a.capPct
    const cb = b.capPct
    out.capPct = (q) => Math.min(ca(q), cb(q))
  }
  if (a.sets && b.sets) {
    const sa = a.sets
    const sb = b.sets
    out.sets = (n, q) => sb(sa(n, q), q)
  }
  if (a.peak && b.peak) {
    const pa = a.peak
    const pb = b.peak
    out.peak = (n, q) => pb(pa(n, q), q)
  }
  if (a.restFactor && b.restFactor) {
    const ra = a.restFactor
    const rb = b.restFactor
    out.restFactor = (q) => ra(q) * rb(q)
  }
  if (a.substitute && b.substitute) {
    const xa = a.substitute
    const xb = b.substitute
    out.substitute = (item, q) => xb(xa(item, q), q)
  }
  return out
}

// ---------------------------------------------------------------------------
// Lakat: slot 3 samo EMOM (Sistem 13.7, PRD F3.4)
// ---------------------------------------------------------------------------

const hasEmom = (d: TemplateDay) => d.blocks.some((b) => b.kind === "emom")

/**
 * Dan za slot 3 u L0–L2: EMOM blokovi ostaju, ravne/superset/kompleks postaju EMOM 60s
 * (runde = serije), ostali trening blokovi otpadaju; ABS/HIIT i tekst ostaju.
 * Interval ≥ 60s se proverava posle proširenja (`enforceMinEmom`, posle faktora pauze).
 */
export function emomOnlyDay(day: TemplateDay): TemplateDay {
  const blocks: BlockSpec[] = []
  for (const b of day.blocks) {
    switch (b.kind) {
      case "emom":
      case "abs":
      case "hiit":
      case "tekst":
        blocks.push(b)
        break
      case "ravne":
      case "superset":
      case "kompleks":
        blocks.push({
          kind: "emom",
          intervalSec: ELBOW_MIN_EMOM_SEC,
          rounds: b.sets,
          items: b.kind === "ravne" ? [b.item] : b.items,
          meta: { ...(b.meta ?? {}), emomFrom: b.kind },
        })
        break
      default:
        break
    }
  }
  return { ...day, heavyGrip: false, blocks }
}

/** EMOM interval ≥ `min` (posle faktora pauze); natpis se usklađuje. */
export function enforceMinEmom(block: GeneratedBlock, min: number): GeneratedBlock {
  if (block.kind !== "emom" || block.emomIntervalSec === null || block.emomIntervalSec >= min) {
    return block
  }
  const label =
    block.label && /^EMOM \d+s × \d+$/.test(block.label)
      ? `EMOM ${min}s × ${block.sets ?? 0}`
      : block.label
  return {
    ...block,
    emomIntervalSec: min,
    label,
    meta: { ...block.meta, emomIntervalRaisedFrom: block.emomIntervalSec },
  }
}

// ---------------------------------------------------------------------------
// mapWeek
// ---------------------------------------------------------------------------

export type RestReason = "odmor" | "visak_slotova" | "lakat_slot3"

export interface MappedDay {
  weekday: ScheduleDay
  scheduleSlot: ScheduleSlot
  /** Uloga mapiranog šablonskog dana; null = odmor. */
  role: DayRole | null
  /** Redni broj slota svoje vrste (1…), null za odmor iz rasporeda. */
  slot: number | null
  /** Šablonski dan posle prilagođavanja slotu (najteži hvat, EMOM-only). */
  templateDay: TemplateDay | null
  caps: SlotCaps
  /** EMOM interval ≥ ovoga posle proširenja (lakat slot 3). */
  minEmomIntervalSec: number | null
  restReason: RestReason | null
  /** Dani koje je ovaj slot te nedelje izostavio (naizmenični slot). */
  omitted: OmittedDay[]
  notes: string | null
}

export interface MappedWeek {
  templateWeek: number
  weekIndex: number
  order: SlotOrder
  /** 7 dana redom pon … ned. */
  days: MappedDay[]
  omitted: OmittedDay[]
}

export interface MapWeekOptions {
  /** Prvi dan kalendarske nedelje ciklusa (bira slot 1 kod više kandidata). Podrazumevano `pon`. */
  weekStart?: ScheduleDay
  /** Lakat L0–L2: slot 3 samo EMOM ≥ 60s (Sistem 13.7). Uključuje lakat politika. */
  elbowSlot3EmomOnly?: boolean
}

const byPriority = (a: TemplateDay, b: TemplateDay) =>
  a.priority - b.priority || a.day - b.day

interface Assignment {
  day: TemplateDay | null
  omitted: TemplateDay[]
  restReason: RestReason | null
}

/** Slotovi 1…k−1 fiksno po prioritetu, poslednji naizmenično (round robin po `weekIndex`), višak = odmor. */
function assign(
  days: TemplateDay[],
  k: number,
  weekIndex: number,
  pickLast?: (candidates: TemplateDay[]) => TemplateDay | null
): Assignment[] {
  const out: Assignment[] = []
  for (let s = 0; s < k; s++) {
    if (s < k - 1 || days.length <= k) {
      const day = days[s] ?? null
      out.push({ day, omitted: [], restReason: day ? null : "visak_slotova" })
      continue
    }
    const candidates = days.slice(s)
    const rotated = candidates[(((weekIndex - 1) % candidates.length) + candidates.length) % candidates.length]
    const day = pickLast ? (pickLast(candidates) ?? rotated) : rotated
    out.push({ day, omitted: candidates.filter((c) => c !== day), restReason: null })
  }
  return out
}

const restDay = (weekday: ScheduleDay, scheduleSlot: ScheduleSlot): MappedDay => ({
  weekday,
  scheduleSlot,
  role: null,
  slot: null,
  templateDay: null,
  caps: { heavyCap: false, preHeavy: false },
  minEmomIntervalSec: null,
  restReason: "odmor",
  omitted: [],
  notes: null,
})

function omittedNote(omitted: OmittedDay[]): string | null {
  if (!omitted.length) return null
  return `Izostavljeno zbog rasporeda: ${omitted.map((o) => `${o.title} (dan ${o.templateDay})`).join(", ")}`
}

/**
 * Mapira šablonsku nedelju na raspored (PRD F3.4). `weekIndex` (1…) određuje naizmenični slot:
 * neparne nedelje prvi preostali dan, parne drugi (round robin kad ih je više od 2).
 */
export function mapWeek(
  templateWeek: TemplateWeek,
  schedule: Schedule,
  weekIndex: number,
  opts: MapWeekOptions = {}
): MappedWeek {
  validateSchedule(schedule)
  const order = slotOrder(schedule, opts.weekStart ?? "pon")
  const upperDays = templateWeek.days.filter((d) => d.role === "upper").sort(byPriority)
  const legDays = templateWeek.days.filter((d) => d.role === "noge").sort(byPriority)
  const emomOnly = opts.elbowSlot3EmomOnly === true && order.upper.length >= 3

  const upperAssign = assign(
    upperDays,
    order.upper.length,
    weekIndex,
    emomOnly && order.upper.length === 3 ? (c) => c.find(hasEmom) ?? null : undefined
  )
  const legAssign = assign(legDays, order.legs.length, weekIndex)

  const byDay = new Map<ScheduleDay, MappedDay>()
  const omittedAll: OmittedDay[] = []

  const place = (
    role: DayRole,
    weekdays: ScheduleDay[],
    assignments: Assignment[]
  ) => {
    assignments.forEach((a, si) => {
      const weekday = weekdays[si]
      const slot = si + 1
      const omitted: OmittedDay[] = a.omitted.map((d) => ({
        templateDay: d.day,
        title: d.title,
        role,
        slot,
        weekday,
        reason: OMITTED_REASON,
      }))
      omittedAll.push(...omitted)
      const scheduleSlot = role === "upper" ? "upper" : "noge"
      if (!a.day) {
        byDay.set(weekday, {
          ...restDay(weekday, scheduleSlot),
          slot,
          restReason: a.restReason,
          notes: "Odmor (višak slotova u rasporedu)",
        })
        return
      }
      let day = a.day
      let restReason: RestReason | null = null
      let minEmom: number | null = null
      const notes: string[] = []
      const caps: SlotCaps = { heavyCap: false, preHeavy: false }
      if (role === "upper" && slot !== 1) {
        caps.heavyCap = true
        caps.preHeavy = weekday === order.preHeavy
        if (day.blocks.some(isNearFailureBlock)) notes.push(`Najteži hvat spušten (slot ${slot}, samo slot 1 nosi MAX/top/myo)`)
        if (caps.preHeavy) notes.push("Pred-teški slot: vuča najviše 75%")
        day = deHeavyDay(day)
      }
      if (role === "upper" && emomOnly && slot === 3) {
        day = emomOnlyDay(day)
        minEmom = ELBOW_MIN_EMOM_SEC
        notes.push("Lakat: slot 3 samo EMOM ≥ 60s")
        if (!day.blocks.some((b) => b.kind === "emom")) {
          restReason = "lakat_slot3"
        }
      }
      const omNote = omittedNote(omitted)
      if (omNote) notes.push(omNote)
      if (restReason) {
        byDay.set(weekday, {
          ...restDay(weekday, scheduleSlot),
          slot,
          restReason,
          omitted: [
            ...omitted,
            { templateDay: a.day.day, title: a.day.title, role, slot, weekday, reason: OMITTED_REASON },
          ],
          notes: [...notes, `Izostavljeno zbog rasporeda: ${a.day.title} (dan ${a.day.day})`].join(". "),
        })
        omittedAll.push({ templateDay: a.day.day, title: a.day.title, role, slot, weekday, reason: OMITTED_REASON })
        return
      }
      byDay.set(weekday, {
        weekday,
        scheduleSlot,
        role,
        slot,
        templateDay: day,
        caps,
        minEmomIntervalSec: minEmom,
        restReason: null,
        omitted,
        notes: notes.length ? notes.join(". ") : null,
      })
    })
  }
  place("upper", order.upper, upperAssign)
  place("noge", order.legs, legAssign)

  const days = SCHEDULE_DAYS.map((d) => byDay.get(d) ?? restDay(d, schedule[d]))
  return { templateWeek: templateWeek.index, weekIndex, order, days, omitted: omittedAll }
}

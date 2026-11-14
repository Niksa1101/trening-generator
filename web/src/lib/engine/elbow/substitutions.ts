// Zamene vežbi u lakat režimu (Sistem 13.5, 13.6; PRD F7.5, F7.6, F8.4; D37-engine).
// Rade nad šablonskim danom (pre proširenja), da bi i vrh piramide/lestvice i silazne serije
// računali od baze zamene (P0 bez maxa P: od S × 0.8). Stavka nosi `substitutedFrom` i `note`.

import { fullBurpiAllowed } from "../abs-hiit"
import { getExercise, isDipsFamily } from "../exercises"
import { descendingCount, normalize, roundPct } from "../formula"
import type {
  BlockSpec,
  DipsPhase,
  ElbowPhase,
  ExerciseCode,
  ItemSpec,
  MaxTable,
  PeakSpec,
  RestSpec,
  TemplateDay,
  TestCode,
} from "../types"
import {
  byWeek,
  dipsParams,
  elbowParams,
  type FormulaReplacement,
  fullDipsAllowed,
  NARROW_PUSHUP,
} from "./phases"

export interface SubstitutionContext {
  elbow: ElbowPhase
  dips: DipsPhase
  /** Nedelja u P fazi (doziranje zadržaja/negativa, P4 "stabilan 2 nedelje"). */
  dipsWeek: number
  /** Efektivni maxevi; bez njih se pretpostavlja da baze postoje. */
  maxes?: MaxTable
}

/** Sistem 13.5: zgib bez pomoći sa max < 8 → zgib sa gumom. */
export const BAND_PULL_BELOW = 8

/** 13.5 (L0–L2): podhvat i široki hvat → neutralni / australijski nathvat. */
export const GRIP_SUBSTITUTIONS: Readonly<Partial<Record<ExerciseCode, ExerciseCode>>> = Object.freeze({
  chin_up: "neutralni_zgib",
  siroki_neutralni_zgib: "neutralni_zgib",
  australijski_chin_up: "australijski_zgib",
})

const BURPI_FULL: readonly ExerciseCode[] = ["burpi", "burpi_sa_sklekom", "polu_burpi"]

/** Genitiv za napomenu "umesto …". */
const GENITIVE: Partial<Record<ExerciseCode, string>> = {
  propadanje: "propadanja",
  propadanje_na_sipci: "propadanja na šipci",
  bench_dips: "bench dipsa",
  skullcrusher: "skullcrushera",
  chin_up: "chin-upa",
  siroki_neutralni_zgib: "širokog neutralnog zgiba",
  australijski_chin_up: "australijskog chin-upa",
  burpi: "burpija",
  burpi_sa_sklekom: "burpija sa sklekom",
  polu_burpi: "polu-burpija",
}

const lower = (e: ExerciseCode) => getExercise(e).name.toLowerCase()

/** "umesto propadanja: P1 zadržaj na pola puta (propadanje)" (PRD F4.4). */
export function substitutionNote(from: ExerciseCode, phase: string, to: ExerciseCode, extra?: string | null): string {
  const of = GENITIVE[from] ?? lower(from)
  return `umesto ${of}: ${phase} ${lower(to)}${extra ? ` (${extra})` : ""}`
}

const joinNote = (a: string, b: string | undefined) => (b ? `${a}; ${b}` : a)

function hasMax(ctx: SubstitutionContext, code: TestCode): boolean {
  return ctx.maxes === undefined || ctx.maxes[code] !== undefined
}

function baseOf(item: ItemSpec): TestCode | null {
  return item.base ?? getExercise(item.exercise).defaultBase
}

function formulaItem(item: ItemSpec, r: FormulaReplacement, phase: string, extra: string | null): ItemSpec {
  const out: ItemSpec = {
    ...item,
    exercise: r.exercise,
    base: r.base,
    substitutedFrom: item.substitutedFrom ?? item.exercise,
    note: joinNote(
      substitutionNote(item.exercise, phase, r.exercise, extra ?? (r.pctFactor !== 1 ? `% od ${r.base} × ${r.pctFactor}` : null)),
      item.note
    ),
  }
  if (r.pctFactor !== 1) out.pctFactor = normalize((item.pctFactor ?? 1) * r.pctFactor)
  return out
}

/** P faza za stavku iz porodice propadanja (13.6); null = vežba ostaje. */
function dipsReplacement(item: ItemSpec, ctx: SubstitutionContext): ItemSpec | null {
  const e = item.exercise
  const p = dipsParams(ctx.dips)
  if (e === "skullcrusher" && elbowParams(ctx.elbow).substitutions) {
    // 13.5 (L0–L2): skullcrusher → incline sklek (od S × 0.8, kao zamene propadanja).
    return formulaItem(item, { exercise: "incline_sklek", base: "S", pctFactor: 0.8 }, `lakat ${ctx.elbow}`, "% od S × 0.8")
  }
  if (ctx.dips === "P4") {
    // Skullcrusher se vraća u P4; bench dips i na šipci tek kad je P4 stabilan 2 nedelje.
    const keep = e === "propadanje" || e === "skullcrusher" || fullDipsAllowed(ctx.dips, ctx.dipsWeek)
    if (keep) {
      const base = baseOf(item)
      if (base && !hasMax(ctx, base)) return formulaItem(item, NARROW_PUSHUP, "P4", `nema maxa ${base}`)
      return null
    }
    const pBase: TestCode = item.base === "Ps" ? "Ps" : "P"
    if (!hasMax(ctx, pBase)) return formulaItem(item, NARROW_PUSHUP, "P4", `nema maxa ${pBase}`)
    return formulaItem(item, { exercise: "propadanje", base: pBase, pctFactor: 1 }, "P4", "P4 još nije stabilan 2 nedelje")
  }
  if (ctx.dips === "P3" && !hasMax(ctx, "P_GUMA")) {
    return formulaItem(item, NARROW_PUSHUP, "P3", "nema maxa P_guma")
  }
  return formulaItem(item, p.combined, ctx.dips, ctx.dips === "P3" ? "tempo 30X0, do 90°" : null)
}

/** Zamena jedne stavke (13.5, 13.6, F8.4). Vraća istu stavku ako se ništa ne menja. */
export function substituteItem(item: ItemSpec, ctx: SubstitutionContext): ItemSpec {
  const L = elbowParams(ctx.elbow)
  let out = item
  if (isDipsFamily(item.exercise)) {
    out = dipsReplacement(item, ctx) ?? item
  } else if (L.substitutions && GRIP_SUBSTITUTIONS[item.exercise]) {
    const to = GRIP_SUBSTITUTIONS[item.exercise] as ExerciseCode
    out = {
      ...item,
      exercise: to,
      substitutedFrom: item.exercise,
      note: joinNote(substitutionNote(item.exercise, `lakat ${ctx.elbow}`, to), item.note),
    }
  } else if (BURPI_FULL.includes(item.exercise) && !fullBurpiAllowed(ctx.elbow)) {
    out = {
      ...item,
      exercise: "polu_burpi_bez_skleka",
      substitutedFrom: item.exercise,
      note: joinNote(substitutionNote(item.exercise, `lakat ${ctx.elbow}`, "polu_burpi_bez_skleka"), item.note),
    }
  }
  // 13.5: zgib bez pomoći sa max < 8 → sa gumom (šema ostaje).
  const z = ctx.maxes?.Z
  if (L.substitutions && getExercise(out.exercise).family === "zgib" && z && z.value < BAND_PULL_BELOW && !z.band) {
    out = { ...out, note: joinNote(`sa gumom (max Z ${z.value} < ${BAND_PULL_BELOW})`, out.note) }
  }
  return out
}

// ---------------------------------------------------------------------------
// Blokovi
// ---------------------------------------------------------------------------

const STANDALONE_KINDS = ["ravne", "tempo", "top_backoff", "silazne", "myo"] as const

/** Broj serija samostalnog bloka (struktura ostaje, Sistem 13.6). */
function standaloneSets(spec: BlockSpec): number {
  switch (spec.kind) {
    case "ravne":
    case "tempo":
      return spec.sets
    case "top_backoff":
      return 1 + spec.backoff.length
    case "silazne":
      return spec.sets ?? descendingCount(spec.to, spec.from, spec.stepPct ?? 0.05)
    case "myo":
      return spec.pcts.length
    /* v8 ignore next 2 -- poziva se samo za STANDALONE_KINDS */
    default:
      return 1
  }
}

function singleItem(spec: BlockSpec): ItemSpec | null {
  switch (spec.kind) {
    case "ravne":
    case "tempo":
    case "silazne":
    case "myo":
      return spec.item
    case "top_backoff":
      return spec.top
    default:
      return null
  }
}

/**
 * P0–P2: samostalne serije propadanja (ravne, tempo, top + back-off, silazne, myo) postaju ravne
 * serije pred-vežbe faze (zadržaj u vremenu / negativi), isti broj serija, pauza iz tabele 13.6.
 */
function standaloneDips(spec: BlockSpec, ctx: SubstitutionContext): BlockSpec | null {
  if (!(STANDALONE_KINDS as readonly string[]).includes(spec.kind)) return null
  const item = singleItem(spec)
  if (!item || !isDipsFamily(item.exercise)) return null
  if (item.exercise === "skullcrusher" && elbowParams(ctx.elbow).substitutions) return null
  const p = dipsParams(ctx.dips)
  const dose = p.standalone.dose
  if (dose.kind === "formula") return null
  const value = byWeek(dose.values, ctx.dipsWeek)
  const exercise = p.standalone.exercise
  const out: ItemSpec = {
    exercise,
    ...(dose.kind === "sec" ? { durationSec: value } : { fixedReps: value }),
    substitutedFrom: item.exercise,
    note: [substitutionNote(item.exercise, ctx.dips, exercise), p.standalone.note].filter(Boolean).join("; "),
  }
  const own = "rest" in spec && spec.kind !== "talas" ? spec.rest : undefined
  const rest: RestSpec = p.standalone.rest ?? own ?? { kind: "auto" }
  return {
    kind: "ravne",
    sets: standaloneSets(spec),
    item: out,
    rest,
    label: `${getExercise(exercise).name} (${ctx.dips})`,
    meta: { ...(spec.meta ?? {}), dipsPhase: ctx.dips, substitutedBlock: spec.kind },
  }
}

function scalePeak(peak: PeakSpec, base: TestCode, factor: number): PeakSpec {
  if ("fixed" in peak) return peak
  if ("pct" in peak) return { ...peak, base, pct: roundPct(peak.pct * factor) }
  if ("sumPct" in peak) return { ...peak, base, sumPct: roundPct(peak.sumPct * factor) }
  return { ...peak, base, volumeX: normalize(peak.volumeX * factor) }
}

/** Vrh računat od prve stavke prati njenu zamenu (nova baza, % × faktor). */
function followPeak(peak: PeakSpec, before: ItemSpec, after: ItemSpec): PeakSpec {
  if ("fixed" in peak || before === after) return peak
  const oldBase = baseOf(before)
  const newBase = baseOf(after)
  if (!newBase || (peak.base !== undefined && peak.base !== oldBase)) return peak
  const factor = (after.pctFactor ?? 1) / (before.pctFactor ?? 1)
  if (newBase === (peak.base ?? oldBase) && factor === 1) return peak
  return scalePeak(peak, newBase, factor)
}

/** Zamene u jednom bloku (struktura ostaje). */
export function substituteBlock(spec: BlockSpec, ctx: SubstitutionContext): BlockSpec {
  const standalone = standaloneDips(spec, ctx)
  if (standalone) return standalone
  const sub = (i: ItemSpec) => substituteItem(i, ctx)
  switch (spec.kind) {
    case "ravne":
    case "tempo":
    case "silazne":
    case "myo":
    case "th_bh":
      return { ...spec, item: sub(spec.item) }
    case "penalty":
      return { ...spec, item: sub(spec.item), penalty: sub(spec.penalty) }
    case "top_backoff": {
      const top = sub(spec.top)
      if (top === spec.top) return spec
      const oldBase = spec.backoffBase ?? baseOf(spec.top)
      const newBase = baseOf(top)
      return {
        ...spec,
        top,
        ...(newBase && newBase !== oldBase ? { backoffBase: newBase } : {}),
      }
    }
    case "jr":
    case "ladder": {
      const item = sub(spec.item)
      return { ...spec, item, peak: followPeak(spec.peak, spec.item, item) }
    }
    case "piramida_silazna":
    case "piramida_puna": {
      const items = spec.items.map(sub)
      return { ...spec, items, peak: followPeak(spec.peak, spec.items[0], items[0]) }
    }
    case "lestvica": {
      const items = spec.items.map(sub)
      if ("toFailure" in spec.target) return { ...spec, items }
      return { ...spec, items, target: followPeak(spec.target, spec.items[0], items[0]) }
    }
    case "superset":
    case "kompleks":
    case "emom":
    case "talas":
    case "kruzni":
      return { ...spec, items: spec.items.map(sub) } as BlockSpec
    case "active_rest": {
      const to = spec.exercise ? substituteItem({ exercise: spec.exercise }, ctx).exercise : undefined
      return to && to !== spec.exercise ? { ...spec, exercise: to } : spec
    }
    default:
      return spec
  }
}

export function substituteDay(day: TemplateDay, ctx: SubstitutionContext): TemplateDay {
  return { ...day, blocks: day.blocks.map((b) => substituteBlock(b, ctx)) }
}

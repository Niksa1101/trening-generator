// BlockSpec → GeneratedBlock (Sistem 4A–4I, 5). Redosled je TECH §4.4, koraci 5–11:
//   5. % iz plana            (draft stavke)
//   6. I plafon              (modifiers.capPct)
//   7. V                     (modifiers.sets / modifiers.peak)
//   8. F                     (raspored, nije na nivou bloka: schedule.ts)
//   9. pauze                 (rest.ts × modifiers.restFactor)
//  10. zamene 13.5 i P faza  (modifiers.substitute)
//  11. ceil                 (formula.ts: konkretni brojevi, silazne odozdo, piramide po vrhu/volumenu)
// Modifikatori su ovde identitet; lakat režim ih daje kasnije (elbow/modifiers.ts).

import { BUR_FALLBACK_REPS } from "./bases"
import { EngineError } from "./errors"
import { getExercise } from "./exercises"
import {
  descendingCount,
  descendingFromBottom,
  expandGroups,
  normalize,
  peakBySumPct,
  pyramidPeakByVolume,
  pyramidScheme,
  type PyramidKind,
  reps,
  restPerRep,
  roundPct,
  scaleScheme,
} from "./formula"
import { applyRestFactor, resolveRest, type RestValue, scaleSec } from "./rest"
import type {
  BlockKind,
  BlockMeta,
  BlockSpec,
  ExerciseCode,
  GeneratedBlock,
  GeneratedItem,
  ItemSpec,
  MaxTable,
  Pattern,
  PeakSpec,
  Pct,
  RestSpec,
  SetFormula,
  TemplateId,
  TestCode,
} from "./types"

// ---------------------------------------------------------------------------
// Modifikatori (hook-ovi za lakat režim i pred-teški slot)
// ---------------------------------------------------------------------------

export interface PctQuery {
  blockKind: BlockKind
  exercise: ExerciseCode
  pattern: Pattern | null
  base: TestCode | null
  pct: Pct
}

export interface VolumeQuery {
  blockKind: BlockKind
  patterns: Pattern[]
  exercises: ExerciseCode[]
}

/** Stavka posle koraka 5–6, pre ceil-a. Zamena (korak 10) je menja. */
export interface DraftItem {
  exercise: ExerciseCode
  base: TestCode | null
  /** Iz šablona (pre plafona). */
  plannedPct: Pct | null
  /** Posle plafona (i eventualnog faktora zamene). */
  pct: Pct | null
  /** "× MAX" */
  max: boolean
  fixedReps: number | null
  durationSec: number | null
  perLeg: boolean
  /** Za šeme: množi stepenike (1 = bez promene). */
  schemeFactor: number
  substitutedFrom: ExerciseCode | null
  note: string | null
}

export interface BlockModifiers {
  /** Korak 6: I plafon → min(%, plafon). */
  capPct(q: PctQuery): Pct
  /** Korak 7: V → broj serija / krugova / rundi. */
  sets(sets: number, q: VolumeQuery): number
  /** Korak 7: V → vrh piramide/lestvice (× √V). */
  peak(peak: number, q: VolumeQuery): number
  /** Korak 9: faktor pauze (i EMOM intervala). */
  restFactor(q: VolumeQuery): number
  /** Korak 10: zamena vežbe (13.5) i P faza (13.6). */
  substitute(item: DraftItem, q: { blockKind: BlockKind }): DraftItem
}

export const IDENTITY_MODIFIERS: Readonly<BlockModifiers> = Object.freeze({
  capPct: (q: PctQuery) => q.pct,
  sets: (sets: number) => sets,
  peak: (peak: number) => peak,
  restFactor: () => 1,
  substitute: (item: DraftItem) => item,
})

export interface ExpandContext {
  template?: TemplateId
  /** `plan_block.position` */
  position?: number
  modifiers?: Partial<BlockModifiers>
}

// ---------------------------------------------------------------------------
// Pomoćne
// ---------------------------------------------------------------------------

interface Env {
  maxes: MaxTable
  mods: BlockModifiers
  kind: BlockKind
  template?: TemplateId
}

function baseOf(item: ItemSpec): TestCode | null {
  return item.base ?? getExercise(item.exercise).defaultBase
}

function bandOf(code: TestCode | null, maxes: MaxTable): string | null {
  return code ? (maxes[code]?.band ?? null) : null
}

function dosingCount(item: ItemSpec): number {
  return [
    item.pct !== undefined,
    item.max === true,
    item.fixedReps !== undefined,
    item.durationSec !== undefined,
  ].filter(Boolean).length
}

function assertPositiveInt(name: string, v: number): void {
  if (!Number.isInteger(v) || v < 1) {
    throw new EngineError(
      "invalid_spec",
      `${name} mora biti ceo broj ≥ 1, dobijeno ${v}`
    )
  }
}

/** Vrednost baze; BUR bez testa → fiksno 5 (PRD F2.5). */
function baseValue(code: TestCode, maxes: MaxTable): number | null {
  const m = maxes[code]
  if (m) return m.value
  if (code === "BUR") return null
  throw new EngineError("missing_max", `Nema maxa za bazu ${code}`)
}

function volumeQuery(kind: BlockKind, exercises: ExerciseCode[]): VolumeQuery {
  const patterns: Pattern[] = []
  for (const e of exercises) {
    const p = getExercise(e).pattern
    if (p && !patterns.includes(p)) patterns.push(p)
  }
  return { blockKind: kind, patterns, exercises: [...exercises] }
}

function capPct(
  env: Env,
  exercise: ExerciseCode,
  base: TestCode | null,
  pct: Pct
): Pct {
  return normalize(
    env.mods.capPct({
      blockKind: env.kind,
      exercise,
      pattern: getExercise(exercise).pattern,
      base,
      pct,
    })
  )
}

/** Koraci 5–6: % iz plana i plafon. `allowNoDose` za stavke u šemama. */
function draft(env: Env, item: ItemSpec, allowNoDose = false): DraftItem {
  const n = dosingCount(item)
  if (n > 1 || (n === 0 && !allowNoDose)) {
    throw new EngineError(
      "invalid_item",
      `Stavka ${item.exercise} mora imati tačno jedno doziranje (pct, max, fixedReps, durationSec)`
    )
  }
  const def = getExercise(item.exercise)
  const base = baseOf(item)
  let plannedPct = item.pct ?? (item.max ? 1 : null)
  let max = item.max === true
  // Lakat zamena (pctFactor): "× MAX" postaje procenat faktora.
  if (item.pctFactor !== undefined && plannedPct !== null) {
    plannedPct = roundPct(plannedPct * item.pctFactor)
    max = false
  }
  let pct =
    plannedPct === null ? null : capPct(env, item.exercise, base, plannedPct)
  if (max && pct !== null && pct < 1) max = false // plafon pretvara MAX u ⌈plafon × MAX⌉
  if (max) pct = 1
  return {
    exercise: item.exercise,
    base:
      item.fixedReps !== undefined || item.durationSec !== undefined
        ? null
        : base,
    plannedPct,
    pct,
    max,
    fixedReps: item.fixedReps ?? null,
    durationSec: item.durationSec ?? null,
    perLeg: item.perLeg ?? def.perLeg,
    schemeFactor: item.schemeFactor ?? 1,
    substitutedFrom: item.substitutedFrom ?? null,
    note: item.note ?? null,
  }
}

/** Korak 10. */
function substitute(env: Env, d: DraftItem): DraftItem {
  return env.mods.substitute(d, { blockKind: env.kind })
}

function emptyItem(
  position: number,
  d: DraftItem,
  maxes: MaxTable
): GeneratedItem {
  return {
    position,
    exerciseCode: d.exercise,
    baseCode: null,
    baseValue: null,
    pct: null,
    plannedPct: null,
    reps: null,
    repsScheme: null,
    durationSec: null,
    perLeg: d.perLeg,
    band: bandOf(d.base ?? getExercise(d.exercise).defaultBase, maxes),
    substitutedFrom: d.substitutedFrom,
    note: d.note,
  }
}

/** Korak 11 za stavku sa jednim brojem po seriji. */
function finalize(
  position: number,
  d: DraftItem,
  maxes: MaxTable
): GeneratedItem {
  const out = emptyItem(position, d, maxes)
  if (d.durationSec !== null) return { ...out, durationSec: d.durationSec }
  if (d.fixedReps !== null) return { ...out, reps: d.fixedReps }
  /* v8 ignore next 3 -- draft() garantuje doziranje */
  if (d.pct === null || d.base === null) {
    throw new EngineError("invalid_item", `Stavka ${d.exercise} nema doziranje`)
  }
  const value = baseValue(d.base, maxes)
  if (value === null) {
    return {
      ...out,
      reps: BUR_FALLBACK_REPS,
      note: d.note ?? `fiksno ${BUR_FALLBACK_REPS} (nema BUR testa)`,
    }
  }
  return {
    ...out,
    baseCode: d.base,
    baseValue: value,
    pct: d.pct,
    plannedPct: d.plannedPct,
    reps: d.max ? value : reps(d.pct, value),
    note: d.max ? (d.note ?? "MAX") : d.note,
  }
}

/** Formula serije za `meta.setFormulas` (stavka sa procentom i bazom). */
function toFormula(f: GeneratedItem): SetFormula {
  /* v8 ignore next 3 -- poziva se samo za stavke sa procentom */
  if (
    f.baseCode === null ||
    f.baseValue === null ||
    f.pct === null ||
    f.plannedPct === null
  ) {
    throw new EngineError(
      "invalid_item",
      `Stavka ${f.exerciseCode} nema formulu`
    )
  }
  return {
    base: f.baseCode,
    baseValue: f.baseValue,
    pct: f.pct,
    plannedPct: f.plannedPct,
  }
}

function emptyBlock(
  kind: BlockKind,
  position: number,
  label: string | null,
  meta: BlockMeta
): GeneratedBlock {
  return {
    position,
    kind,
    label,
    sets: null,
    restKind: "nema",
    restSec: null,
    restPerRepSec: null,
    emomIntervalSec: null,
    text: null,
    meta,
    items: [],
  }
}

/** Korak 9: pauza bloka (Sistem 5) × faktor. */
function rest(
  env: Env,
  spec: RestSpec,
  exercises: ExerciseCode[],
  opts: { pct?: number | null; sets?: number | null; max?: boolean } = {}
): RestValue {
  const q = volumeQuery(env.kind, exercises)
  const value = resolveRest(spec, {
    blockKind: env.kind,
    template: env.template,
    exercises,
    pct: opts.pct ?? null,
    sets: opts.sets ?? null,
    max: opts.max ?? false,
  })
  return applyRestFactor(value, env.mods.restFactor(q))
}

function withRest(block: GeneratedBlock, r: RestValue): GeneratedBlock {
  const meta: BlockMeta = { ...block.meta }
  if (r.maxSec !== null) meta.restMaxSec = r.maxSec
  if (r.extraSec !== null) meta.restExtraSec = r.extraSec
  return {
    ...block,
    restKind: r.kind,
    restSec: r.sec,
    restPerRepSec: r.perRepSec,
    text: block.text ?? r.text,
    meta,
  }
}

function maxPlanned(items: ItemSpec[]): number | null {
  const pcts = items.map((i) => i.pct ?? (i.max ? 1 : 0))
  return pcts.length ? Math.max(...pcts) : null
}

interface ResolvedPeak {
  value: number
  base: TestCode | null
  baseValue: number | null
  pct: Pct | null
  plannedPct: Pct | null
  meta: NonNullable<BlockMeta["peak"]>
}

/** Vrh piramide/lestvice (Sistem 4D, 4G; PRD 3.2), koraci 6–7 i 11. */
function resolvePeak(
  env: Env,
  peak: PeakSpec,
  shape: PyramidKind,
  step: 1 | 2,
  firstItem: ItemSpec,
  exercises: ExerciseCode[]
): ResolvedPeak {
  const repeatPeak = peak.repeatPeak ?? false
  const plus = peak.plus ?? 0
  let value: number
  let base: TestCode | null = null
  let bv: number | null = null
  let pct: Pct | null = null
  let plannedPct: Pct | null = null
  let source: NonNullable<BlockMeta["peak"]>["source"]
  let target: number | undefined

  if ("fixed" in peak) {
    value = peak.fixed
    source = "fixed"
  } else {
    base = peak.base ?? baseOf(firstItem)
    if (!base) {
      throw new EngineError("invalid_spec", `Vrh bloka ${env.kind} nema bazu`)
    }
    bv = baseValue(base, env.maxes)
    /* v8 ignore next 3 -- BUR kao baza vrha nema smisla u šablonima */
    if (bv === null) {
      throw new EngineError("missing_max", `Nema maxa za bazu ${base}`)
    }
    if ("pct" in peak) {
      plannedPct = peak.pct
      pct = capPct(env, firstItem.exercise, base, peak.pct)
      value = reps(pct, bv)
      source = "pct"
    } else if ("sumPct" in peak) {
      plannedPct = peak.sumPct
      pct = capPct(env, firstItem.exercise, base, peak.sumPct)
      target = reps(pct, bv)
      value = peakBySumPct(pct, bv, shape, repeatPeak)
      source = "sumPct"
    } else {
      target = normalize(peak.volumeX * bv)
      value = pyramidPeakByVolume(target, shape, step, repeatPeak)
      source = "volumeX"
    }
  }
  // +1 na vrhu (u stepenicima), pa V (× √V), pa poravnanje na korak (ceil).
  value += plus * step
  value = env.mods.peak(value, volumeQuery(env.kind, exercises))
  value = Math.ceil(normalize(value / step)) * step
  return {
    value,
    base,
    baseValue: bv,
    pct,
    plannedPct,
    meta: {
      value,
      source,
      ...(target !== undefined ? { target } : {}),
      ...(plus ? { plus } : {}),
      ...(step !== 1 ? { step } : {}),
      ...(repeatPeak ? { repeatPeak } : {}),
    },
  }
}

/** Stavke koje dele šemu (piramide, lestvice): koraci 10–11. */
function schemeItems(
  env: Env,
  items: ItemSpec[],
  scheme: number[],
  peak: Pick<ResolvedPeak, "base" | "baseValue" | "pct" | "plannedPct">
): GeneratedItem[] {
  return items.map((spec, i) => {
    const d = substitute(
      env,
      draft(env, { ...spec, pct: undefined, max: undefined }, true)
    )
    const out = emptyItem(i, d, env.maxes)
    return {
      ...out,
      baseCode: peak.base,
      baseValue: peak.baseValue,
      pct: peak.pct,
      plannedPct: peak.plannedPct,
      repsScheme:
        d.schemeFactor === 1
          ? [...scheme]
          : scaleScheme(scheme, d.schemeFactor),
    }
  })
}

const LABELS: Partial<Record<BlockKind, string>> = {
  top_backoff: "Top serija + back-off",
  silazne: "Silazne serije",
  piramida_silazna: "Silazna piramida",
  piramida_puna: "Puna piramida",
  lestvica: "Lestvica",
  talas: "Talas",
  myo: "Myo setovi",
  jr: "JR",
  ladder: "Ladder",
  active_rest: "Active rest",
  th_bh: "Serije sa izdržajem",
  penalty: "Penalty serije",
}

/** Gradi odozdo (Sistem 1.3): dno = ⌈to × MAX⌉, korak = ⌈step × MAX⌉; `count` delova/serija. */
function descendingItem(
  env: Env,
  spec: ItemSpec,
  from: Pct,
  to: Pct,
  stepPct: Pct,
  count: number
): {
  item: GeneratedItem & { repsScheme: number[] }
  descending: NonNullable<BlockMeta["descending"]>
} {
  const d0 = draft(env, { ...spec, pct: to, max: undefined }) // dno
  const fromPct =
    spec.pctFactor !== undefined ? roundPct(from * spec.pctFactor) : from
  const capTop = capPct(env, spec.exercise, d0.base, fromPct)
  const d = substitute(env, d0)
  if (d.pct === null || d.base === null) {
    throw new EngineError(
      "invalid_item",
      "Silazne serije traže procenat i bazu"
    )
  }
  const bv = baseValue(d.base, env.maxes)
  /* v8 ignore next 3 */
  if (bv === null)
    throw new EngineError("missing_max", `Nema maxa za bazu ${d.base}`)
  const pTop = Math.max(capTop, d.pct)
  // Plafon (korak 6) važi za svaku seriju: kad spusti gornji procenat, gornje serije se
  // seku na ⌈plafon × MAX⌉ (npr. lakat L4 i penalty serije iznad maxa, D69-engine).
  const capReps = capTop < fromPct ? reps(pTop, bv) : null
  const scheme = descendingFromBottom(d.pct, pTop, stepPct, bv, count).map(
    (v) => (capReps === null ? v : Math.min(v, capReps))
  )
  return {
    item: {
      ...emptyItem(0, d, env.maxes),
      baseCode: d.base,
      baseValue: bv,
      pct: d.pct,
      plannedPct: d.plannedPct,
      repsScheme: scheme,
    },
    descending: {
      pTop,
      pBottom: d.pct,
      stepPct,
      stepReps: reps(stepPct, bv),
      ...(capReps !== null ? { capReps } : {}),
    },
  }
}

// ---------------------------------------------------------------------------
// expandBlock
// ---------------------------------------------------------------------------

/** Pretvara `BlockSpec` u konkretne serije (Sistem 4A–4I). */
export function expandBlock(
  spec: BlockSpec,
  maxes: MaxTable,
  ctx: ExpandContext = {}
): GeneratedBlock {
  const env: Env = {
    maxes,
    mods: { ...IDENTITY_MODIFIERS, ...ctx.modifiers },
    kind: spec.kind,
    template: ctx.template,
  }
  const position = ctx.position ?? 0
  const meta: BlockMeta = { ...(spec.meta ?? {}) }
  const label = (l: string | null) => spec.label ?? l
  const block = (l: string | null) =>
    emptyBlock(spec.kind, position, label(l), meta)

  switch (spec.kind) {
    case "ravne":
    case "tempo":
    case "superset":
    case "kompleks": {
      const itemSpecs = "items" in spec ? spec.items : [spec.item]
      if (itemSpecs.length === 0)
        throw new EngineError("invalid_spec", `${spec.kind} bez stavki`)
      assertPositiveInt("sets", spec.sets)
      const exercises = itemSpecs.map((i) => i.exercise)
      const drafts = itemSpecs.map((i) => draft(env, i)) // 5–6
      const sets = env.mods.sets(spec.sets, volumeQuery(spec.kind, exercises)) // 7
      const r = rest(env, spec.rest, exercises, {
        pct: maxPlanned(itemSpecs),
        sets: spec.sets,
        max: itemSpecs.some((i) => i.max),
      }) // 9
      const items = drafts.map((d, i) => finalize(i, substitute(env, d), maxes)) // 10–11
      let l: string | null = null
      if (spec.kind === "tempo") {
        meta.tempo = spec.tempo
        l = `Tempo ${spec.tempo}`
      } else if (spec.kind === "superset") l = `Superset ×${sets}`
      else if (spec.kind === "kompleks") l = `Kompleks ×${sets}`
      return withRest({ ...block(l), sets, items }, r)
    }

    case "top_backoff": {
      const exercise = spec.top.exercise
      const backBase =
        spec.backoffBase ?? getExercise(exercise).defaultBase ?? undefined
      const top = draft(env, spec.top)
      const backoff = spec.backoff.map((p) =>
        draft(env, {
          exercise,
          base: backBase,
          pct: p,
          perLeg: spec.top.perLeg,
          ...(spec.top.pctFactor !== undefined
            ? { pctFactor: spec.top.pctFactor }
            : {}),
        })
      )
      const nBack = env.mods.sets(
        backoff.length,
        volumeQuery(spec.kind, [exercise])
      )
      const r = rest(env, spec.rest, [exercise], {
        pct: spec.top.pct ?? (spec.top.max ? 1 : null),
        sets: 1 + backoff.length,
        max: spec.top.max,
      })
      const finals = [top, ...backoff.slice(0, nBack)].map((d) =>
        finalize(0, substitute(env, d), maxes)
      )
      const first = finals[0]
      const scheme = finals.map((f) => f.reps ?? 0)
      meta.setFormulas = { "0": finals.map(toFormula) }
      const item: GeneratedItem = { ...first, reps: null, repsScheme: scheme }
      return withRest(
        {
          ...block(LABELS.top_backoff ?? null),
          sets: scheme.length,
          items: [item],
        },
        r
      )
    }

    case "silazne": {
      const stepPct = spec.stepPct ?? 0.05
      const count = spec.sets ?? descendingCount(spec.to, spec.from, stepPct)
      assertPositiveInt("sets", count)
      const exercises = [spec.item.exercise]
      const sets = env.mods.sets(count, volumeQuery(spec.kind, exercises))
      const r = rest(env, spec.rest, exercises, { pct: spec.from, sets: count })
      const { item, descending } = descendingItem(
        env,
        spec.item,
        spec.from,
        spec.to,
        stepPct,
        sets
      )
      meta.descending = descending
      return withRest(
        { ...block(LABELS.silazne ?? null), sets, items: [item] },
        r
      )
    }

    case "th_bh": {
      // D69-engine: delovi jedne serije (npr. 4 + 5s TH + 3 + 5s TH + 2), silazno odozdo.
      const stepPct = spec.stepPct ?? 0.05
      const parts = spec.parts ?? descendingCount(spec.to, spec.from, stepPct)
      assertPositiveInt("parts", parts)
      assertPositiveInt("sets", spec.sets)
      assertPositiveInt("holdSec", spec.holdSec)
      const exercises = [spec.item.exercise]
      const sets = env.mods.sets(spec.sets, volumeQuery(spec.kind, exercises))
      const r = rest(env, spec.rest, exercises, {
        pct: spec.from,
        sets: spec.sets,
      })
      const { item, descending } = descendingItem(
        env,
        spec.item,
        spec.from,
        spec.to,
        stepPct,
        parts
      )
      const where = spec.hold === "TH" ? "gore" : "dole"
      meta.descending = descending
      meta.holds = { code: spec.hold, sec: spec.holdSec, position: where }
      const written = item.repsScheme.join(
        ` + ${spec.holdSec}s ${spec.hold} + `
      )
      return withRest(
        {
          ...block(`${LABELS.th_bh} (${spec.hold} ${spec.holdSec}s)`),
          sets,
          text: `${spec.hold}: izdržaj ${where} ${spec.holdSec}s između delova; svi delovi su jedna serija`,
          items: [
            { ...item, note: item.note ? `${written}; ${item.note}` : written },
          ],
        },
        r
      )
    }

    case "penalty": {
      // D69-engine: silazne serije iznad maxa + kaznena serija posle svakog sečenja.
      const stepPct = spec.stepPct ?? 0.05
      const count = spec.sets ?? descendingCount(spec.to, spec.from, stepPct)
      assertPositiveInt("sets", count)
      const exercises = [spec.item.exercise, spec.penalty.exercise]
      const sets = env.mods.sets(count, volumeQuery(spec.kind, exercises))
      const r = rest(env, spec.rest, exercises, { pct: spec.from, sets: count })
      const { item, descending } = descendingItem(
        env,
        spec.item,
        spec.from,
        spec.to,
        stepPct,
        sets
      )
      const pen = finalize(1, substitute(env, draft(env, spec.penalty)), maxes)
      meta.descending = descending
      meta.penalty = { position: 1, trigger: "secenje" }
      return withRest(
        {
          ...block(LABELS.penalty ?? null),
          sets,
          text: "Penalty set: kad presečeš seriju, odmah uradi kaznenu seriju i nastavi gde si stao. Posle serije pauza bez rada.",
          items: [
            item,
            {
              ...pen,
              note: pen.note ?? "kaznena serija, posle svakog sečenja",
            },
          ],
        },
        r
      )
    }

    case "piramida_silazna":
    case "piramida_puna":
    case "lestvica": {
      if (spec.items.length === 0)
        throw new EngineError("invalid_spec", `${spec.kind} bez stavki`)
      const exercises = spec.items.map((i) => i.exercise)
      const first = spec.items[0]
      const r = rest(env, spec.rest, exercises, {
        max: spec.kind === "lestvica" && "toFailure" in spec.target,
      })
      if (spec.kind === "lestvica" && "toFailure" in spec.target) {
        const base = baseOf(first)
        if (!base)
          throw new EngineError("invalid_spec", "Lestvica do otkaza traži bazu")
        const bv = baseValue(base, maxes)
        /* v8 ignore next 3 */
        if (bv === null)
          throw new EngineError("missing_max", `Nema maxa za bazu ${base}`)
        const scheme = pyramidScheme(bv, "lestvica")
        meta.peak = { value: bv, source: "toFailure" }
        const items = schemeItems(env, spec.items, scheme, {
          base,
          baseValue: bv,
          pct: 1,
          plannedPct: 1,
        }).map((it) => ({ ...it, note: it.note ?? "do otkaza" }))
        return withRest(
          { ...block("Lestvica do otkaza"), sets: scheme.length, items },
          r
        )
      }
      const peakSpec =
        spec.kind === "lestvica" ? (spec.target as PeakSpec) : spec.peak
      const step = spec.kind === "lestvica" ? (spec.step ?? 1) : 1
      const shape: PyramidKind =
        spec.kind === "piramida_puna"
          ? "puna"
          : spec.kind === "lestvica"
            ? "lestvica"
            : "silazna"
      const peak = resolvePeak(env, peakSpec, shape, step, first, exercises) // 6–7, 11
      const scheme = pyramidScheme(
        peak.value,
        shape,
        step,
        peakSpec.repeatPeak ?? false
      )
      meta.peak = peak.meta
      const items = schemeItems(env, spec.items, scheme, peak) // 10–11
      return withRest(
        { ...block(LABELS[spec.kind] ?? null), sets: scheme.length, items },
        r
      )
    }

    case "jr":
    case "ladder": {
      assertPositiveInt("sets", spec.sets)
      const exercises = [spec.item.exercise]
      const sets = env.mods.sets(spec.sets, volumeQuery(spec.kind, exercises))
      const r = rest(env, spec.rest, exercises)
      // MAXXING piramida 1-N-N-1 (D69-engine): ista serija kao ladder, ali sa spuštanjem.
      const shape: PyramidKind = spec.shape === "piramida" ? "puna" : "lestvica"
      const repeat = spec.peak.repeatPeak ?? false
      const peak = resolvePeak(env, spec.peak, shape, 1, spec.item, exercises)
      const scheme = pyramidScheme(peak.value, shape, 1, repeat)
      meta.peak = shape === "puna" ? { ...peak.meta, shape } : peak.meta
      meta.hold = spec.kind === "jr" ? "4s gore, 4s dole" : "4s gore"
      const items = schemeItems(env, [spec.item], scheme, peak)
      const v = peak.value
      const label =
        shape === "puna"
          ? `Piramida ${sets}×(1–${v}${repeat ? `–${v}` : ""}–1)`
          : `${LABELS[spec.kind]} ${sets}×(1–${v})`
      return withRest({ ...block(label), sets, items }, r)
    }

    case "emom": {
      if (spec.items.length === 0)
        throw new EngineError("invalid_spec", "EMOM bez stavki")
      assertPositiveInt("rounds", spec.rounds)
      assertPositiveInt("intervalSec", spec.intervalSec)
      const exercises = spec.items.map((i) => i.exercise)
      const q = volumeQuery(spec.kind, exercises)
      const drafts = spec.items.map((i) => draft(env, i))
      const rounds = env.mods.sets(spec.rounds, q)
      const interval =
        scaleSec(spec.intervalSec, env.mods.restFactor(q)) ?? spec.intervalSec
      let items = drafts.map((d, i) => finalize(i, substitute(env, d), maxes))
      if (spec.roundOffsets) {
        // D69-engine: opadajuća ponavljanja po krugovima (V skraćuje krugove s kraja).
        if (spec.roundOffsets.length !== spec.rounds)
          throw new EngineError(
            "invalid_spec",
            "EMOM: roundOffsets mora imati po jedan pomeraj za svaki krug"
          )
        const offs = spec.roundOffsets.slice(0, rounds)
        const flat = items
        const formulas: Record<string, SetFormula[]> = {}
        items = spec.items.map((it, i) => {
          const base = it.pct
          if (base === undefined) return flat[i]
          const per = offs.map((o) => {
            const p = normalize(base + o)
            if (p < 0)
              throw new EngineError(
                "invalid_spec",
                `EMOM: procenat kruga < 0 (${it.exercise})`
              )
            return finalize(
              i,
              substitute(env, draft(env, { ...it, pct: p })),
              maxes
            )
          })
          /* v8 ignore next -- BUR bez testa nema formulu (fiksno) */
          if (per[0].baseCode === null) return per[0]
          formulas[String(i)] = per.map(toFormula)
          return {
            ...per[0],
            reps: null,
            repsScheme: per.map((f) => f.reps ?? 0),
          }
        })
        meta.roundOffsets = offs
        meta.setFormulas = formulas
      }
      return {
        ...block(`EMOM ${interval}s × ${rounds}`),
        sets: rounds,
        restKind: "emom",
        emomIntervalSec: interval,
        items,
      }
    }

    case "talas": {
      const { groups, pcts } = spec
      if (groups.length === 0 || groups.length !== pcts.length) {
        throw new EngineError(
          "invalid_spec",
          "Talas: grupe i procenti moraju imati istu dužinu ≥ 1"
        )
      }
      groups.forEach((g) => assertPositiveInt("group", g))
      const exercises = spec.items.map((i) => i.exercise)
      const q = volumeQuery(spec.kind, exercises)
      const sizes = groups.map((g) => env.mods.sets(g, q))
      const factor = env.mods.restFactor(q)
      const perRep = Math.ceil(normalize(spec.rest.perRepSec * factor))
      const extras = groups.map((_, gi) => {
        const e = spec.rest.extraSec
        return scaleSec(Array.isArray(e) ? (e[gi] ?? 0) : (e ?? 0), factor) ?? 0
      })
      const formulas: Record<string, SetFormula[]> = {}
      const groupRepsByItem: (number[] | null)[] = []
      const items = spec.items.map((itemSpec, i) => {
        if (dosingCount(itemSpec) > 0) {
          groupRepsByItem.push(null)
          return finalize(i, substitute(env, draft(env, itemSpec)), maxes)
        }
        // Stavka talasa: procenat grupe (Sistem 4F).
        const perGroup = pcts.map((p) =>
          finalize(
            i,
            substitute(env, draft(env, { ...itemSpec, pct: p })),
            maxes
          )
        )
        const groupReps = perGroup.map((g) => g.reps ?? 0)
        groupRepsByItem.push(groupReps)
        formulas[String(i)] = expandGroups(sizes, perGroup.map(toFormula))
        return {
          ...perGroup[0],
          reps: null,
          repsScheme: expandGroups(sizes, groupReps),
        }
      })
      // Pauza = s po ponavljanju prve stavke sa procentom (propadanje na šipci) + dodatak.
      const ref = groupRepsByItem.find((g) => g !== null) ?? groups.map(() => 0)
      meta.groups = sizes
      meta.groupRestSec = ref.map((n, gi) => restPerRep(n, perRep, extras[gi]))
      if (spec.rest.extraSec !== undefined)
        meta.restExtraSec = spec.rest.extraSec
      meta.setFormulas = formulas
      return {
        ...block(LABELS.talas ?? null),
        sets: sizes.reduce((a, b) => a + b, 0),
        restKind: "po_ponavljanju",
        restPerRepSec: perRep,
        items,
      }
    }

    case "myo": {
      if (spec.pcts.length === 0)
        throw new EngineError("invalid_spec", "Myo bez procenata")
      const exercise = spec.item.exercise
      const q = volumeQuery(spec.kind, [exercise])
      const n = env.mods.sets(spec.pcts.length, q)
      const r = rest(env, spec.rest ?? { kind: "auto" }, [exercise], {
        pct: Math.max(...spec.pcts),
        sets: spec.pcts.length,
      })
      const finals = spec.pcts
        .slice(0, n)
        .map((p) =>
          finalize(
            0,
            substitute(
              env,
              draft(env, { ...spec.item, pct: p, max: undefined })
            ),
            maxes
          )
        )
      meta.myoTail = [...spec.tail]
      meta.setFormulas = {
        "0": finals.map(toFormula),
      }
      const tail = spec.tail.length
        ? spec.tail.map((t) => `+${t}`).join("")
        : null
      const item: GeneratedItem = {
        ...finals[0],
        reps: null,
        repsScheme: finals.map((f) => f.reps ?? 0),
        note:
          finals[0].note ?? (tail ? `${tail} (10–15s između delova)` : null),
      }
      return withRest(
        { ...block(LABELS.myo ?? null), sets: n, items: [item] },
        r
      )
    }

    case "kruzni":
    case "abs":
    case "hiit": {
      // ABS/HIIT placeholder (D17-engine): mesto za blok iz biblioteke, bez stavki.
      if (
        spec.kind !== "kruzni" &&
        spec.items.length === 0 &&
        meta.placeholder === true
      ) {
        meta.level = spec.level
        return {
          ...block(`${spec.kind === "abs" ? "ABS" : "HIIT"} ${spec.level}`),
        }
      }
      if (spec.items.length === 0)
        throw new EngineError("invalid_spec", `${spec.kind} bez stavki`)
      assertPositiveInt("rounds", spec.rounds)
      const exercises = spec.items.map((i) => i.exercise)
      const q = volumeQuery(spec.kind, exercises)
      const workSec = spec.kind === "kruzni" ? undefined : spec.workSec
      const drafts = spec.items.map((i) =>
        draft(
          env,
          workSec !== undefined && dosingCount(i) === 0
            ? { ...i, durationSec: workSec }
            : i
        )
      )
      const rounds = env.mods.sets(spec.rounds, q)
      const restSpec: RestSpec =
        spec.kind !== "kruzni" && spec.restSec !== undefined
          ? { kind: "fiksna", sec: spec.restSec }
          : (spec.rest ?? { kind: "auto" })
      const r = rest(env, restSpec, exercises, { sets: spec.rounds })
      const items = drafts.map((d, i) => finalize(i, substitute(env, d), maxes))
      let l = `Kružni ×${rounds}`
      if (spec.kind !== "kruzni") {
        meta.level = spec.level
        if (workSec !== undefined) meta.workSec = workSec
        l = `${spec.kind === "abs" ? "ABS" : "HIIT"} ${spec.level}`
      }
      return withRest({ ...block(l), sets: rounds, items }, r)
    }

    case "active_rest": {
      const items: GeneratedItem[] = []
      if (spec.exercise && spec.scheme && spec.scheme.length > 0) {
        const d = substitute(env, draft(env, { exercise: spec.exercise }, true))
        items.push({ ...emptyItem(0, d, maxes), repsScheme: [...spec.scheme] })
      }
      const r = rest(
        env,
        { kind: "active_rest", sec: spec.windowSec },
        spec.exercise ? [spec.exercise] : []
      )
      return withRest(
        { ...block(LABELS.active_rest ?? null), text: spec.text, items },
        r
      )
    }

    case "tekst": {
      if (spec.exercise) meta.exerciseCode = spec.exercise
      return { ...block(null), text: spec.text }
    }

    case "test": {
      // D18-engine: test je blok bez stavki (DB traži broj ili vreme u `plan_item`,
      // a rezultat ide u `test_result`). Sve o testu je u `meta`.
      const def = getExercise(spec.exercise)
      const prev = maxes[spec.test]
      meta.testCode = spec.test
      meta.exerciseCode = spec.exercise
      meta.protocol = spec.protocol
      meta.perLeg = spec.perLeg ?? def.perLeg
      if (spec.paused) meta.paused = true
      if (spec.rir !== undefined) meta.rir = spec.rir
      meta.previous = prev?.value ?? null
      meta.band = prev?.band ?? null
      const beep = spec.protocol === "beep"
      if (beep) {
        if (spec.intervalSec === undefined)
          throw new EngineError("invalid_spec", "Beep test traži intervalSec")
        assertPositiveInt("intervalSec", spec.intervalSec)
        meta.beepIntervalSec = spec.intervalSec
      }
      return {
        ...block(`Test: ${def.name}`),
        sets: beep ? null : 1,
        restKind: beep ? "emom" : "nema",
        emomIntervalSec: beep ? (spec.intervalSec ?? null) : null,
        text: spec.text,
      }
    }
  }
}

/** Više blokova jednog dana, sa pozicijama 0…n−1. */
export function expandBlocks(
  specs: readonly BlockSpec[],
  maxes: MaxTable,
  ctx: Omit<ExpandContext, "position"> = {}
): GeneratedBlock[] {
  return specs.map((s, i) => expandBlock(s, maxes, { ...ctx, position: i }))
}

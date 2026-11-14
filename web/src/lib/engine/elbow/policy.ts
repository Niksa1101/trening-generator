// Lakat politika (PRD F7, Sistem 13; D37-engine): spaja projekciju faza, tabele 13.2/13.6,
// zabrane, zamene 13.5/13.6, modifikatore 13.3 i kontrolu volumena (tolerisano, rast ≤ 15%).
// Politika ima stanje (volumen prethodne trening nedelje po slotu), zato je fabrika pravi nova
// za svako generisanje, a `generate.ts` poziva dane hronološki.

import { addDays } from "../calendar"
import {
  DEFAULT_START_PHASES,
  type ElbowDayContext,
  type ElbowPhases,
  type ElbowPolicy,
  type ElbowPolicyFactory,
  type ElbowPolicyInput,
  NO_ELBOW_POLICY,
  type PhaseHistoryEntry,
  phasesAt,
} from "../elbow-policy"
import { getExercise } from "../exercises"
import { resolveRest } from "../rest"
import { deHeavyBlock, ELBOW_MIN_EMOM_SEC } from "../schedule"
import { blockItems, withoutAZBlock } from "../templates/helpers"
import type { BlockSpec, ElbowPhase, ExerciseCode, ItemSpec, TemplateDay, TemplateId } from "../types"
import {
  blockVolumeFactor,
  controlVolume,
  dayVolumes,
  type ElbowModifierEnv,
  elbowBlockModifiers,
  isGrowthTracked,
  MAX_WEEKLY_GROWTH,
  type VolumeMap,
  volumeAdjustable,
} from "./modifiers"
import { azAllowed, type ElbowPhaseParams, elbowIndex, elbowParams } from "./phases"
import { projectPhases, type ProjectionInput } from "./projection"
import { substituteBlock } from "./substitutions"

/** Lakat deload (F7.10): L1 modifikatori, nikad teže od trenutne faze. */
export const ELBOW_DELOAD_PHASE: ElbowPhase = "L1"
/** Sistem 13.7: u L0–L2 slot 3 je samo EMOM ≥ 60s. */
export const EMOM_ONLY_UNTIL: ElbowPhase = "L2"
/** Najteža top serija dozvoljena u L3 (Sistem 13.2: zabranjene top serije ≥ 90%). */
export const L3_TOP_LIMIT = 0.9
/** L0–L1: minimalna pauza na vuči postaje "Do 60s" (pa × faktor pauze). */
export const PULL_MIN_REST_SEC = 60

const minElbow = (a: ElbowPhase, b: ElbowPhase): ElbowPhase => (elbowIndex(a) <= elbowIndex(b) ? a : b)

// ---------------------------------------------------------------------------
// Zabrane (transformDay)
// ---------------------------------------------------------------------------

function topPct(spec: Extract<BlockSpec, { kind: "top_backoff" }>): number {
  return spec.top.max ? 1 : (spec.top.pct ?? 0)
}

/** Top serija → prva serija je prvi back-off (isti broj serija, ista baza kao back-off). */
function withoutTop(spec: Extract<BlockSpec, { kind: "top_backoff" }>): BlockSpec {
  if (spec.backoff.length === 0) return spec
  const base = spec.backoffBase ?? getExercise(spec.top.exercise).defaultBase ?? undefined
  const top: ItemSpec = { ...spec.top, pct: spec.backoff[0] }
  delete top.max
  if (base) top.base = base
  return {
    ...spec,
    top,
    label: spec.label ?? "Ravne serije (bez top serije)",
    meta: { ...(spec.meta ?? {}), elbowNoTop: true },
  }
}

/** Zabrane L faze za jedan blok (Sistem 13.2); null = blok otpada. */
export function prohibitBlock(spec: BlockSpec, L: ElbowPhaseParams, elbowWeek: number): BlockSpec | null {
  const F = L.forbidden
  let out: BlockSpec | null = spec
  if (F.az && !azAllowed(L.phase, elbowWeek)) out = withoutAZBlock(out)
  if (!out) return null
  if (out.kind === "myo") {
    if (F.myo) out = deHeavyBlock(out)
  } else if (F.max) {
    // MAX, lestvica do otkaza i penalty serije (rad iznad maxa, D69-engine) → 70%.
    out = deHeavyBlock(out)
  }
  if (out.kind === "th_bh" && out.hold === "BH" && F.bottomHold) {
    out = {
      ...out,
      hold: "TH",
      meta: { ...(out.meta ?? {}), elbowHoldFrom: "BH" },
    }
  }
  if (out.kind === "top_backoff" && (F.top === "sve" || (F.top === "od90" && topPct(out) >= L3_TOP_LIMIT))) {
    out = withoutTop(out)
  }
  return out
}

/** L0–L1: minimalna pauza u bloku sa vučom → "Do 60s". */
export function noMinimalPullRest(spec: BlockSpec, template?: TemplateId): BlockSpec {
  if (!("rest" in spec) || spec.kind === "talas") return spec
  const exercises = blockItems(spec).map((i) => i.exercise)
  if (!exercises.some((e) => getExercise(e).pattern === "vuca")) return spec
  const rest = spec.rest ?? { kind: "auto" as const }
  if (rest.kind !== "minimalna" && rest.kind !== "auto") return spec
  const resolved = resolveRest(rest, { blockKind: spec.kind, template, exercises })
  if (resolved.kind !== "minimalna") return spec
  return {
    ...spec,
    rest: { kind: "do", sec: PULL_MIN_REST_SEC },
    meta: { ...(spec.meta ?? {}), restFrom: "minimalna" },
  } as BlockSpec
}

// ---------------------------------------------------------------------------
// Politika
// ---------------------------------------------------------------------------

interface PhaseState {
  elbow: ElbowPhase
  elbowWeek: number
  dips: ElbowPhases["dips"]
  dipsWeek: number
}

const round2 = (x: number) => Math.round(x * 100) / 100

/** Prava lakat politika (PRD F7). Van lakat režima: `NO_ELBOW_POLICY`. */
export function elbowPolicyFactory(input: ElbowPolicyInput, history: readonly PhaseHistoryEntry[]): ElbowPolicy {
  if (!input.elbowMode) return NO_ELBOW_POLICY
  const start = input.startPhases ?? DEFAULT_START_PHASES
  const trainingStart =
    input.trainingStart ??
    input.calendar?.find((w) => w.weekKind !== "test")?.weekStart ??
    (input.calendar?.length ? addDays(input.calendar[0].weekStart, 7) : undefined)
  const projection: ProjectionInput | null = trainingStart
    ? { start, trainingStart, history, ...(input.calendar ? { calendar: input.calendar } : {}) }
    : null

  const project = (date: string): PhaseState => {
    if (!projection) {
      const p = phasesAt(start, history, date)
      return { elbow: p.elbow, elbowWeek: 0, dips: p.dips, dipsWeek: 0 }
    }
    const p = projectPhases(projection, date)
    return { elbow: p.elbow.phase, elbowWeek: p.elbow.weekInPhase, dips: p.dips.phase, dipsWeek: p.dips.weekInPhase }
  }

  const envOf = (ctx: ElbowDayContext): ElbowModifierEnv => {
    const p = project(ctx.date)
    return {
      elbow: ctx.phases.elbow,
      elbowWeek: p.elbow === ctx.phases.elbow ? p.elbowWeek : 0,
      dips: ctx.phases.dips,
      dipsWeek: p.dips === ctx.phases.dips ? p.dipsWeek : 0,
      ...(input.maxes ? { maxes: input.maxes } : {}),
      ...(input.tolerated ? { tolerated: input.tolerated } : {}),
    }
  }

  // Rast ≤ 15%: volumen po slotu poslednje završene trening nedelje.
  let weekIndex = -1
  let weekKind: string | null = null
  let current = new Map<string, VolumeMap>()
  let reference: Map<string, VolumeMap> | null = null
  const roll = (ctx: ElbowDayContext) => {
    if (ctx.weekIndex === weekIndex) return
    if (weekKind === "trening" && current.size) reference = current
    current = new Map()
    weekIndex = ctx.weekIndex
    weekKind = ctx.weekKind
  }

  return {
    enabled: true,

    phasesFor(week, date) {
      const p = project(date)
      return {
        elbow: week.weekKind === "lakat_deload" ? minElbow(p.elbow, ELBOW_DELOAD_PHASE) : p.elbow,
        dips: p.dips,
      }
    },

    scheduleOptions(_week, phases) {
      return phases && elbowIndex(phases.elbow) <= elbowIndex(EMOM_ONLY_UNTIL) ? { elbowSlot3EmomOnly: true } : {}
    },

    transformDay(day: TemplateDay, ctx) {
      const env = envOf(ctx)
      const L = elbowParams(env.elbow)
      const blocks: BlockSpec[] = []
      for (const b of day.blocks) {
        const p = prohibitBlock(b, L, env.elbowWeek)
        if (!p) continue
        let s = substituteBlock(p, {
          elbow: env.elbow,
          dips: env.dips,
          dipsWeek: env.dipsWeek,
          ...(env.maxes ? { maxes: env.maxes } : {}),
        })
        if (L.forbidden.minRestOnPull) s = noMinimalPullRest(s, ctx.template)
        blocks.push(s)
      }
      return { ...day, heavyGrip: false, blocks }
    },

    modifiers(ctx) {
      return elbowBlockModifiers(envOf(ctx), null)
    },

    minEmomIntervalSec(ctx) {
      return elbowParams(ctx.phases.elbow).forbidden.emomUnder60 ? ELBOW_MIN_EMOM_SEC : null
    },

    expandDay(ctx, specs, expand) {
      roll(ctx)
      const env = envOf(ctx)
      const nominal = specs.map((s) => blockVolumeFactor(env, s))
      const slot = `${ctx.role}${ctx.slot}`
      const limits = new Map<ExerciseCode, number>()
      const ref = reference?.get(slot)
      if (ref && (ctx.weekKind === "trening" || ctx.weekKind === "lakat_deload")) {
        for (const [e, v] of ref) if (v > 0) limits.set(e, v * (1 + MAX_WEEKLY_GROWTH))
      }
      const floors = new Map<ExerciseCode, number>()
      for (const t of env.tolerated ?? []) if (t.totalPerSession) floors.set(t.exercise, t.totalPerSession)
      const res = controlVolume({
        nominal,
        expand: (f) => expand((pos) => elbowBlockModifiers(env, f[pos] ?? 1)),
        limits,
        floors,
        adjustable: specs.map(volumeAdjustable),
      })
      const blocks = res.blocks.map((b, i) =>
        nominal[i] < 1 || res.limitedBy[i]
          ? {
              ...b,
              meta: {
                ...b.meta,
                elbowVolume: {
                  factor: round2(res.factors[i]),
                  nominal: round2(nominal[i]),
                  ...(res.limitedBy[i] ? { limitedBy: res.limitedBy[i] } : {}),
                },
              },
            }
          : b
      )
      if (ctx.weekKind === "trening") current.set(slot, dayVolumes(blocks, isGrowthTracked))
      return blocks
    },
  }
}

/** Fabrika koju `generate.ts` koristi kad pozivalac ne prosledi svoju. */
export const defaultElbowPolicyFactory: ElbowPolicyFactory = elbowPolicyFactory

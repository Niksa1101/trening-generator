// Izvoz parity i golden fixture-a iz zamrznutog TS engine-a 1.1.0 (TECH §10.3, D72, D85, D107, T002).
// Kotlin port (`android/engine`) poredi svoj izlaz sa ovim fajlovima: isti ulaz → isti izlaz.
//
// Pokretanje iz `web/`:
//   pnpm tsx scripts/export-parity-fixtures.ts --out ../android/engine/src/test/resources
//
// Izlaz je deterministican: ključevi sortirani (UTF-16), bez vremenskih oznaka, brojevi kako ih piše
// `JSON.stringify`, LF, jedan novi red na kraju. Drugi pokretanje daje identične bajtove.
// Engine se ne menja; skripta samo poziva njegov javni API i interne module koje port pokriva.

import { createHash } from "node:crypto"
import { execFileSync } from "node:child_process"
import {
  existsSync,
  mkdirSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from "node:fs"
import path from "node:path"
import { fileURLToPath } from "node:url"

import {
  ABS_LEVELS,
  ABS_MAX_LEVEL,
  absHiitLevel,
  addDays,
  applyRestFactor,
  AZ_MIN,
  azAllowed,
  BAND_PULL_BELOW,
  bandRetestRequired,
  BLOCK_KINDS,
  BUR_FALLBACK_REPS,
  byWeek,
  capFor,
  ceilSafe,
  classifyTraining,
  composeModifiers,
  cycleCalendar,
  DAY_ROLES,
  DAY_TYPES,
  DE_HEAVY_MYO,
  DE_HEAVY_PCT,
  DE_HEAVY_PENALTY_PCT,
  DE_HEAVY_SETS,
  deHeavyBlock,
  deHeavyDay,
  DEFAULT_FIXED_ITEMS,
  DEFAULT_START_PHASES,
  defaultRest,
  DERIVATIONS,
  deriveMax,
  descendingCount,
  descendingFromBottom,
  DIPS_PHASE_TABLE,
  DIPS_PHASES,
  diffDays,
  ELBOW_DELOAD_EVERY,
  ELBOW_DELOAD_PHASE,
  ELBOW_EXCLUDED_TESTS,
  ELBOW_FALLBACK_FACTOR,
  ELBOW_MIN_EMOM_SEC,
  ELBOW_NOT_TESTED,
  ELBOW_PHASE_TABLE,
  ELBOW_PHASES,
  elbowBlockModifiers,
  elbowCapPct,
  elbowParams,
  elbowPolicyFactory,
  elbowRestFactor,
  emomOnlyDay,
  EMOM_ONLY_UNTIL,
  enforceMinEmom,
  exerciseVolume,
  EXERCISE_CODES,
  EXERCISE_FAMILIES,
  EXERCISES,
  exercisesByFamily,
  exercisesByPattern,
  expandAbsHiit,
  expandBlock,
  expandBlocks,
  fillAbsHiit,
  floorPct,
  formatRest,
  fromDayNumber,
  fullBurpiAllowed,
  fullDipsAllowed,
  generateCycle,
  generateTestWeek,
  getDeload,
  getExercise,
  getTemplate,
  getTestWeek,
  GOALS,
  GRIP_SUBSTITUTIONS,
  GRIPS,
  hangAllowed,
  HIIT_LEVELS,
  HIIT_MAX_LEVEL,
  isDipsFamily,
  isExerciseCode,
  isNearFailureBlock,
  L3_TOP_LIMIT,
  ladderPeakByPercent,
  mapWeek,
  MAX_SOURCES,
  MAX_WEEKLY_GROWTH,
  maxTable,
  MIN_VOLUME_FACTOR,
  MINIMUMS,
  myoTotals,
  noMinimalPullRest,
  normalize,
  NARROW_INCLINE,
  NARROW_PUSHUP,
  OMITTED_REASON,
  PAIN_MOMENTS,
  PAIN_RULE,
  PATTERNS,
  peakBySumPct,
  PHASE_MIN_DAYS,
  PHASE_MIN_WEEKS,
  phasesAt,
  PRE_HEAVY_MAX_GAP,
  PRE_HEAVY_PULL_CAP,
  projectionTable,
  projectPhases,
  proposePhase,
  prohibitBlock,
  PULL_MIN_REST_SEC,
  pullCapFor,
  pyramidPeakByVolume,
  pyramidScheme,
  recomputeFrom,
  reps,
  resolveMaxes,
  resolveRest,
  REST_KINDS,
  restPerRep,
  RIR_BONUS,
  RIR_CODES,
  roundPct,
  roundRestSec,
  scaleScheme,
  scalePeak as scalePeakFn,
  scaleSec,
  scaleSets as scaleSetsFn,
  SCHEDULE_DAYS,
  SCHEDULE_RULES,
  SCHEDULE_SLOTS,
  schemeMaxUnits,
  slotModifiers,
  slotOrder,
  substituteBlock,
  substituteItem,
  TEMPLATE_BY_GOAL,
  TEMPLATE_IDS,
  TEST_CODES,
  TEST_DEFS,
  TEST_PROTOCOLS,
  testedCodes,
  testInstructions,
  toDayNumber,
  TRAINING_WEEKS,
  trainingPains,
  validateSchedule,
  volumeMaxUnits,
  weekdayIndex,
  weekdayOf,
  WEEK_KINDS,
  worstTraining,
  type BlockModifiers,
  type BlockSpec,
  type CycleInput,
  type DipsPhase,
  type ElbowDayContext,
  type ElbowModifierEnv,
  type ElbowPhase,
  type ElbowPhases,
  type ElbowWeekContext,
  type ExerciseCode,
  type GeneratedBlock,
  type GeneratedItem,
  type Goal,
  type ItemSpec,
  type MapWeekOptions,
  type MaxTable,
  type PainLogEntry,
  type PctQuery,
  type PhaseHistoryEntry,
  type PyramidKind,
  type ResolveOptions,
  type RestQuery,
  type RestSpec,
  type RestValue,
  type Schedule,
  type ScheduleDay,
  type TemplateId,
  type TemplateWeek,
  type TestCode,
  type TestInput,
  type TestWeekInput,
  type TestWeekOptions,
  type ToleratedVolume,
  type VolumeQuery,
} from "../src/lib/engine"
import { canonicalJson, sha256Hex } from "../src/lib/engine/hash"
import {
  absPlaceholder,
  hiitPlaceholder,
  isPlaceholder,
} from "../src/lib/engine/templates/common"
import { blockItems, withoutAZ } from "../src/lib/engine/templates/helpers"
import { BEAST_WEEKS } from "../src/lib/engine/templates/beast"
import { ZIMSKI_WEEKS } from "../src/lib/engine/templates/zimski"
import { ENGINE_VERSION } from "../src/lib/engine/version"
import {
  DEFAULT_SCHEDULE,
  FOUR_UPPER,
  MAXES_BY_GOAL,
  TWO_UPPER_ONE_LEG,
  testsFrom,
} from "../tests/engine/fixtures/cycle"
import {
  BEAST_EXCEPTIONS,
  BEAST_GOLDEN,
  BEAST_MAXES,
} from "../tests/engine/fixtures/beast-golden"
import {
  applyExceptions,
  normalizeBlock,
  type GoldenDay,
  type GoldenException,
} from "../tests/engine/fixtures/golden"
import {
  LETNJI_EXCEPTIONS,
  LETNJI_GOLDEN,
  LETNJI_MAXES,
} from "../tests/engine/fixtures/letnji"
import {
  ZIMSKI_EXCEPTIONS,
  ZIMSKI_GOLDEN,
  ZIMSKI_MAXES,
} from "../tests/engine/fixtures/zimski-golden"

// ---------------------------------------------------------------------------
// Infrastruktura
// ---------------------------------------------------------------------------

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url))
const WEB_DIR = path.resolve(SCRIPT_DIR, "..")
/** Verzija formata fixture-a (menja se samo ako se oblik fajlova menja). */
const FIXTURE_FORMAT = 1
const TS_ENGINE_VERSION = ENGINE_VERSION
const GENERATOR = "web/scripts/export-parity-fixtures.ts"

function parseOut(): string {
  const args = process.argv.slice(2)
  const i = args.indexOf("--out")
  const fromEq = args.find((a) => a.startsWith("--out="))
  const raw = fromEq
    ? fromEq.slice("--out=".length)
    : i >= 0
      ? args[i + 1]
      : undefined
  if (!raw) {
    console.error(
      "Upotreba: pnpm tsx scripts/export-parity-fixtures.ts --out <folder>"
    )
    process.exit(2)
  }
  return path.resolve(process.cwd(), raw)
}

/** Rekurzivno sortira ključeve (UTF-16, kao `canonicalJson`) i odbacuje `undefined`; brojevi moraju biti konačni. */
function sortKeys(value: unknown, at = "$"): unknown {
  if (value === undefined) return undefined
  if (value === null) return null
  if (typeof value === "number") {
    if (!Number.isFinite(value)) throw new Error(`Nekonačan broj u ${at}`)
    return value
  }
  if (typeof value === "string" || typeof value === "boolean") return value
  if (Array.isArray(value))
    return value.map((v, i) =>
      sortKeys(v === undefined ? null : v, `${at}[${i}]`)
    )
  if (typeof value === "object") {
    const obj = value as Record<string, unknown>
    const out: Record<string, unknown> = {}
    for (const k of Object.keys(obj).sort()) {
      const v = sortKeys(obj[k], `${at}.${k}`)
      if (v !== undefined) out[k] = v
    }
    return out
  }
  throw new Error(`Tip ${typeof value} se ne može serijalizovati (${at})`)
}

function serialize(value: unknown, pretty: boolean): string {
  return `${JSON.stringify(sortKeys(value), null, pretty ? 2 : undefined)}\n`
}

interface Emitted {
  content: string
  cases: number
}
const emitted = new Map<string, Emitted>()

/** Dodaje fajl u izlaz. `cases` = broj vektora/slučajeva (ide u manifest). */
function emit(
  rel: string,
  value: unknown,
  cases: number,
  pretty = false
): void {
  if (emitted.has(rel)) throw new Error(`Duplo ime fajla: ${rel}`)
  emitted.set(rel, { content: serialize(value, pretty), cases })
}

interface CapturedError {
  type: string
  code?: string
  message: string
}
type Captured<T> = { output: T } | { error: CapturedError }

/** Poziva funkciju; izuzetak postaje `{ error }` (tip + `EngineError.code`), jer i greške su deo parity-ja. */
function capture<T>(fn: () => T): Captured<T> {
  try {
    return { output: fn() }
  } catch (e) {
    const err = e as { name?: string; code?: unknown; message?: string }
    const out: CapturedError = {
      type: err.name ?? "Error",
      message: String(err.message ?? e),
    }
    if (typeof err.code === "string") out.code = err.code
    return { error: out }
  }
}

const skipped: { file: string; reason: string }[] = []
const engineErrors: { file: string; code: string | null; type: string }[] = []

function gitCommit(): string {
  try {
    // Poslednji commit koji je dirao zamrznuti engine ili njegove fixture-e (stabilan kroz commit-ove fixture-a).
    return execFileSync(
      "git",
      [
        "log",
        "-1",
        "--format=%H",
        "--",
        "src/lib/engine",
        "tests/engine/fixtures",
      ],
      {
        cwd: WEB_DIR,
        encoding: "utf8",
      }
    ).trim()
  } catch {
    return "unknown"
  }
}

// ---------------------------------------------------------------------------
// Zajednički ulazi
// ---------------------------------------------------------------------------

const TEMPLATE_GOAL: Record<TemplateId, Goal> = {
  letnji: "izgled",
  beast: "izdrzljivost",
  zimski: "max",
}
const TEMPLATES: TemplateId[] = ["letnji", "beast", "zimski"]

const SCHEDULES: Record<string, Schedule> = {
  default: DEFAULT_SCHEDULE,
  two_upper: TWO_UPPER_ONE_LEG,
  four_upper: FOUR_UPPER,
  // 3 upper + 1 noge: šablonski dan nogu se izostavlja, a upper slot 3 se smenjuje.
  omitted_day: {
    pon: "upper",
    uto: "noge",
    sre: "odmor",
    cet: "upper",
    pet: "odmor",
    sub: "upper",
    ned: "odmor",
  },
}

type TestMaxes = Partial<Record<TestCode, number>>

const SMALL_MAXES: TestMaxes = { AZ: 0, Z: 2, A: 4, P: 3, S: 5, B: 1, BUR: 2 }
const LARGE_MAXES: TestMaxes = {
  AZ: 25,
  Z: 80,
  Zs: 88,
  N: 64,
  A: 120,
  P: 130,
  Ps: 156,
  S: 200,
  B: 80,
  BUR: 60,
}

const START_DATE = "2026-11-16" // ponedeljak
const PHASE_STARTS = [
  { label: "L0P0", elbow: "L0", dips: "P0" },
  { label: "L2P1", elbow: "L2", dips: "P1" },
  { label: "L4P4", elbow: "L4", dips: "P4" },
] as const

function input(
  over: Partial<CycleInput> & { goal: Goal; tests: TestInput[] }
): CycleInput {
  return {
    elbowMode: false,
    startDate: START_DATE,
    schedule: DEFAULT_SCHEDULE,
    cycleOrdinal: 1,
    ...over,
  }
}

function elbowInvalidSchedule(schedule: Schedule): boolean {
  // Lakat režim: dva upper dana nikad zaredom (i ned → pon); isto pravilo kao `validateSchedule`.
  const days = ["pon", "uto", "sre", "cet", "pet", "sub", "ned"] as const
  return days.some(
    (d, i) => schedule[d] === "upper" && schedule[days[(i + 1) % 7]] === "upper"
  )
}

// ---------------------------------------------------------------------------
// parity/cycle-*.json, recompute-*.json, testweek-*.json
// ---------------------------------------------------------------------------

interface CycleCase {
  name: string
  input: CycleInput
  inputsHash: string | null
  output: unknown
  error?: CapturedError
}

function cycleCase(name: string, file: string, inp: CycleInput): CycleCase {
  const r = capture(() => generateCycle(inp))
  if ("error" in r) {
    engineErrors.push({ file, code: r.error.code ?? null, type: r.error.type })
    return { name, input: inp, inputsHash: null, output: null, error: r.error }
  }
  return { name, input: inp, inputsHash: r.output.inputsHash, output: r.output }
}

function exportCycles(): void {
  let n = 0
  const add = (name: string, inp: CycleInput) => {
    const file = `parity/cycle-${name}.json`
    const c = cycleCase(`cycle-${name}`, file, inp)
    emit(file, withPreimage(c, inp), 1)
    n++
  }
  for (const tpl of TEMPLATES) {
    const goal = TEMPLATE_GOAL[tpl]
    const maxSets: [string, TestMaxes][] = [
      ["golden", MAXES_BY_GOAL[goal]],
      ["small", SMALL_MAXES],
      ["large", LARGE_MAXES],
    ]
    for (const [sname, schedule] of Object.entries(SCHEDULES)) {
      for (const [mname, maxes] of maxSets) {
        add(
          `${tpl}-normal-${sname}-${mname}`,
          input({ goal, schedule, tests: testsFrom(maxes) })
        )
        // Lakat režim: tri startne kombinacije faza.
        for (const ph of PHASE_STARTS) {
          const name = `${tpl}-elbow-${ph.label}-${sname}-${mname}`
          if (elbowInvalidSchedule(schedule)) {
            skipped.push({
              file: `parity/cycle-${name}.json`,
              reason: `Raspored ${sname} ima dva upper dana zaredom (ned → pon uključeno); lakat režim to odbija (validateSchedule, PRD F3.4)`,
            })
            continue
          }
          add(
            name,
            input({
              goal,
              schedule,
              elbowMode: true,
              startPhases: { elbow: ph.elbow, dips: ph.dips },
              tests: testsFrom(maxes),
            })
          )
        }
      }
    }
  }

  // Dodatni slučajevi van matrice: redni broj ciklusa (ABS/HIIT nivo), podešavanja, nextGoal,
  // lakat bez P / bez vuče (previousMaxes), tolerisano, drugi dan starta, eksplicitan šablon.
  const zimskiAz = { ...MAXES_BY_GOAL.max, AZ: 12 }
  const noBur = { ...MAXES_BY_GOAL.izdrzljivost }
  delete noBur.BUR
  const extras: [string, CycleInput][] = [
    [
      "extra-zimski-ordinal2-az",
      input({ goal: "max", cycleOrdinal: 2, tests: testsFrom(zimskiAz) }),
    ],
    [
      "extra-letnji-ordinal4",
      input({
        goal: "izgled",
        cycleOrdinal: 4,
        tests: testsFrom(MAXES_BY_GOAL.izgled),
      }),
    ],
    [
      "extra-letnji-explicit-beast",
      input({
        goal: "izgled",
        template: "beast",
        tests: testsFrom(MAXES_BY_GOAL.izdrzljivost),
      }),
    ],
    [
      "extra-zimski-explicit-letnji",
      input({
        goal: "max",
        template: "letnji",
        tests: testsFrom(MAXES_BY_GOAL.izgled),
        schedule: SCHEDULES.four_upper,
      }),
    ],
    [
      "extra-beast-nextgoal-max",
      input({
        goal: "izdrzljivost",
        nextGoal: "max",
        tests: testsFrom(MAXES_BY_GOAL.izdrzljivost),
      }),
    ],
    [
      "extra-beast-no-bur",
      input({ goal: "izdrzljivost", tests: testsFrom(noBur) }),
    ],
    [
      "extra-letnji-fixed-items",
      input({
        goal: "izgled",
        tests: testsFrom(MAXES_BY_GOAL.izgled),
        settings: {
          rehabEnabled: false,
          rehabText: "Rehab (isključen)",
          prehabEnabled: true,
          prehabText: "Prehab ramena 2 x 15",
        },
      }),
    ],
    [
      "extra-letnji-bands",
      input({
        goal: "izgled",
        tests: [
          { code: "Z", value: 4, band: "crvena" },
          { code: "A", value: 8, band: "plava" },
          { code: "P", value: 5 },
          { code: "S", value: 12, band: "zuta" },
          { code: "B", value: 9 },
        ],
      }),
    ],
    [
      "extra-carried-maxes",
      input({
        goal: "max",
        tests: [
          { code: "Z", value: 16, carried: true },
          { code: "A", value: 38, carried: true },
          { code: "P", value: 40, carried: true },
          { code: "S", value: 58 },
          { code: "B", value: 30 },
        ],
      }),
    ],
    [
      "extra-letnji-elbow-prev-maxes",
      input({
        goal: "izgled",
        elbowMode: true,
        schedule: SCHEDULES.default,
        startPhases: { elbow: "L1", dips: "P0" },
        tests: [
          { code: "P", value: 38 },
          { code: "S", value: 80 },
          { code: "B", value: 20 },
        ],
        previousMaxes: { Z: 40, N: 30, A: 46 },
        tolerated: [
          { exercise: "zgib", repsPerSet: 5, totalPerSession: 25 },
          { exercise: "sklek", repsPerSet: 30 },
        ],
      }),
    ],
    [
      "extra-zimski-elbow-no-p",
      input({
        goal: "max",
        elbowMode: true,
        startPhases: { elbow: "L1", dips: "P0" },
        tests: [
          { code: "Z", value: 14 },
          { code: "A", value: 36 },
          { code: "S", value: 55 },
          { code: "B", value: 28 },
        ],
      }),
    ],
    [
      "extra-beast-elbow-p3-guma",
      input({
        goal: "izdrzljivost",
        elbowMode: true,
        startPhases: { elbow: "L3", dips: "P3" },
        schedule: SCHEDULES.omitted_day,
        tests: [
          ...testsFrom(MAXES_BY_GOAL.izdrzljivost),
          { code: "P_GUMA", value: 12 },
        ],
      }),
    ],
    [
      "extra-beast-elbow-p3-no-guma",
      input({
        goal: "izdrzljivost",
        elbowMode: true,
        startPhases: { elbow: "L3", dips: "P3" },
        tests: testsFrom(MAXES_BY_GOAL.izdrzljivost),
      }),
    ],
    [
      "extra-zimski-elbow-l4p4-tolerated",
      input({
        goal: "max",
        elbowMode: true,
        startPhases: { elbow: "L4", dips: "P4" },
        tests: testsFrom(MAXES_BY_GOAL.max),
        tolerated: [
          { exercise: "propadanje", repsPerSet: 8, totalPerSession: 40 },
        ],
      }),
    ],
    [
      "extra-letnji-start-wed",
      input({
        goal: "izgled",
        startDate: "2026-11-18",
        tests: testsFrom(MAXES_BY_GOAL.izgled),
      }),
    ],
    [
      "extra-zimski-elbow-start-thu",
      input({
        goal: "max",
        startDate: "2026-11-19",
        elbowMode: true,
        startPhases: { elbow: "L2", dips: "P2" },
        tests: testsFrom(MAXES_BY_GOAL.max),
      }),
    ],
    [
      "extra-letnji-leap-year-start",
      input({
        goal: "izgled",
        startDate: "2027-12-27",
        tests: testsFrom(MAXES_BY_GOAL.izgled),
      }),
    ],
    [
      "extra-invalid-missing-max",
      input({ goal: "izgled", tests: testsFrom({ Z: 45, A: 50 }) }),
    ],
    [
      "extra-invalid-ordinal0",
      input({
        goal: "izgled",
        cycleOrdinal: 0,
        tests: testsFrom(MAXES_BY_GOAL.izgled),
      }),
    ],
    [
      "extra-invalid-date",
      input({
        goal: "izgled",
        startDate: "2026-02-30",
        tests: testsFrom(MAXES_BY_GOAL.izgled),
      }),
    ],
    [
      "extra-invalid-schedule-elbow",
      input({
        goal: "izgled",
        elbowMode: true,
        schedule: SCHEDULES.four_upper,
        tests: testsFrom(MAXES_BY_GOAL.izgled),
      }),
    ],
  ]
  for (const [name, inp] of extras) add(name, inp)

  // recompute: istorija potvrđenih faza, fromDate usred ciklusa.
  const hist = (kind: "L" | "P", phase: string, effectiveFrom: string) =>
    ({ kind, phase, effectiveFrom }) as PhaseHistoryEntry
  const recomputes: [string, CycleInput, string, PhaseHistoryEntry[]][] = []
  for (const tpl of TEMPLATES) {
    const goal = TEMPLATE_GOAL[tpl]
    const tests = testsFrom(MAXES_BY_GOAL[goal])
    recomputes.push([`${tpl}-plain`, input({ goal, tests }), "2026-12-07", []])
    recomputes.push([
      `${tpl}-elbow-history`,
      input({ goal, tests, elbowMode: true }),
      "2026-12-21",
      [
        hist("L", "L1", "2026-12-07"),
        hist("P", "P1", "2026-12-14"),
        hist("L", "L2", "2027-01-04"),
      ],
    ])
    recomputes.push([
      `${tpl}-elbow-back`,
      input({
        goal,
        tests,
        elbowMode: true,
        startPhases: { elbow: "L2", dips: "P1" },
      }),
      "2026-12-28",
      [hist("L", "L1", "2026-12-14"), hist("P", "P0", "2026-12-21")],
    ])
  }
  recomputes.push([
    "letnji-elbow-same-day-history",
    input({
      goal: "izgled",
      tests: testsFrom(MAXES_BY_GOAL.izgled),
      elbowMode: true,
    }),
    "2026-12-07",
    [
      hist("L", "L1", "2026-12-07"),
      hist("L", "L2", "2026-12-07"),
      hist("P", "P1", "2026-11-23"),
    ],
  ])
  recomputes.push([
    "letnji-from-before-training",
    input({ goal: "izgled", tests: testsFrom(MAXES_BY_GOAL.izgled) }),
    "2026-11-10",
    [],
  ])
  recomputes.push([
    "letnji-from-after-end",
    input({ goal: "izgled", tests: testsFrom(MAXES_BY_GOAL.izgled) }),
    "2027-03-01",
    [],
  ])
  recomputes.push([
    "letnji-invalid-history-date",
    input({
      goal: "izgled",
      tests: testsFrom(MAXES_BY_GOAL.izgled),
      elbowMode: true,
    }),
    "2026-12-07",
    [hist("L", "L1", "2026-13-01")],
  ])
  for (const [name, inp, fromDate, history] of recomputes) {
    const file = `parity/recompute-${name}.json`
    const r = capture(() => recomputeFrom(inp, fromDate, history))
    if ("error" in r)
      engineErrors.push({
        file,
        code: r.error.code ?? null,
        type: r.error.type,
      })
    const template = inp.template ?? TEMPLATE_GOAL_TO_TEMPLATE(inp.goal)
    emit(
      file,
      {
        name: `recompute-${name}`,
        input: inp,
        fromDate,
        history,
        inputsHash: "output" in r ? r.output.inputsHash : null,
        inputsHashPreimage: safePreimage(() =>
          canonicalJson({
            kind: "recompute",
            engineVersion: ENGINE_VERSION,
            input: { ...inp, template },
            fromDate,
            history,
          })
        ),
        output: "output" in r ? r.output : null,
        ...("error" in r ? { error: r.error } : {}),
      },
      1
    )
    n++
  }

  // generateTestWeek
  const twInputs: [string, TestWeekInput][] = []
  for (const goal of ["max", "izdrzljivost", "izgled"] as Goal[]) {
    twInputs.push([
      `normal-${goal}`,
      {
        goal,
        elbowMode: false,
        startDate: START_DATE,
        schedule: SCHEDULES.default,
      },
    ])
  }
  twInputs.push([
    "normal-start-wed",
    {
      goal: "izdrzljivost",
      elbowMode: false,
      startDate: "2026-11-18",
      schedule: SCHEDULES.two_upper,
    },
  ])
  for (const goal of ["max", "izdrzljivost", "izgled"] as Goal[]) {
    for (const [sname, schedule] of Object.entries(SCHEDULES)) {
      twInputs.push([
        `elbow-${goal}-${sname}`,
        { goal, elbowMode: true, startDate: START_DATE, schedule },
      ])
    }
  }
  twInputs.push([
    "elbow-izdrzljivost-L3P2-default",
    {
      goal: "izdrzljivost",
      elbowMode: true,
      startDate: START_DATE,
      schedule: SCHEDULES.default,
      startPhases: { elbow: "L3", dips: "P2" },
    },
  ])
  twInputs.push([
    "elbow-izgled-L1P1-two-upper-thu",
    {
      goal: "izgled",
      elbowMode: true,
      startDate: "2026-11-19",
      schedule: SCHEDULES.two_upper,
      startPhases: { elbow: "L1", dips: "P1" },
    },
  ])
  twInputs.push([
    "invalid-date",
    {
      goal: "izgled",
      elbowMode: false,
      startDate: "nije-datum",
      schedule: SCHEDULES.default,
    },
  ])
  twInputs.push([
    "invalid-schedule-elbow",
    {
      goal: "izgled",
      elbowMode: true,
      startDate: START_DATE,
      schedule: SCHEDULES.four_upper,
    },
  ])
  for (const [name, inp] of twInputs) {
    const file = `parity/testweek-${name}.json`
    const r = capture(() => generateTestWeek(inp))
    if ("error" in r)
      engineErrors.push({
        file,
        code: r.error.code ?? null,
        type: r.error.type,
      })
    emit(
      file,
      {
        name: `testweek-${name}`,
        input: inp,
        inputsHash: "output" in r ? r.output.inputsHash : null,
        inputsHashPreimage: safePreimage(() =>
          canonicalJson({
            kind: "test_week",
            engineVersion: ENGINE_VERSION,
            input: inp,
          })
        ),
        output: "output" in r ? r.output : null,
        ...("error" in r ? { error: r.error } : {}),
      },
      1
    )
    n++
  }
  void n
}

function TEMPLATE_GOAL_TO_TEMPLATE(goal: Goal): TemplateId {
  return goal === "max"
    ? "zimski"
    : goal === "izdrzljivost"
      ? "beast"
      : "letnji"
}

function safePreimage(fn: () => string): string | null {
  try {
    return fn()
  } catch {
    return null
  }
}

/** Dodaje `inputsHashPreimage` (kanonski JSON koji se hešira) da se greška u JCS-u lako lokalizuje. */
function withPreimage(c: CycleCase, inp: CycleInput): unknown {
  const template = inp.template ?? TEMPLATE_GOAL_TO_TEMPLATE(inp.goal)
  return {
    ...c,
    inputsHashPreimage: safePreimage(() =>
      canonicalJson({
        kind: "cycle",
        engineVersion: ENGINE_VERSION,
        input: { ...inp, template },
      })
    ),
  }
}

// ---------------------------------------------------------------------------
// parity/units.json
// ---------------------------------------------------------------------------

interface Vec<I> {
  name: string
  input: I
  output?: unknown
  error?: CapturedError
}

function vec<I>(name: string, inp: I, fn: () => unknown): Vec<I> {
  const r = capture(fn)
  return "error" in r
    ? { name, input: inp, error: r.error }
    : { name, input: inp, output: r.output }
}

const pct100 = (k: number) => Number(((k * 5) / 100).toFixed(2)) // 0.05, 0.1, … (literali kao u šablonima)

function unitVectors() {
  const maxList = [0, 1, 5, 17, 43, 45, 58, 86, 100, 500]
  const repsV: Vec<{ p: number; max: number }>[] = []
  for (let k = 0; k <= 21; k++) {
    for (const max of maxList) {
      const p = pct100(k)
      repsV.push(vec(`reps(${p}, ${max})`, { p, max }, () => reps(p, max)))
    }
  }
  const traps = [
    0.6, 0.15000000000000002, 0.30000000000000004, 0.7000000000000001, 0.35,
    0.55, 0.45, 1e-9, 0.999999999, 1.0000000001,
  ]
  for (const p of traps)
    for (const max of [20, 45, 86, 100])
      repsV.push(vec(`reps(${p}, ${max})`, { p, max }, () => reps(p, max)))
  for (const [p, max] of [
    [-0.1, 10],
    [0.5, -1],
    [0.5, 1.5],
    [0.5, 501.5],
  ] as const) {
    repsV.push(vec(`reps(${p}, ${max}) greska`, { p, max }, () => reps(p, max)))
  }

  const desc: Vec<unknown>[] = []
  const descCases: [number, number, number, number, number?][] = [
    [0.3, 0.5, 0.05, 58],
    [0.3, 0.5, 0.05, 86],
    [0.4, 0.6, 0.05, 45],
    [0.3, 0.5, 0.05, 16],
    [0.2, 0.6, 0.1, 40],
    [0.25, 0.45, 0.05, 30],
    [0.5, 0.5, 0.05, 40],
    [0.3, 0.5, 0.05, 58, 5],
    [0.3, 0.8, 0.05, 43, 4],
    [0.35, 0.65, 0.05, 20],
    [0.1, 0.9, 0.2, 100],
    [0.3, 0.5, 0.05, 0],
    [0.3, 0.5, 0.05, 3],
    [0.6, 0.3, 0.05, 40], // greška: pTop < pBottom
    [0.3, 0.5, 0, 40], // greška: korak 0
    [0.3, 0.5, 0.05, 40, 0], // greška: 0 serija
  ]
  for (const [pBottom, pTop, step, max, sets] of descCases) {
    const inp = {
      pBottom,
      pTop,
      step,
      max,
      ...(sets === undefined ? {} : { sets }),
    }
    desc.push(
      vec(`descendingFromBottom ${JSON.stringify(inp)}`, inp, () =>
        descendingFromBottom(pBottom, pTop, step, max, sets)
      )
    )
  }
  const count: Vec<unknown>[] = [
    [0.3, 0.5, 0.05],
    [0.2, 0.6, 0.1],
    [0.5, 0.5, 0.05],
    [0.3, 0.55, 0.05],
    [0.1, 0.7, 0.15],
    [0.6, 0.3, 0.05],
  ].map(([pBottom, pTop, step]) =>
    vec(
      `descendingCount ${pBottom}-${pTop}/${step}`,
      { pBottom, pTop, step },
      () => descendingCount(pBottom, pTop, step)
    )
  )

  const kinds: PyramidKind[] = ["silazna", "puna", "lestvica"]
  const scheme: Vec<unknown>[] = []
  for (const kind of kinds) {
    for (const step of [1, 2] as const) {
      for (const repeatPeak of [false, true]) {
        for (const peak of [0, 1, 2, 4, 5, 6, 9, 10]) {
          const inp = { peak, kind, step, repeatPeak }
          scheme.push(
            vec(`pyramidScheme ${JSON.stringify(inp)}`, inp, () =>
              pyramidScheme(peak, kind, step, repeatPeak)
            )
          )
        }
      }
    }
  }
  scheme.push(
    vec(
      "pyramidScheme negativan vrh",
      { peak: -1, kind: "puna", step: 1, repeatPeak: false },
      () => pyramidScheme(-1, "puna", 1, false)
    )
  )
  scheme.push(
    vec(
      "pyramidScheme razlomljen vrh",
      { peak: 2.5, kind: "puna", step: 1, repeatPeak: false },
      () => pyramidScheme(2.5, "puna", 1, false)
    )
  )

  const volume: Vec<unknown>[] = []
  const targets = [
    0,
    0.4,
    1,
    2,
    3,
    6,
    10,
    15,
    17.5,
    21,
    36,
    3.5 * 43,
    3.5 * 20,
    150.5,
    99.99,
    250,
    1000,
  ]
  for (const kind of kinds) {
    for (const step of [1, 2] as const) {
      for (const repeatPeak of [false, true]) {
        for (const targetVolume of targets) {
          const inp = { targetVolume, kind, step, repeatPeak }
          volume.push(
            vec(`pyramidPeakByVolume ${JSON.stringify(inp)}`, inp, () =>
              pyramidPeakByVolume(targetVolume, kind, step, repeatPeak)
            )
          )
        }
      }
    }
  }
  volume.push(
    vec(
      "pyramidPeakByVolume negativan",
      { targetVolume: -1, kind: "puna", step: 1, repeatPeak: false },
      () => pyramidPeakByVolume(-1, "puna", 1, false)
    )
  )

  const sum: Vec<unknown>[] = []
  for (const kind of kinds) {
    for (const repeatPeak of [false, true]) {
      for (const [p, max] of [
        [0.55, 40],
        [0.75, 40],
        [0.5, 43],
        [0.4, 20],
        [1, 58],
        [0.05, 10],
        [0.6, 5],
        [0.9, 86],
        [0.3, 0],
      ] as const) {
        const inp = { p, max, kind, repeatPeak }
        sum.push(
          vec(`peakBySumPct ${JSON.stringify(inp)}`, inp, () =>
            peakBySumPct(p, max, kind, repeatPeak)
          )
        )
      }
    }
  }
  const ladder: Vec<unknown>[] = [
    [0.55, 40],
    [0.4, 30],
    [0.7, 60],
    [0.05, 10],
    [1, 45],
    [0.6, 0],
  ].map(([p, max]) =>
    vec(`ladderPeakByPercent(${p}, ${max})`, { p, max }, () =>
      ladderPeakByPercent(p, max)
    )
  )

  const scaleSetsV: Vec<unknown>[] = []
  const scalePeakV: Vec<unknown>[] = []
  return {
    repsV,
    desc,
    count,
    scheme,
    volume,
    sum,
    ladder,
    scaleSetsV,
    scalePeakV,
  }
}

function exportUnits(): void {
  const u = unitVectors()
  // Elbow-modul V funkcije (scaleSets / scalePeak) su u istom fajlu (TECH §10.3).
  const scaleSetsV: Vec<unknown>[] = []
  const scalePeakV: Vec<unknown>[] = []
  for (const sets of [1, 2, 3, 4, 5, 6, 8, 10, 12, 20]) {
    for (const v of [0.25, 0.5, 0.6, 0.7, 0.8, 0.9, 1, 1.2]) {
      scaleSetsV.push(
        vec(`scaleSets(${sets}, ${v})`, { sets, v }, () => scaleSetsFn(sets, v))
      )
    }
  }
  for (const peak of [1, 2, 3, 4, 5, 6, 8, 10, 12, 17, 20, 24]) {
    for (const v of [0.25, 0.5, 0.6, 0.7, 0.8, 0.9, 1]) {
      scalePeakV.push(
        vec(`scalePeak(${peak}, ${v})`, { peak, v }, () => scalePeakFn(peak, v))
      )
    }
  }

  const misc: Record<string, Vec<unknown>[]> = {
    normalize: [
      27.000000000000004,
      0.1 + 0.2,
      1e-10,
      5e-10,
      123.4567891234,
      -0.0000000004,
      0,
      2.5,
    ].map((x) => vec(`normalize(${x})`, { x }, () => normalize(x))),
    ceilSafe: [
      27.000000000000004, 20.4, 20.0000000001, 20.000000001, 7.000000000000001,
      0, 0.5, 1e-10, 100,
    ].map((x) => vec(`ceilSafe(${x})`, { x }, () => ceilSafe(x))),
    roundPct: [
      0.128,
      0.16 * 0.8,
      0.65,
      0.7 * 0.8,
      0.555,
      1.005,
      0.3333333,
      0.045,
      0.125,
    ].map((x) => vec(`roundPct(${x})`, { x }, () => roundPct(x))),
    scaleScheme: [
      [[2, 4, 6, 34], 0.5],
      [[1, 2, 3, 4, 5], 0.5],
      [[3, 5, 7], 0.8],
      [[1, 2, 3], 1],
      [[5, 4, 3, 2, 1], 0.3],
      [[], 0.5],
    ].map(([scheme, factor]) =>
      vec(
        `scaleScheme(${JSON.stringify(scheme)}, ${factor})`,
        { scheme, factor },
        () => scaleScheme(scheme as number[], factor as number)
      )
    ),
    myoTotals: [
      [
        [20, 18, 16],
        [3, 2],
      ],
      [[10], []],
      [[5, 5], [1]],
    ].map(([mains, tail]) =>
      vec(
        `myoTotals(${JSON.stringify(mains)}, ${JSON.stringify(tail)})`,
        { mains, tail },
        () => myoTotals(mains, tail)
      )
    ),
    restPerRep: [
      [5, 5, 0],
      [3, 5, 30],
      [0, 5, 0],
      [12, 4, 20],
    ].map(([repCount, perRepSec, extraSec]) =>
      vec(
        `restPerRep(${repCount}, ${perRepSec}, ${extraSec})`,
        { repCount, perRepSec, extraSec },
        () => restPerRep(repCount, perRepSec, extraSec)
      )
    ),
    volumeMaxUnits: [
      [5, 0.6],
      [4, 0.35],
      [3, 0.15000000000000002],
      [8, 0.45],
    ].map(([sets, p]) =>
      vec(`volumeMaxUnits(${sets}, ${p})`, { sets, p }, () =>
        volumeMaxUnits(sets, p)
      )
    ),
    schemeMaxUnits: [
      [[30, 27, 24, 21, 18], 58],
      [[1, 2, 3], 3],
      [[1, 2, 3], 0],
      [[10, 10], 43],
    ].map(([scheme, max]) =>
      vec(
        `schemeMaxUnits(${JSON.stringify(scheme)}, ${max})`,
        { scheme, max },
        () => schemeMaxUnits(scheme as number[], max as number)
      )
    ),
    roundRestSec: [
      0, 1, 4, 5, 6, 30, 37.5, 45, 56.25, 60, 75, 90.0000000001, 112.5, 200,
    ].map((sec) =>
      vec(`roundRestSec(${sec})`, { sec }, () => roundRestSec(sec))
    ),
    scaleSec: [
      [null, 1.5],
      [30, 1.5],
      [45, 1.25],
      [60, 1],
      [90, 1.5],
      [120, 0.5],
      [0, 1.25],
    ].map(([sec, factor]) =>
      vec(`scaleSec(${sec}, ${factor})`, { sec, factor }, () =>
        scaleSec(sec as number | null, factor as number)
      )
    ),
    applyRestFactor: (
      [
        [
          {
            kind: "fiksna",
            sec: 90,
            maxSec: 120,
            perRepSec: null,
            extraSec: null,
            text: null,
          },
          1.5,
        ],
        [
          {
            kind: "do",
            sec: 60,
            maxSec: null,
            perRepSec: null,
            extraSec: null,
            text: null,
          },
          1.25,
        ],
        [
          {
            kind: "po_ponavljanju",
            sec: null,
            maxSec: null,
            perRepSec: 5,
            extraSec: 30,
            text: null,
          },
          1.5,
        ],
        [
          {
            kind: "minimalna",
            sec: null,
            maxSec: null,
            perRepSec: null,
            extraSec: null,
            text: null,
          },
          1.5,
        ],
        [
          {
            kind: "fiksna",
            sec: 45,
            maxSec: null,
            perRepSec: null,
            extraSec: null,
            text: null,
          },
          1,
        ],
        [
          {
            kind: "fiksna",
            sec: 45,
            maxSec: null,
            perRepSec: null,
            extraSec: null,
            text: null,
          },
          0,
        ],
      ] as const
    ).map(([rest, factor]) =>
      vec(`applyRestFactor(${rest.kind}, ${factor})`, { rest, factor }, () =>
        applyRestFactor({ ...rest }, factor)
      )
    ),
  }

  // Pauze (Sistem 5): defaultRest / resolveRest / formatRest iz rest.ts.
  const rest = restVectors()

  const sections = {
    reps: u.repsV,
    descendingCount: u.count,
    descendingFromBottom: u.desc,
    pyramidScheme: u.scheme,
    pyramidPeakByVolume: u.volume,
    peakBySumPct: u.sum,
    ladderPeakByPercent: u.ladder,
    scaleSets: scaleSetsV,
    scalePeak: scalePeakV,
    ...misc,
    ...rest,
    proposePhase: proposePhaseVectors().slice(0, 8),
    calendar: calendarVectors(),
  }
  const cases = Object.values(sections).reduce((a, v) => a + v.length, 0)
  emit(
    "parity/units.json",
    {
      description:
        "Vektori jedinica: svaki odeljak je niz { name, input, output | error }. error = { type, code?, message }; port poredi tip i code, ne tekst poruke.",
      sections,
    },
    cases
  )
}

function restVectors(): Record<string, Vec<unknown>[]> {
  const exLists: ExerciseCode[][] = [
    ["zgib"],
    ["apsolutni_zgib"],
    ["sklek"],
    ["propadanje"],
    ["bugarski_cucanj"],
    ["glute_bridge"],
    ["zgib", "sklek"],
    ["crunch"],
    ["burpi"],
    ["australijski_zgib", "incline_sklek", "propadanje"],
  ]
  const defaultV: Vec<unknown>[] = []
  for (const blockKind of BLOCK_KINDS) {
    for (const exercises of exLists) {
      for (const pct of [0.3, 0.45, 0.7, 0.9]) {
        for (const max of [false, true]) {
          const q: RestQuery = { blockKind, exercises, pct, max, sets: 5 }
          defaultV.push(
            vec(
              `defaultRest ${blockKind} ${exercises.join("+")} ${pct}${max ? " max" : ""}`,
              q,
              () => defaultRest(q)
            )
          )
        }
      }
    }
  }
  // Šablonski i brojevni uslovi (zimski/beast/sets).
  for (const template of ["zimski", "beast", "letnji"] as const) {
    for (const blockKind of [
      "ravne",
      "top_backoff",
      "superset",
      "kompleks",
    ] as const) {
      for (const exercises of exLists.slice(0, 7)) {
        for (const pct of [0.3, 0.4, 0.5, 0.75, 0.8, 0.95]) {
          for (const sets of [3, 5, 8, 9, 10]) {
            const q: RestQuery = {
              blockKind,
              template,
              exercises,
              pct,
              sets,
              max: false,
            }
            defaultV.push(
              vec(
                `defaultRest ${template} ${blockKind} ${exercises.join("+")} ${pct} sets${sets}`,
                q,
                () => defaultRest(q)
              )
            )
          }
        }
      }
    }
  }
  const resolveV: Vec<unknown>[] = []
  const specs: RestSpec[] = [
    { kind: "fiksna", sec: 120 },
    { kind: "fiksna", sec: 120, maxSec: 150 },
    { kind: "do", sec: 60 },
    { kind: "do", sec: 90, maxSec: 120 },
    { kind: "minimalna" },
    { kind: "emom" },
    { kind: "po_ponavljanju", perRepSec: 5 },
    { kind: "po_ponavljanju", perRepSec: 5, extraSec: 30 },
    { kind: "active_rest" },
    { kind: "active_rest", sec: 120, text: "vis" },
    { kind: "nema" },
    { kind: "auto" },
  ]
  for (const spec of specs) {
    const q: RestQuery = {
      blockKind: "ravne",
      template: "beast",
      exercises: ["zgib"],
      pct: 0.7,
      sets: 5,
    }
    resolveV.push(
      vec(`resolveRest ${JSON.stringify(spec)}`, { spec, query: q }, () =>
        resolveRest(spec, q)
      )
    )
  }
  const formatV: Vec<unknown>[] = []
  const values: [RestValue, number | null][] = [
    [
      {
        kind: "fiksna",
        sec: 300,
        maxSec: null,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "fiksna",
        sec: 120,
        maxSec: 150,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "fiksna",
        sec: 120,
        maxSec: 120,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "do",
        sec: 60,
        maxSec: null,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "do",
        sec: 60,
        maxSec: 90,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "minimalna",
        sec: null,
        maxSec: null,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "emom",
        sec: null,
        maxSec: null,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      30,
    ],
    [
      {
        kind: "emom",
        sec: null,
        maxSec: null,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "po_ponavljanju",
        sec: null,
        maxSec: null,
        perRepSec: 5,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "active_rest",
        sec: 120,
        maxSec: null,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "active_rest",
        sec: null,
        maxSec: null,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
    [
      {
        kind: "nema",
        sec: null,
        maxSec: null,
        perRepSec: null,
        extraSec: null,
        text: null,
      },
      null,
    ],
  ]
  for (const [rest, emom] of values) {
    formatV.push(
      vec(
        `formatRest ${rest.kind} ${rest.sec}/${rest.maxSec} emom=${emom}`,
        { rest, emomIntervalSec: emom },
        () => formatRest(rest, emom)
      )
    )
  }
  return { defaultRest: defaultV, resolveRest: resolveV, formatRest: formatV }
}

function calendarVectors(): Vec<unknown>[] {
  const out: Vec<unknown>[] = []
  const dates = [
    "1970-01-01",
    "1970-01-05",
    "2000-02-29",
    "2026-11-16",
    "2026-12-31",
    "2027-02-28",
    "2028-02-29",
    "2100-03-01",
    "1969-12-31",
    "2026-02-30",
    "2026-13-01",
    "2026-1-1",
    "abc",
  ]
  for (const d of dates) {
    out.push(
      vec(`toDayNumber(${d})`, { fn: "toDayNumber", iso: d }, () =>
        toDayNumber(d)
      )
    )
    out.push(
      vec(`weekdayIndex(${d})`, { fn: "weekdayIndex", iso: d }, () =>
        weekdayIndex(d)
      )
    )
    out.push(
      vec(`weekdayOf(${d})`, { fn: "weekdayOf", iso: d }, () => weekdayOf(d))
    )
  }
  for (const n of [-1, 0, 1, 365, 20_000, 20_408, 29_000]) {
    out.push(
      vec(`fromDayNumber(${n})`, { fn: "fromDayNumber", n }, () =>
        fromDayNumber(n)
      )
    )
  }
  for (const [d, k] of [
    ["2026-11-16", 7],
    ["2026-12-28", 7],
    ["2027-02-22", 8],
    ["2028-02-28", 1],
    ["2026-03-01", -1],
    ["2026-11-16", 0],
    ["2026-11-16", 365],
  ] as const) {
    out.push(
      vec(`addDays(${d}, ${k})`, { fn: "addDays", iso: d, days: k }, () =>
        addDays(d, k)
      )
    )
  }
  for (const [a, b] of [
    ["2026-11-16", "2026-12-07"],
    ["2026-12-07", "2026-11-16"],
    ["2026-11-16", "2026-11-16"],
    ["2024-02-28", "2024-03-01"],
  ] as const) {
    out.push(
      vec(`diffDays(${a}, ${b})`, { fn: "diffDays", a, b }, () =>
        diffDays(a, b)
      )
    )
  }
  // Kalendar ciklusa: normalno i lakat (lakat deload posle svake 3 trening nedelje).
  for (const tpl of TEMPLATES) {
    for (const elbowMode of [false, true]) {
      for (const startDate of [START_DATE, "2026-11-19"]) {
        const inp = {
          goal: TEMPLATE_GOAL[tpl],
          template: tpl,
          startDate,
          elbowMode,
        }
        out.push(
          vec(
            `cycleCalendar ${tpl} elbow=${elbowMode} ${startDate}`,
            { fn: "cycleCalendar", ...inp },
            () => cycleCalendar(inp)
          )
        )
      }
    }
  }
  out.push(
    vec(
      "cycleCalendar neispravan datum",
      {
        fn: "cycleCalendar",
        goal: "izgled",
        startDate: "2026-02-31",
        elbowMode: false,
      },
      () =>
        cycleCalendar({
          goal: "izgled",
          startDate: "2026-02-31",
          elbowMode: false,
        })
    )
  )
  return out
}

// ---------------------------------------------------------------------------
// parity/canonical.json
// ---------------------------------------------------------------------------

function exportCanonical(): void {
  // `inputJson` je sirovi JSON tekst (da `-0`, `1e21` i escape-ovi stignu u Kotlin tačno kao ovde).
  const raw: [string, string][] = [
    ["prazan objekat", "{}"],
    ["prazan niz", "[]"],
    ["null", "null"],
    ["true", "true"],
    ["false", "false"],
    ["ceo broj", "42"],
    ["negativan ceo", "-7"],
    ["0.1", "0.1"],
    ["0.1+0.2 (float)", "0.30000000000000004"],
    ["1e21", "1e21"],
    ["1e-7", "1e-7"],
    ["1.5e300", "1.5e300"],
    ["123456789012345680000", "123456789012345680000"],
    ["-0", "-0"],
    ["-0 u nizu", "[-0, 0, 0.0]"],
    [
      "ugnezdeni objekti sortirani",
      '{"b":{"z":1,"a":[3,2,{"y":true,"x":null}]},"a":"x","c":[]}',
    ],
    ["kljucevi razlicite duzine", '{"aa":1,"a":2,"":3,"b":4}'],
    [
      "unicode ključevi (č ć š ž đ)",
      '{"đ":1,"ž":2,"š":3,"ć":4,"č":5,"d":6,"z":7}',
    ],
    ["tekst č ć š ž đ", '"čćšžđ ČĆŠŽĐ"'],
    ["emoji u tekstu", '"vežba 💪 sklek 🏋️"'],
    [
      "emoji kao ključ (surogati) pre U+FF5E",
      '{"\\uff5e":1,"😀":2,"\\ud83e":3}',
    ],
    [
      "UTF-16 redosled: surrogat pre U+E000",
      '{"\\ue000":1,"\\ud83d\\ude00":2}',
    ],
    [
      "escape: navodnik, backslash, kontrolni",
      '"a\\"b\\\\c\\n\\t\\u0001\\u001f/"',
    ],
    ["escape: U+2028, U+2029, DEL", '"\\u2028\\u2029\\u007f"'],
    ["samotni surogat (dobro formiran JSON.stringify)", '"\\ud800"'],
    ["niz sa objektima", '[{"b":2,"a":1},{"a":[]},null,"x",1.5]'],
    [
      "dublji niz brojeva",
      "[0,1,-1,1e2,2.5e-3,1E+2,100000000000000000000,1e-6,0.000001]",
    ],
    ["datum i zagrade u tekstu", '{"d":"2026-11-16","t":"{[]}"}'],
    ["kljuc sa razmakom", '{"b c":1,"b":2,"b-c":3,"b_c":4}'],
    ["ključevi brojevi kao tekst", '{"10":1,"9":2,"1":3,"a":4,"A":5}'],
  ]
  const canonical: Record<string, unknown>[] = raw.map(([name, inputJson]) => {
    const value = JSON.parse(inputJson) as unknown
    const c = canonicalJson(value)
    return { name, inputJson, canonical: c, sha256: sha256Hex(c) }
  })
  const textVectors: Record<string, unknown>[] = [
    "",
    "abc",
    "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq",
    "a".repeat(55),
    "a".repeat(56),
    "a".repeat(63),
    "a".repeat(64),
    "a".repeat(65),
    "a".repeat(1000),
    "čćšžđ",
    "😀",
    'inputsHash vektor: {"a":1}',
  ].map((text) => ({
    name: `sha256 (${text.length} znakova)`,
    text,
    sha256: sha256Hex(text),
  }))
  // Greške: vrednosti koje kanonski JSON odbija (ne mogu u JSON, pa se opisuju).
  const rejected = [
    {
      name: "NaN",
      description: "NaN",
      error: capture(() => canonicalJson(Number.NaN)),
    },
    {
      name: "Infinity",
      description: "Infinity",
      error: capture(() => canonicalJson(Number.POSITIVE_INFINITY)),
    },
    {
      name: "undefined (vrednost)",
      description: "undefined",
      error: capture(() => canonicalJson(undefined)),
    },
    {
      name: "Date",
      description: "new Date(0)",
      error: capture(() => canonicalJson(new Date(0))),
    },
  ].map((r) => ({
    name: r.name,
    description: r.description,
    error: "error" in r.error ? r.error.error : null,
  }))
  // Ponašanje `undefined` polja: izostavljaju se u objektu, u nizu postaju null (JS-specifično, Kotlin nema ekvivalent).
  const jsOnly = [
    {
      name: "undefined polje se izostavlja",
      description: "{a: 1, b: undefined}",
      canonical: canonicalJson({ a: 1, b: undefined }),
    },
    {
      name: "undefined u nizu postaje null",
      description: "[1, undefined]",
      canonical: canonicalJson([1, undefined]),
    },
  ]
  emit(
    "parity/canonical.json",
    {
      description:
        "canonicalJson (JCS + ECMAScript brojevi) i SHA-256 (hex, UTF-8). inputJson je sirovi JSON tekst; canonical je očekivani izlaz; sha256 je heš canonical teksta.",
      canonical,
      sha256Text: textVectors,
      rejected,
      jsOnly,
    },
    canonical.length + textVectors.length + rejected.length + jsOnly.length,
    true
  )
}

// ---------------------------------------------------------------------------
// golden/{letnji,beast,zimski}.json
// ---------------------------------------------------------------------------

type GBlock = {
  sets?: number
  rest: string
  items: unknown[]
  tail?: number[]
  hold?: string
}

function exportGolden(): void {
  const { assertEqual } = checks
  const placeholder = (b: GeneratedBlock) => b.meta.placeholder === true

  // --- Letnji: LETNJI_GOLDEN[week][i] ↔ šablonski dan i + 1; poređenje kao u golden-letnji.test.ts.
  const letnjiRest = (b: GeneratedBlock): string =>
    formatRest(
      {
        kind: b.restKind,
        sec: b.restSec,
        maxSec:
          typeof b.meta.restMaxSec === "number" ? b.meta.restMaxSec : null,
        perRepSec: b.restPerRepSec,
        extraSec: null,
        text: null,
      },
      b.emomIntervalSec
    )
  const letnjiValue = (i: GeneratedItem): unknown => {
    if (i.durationSec !== null) return { sec: i.durationSec }
    if (i.repsScheme !== null) return i.repsScheme
    if (i.note === "MAX") return "MAX"
    return i.reps
  }
  const lMaxes = maxTable(LETNJI_MAXES)
  const lWeeks = getTemplate("letnji")
  const lDays: unknown[] = []
  const lDiffs = new Set<string>()
  let lNumbers = 0
  for (const w of lWeeks) {
    w.days.forEach((d, di) => {
      const golden = LETNJI_GOLDEN[w.index][di]
      const gen = expandBlocks(d.blocks, lMaxes, { template: "letnji" })
      const real = gen.filter((b) => !placeholder(b))
      const ph = gen.filter(placeholder)
      assertEqual(
        real.length,
        golden.blocks.length,
        `Letnji ned. ${w.index} dan ${d.day}: broj blokova`
      )
      const expected = real.map((b, bi) => {
        const g = golden.blocks[bi]
        const out: GBlock = {
          rest: letnjiRest(b),
          items: b.items.map(letnjiValue),
        }
        if (g.sets !== undefined) out.sets = b.sets ?? undefined
        // Poređenje broj-po-broj sa podacima (izuzeci se računaju iz razlika).
        assertEqual(
          out.rest,
          g.rest,
          `Letnji ned. ${w.index} dan ${d.day} blok ${bi}: pauza`
        )
        out.items.forEach((v, ii) => {
          const want = g.items[ii]
          if (Array.isArray(want)) {
            const arr = v as number[]
            want.forEach((x, s) => {
              lNumbers++
              if (arr[s] !== x)
                lDiffs.add(`${w.index}/${d.day}/${bi}/${ii}/${s}`)
            })
          } else if (typeof want === "number") {
            lNumbers++
            if (v !== want) lDiffs.add(`${w.index}/${d.day}/${bi}/${ii}/-`)
          } else
            assertEqual(
              JSON.stringify(v),
              JSON.stringify(want),
              `Letnji ned. ${w.index} dan ${d.day} blok ${bi}: stavka ${ii}`
            )
        })
        return out
      })
      lDays.push({
        week: w.index,
        day: d.day,
        planDay: golden.planDay,
        ...(golden.abs ? { abs: golden.abs } : {}),
        ...(golden.hiit ? { hiit: golden.hiit } : {}),
        placeholders: ph.map((b) => ({
          kind: b.kind,
          level: b.meta.level ?? null,
        })),
        data: golden.blocks,
        expected,
      })
    })
  }
  const lExc = new Set(
    LETNJI_EXCEPTIONS.map(
      (e) => `${e.week}/${e.day}/${e.block}/${e.item}/${e.set ?? "-"}`
    )
  )
  assertEqual(
    [...lDiffs].sort().join("|"),
    [...lExc].sort().join("|"),
    "Letnji: razlike podataka i engine-a = lista izuzetaka"
  )
  assertEqual(lDays.length, 36, "Letnji: 36 dana")
  emit(
    "golden/letnji.json",
    {
      template: "letnji",
      source:
        "Sistem 7.1; brojevi iz originalnog plana D8–D48 (web/tests/engine/fixtures/letnji.ts)",
      maxes: LETNJI_MAXES,
      comparison:
        "data = broj iz plana, expected = engine (⌈p × MAX⌉). Razlika data ≠ expected je dozvoljena samo za stavke iz exceptions (±1, Sistem 11, D19/D23/D24); sets se poredi samo kad je u data. rest je u formatRest notaciji ('300s', '120–150s', 'Do 60s', 'min', 'EMOM 30s'); stavka: broj | niz | {sec} | 'MAX'.",
      numbersCompared: lNumbers,
      days: lDays,
      exceptions: LETNJI_EXCEPTIONS,
    },
    lDays.length,
    false
  )

  // --- Beast i Zimski: oblik GoldenDay iz golden.ts (poređenje preko normalizeBlock + applyExceptions).
  const nested = (
    id: "beast" | "zimski",
    maxesIn: Record<string, number>,
    weeks: readonly TemplateWeek[],
    goldenDays: readonly GoldenDay[],
    exceptions: readonly GoldenException[],
    source: string,
    expectedDays: number
  ) => {
    const maxes = maxTable(maxesIn)
    const days = goldenDays.map((g) => {
      const td = weeks
        .find((w) => w.index === g.week)
        ?.days.find((x) => x.day === g.day)
      if (!td) throw new Error(`${id}: nema nedelje ${g.week} dana ${g.day}`)
      const gen = expandBlocks(td.blocks, maxes, { template: id }).filter(
        (b) => !placeholder(b)
      )
      const want = applyExceptions(g, exceptions)
      assertEqual(
        gen.length,
        want.blocks.length,
        `${id} D${g.abs}: broj blokova`
      )
      const expected = gen.map((b, i) =>
        normalizeBlock(b, want.blocks[i].sets !== undefined)
      )
      assertEqual(
        canonicalJson(expected),
        canonicalJson(want.blocks),
        `${id} D${g.abs}: engine = podaci + izuzeci`
      )
      return { abs: g.abs, week: g.week, day: g.day, data: g.blocks, expected }
    })
    assertEqual(days.length, expectedDays, `${id}: broj dana`)
    emit(
      `golden/${id}.json`,
      {
        template: id,
        source,
        maxes: maxesIn,
        comparison:
          "data = broj iz plana, expected = engine posle izuzetaka (data sa primenjenim exceptions). Stavka: broj | niz | 'MAX' | 'otkaz' | {sec}; rest: '300', '60-90', 'do 150', 'min', 'emom 60', 'active', 'talas 60/90/…'; hold: 'TH 5'. exceptions: abs = dan iz plana, block/item/set indeksi, data → generated (±1 ili pauza).",
        days,
        exceptions,
      },
      days.length,
      false
    )
    return days
  }
  nested(
    "beast",
    BEAST_MAXES,
    BEAST_WEEKS,
    BEAST_GOLDEN,
    BEAST_EXCEPTIONS,
    "Sistem 7.2; D8–D55 (web/tests/engine/fixtures/beast-golden.ts)",
    40
  )
  const z = nested(
    "zimski",
    ZIMSKI_MAXES,
    ZIMSKI_WEEKS,
    ZIMSKI_GOLDEN,
    ZIMSKI_EXCEPTIONS,
    "Sistem 7.3; D8–D48 (Adaptation, Endurance, MAXXING; web/tests/engine/fixtures/zimski-golden.ts)",
    36
  )
  assertEqual(
    z.filter((d) => d.week >= 6).length,
    12,
    "Zimski: 12 MAXXING dana"
  )
}

const checks = {
  assertEqual(actual: unknown, expected: unknown, what: string): void {
    if (actual !== expected)
      throw new Error(
        `Provera nije prošla (${what}): ${String(actual)} ≠ ${String(expected)}`
      )
  },
}

// ---------------------------------------------------------------------------
// parity/catalog.json i parity/templates/*.json
// ---------------------------------------------------------------------------

function exportCatalog(): void {
  const enums = {
    TEST_CODES,
    GOALS,
    TEMPLATE_IDS,
    MAX_SOURCES,
    ELBOW_PHASES,
    DIPS_PHASES,
    BLOCK_KINDS,
    REST_KINDS,
    WEEK_KINDS,
    DAY_TYPES,
    DAY_ROLES,
    PATTERNS,
    SCHEDULE_DAYS,
    SCHEDULE_SLOTS,
    TEST_PROTOCOLS,
    EXERCISE_CODES,
    EXERCISE_FAMILIES,
    GRIPS,
  }
  const order = Object.keys(EXERCISES) as ExerciseCode[]
  const byFamily = Object.fromEntries(
    EXERCISE_FAMILIES.map((f) => [f, exercisesByFamily(f)])
  )
  const byPattern = Object.fromEntries(
    PATTERNS.map((p) => [p, exercisesByPattern(p)])
  )
  const dipsFamily = EXERCISE_CODES.filter((c) => isDipsFamily(c))
  emit(
    "parity/catalog.json",
    {
      description:
        "Katalog vežbi (exercises.ts) i enum kodovi (types.ts). exerciseOrder = redosled ključeva u katalogu (iteracija `Object.keys`); byFamily/byPattern su u tom redosledu.",
      enums,
      exerciseOrder: order,
      exercises: order.map((c) => EXERCISES[c]),
      byFamily,
      byPattern,
      dipsFamily,
      isExerciseCode: [
        ...EXERCISE_CODES,
        "nepoznato",
        "",
        "toString",
        "__proto__",
      ].map((c) => ({ code: c, result: isExerciseCode(c) })),
    },
    order.length,
    true
  )
}

const TEMPLATE_VERSION: Record<TemplateId, string> = {
  letnji: "letnji_v1",
  beast: "beast_v1",
  zimski: "zimski_maxxing_v2",
}

function exportTemplates(): void {
  let cases = 0
  for (const tpl of TEMPLATES) {
    const weeks = getTemplate(tpl)
    const bez = withoutAZ(weeks)
    cases += weeks.length
    emit(
      `parity/templates/${tpl}.json`,
      {
        id: tpl,
        version: TEMPLATE_VERSION[tpl],
        goal: TEMPLATE_GOAL[tpl],
        trainingWeeks: TRAINING_WEEKS[tpl],
        weeks,
        weeksWithoutAZ: bez,
      },
      weeks.length * 2
    )
  }
  const deload: Record<string, unknown> = {}
  let dn = 0
  for (const tpl of TEMPLATES) {
    const d = getDeload(tpl)
    dn += d.length
    deload[tpl] = { weeks: d, weeksWithoutAZ: withoutAZ(d) }
  }
  emit(
    "parity/templates/deload.json",
    {
      description: "getDeload(template) i varijanta bez apsolutnog zgiba",
      byTemplate: deload,
    },
    dn * 2
  )

  emit(
    "parity/templates/registry.json",
    {
      TEMPLATE_BY_GOAL,
      TRAINING_WEEKS,
      TEMPLATE_VERSION,
      DEFAULT_FIXED_ITEMS,
      ELBOW_DELOAD_EVERY,
      getTemplate: [
        ...TEMPLATES.map((t) =>
          vec(`getTemplate(${t})`, { template: t }, () =>
            getTemplate(t).map((w) => ({
              index: w.index,
              phase: w.phase,
              days: w.days.length,
            }))
          )
        ),
        vec("getTemplate nepoznat", { template: "nepoznat" }, () =>
          getTemplate("nepoznat" as TemplateId)
        ),
        vec("getDeload nepoznat", { template: "nepoznat" }, () =>
          getDeload("nepoznat" as TemplateId)
        ),
      ],
    },
    TEMPLATES.length + 2,
    true
  )

  // Test nedelja / retest.
  const tw: Vec<unknown>[] = []
  for (const kind of ["test", "retest"] as const) {
    for (const goal of ["max", "izdrzljivost", "izgled"] as Goal[]) {
      const opts: TestWeekOptions =
        kind === "test"
          ? { kind, goal, elbowMode: false }
          : { kind, nextGoal: goal, elbowMode: false }
      tw.push(
        vec(`getTestWeek ${kind} ${goal} normal`, opts, () => getTestWeek(opts))
      )
      for (const [sname, schedule] of Object.entries(SCHEDULES)) {
        const o: TestWeekOptions =
          kind === "test"
            ? { kind, goal, elbowMode: true, schedule }
            : { kind, nextGoal: goal, elbowMode: true, schedule }
        tw.push(
          vec(`getTestWeek ${kind} ${goal} elbow ${sname}`, o, () =>
            getTestWeek(o)
          )
        )
      }
    }
  }
  tw.push(
    vec(
      "getTestWeek elbow bez rasporeda",
      { kind: "test", goal: "max", elbowMode: true },
      () => getTestWeek({ kind: "test", goal: "max", elbowMode: true })
    )
  )
  tw.push(
    vec("getTestWeek test bez cilja", { kind: "test", elbowMode: false }, () =>
      getTestWeek({ kind: "test", elbowMode: false })
    )
  )
  const consecutivePull: Schedule = {
    pon: "upper",
    uto: "noge",
    sre: "upper",
    cet: "upper",
    pet: "noge",
    sub: "odmor",
    ned: "odmor",
  }
  tw.push(
    vec(
      "getTestWeek elbow, vuča zaredom",
      { kind: "test", goal: "max", elbowMode: true, schedule: consecutivePull },
      () =>
        getTestWeek({
          kind: "test",
          goal: "max",
          elbowMode: true,
          schedule: consecutivePull,
        })
    )
  )
  const instr: Vec<unknown>[] = []
  for (const code of TEST_CODES) {
    instr.push(
      vec(`testInstructions(${code})`, { code }, () => testInstructions(code))
    )
    instr.push(
      vec(`testInstructions(${code}, rir 2)`, { code, rir: 2 }, () =>
        testInstructions(code, { rir: 2 })
      )
    )
  }
  emit(
    "parity/templates/test-week.json",
    {
      TEST_DEFS,
      ELBOW_EXCLUDED_TESTS,
      getTestWeek: tw,
      testInstructions: instr,
    },
    tw.length + instr.length
  )
  void cases
}

// ---------------------------------------------------------------------------
// parity/bases.json
// ---------------------------------------------------------------------------

function exportBases(): void {
  const t = (
    code: TestCode,
    value: number | null,
    extra: Partial<TestInput> = {}
  ): TestInput => ({ code, value, ...extra })
  const base = [t("Z", 16), t("A", 38), t("P", 40), t("S", 58), t("B", 30)]
  const resolveCases: [string, TestInput[], ResolveOptions][] = [
    [
      "osnovni zimski",
      [...base, t("AZ", 3), t("Zs", 21), t("N", 15), t("Ps", 47)],
      { template: "zimski" },
    ],
    ["izvedeni N, Zs, Ps iz Z i P", base, { template: "letnji" }],
    [
      "izvedeni se ne prepisuju testiranim",
      [...base, t("N", 30), t("Zs", 20), t("Ps", 40)],
      { template: "letnji" },
    ],
    ["Ns se ne izvodi", [...base, t("Ns", 12)], { template: "letnji" }],
    ["AZ 5 (granica)", [...base, t("AZ", 5)], { template: "letnji" }],
    ["AZ 4 → bezAZ", [...base, t("AZ", 4)], { template: "letnji" }],
    ["AZ 0", [...base, t("AZ", 0)], { template: "zimski" }],
    ["bez AZ", base, { template: "letnji" }],
    ["AZ null", [...base, t("AZ", null)], { template: "letnji" }],
    ["beast bez BUR → burFallback", base, { template: "beast" }],
    ["beast sa BUR", [...base, t("BUR", 25)], { template: "beast" }],
    ["letnji bez BUR nije burFallback", base, { template: "letnji" }],
    [
      "nedostaju obavezne baze",
      [t("Z", 16), t("S", 58)],
      { template: "letnji" },
    ],
    [
      "sve vrednosti null",
      [t("Z", null), t("A", null), t("P", null), t("S", null), t("B", null)],
      { template: "zimski" },
    ],
    ["prazan ulaz", [], { template: "zimski" }],
    [
      "guma se nasleđuje na izvedene",
      [
        t("Z", 4, { band: "crvena" }),
        t("A", 38),
        t("P", 4, { band: "plava" }),
        t("S", 58),
        t("B", 30),
      ],
      { template: "letnji" },
    ],
    [
      "guma prazan string = bez gume",
      [t("Z", 4, { band: "" }), t("A", 38), t("P", 40), t("S", 58), t("B", 30)],
      { template: "letnji" },
    ],
    [
      "ispod minimuma bez gume → bandRetest",
      [t("Z", 4), t("A", 9), t("P", 4), t("S", 14), t("B", 30)],
      { template: "letnji" },
    ],
    [
      "ispod minimuma sa gumom → nema bandRetest",
      [
        t("Z", 4, { band: "x" }),
        t("A", 9, { band: "y" }),
        t("P", 4, { band: "z" }),
        t("S", 14, { band: "w" }),
        t("B", 30),
      ],
      { template: "letnji" },
    ],
    [
      "preneti (carried) maxevi",
      [
        t("Z", 16, { carried: true }),
        t("A", 38, { carried: true }),
        t("P", 40),
        t("S", 58),
        t("B", 30),
      ],
      { template: "zimski" },
    ],
    [
      "preneti nemaju RIR bonus u lakat režimu",
      [
        t("Z", 16, { carried: true }),
        t("A", 38),
        t("P", 40),
        t("S", 58),
        t("B", 30),
      ],
      { template: "zimski", elbowMode: true },
    ],
    [
      "lakat: RIR +2 za Z, N, A, P",
      [...base, t("N", 12)],
      { template: "letnji", elbowMode: true },
    ],
    [
      "lakat: AZ, Zs, Ns, Ps, beep se ignorišu",
      [
        ...base,
        t("AZ", 8),
        t("Zs", 20),
        t("Ns", 10),
        t("Ps", 50),
        t("BEEP_Z", 12),
        t("BEEP_P", 14),
        t("BEEP_S", 30),
      ],
      { template: "zimski", elbowMode: true },
    ],
    [
      "lakat: bez P → noDipsMax",
      [t("Z", 16), t("A", 38), t("S", 58), t("B", 30)],
      { template: "letnji", elbowMode: true },
    ],
    [
      "lakat: previous fallback ⌈0.8 × stari⌉",
      [t("S", 58), t("B", 30), t("P", 40)],
      {
        template: "letnji",
        elbowMode: true,
        previous: { Z: 21, N: 17, A: 45 },
      },
    ],
    [
      "lakat: previous se ne koristi kad je testirano",
      [...base],
      { template: "letnji", elbowMode: true, previous: { Z: 100, A: 100 } },
    ],
    [
      "lakat: previous ne važi van lakat režima",
      [t("S", 58), t("B", 30), t("P", 40)],
      { template: "letnji", previous: { Z: 21, A: 45 } },
    ],
    [
      "lakat: previous za P se ignoriše",
      [t("S", 58), t("B", 30)],
      {
        template: "letnji",
        elbowMode: true,
        previous: { P: 40, Z: 20, A: 30 } as Partial<Record<TestCode, number>>,
      },
    ],
    [
      "lakat: bandRetest računa vrednost + 2",
      [t("Z", 2), t("A", 7), t("P", 3), t("S", 14), t("B", 30)],
      { template: "letnji", elbowMode: true },
    ],
    [
      "ceil u izvedenim: N = ⌈0.8 × Z⌉",
      [t("Z", 7), t("A", 38), t("P", 7), t("S", 58), t("B", 30)],
      { template: "letnji" },
    ],
    [
      "vrednost 500 (granica)",
      [t("Z", 500), t("A", 500), t("P", 500), t("S", 500), t("B", 500)],
      { template: "letnji" },
    ],
    [
      "dupli test",
      [t("Z", 16), t("Z", 17), t("A", 38), t("P", 40), t("S", 58), t("B", 30)],
      { template: "letnji" },
    ],
    [
      "negativna vrednost",
      [t("Z", -1), t("A", 38), t("P", 40), t("S", 58), t("B", 30)],
      { template: "letnji" },
    ],
    [
      "vrednost 501",
      [t("Z", 501), t("A", 38), t("P", 40), t("S", 58), t("B", 30)],
      { template: "letnji" },
    ],
    [
      "razlomljena vrednost",
      [t("Z", 16.5), t("A", 38), t("P", 40), t("S", 58), t("B", 30)],
      { template: "letnji" },
    ],
    [
      "P_GUMA i BEEP testovi",
      [
        ...base,
        t("P_GUMA", 12),
        t("BEEP_Z", 14),
        t("BEEP_P", 20),
        t("BEEP_S", 35),
      ],
      { template: "zimski" },
    ],
    [
      "BUR u elbow režimu (testira se)",
      [...base, t("BUR", 20)],
      { template: "beast", elbowMode: true },
    ],
  ]
  const resolve = resolveCases.map(([name, tests, opts]) =>
    vec(`resolveMaxes: ${name}`, { tests, options: opts }, () =>
      resolveMaxes(tests, opts)
    )
  )

  const tested: Vec<unknown>[] = []
  for (const elbowMode of [false, true]) {
    for (const includeBurpi of [false, true]) {
      tested.push(
        vec(
          `testedCodes elbow=${elbowMode} burpi=${includeBurpi}`,
          { elbowMode, includeBurpi },
          () => testedCodes({ elbowMode, includeBurpi })
        )
      )
    }
  }
  tested.push(vec("testedCodes prazne opcije", {}, () => testedCodes({})))

  const bandCases: [string, TestInput[], { elbowMode?: boolean }][] = [
    [
      "ispod minimuma",
      [t("Z", 4), t("S", 10), t("A", 9), t("P", 4), t("N", 4), t("Zs", 3)],
      {},
    ],
    ["na minimumu", [t("Z", 5), t("S", 15), t("A", 10), t("P", 5)], {}],
    ["sa gumom", [t("Z", 1, { band: "x" }), t("S", 1, { band: "y" })], {}],
    [
      "lakat: +2 za RIR baze",
      [t("Z", 3), t("A", 8), t("P", 3), t("S", 10), t("N", 2)],
      { elbowMode: true },
    ],
    [
      "lakat: carried bez bonusa",
      [t("Z", 3, { carried: true }), t("A", 8, { carried: true })],
      { elbowMode: true },
    ],
    [
      "lakat: AZ/Zs/Ps se preskaču",
      [t("Zs", 1), t("AZ", 0), t("Ps", 1)],
      { elbowMode: true },
    ],
    ["null vrednost", [t("Z", null)], {}],
    ["baza bez minimuma", [t("B", 1), t("BUR", 0), t("AZ", 0)], {}],
  ]
  const band = bandCases.map(([name, tests, opts]) =>
    vec(`bandRetestRequired: ${name}`, { tests, options: opts }, () =>
      bandRetestRequired(tests, opts)
    )
  )

  const derive: Vec<unknown>[] = []
  for (const [value, from, factor] of [
    [16, "Z", 0.8],
    [16, "Z", 1.1],
    [40, "P", 1.2],
    [7, "Z", 0.8],
    [0, "Z", 1.1],
    [5, "P", 1.2],
    [43, "Z", 0.8],
  ] as const) {
    for (const band of [null, "crvena"]) {
      const fromMax = {
        code: from as TestCode,
        value,
        source: "testirano" as const,
        raw: value,
        band,
      }
      const code = from === "Z" ? (factor === 0.8 ? "N" : "Zs") : "Ps"
      derive.push(
        vec(
          `deriveMax(${code} iz ${from} ${value} × ${factor}${band ? " guma" : ""})`,
          { code, from: fromMax, factor },
          () => deriveMax(code, fromMax, factor)
        )
      )
    }
  }

  const sections = {
    resolveMaxes: resolve,
    testedCodes: tested,
    bandRetestRequired: band,
    deriveMax: derive,
  }
  emit(
    "parity/bases.json",
    {
      constants: {
        DERIVATIONS,
        BUR_FALLBACK_REPS,
        AZ_MIN,
        MINIMUMS,
        RIR_BONUS,
        RIR_CODES,
        ELBOW_NOT_TESTED,
        ELBOW_FALLBACK_FACTOR,
      },
      sections,
    },
    Object.values(sections).reduce((a, v) => a + v.length, 0),
    true
  )
}

// ---------------------------------------------------------------------------
// parity/abs-hiit.json
// ---------------------------------------------------------------------------

function collectPlaceholders(): {
  key: string
  template: string
  spec: BlockSpec
}[] {
  const out = new Map<
    string,
    { key: string; template: string; spec: BlockSpec }
  >()
  const scan = (template: string, weeks: readonly TemplateWeek[]) => {
    for (const w of weeks) {
      for (const d of w.days) {
        for (const b of d.blocks) {
          if (!isPlaceholder(b)) continue
          const key = `${template}|${canonicalJson(b)}`
          if (!out.has(key)) out.set(key, { key, template, spec: b })
        }
      }
    }
  }
  for (const tpl of TEMPLATES) {
    scan(tpl, getTemplate(tpl))
    scan(`deload-${tpl}`, getDeload(tpl))
  }
  return [...out.values()]
}

function exportAbsHiit(): void {
  const maxes = maxTable({ ...MAXES_BY_GOAL.max, AZ: 12, BUR: 14 })
  const level: Vec<unknown>[] = []
  for (const kind of ["abs", "hiit"] as const) {
    for (const cycleOrdinal of [1, 2, 3, 10]) {
      for (const weekOrdinal of [
        0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 20,
      ]) {
        level.push(
          vec(
            `absHiitLevel(${kind}, w${weekOrdinal}, c${cycleOrdinal})`,
            { kind, weekOrdinal, cycleOrdinal },
            () => absHiitLevel(kind, { weekOrdinal, cycleOrdinal })
          )
        )
      }
    }
  }
  for (const [kind, weekOrdinal, cycleOrdinal] of [
    ["abs", -1, 1],
    ["abs", 0, 0],
    ["hiit", 1.5, 1],
    ["hiit", 0, -3],
  ] as const) {
    level.push(
      vec(
        `absHiitLevel greška (${kind}, w${weekOrdinal}, c${cycleOrdinal})`,
        { kind, weekOrdinal, cycleOrdinal },
        () => absHiitLevel(kind, { weekOrdinal, cycleOrdinal })
      )
    )
  }
  const phases: (ElbowPhase | null)[] = [null, "L0", "L1", "L2", "L3", "L4"]
  const allowed: Vec<unknown>[] = []
  for (const phase of phases) {
    allowed.push(
      vec(`hangAllowed(${phase})`, { fn: "hangAllowed", phase }, () =>
        hangAllowed(phase)
      )
    )
    allowed.push(
      vec(`fullBurpiAllowed(${phase})`, { fn: "fullBurpiAllowed", phase }, () =>
        fullBurpiAllowed(phase)
      )
    )
  }

  // Placeholderi iz šablona i deloada × (nedelja, ciklus) × lakat faza.
  const phs = collectPlaceholders()
  const fill: Vec<unknown>[] = []
  const expand: Vec<unknown>[] = []
  const ctxs: {
    weekOrdinal: number
    cycleOrdinal: number
    elbowPhase: ElbowPhase | null
  }[] = []
  for (const weekOrdinal of [0, 2, 4, 6, 8, 10])
    ctxs.push({ weekOrdinal, cycleOrdinal: 1, elbowPhase: null })
  for (const weekOrdinal of [0, 3, 6])
    ctxs.push({ weekOrdinal, cycleOrdinal: 2, elbowPhase: null })
  for (const elbowPhase of ["L0", "L1", "L2", "L3", "L4"] as ElbowPhase[]) {
    for (const weekOrdinal of [0, 4, 8])
      ctxs.push({ weekOrdinal, cycleOrdinal: 1, elbowPhase })
  }
  for (const p of phs) {
    for (const c of ctxs) {
      const inp = { template: p.template, spec: p.spec, ctx: c }
      const nm = `${p.template} ${p.spec.kind} lvl${(p.spec as { level: number }).level} w${c.weekOrdinal} c${c.cycleOrdinal} ${c.elbowPhase ?? "bez lakta"}`
      fill.push(vec(`fillAbsHiit ${nm}`, inp, () => fillAbsHiit(p.spec, c)))
      expand.push(
        vec(`expandAbsHiit ${nm}`, { ...inp, maxes: "golden" }, () =>
          expandAbsHiit(p.spec, maxes, c, {
            template: p.template.startsWith("deload")
              ? undefined
              : (p.template as TemplateId),
            position: 0,
          })
        )
      )
    }
  }
  // Placeholder koji nije placeholder → vraća se nepromenjen.
  const notPh: BlockSpec = {
    kind: "ravne",
    sets: 3,
    item: { exercise: "zgib", pct: 0.5 },
    rest: { kind: "auto" },
  }
  fill.push(
    vec(
      "fillAbsHiit: ne-placeholder blok",
      { spec: notPh, ctx: { weekOrdinal: 0, cycleOrdinal: 1 } },
      () => fillAbsHiit(notPh, { weekOrdinal: 0, cycleOrdinal: 1 })
    )
  )
  // Eksplicitni placeholderi: svi nivoi, lagano / pola / combo / circuits.
  const extra: BlockSpec[] = [
    absPlaceholder(0, { intensity: "lagano" }),
    hiitPlaceholder(0, { intensity: "pola" }),
    hiitPlaceholder(0, {
      combo: true,
      circuits: 2,
      circuitRestSec: 120,
      circuitRestMaxSec: 180,
      template: "zimski",
    }),
    absPlaceholder(3, { template: "letnji" }),
    hiitPlaceholder(2, { template: "letnji" }),
  ]
  for (const spec of extra) {
    for (const c of ctxs.filter((x) => x.cycleOrdinal === 1)) {
      const nm = `extra ${spec.kind} ${JSON.stringify(spec.meta)} w${c.weekOrdinal} ${c.elbowPhase ?? "bez lakta"}`
      fill.push(
        vec(`fillAbsHiit ${nm}`, { spec, ctx: c }, () => fillAbsHiit(spec, c))
      )
      expand.push(
        vec(`expandAbsHiit ${nm}`, { spec, ctx: c, maxes: "golden" }, () =>
          expandAbsHiit(spec, maxes, c, { position: 1 })
        )
      )
    }
  }
  const sections = {
    absHiitLevel: level,
    phaseGates: allowed,
    fillAbsHiit: fill,
    expandAbsHiit: expand,
  }
  emit(
    "parity/abs-hiit.json",
    {
      description:
        "ABS/HIIT biblioteka (konstante), nivoi i popunjavanje placeholdera; maxes 'golden' = maxSets.golden.",
      maxSets: { golden: maxes },
      library: { ABS_MAX_LEVEL, HIIT_MAX_LEVEL, ABS_LEVELS, HIIT_LEVELS },
      sections,
    },
    Object.values(sections).reduce((a, v) => a + v.length, 0)
  )
}

// ---------------------------------------------------------------------------
// parity/blocks.json
// ---------------------------------------------------------------------------

/**
 * Serijalizabilan opis modifikatora bloka (funkcije ne idu u JSON). Port ga prevodi u svoje
 * `BlockModifiers`: slot → `slotModifiers`, elbow → `elbowBlockModifiers`, compose → `composeModifiers`.
 */
type ModDesc =
  | { kind: "none" }
  | { kind: "slot"; heavyCap: boolean; preHeavy: boolean }
  | {
      kind: "elbow"
      elbow: ElbowPhase
      elbowWeek: number
      dips: DipsPhase
      dipsWeek: number
      /** Ime tabele iz `maxSets` (opciono; bez nje nema donje granice tolerisanog). */
      maxes?: string
      tolerated?: ToleratedVolume[]
      /** V bloka; null = iz upita bloka. */
      factor: number | null
    }
  | { kind: "compose"; parts: ModDesc[] }

function resolveMods(
  d: ModDesc,
  maxSets: Record<string, MaxTable>
): Partial<BlockModifiers> {
  switch (d.kind) {
    case "none":
      return {}
    case "slot":
      return slotModifiers({ heavyCap: d.heavyCap, preHeavy: d.preHeavy })
    case "elbow": {
      const env: ElbowModifierEnv = {
        elbow: d.elbow,
        elbowWeek: d.elbowWeek,
        dips: d.dips,
        dipsWeek: d.dipsWeek,
        ...(d.maxes ? { maxes: maxSets[d.maxes] } : {}),
        ...(d.tolerated ? { tolerated: d.tolerated } : {}),
      }
      return elbowBlockModifiers(env, d.factor)
    }
    case "compose":
      return d.parts
        .map((p) => resolveMods(p, maxSets))
        .reduce((a, b) => composeModifiers(a, b), {})
  }
}

const TOLERATED: ToleratedVolume[] = [
  { exercise: "zgib", repsPerSet: 6, totalPerSession: 30 },
  { exercise: "sklek", repsPerSet: 20 },
  { exercise: "propadanje", repsPerSet: 5, totalPerSession: 20 },
]

const MOD_VARIANTS: {
  label: string
  maxes: "golden" | "small"
  mods: ModDesc
}[] = [
  { label: "bez modifikatora", maxes: "golden", mods: { kind: "none" } },
  {
    label: "slot 2 (heavyCap)",
    maxes: "golden",
    mods: { kind: "slot", heavyCap: true, preHeavy: false },
  },
  {
    label: "pred-teški slot",
    maxes: "golden",
    mods: { kind: "slot", heavyCap: true, preHeavy: true },
  },
  {
    label: "lakat L0/P0",
    maxes: "golden",
    mods: {
      kind: "elbow",
      elbow: "L0",
      elbowWeek: 0,
      dips: "P0",
      dipsWeek: 0,
      maxes: "golden",
      factor: null,
    },
  },
  {
    label: "slot + lakat L2/P3 tolerisano",
    maxes: "golden",
    mods: {
      kind: "compose",
      parts: [
        { kind: "slot", heavyCap: true, preHeavy: true },
        {
          kind: "elbow",
          elbow: "L2",
          elbowWeek: 1,
          dips: "P3",
          dipsWeek: 0,
          maxes: "golden",
          tolerated: TOLERATED,
          factor: null,
        },
      ],
    },
  },
  {
    label: "lakat L4/P4 V=0.75",
    maxes: "golden",
    mods: {
      kind: "elbow",
      elbow: "L4",
      elbowWeek: 3,
      dips: "P4",
      dipsWeek: 2,
      maxes: "golden",
      factor: 0.75,
    },
  },
  {
    label: "male baze, bez modifikatora",
    maxes: "small",
    mods: { kind: "none" },
  },
  {
    label: "male baze, lakat L1/P1",
    maxes: "small",
    mods: {
      kind: "elbow",
      elbow: "L1",
      elbowWeek: 0,
      dips: "P1",
      dipsWeek: 1,
      maxes: "small",
      factor: null,
    },
  },
]

interface Candidate {
  source: string
  template: TemplateId | null
  spec: BlockSpec
}

const it = (
  exercise: ExerciseCode,
  extra: Partial<ItemSpec> = {}
): ItemSpec => ({ exercise, ...extra })

/** Ručno pisani blokovi: pokrivaju opcije koje šabloni ne koriste na sve načine (V, plafoni, oblici šema). */
const HAND_SPECS: BlockSpec[] = [
  {
    kind: "ravne",
    sets: 5,
    item: it("zgib", { pct: 0.6 }),
    rest: { kind: "auto" },
  },
  {
    kind: "ravne",
    sets: 3,
    item: it("apsolutni_zgib", { max: true }),
    rest: { kind: "auto" },
  },
  {
    kind: "ravne",
    sets: 4,
    item: it("bugarski_cucanj", { pct: 0.5 }),
    rest: { kind: "fiksna", sec: 60 },
  },
  {
    kind: "ravne",
    sets: 3,
    item: it("wall_sit", { durationSec: 45 }),
    rest: { kind: "fiksna", sec: 60 },
  },
  {
    kind: "ravne",
    sets: 6,
    item: it("sklek", { fixedReps: 12 }),
    rest: { kind: "do", sec: 90, maxSec: 120 },
  },
  {
    kind: "ravne",
    sets: 4,
    item: it("uski_sklek", {
      base: "S",
      pct: 0.5,
      pctFactor: 0.8,
      substitutedFrom: "propadanje",
      note: "zamena",
    }),
    rest: { kind: "auto" },
  },
  {
    kind: "ravne",
    sets: 8,
    item: it("glute_bridge", { pct: 0.5 }),
    rest: { kind: "auto" },
    label: "Glute bridge",
    meta: { fixed: "x", n: 3 },
  },
  {
    kind: "top_backoff",
    top: it("zgib", { base: "Zs", pct: 0.85 }),
    backoff: [0.7, 0.6, 0.5],
    rest: { kind: "auto" },
  },
  {
    kind: "top_backoff",
    top: it("propadanje", { pct: 0.9 }),
    backoff: [0.75, 0.65],
    backoffBase: "Ps",
    rest: { kind: "fiksna", sec: 180 },
  },
  {
    kind: "top_backoff",
    top: it("apsolutni_zgib", { max: true }),
    backoff: [],
    rest: { kind: "auto" },
  },
  {
    kind: "superset",
    sets: 4,
    items: [it("zgib", { pct: 0.5 }), it("propadanje", { pct: 0.5 })],
    rest: { kind: "fiksna", sec: 180, maxSec: 240 },
  },
  {
    kind: "kompleks",
    sets: 5,
    items: [
      it("apsolutni_zgib", { fixedReps: 1 }),
      it("propadanje_na_sipci", { pct: 0.4 }),
      it("zgib", { pct: 0.4 }),
    ],
    rest: { kind: "auto" },
  },
  {
    kind: "silazne",
    from: 0.5,
    to: 0.3,
    item: it("sklek"),
    rest: { kind: "minimalna" },
  },
  {
    kind: "silazne",
    from: 0.6,
    to: 0.2,
    stepPct: 0.1,
    sets: 5,
    item: it("propadanje", { base: "Ps" }),
    rest: { kind: "minimalna" },
  },
  {
    kind: "piramida_silazna",
    peak: { pct: 0.35, base: "Z", plus: 1 },
    items: [it("neutralni_zgib", { base: "Z" }), it("burpi_sa_sklekom")],
    rest: { kind: "minimalna" },
  },
  {
    kind: "piramida_silazna",
    peak: { fixed: 8 },
    items: [it("sklek")],
    rest: { kind: "do", sec: 60 },
  },
  {
    kind: "piramida_puna",
    peak: { volumeX: 3.5, base: "Z", repeatPeak: true },
    items: [it("zgib"), it("sklek", { schemeFactor: 0.5 })],
    rest: { kind: "minimalna" },
  },
  {
    kind: "piramida_puna",
    peak: { sumPct: 0.5, base: "S" },
    items: [it("sklek")],
    rest: { kind: "minimalna" },
  },
  {
    kind: "lestvica",
    target: { toFailure: true },
    items: [it("apsolutni_zgib")],
    rest: { kind: "do", sec: 150 },
  },
  {
    kind: "lestvica",
    target: { volumeX: 4 },
    step: 2,
    items: [it("zgib")],
    rest: { kind: "do", sec: 90 },
  },
  {
    kind: "lestvica",
    target: { pct: 0.3, base: "Z", plus: 2 },
    items: [it("zgib"), it("sklek")],
    rest: { kind: "auto" },
  },
  {
    kind: "emom",
    intervalSec: 60,
    rounds: 8,
    items: [it("zgib", { pct: 0.3 }), it("burpi", { pct: 0.2, base: "BUR" })],
  },
  {
    kind: "emom",
    intervalSec: 30,
    rounds: 5,
    roundOffsets: [0, -0.05, -0.1, -0.15, -0.2],
    items: [it("sklek", { pct: 0.5 })],
  },
  {
    kind: "talas",
    groups: [5, 4, 3, 2, 1],
    pcts: [0.2, 0.3, 0.4, 0.5, 0.6],
    items: [it("apsolutni_zgib", { fixedReps: 1 }), it("propadanje_na_sipci")],
    rest: { perRepSec: 5, extraSec: [0, 10, 20, 30, 40] },
  },
  {
    kind: "talas",
    groups: [3, 3, 3],
    pcts: [0.3, 0.4, 0.5],
    items: [it("zgib")],
    rest: { perRepSec: 4 },
  },
  {
    kind: "tempo",
    tempo: "30X0",
    sets: 4,
    item: it("propadanje_guma", { base: "P_GUMA", pct: 0.5 }),
    rest: { kind: "auto" },
  },
  {
    kind: "myo",
    pcts: [0.9, 0.8, 0.7],
    tail: [3, 2],
    item: it("zgib", { base: "Zs" }),
    rest: { kind: "active_rest" },
  },
  { kind: "myo", pcts: [0.6], tail: [2], item: it("sklek") },
  {
    kind: "jr",
    sets: 4,
    peak: { sumPct: 0.55 },
    item: it("propadanje"),
    rest: { kind: "active_rest" },
  },
  {
    kind: "ladder",
    sets: 3,
    peak: { sumPct: 0.75, repeatPeak: true },
    item: it("sklek"),
    rest: { kind: "active_rest" },
    shape: "piramida",
  },
  {
    kind: "ladder",
    sets: 3,
    peak: { fixed: 6 },
    item: it("zgib"),
    rest: { kind: "active_rest" },
    shape: "lestvica",
  },
  {
    kind: "kruzni",
    rounds: 4,
    items: [
      it("bugarski_cucanj", { pct: 0.35 }),
      it("glute_lever", { pct: 0.3 }),
      it("wall_sit", { durationSec: 45 }),
    ],
    rest: { kind: "minimalna" },
  },
  {
    kind: "kruzni",
    rounds: 3,
    items: [it("sklek", { pct: 0.3 }), it("zgib", { pct: 0.3 })],
  },
  {
    kind: "active_rest",
    text: "Vis na šipci",
    exercise: "zgib",
    scheme: [3, 5, 7],
    windowSec: 120,
  },
  { kind: "active_rest", text: "Šetnja 2 min" },
  {
    kind: "tekst",
    text: "Rehab podlaktice",
    exercise: "rehab_podlaktice",
    label: "Uveče",
    meta: { fixed: "rehab", when: "uvece" },
  },
  { kind: "tekst", text: "Mobilnost 10 min" },
  {
    kind: "th_bh",
    sets: 3,
    hold: "TH",
    holdSec: 5,
    from: 0.2,
    to: 0.1,
    item: it("zgib"),
    rest: { kind: "fiksna", sec: 180 },
  },
  {
    kind: "th_bh",
    sets: 4,
    hold: "BH",
    holdSec: 3,
    from: 0.3,
    to: 0.1,
    stepPct: 0.05,
    parts: 3,
    item: it("zgib", { base: "Zs" }),
    rest: { kind: "fiksna", sec: 180 },
  },
  {
    kind: "penalty",
    from: 1.15,
    to: 0.7,
    stepPct: 0.15,
    sets: 4,
    item: it("zgib", { base: "Zs" }),
    penalty: it("sklek", { pct: 0.4 }),
    rest: { kind: "fiksna", sec: 120 },
  },
  {
    kind: "penalty",
    from: 1.1,
    to: 0.8,
    item: it("propadanje", { base: "Ps" }),
    penalty: it("sklek", { pct: 0.3 }),
    rest: { kind: "auto" },
  },
  {
    kind: "abs",
    level: 2,
    rounds: 2,
    items: [
      it("crunch", { fixedReps: 12 }),
      it("plank_podlaktice", { durationSec: 30 }),
    ],
    rest: { kind: "minimalna" },
  },
  {
    kind: "hiit",
    level: 1,
    rounds: 8,
    workSec: 30,
    restSec: 30,
    items: [
      it("jumping_jacks", { durationSec: 30 }),
      it("high_knees", { durationSec: 30 }),
    ],
  },
  absPlaceholder(0, { template: "letnji" }),
  hiitPlaceholder(0, { intensity: "pola" }),
  {
    kind: "test",
    test: "Z",
    exercise: "zgib",
    protocol: "max",
    text: "Zgib: MAX.",
  },
  {
    kind: "test",
    test: "BEEP_S",
    exercise: "sklek",
    protocol: "beep",
    intervalSec: 30,
    text: "Beep sklek.",
  },
  {
    kind: "test",
    test: "Zs",
    exercise: "zgib",
    protocol: "max",
    paused: true,
    rir: 2,
    text: "Zgib sa zastajanjem.",
  },
  {
    kind: "test",
    test: "B",
    exercise: "bugarski_cucanj",
    protocol: "max_60s",
    perLeg: true,
    text: "Bugarski MAX 60s.",
  },
]

function collectCandidates(): Candidate[] {
  const seen = new Set<string>()
  const byKind = new Map<string, Candidate[]>()
  const add = (c: Candidate) => {
    const key = `${c.template}|${canonicalJson(c.spec)}`
    if (seen.has(key)) return
    seen.add(key)
    const arr = byKind.get(c.spec.kind) ?? []
    arr.push(c)
    byKind.set(c.spec.kind, arr)
  }
  for (const tpl of TEMPLATES) {
    for (const [src, weeks] of [
      [`${tpl}`, getTemplate(tpl)],
      [`deload-${tpl}`, getDeload(tpl)],
    ] as const) {
      for (const w of weeks) {
        for (const d of w.days) {
          d.blocks.forEach((spec, bi) =>
            add({
              source: `${src} ned.${w.index} dan${d.day} blok${bi}`,
              template: tpl,
              spec,
            })
          )
        }
      }
    }
  }
  for (const [kind, goal, elbow] of [
    ["test", "izdrzljivost", false],
    ["retest", "izdrzljivost", true],
    ["test", "max", true],
  ] as const) {
    const opts: TestWeekOptions =
      kind === "test"
        ? {
            kind,
            goal,
            elbowMode: elbow,
            ...(elbow ? { schedule: SCHEDULES.default } : {}),
          }
        : {
            kind,
            nextGoal: goal,
            elbowMode: elbow,
            schedule: SCHEDULES.default,
          }
    for (const day of getTestWeek(opts))
      day.blocks.forEach((spec, bi) =>
        add({
          source: `testweek ${kind} ${goal} elbow=${elbow} dan${day.day} blok${bi}`,
          template: null,
          spec,
        })
      )
  }
  // Iz svake vrste šablona uzimamo do 5 raznovrsnih (ravnomerno raspoređenih) blokova.
  const picked: Candidate[] = []
  for (const kind of BLOCK_KINDS) {
    const arr = byKind.get(kind) ?? []
    const n = Math.min(5, arr.length)
    for (let i = 0; i < n; i++)
      picked.push(arr[Math.floor((i * arr.length) / n)])
  }
  for (const [i, spec] of HAND_SPECS.entries())
    picked.push({ source: `rucno #${i}`, template: null, spec })
  // Placeholderi popunjeni bibliotekom (ABS/HIIT blokovi sa stavkama).
  for (const [kind, weekOrdinal] of [
    ["abs", 0],
    ["abs", 6],
    ["hiit", 0],
    ["hiit", 4],
  ] as const) {
    const ph = kind === "abs" ? absPlaceholder(0) : hiitPlaceholder(0)
    picked.push({
      source: `fillAbsHiit ${kind} w${weekOrdinal}`,
      template: null,
      spec: fillAbsHiit(ph, { weekOrdinal, cycleOrdinal: 1 }),
    })
  }
  return picked
}

function exportBlocks(): void {
  const maxSets: Record<string, MaxTable> = {
    golden: maxTable(
      {
        ...MAXES_BY_GOAL.max,
        AZ: 12,
        BUR: 14,
        P_GUMA: 10,
        BEEP_Z: 12,
        BEEP_S: 40,
      },
      { Z: "x" }
    ),
    small: maxTable({
      AZ: 1,
      Z: 3,
      Zs: 4,
      N: 3,
      A: 5,
      P: 2,
      Ps: 3,
      S: 5,
      B: 2,
      BUR: 1,
      P_GUMA: 1,
    }),
  }
  const cands = collectCandidates()
  const perKind = new Map<string, number>()
  const cases: unknown[] = []
  for (const c of cands) {
    perKind.set(c.spec.kind, (perKind.get(c.spec.kind) ?? 0) + 1)
    for (const v of MOD_VARIANTS) {
      const ctx = {
        ...(c.template ? { template: c.template } : {}),
        position: 0,
      }
      const r = capture(() =>
        expandBlock(c.spec, maxSets[v.maxes], {
          ...ctx,
          modifiers: resolveMods(v.mods, maxSets),
        })
      )
      if ("error" in r)
        engineErrors.push({
          file: "parity/blocks.json",
          code: r.error.code ?? null,
          type: r.error.type,
        })
      cases.push({
        name: `${c.spec.kind} | ${c.source} | ${v.label}`,
        spec: c.spec,
        maxes: v.maxes,
        ctx: { ...ctx, modifiers: v.mods },
        ...("error" in r ? { error: r.error } : { output: r.output }),
      })
    }
  }
  for (const k of BLOCK_KINDS) {
    if ((perKind.get(k) ?? 0) < 2)
      throw new Error(`blocks.json: manje od 2 specifikacije za vrstu ${k}`)
  }
  // Samostalne formule bloka: expandBlocks i IDENTITY_MODIFIERS ponašanje.
  const identity = ["ravne", "silazne", "talas"].map((kind) => {
    const spec = HAND_SPECS.find((s) => s.kind === kind) as BlockSpec
    return vec(
      `expandBlocks identitet ${kind}`,
      { specs: [spec, spec], maxes: "golden", ctx: { template: "zimski" } },
      () => expandBlocks([spec, spec], maxSets.golden, { template: "zimski" })
    )
  })
  emit(
    "parity/blocks.json",
    {
      description:
        "expandBlock vektori. maxes = ime iz maxSets; ctx.modifiers je opis (ModDesc) koji port prevodi: slot → slotModifiers, elbow → elbowBlockModifiers (env.maxes = ime iz maxSets), compose → composeModifiers (plafon = min, ostali hook-ovi ulančani).",
      maxSets,
      modifierVariants: MOD_VARIANTS,
      kinds: Object.fromEntries(perKind),
      cases,
      expandBlocks: identity,
    },
    cases.length + identity.length
  )
}

// ---------------------------------------------------------------------------
// parity/schedule.json
// ---------------------------------------------------------------------------

function exportSchedule(): void {
  const allSchedules: [string, Schedule][] = [
    ...Object.entries(SCHEDULES),
    [
      "three_upper_two_legs_spread",
      {
        pon: "upper",
        uto: "noge",
        sre: "odmor",
        cet: "upper",
        pet: "noge",
        sub: "upper",
        ned: "odmor",
      },
    ],
    [
      "four_upper_one_leg",
      {
        pon: "upper",
        uto: "noge",
        sre: "upper",
        cet: "odmor",
        pet: "upper",
        sub: "odmor",
        ned: "upper",
      },
    ],
    [
      "consecutive_upper",
      {
        pon: "upper",
        uto: "upper",
        sre: "noge",
        cet: "odmor",
        pet: "upper",
        sub: "noge",
        ned: "odmor",
      },
    ],
    [
      "no_rest_before_upper",
      {
        pon: "upper",
        uto: "noge",
        sre: "upper",
        cet: "noge",
        pet: "upper",
        sub: "upper",
        ned: "odmor",
      },
    ],
    [
      "sunday_monday_upper",
      {
        pon: "upper",
        uto: "noge",
        sre: "odmor",
        cet: "upper",
        pet: "noge",
        sub: "odmor",
        ned: "upper",
      },
    ],
  ]

  // validateSchedule
  const validate: Vec<unknown>[] = []
  for (const [name, schedule] of allSchedules) {
    for (const elbowMode of [false, true]) {
      validate.push(
        vec(
          `validateSchedule ${name} elbow=${elbowMode}`,
          { schedule, elbowMode },
          () => {
            validateSchedule(schedule, { elbowMode })
            return null
          }
        )
      )
    }
  }
  const bad: [string, unknown][] = [
    ["nepoznata vrednost", { ...SCHEDULES.default, sre: "trening" }],
    [
      "fali dan",
      Object.fromEntries(
        Object.entries(SCHEDULES.default).filter(([k]) => k !== "ned")
      ),
    ],
    [
      "1 upper",
      {
        pon: "upper",
        uto: "noge",
        sre: "odmor",
        cet: "odmor",
        pet: "odmor",
        sub: "odmor",
        ned: "odmor",
      },
    ],
    [
      "5 upper",
      {
        pon: "upper",
        uto: "upper",
        sre: "upper",
        cet: "upper",
        pet: "upper",
        sub: "noge",
        ned: "odmor",
      },
    ],
    [
      "0 nogu",
      {
        pon: "upper",
        uto: "odmor",
        sre: "upper",
        cet: "odmor",
        pet: "upper",
        sub: "odmor",
        ned: "odmor",
      },
    ],
    [
      "3 noge",
      {
        pon: "upper",
        uto: "noge",
        sre: "upper",
        cet: "noge",
        pet: "noge",
        sub: "odmor",
        ned: "odmor",
      },
    ],
    [
      "sve odmor",
      {
        pon: "odmor",
        uto: "odmor",
        sre: "odmor",
        cet: "odmor",
        pet: "odmor",
        sub: "odmor",
        ned: "odmor",
      },
    ],
  ]
  for (const [name, schedule] of bad) {
    for (const elbowMode of [false, true]) {
      validate.push(
        vec(
          `validateSchedule neispravan: ${name} elbow=${elbowMode}`,
          { schedule, elbowMode },
          () => {
            validateSchedule(schedule as Schedule, { elbowMode })
            return null
          }
        )
      )
    }
  }

  // slotOrder: svi rasporedi × početak nedelje.
  const order: Vec<unknown>[] = []
  for (const [name, schedule] of allSchedules) {
    for (const weekStart of SCHEDULE_DAYS) {
      order.push(
        vec(`slotOrder ${name} od ${weekStart}`, { schedule, weekStart }, () =>
          slotOrder(schedule, weekStart)
        )
      )
    }
  }
  order.push(
    vec(
      "slotOrder bez upper dana",
      { schedule: bad[2][1], weekStart: "pon" },
      () =>
        slotOrder(
          {
            pon: "odmor",
            uto: "noge",
            sre: "odmor",
            cet: "odmor",
            pet: "odmor",
            sub: "odmor",
            ned: "odmor",
          },
          "pon"
        )
    )
  )

  // Blokovi koje deHeavy menja + oni koji ostaju.
  const seen = new Set<string>()
  const heavySrc: BlockSpec[] = []
  for (const tpl of TEMPLATES) {
    for (const weeks of [getTemplate(tpl), getDeload(tpl)]) {
      for (const w of weeks)
        for (const d of w.days)
          for (const b of d.blocks) {
            const key = canonicalJson(b)
            if (seen.has(key)) continue
            seen.add(key)
            if (deHeavyBlock(b) !== b || isNearFailureBlock(b)) heavySrc.push(b)
          }
    }
  }
  const pickEven = <T>(arr: T[], n: number): T[] =>
    arr.length <= n
      ? arr
      : Array.from(
          { length: n },
          (_, i) => arr[Math.floor((i * arr.length) / n)]
        )
  const deHeavy: Vec<unknown>[] = [
    ...pickEven(heavySrc, 40),
    ...HAND_SPECS,
  ].map((spec, i) =>
    vec(`deHeavyBlock #${i} ${spec.kind}`, { spec }, () => ({
      block: deHeavyBlock(spec),
      changed: deHeavyBlock(spec) !== spec,
      isNearFailureBlock: isNearFailureBlock(spec),
    }))
  )
  const deHeavyDays: Vec<unknown>[] = []
  const emomDays: Vec<unknown>[] = []
  for (const tpl of TEMPLATES) {
    const weeks = getTemplate(tpl)
    for (const w of [weeks[0], weeks[weeks.length - 1]]) {
      for (const d of w.days.filter((x) => x.role === "upper")) {
        deHeavyDays.push(
          vec(
            `deHeavyDay ${tpl} ned.${w.index} dan${d.day}`,
            { template: tpl, week: w.index, day: d },
            () => deHeavyDay(d)
          )
        )
        emomDays.push(
          vec(
            `emomOnlyDay ${tpl} ned.${w.index} dan${d.day}`,
            { template: tpl, week: w.index, day: d },
            () => emomOnlyDay(d)
          )
        )
      }
    }
  }

  // enforceMinEmom nad izračunatim blokom.
  const emomMaxes = maxTable(MAXES_BY_GOAL.max)
  const enforce: Vec<unknown>[] = []
  for (const interval of [30, 45, 60, 90]) {
    for (const min of [60, 45]) {
      const spec: BlockSpec = {
        kind: "emom",
        intervalSec: interval,
        rounds: 6,
        items: [it("zgib", { pct: 0.3 })],
      }
      const block = expandBlock(spec, emomMaxes, { position: 2 })
      enforce.push(
        vec(`enforceMinEmom ${interval}s min ${min}`, { block, min }, () =>
          enforceMinEmom(block, min)
        )
      )
    }
  }
  const labelled = expandBlock(
    {
      kind: "emom",
      intervalSec: 30,
      rounds: 4,
      items: [it("sklek", { pct: 0.4 })],
      label: "Moj naslov",
    },
    emomMaxes,
    { position: 0 }
  )
  enforce.push(
    vec("enforceMinEmom ručni natpis", { block: labelled, min: 60 }, () =>
      enforceMinEmom(labelled, 60)
    )
  )
  const notEmom = expandBlock(
    {
      kind: "ravne",
      sets: 3,
      item: it("zgib", { pct: 0.5 }),
      rest: { kind: "auto" },
    },
    emomMaxes,
    { position: 0 }
  )
  enforce.push(
    vec("enforceMinEmom ne-EMOM blok", { block: notEmom, min: 60 }, () =>
      enforceMinEmom(notEmom, 60)
    )
  )

  // slotModifiers.capPct
  const caps: Vec<unknown>[] = []
  const queries: PctQuery[] = []
  for (const [exercise, base] of [
    ["zgib", "Zs"],
    ["zgib", "Z"],
    ["apsolutni_zgib", "AZ"],
    ["propadanje", "Ps"],
    ["sklek", "S"],
    ["neutralni_zgib", "N"],
    ["australijski_zgib", "A"],
    ["bugarski_cucanj", "B"],
  ] as const) {
    for (const pct of [0.3, 0.7, 0.75, 0.8, 0.9, 1]) {
      queries.push({
        blockKind: "top_backoff",
        exercise,
        pattern: getExercise(exercise).pattern,
        base,
        pct,
      })
    }
  }
  for (const heavyCap of [false, true]) {
    for (const preHeavy of [false, true]) {
      for (const q of queries) {
        caps.push(
          vec(
            `slotModifiers heavyCap=${heavyCap} preHeavy=${preHeavy} ${q.exercise}/${q.base} ${q.pct}`,
            { caps: { heavyCap, preHeavy }, query: q },
            () => {
              const m = slotModifiers({ heavyCap, preHeavy })
              return {
                hasCapPct: m.capPct !== undefined,
                capPct: m.capPct ? m.capPct(q) : q.pct,
              }
            }
          )
        )
      }
    }
  }

  // mapWeek.
  const mapV: Vec<unknown>[] = []
  const mapFor = (
    label: string,
    source: string,
    tw: TemplateWeek,
    sname: string,
    schedule: Schedule,
    weekIndex: number,
    opts: MapWeekOptions
  ) => {
    mapV.push(
      vec(
        `mapWeek ${label} ${source} ned.${tw.index} ${sname} weekIndex=${weekIndex} ${JSON.stringify(opts)}`,
        {
          template: label,
          source,
          templateWeek: tw.index,
          schedule,
          weekIndex,
          options: opts,
        },
        () => mapWeek(tw, schedule, weekIndex, opts)
      )
    )
  }
  for (const tpl of TEMPLATES) {
    const weeks = getTemplate(tpl)
    const picks = [
      weeks[0],
      weeks[Math.floor(weeks.length / 2)],
      weeks[weeks.length - 1],
    ]
    for (const tw of picks) {
      for (const [sname, schedule] of Object.entries(SCHEDULES)) {
        for (const weekIndex of [1, 2, 3])
          mapFor(tpl, "trening", tw, sname, schedule, weekIndex, {})
      }
      for (const weekStart of ["pon", "sre", "sub"] as ScheduleDay[])
        mapFor(tpl, "trening", tw, "default", SCHEDULES.default, 1, {
          weekStart,
        })
      // Lakat (slot 3 samo EMOM): samo rasporedi bez dva upper dana zaredom.
      for (const sname of ["default", "omitted_day", "two_upper"]) {
        for (const weekIndex of [1, 2, 3])
          mapFor(tpl, "trening", tw, sname, SCHEDULES[sname], weekIndex, {
            elbowSlot3EmomOnly: true,
          })
      }
    }
    const dl = getDeload(tpl)
    mapFor(tpl, "deload", dl[0], "default", SCHEDULES.default, 1, {})
    mapFor(tpl, "deload", dl[0], "default", SCHEDULES.default, 2, {
      elbowSlot3EmomOnly: true,
    })
    const bez = withoutAZ(weeks)
    mapFor(tpl, "bezAZ", bez[0], "default", SCHEDULES.default, 1, {})
  }
  const consecutiveUpper = allSchedules.find(
    ([n]) => n === "consecutive_upper"
  )?.[1] as Schedule
  mapV.push(
    vec(
      "mapWeek neispravan raspored (upper zaredom nije greška van lakta)",
      {
        template: "letnji",
        source: "trening",
        templateWeek: getTemplate("letnji")[0].index,
        schedule: consecutiveUpper,
        weekIndex: 1,
        options: {},
      },
      () => mapWeek(getTemplate("letnji")[0], consecutiveUpper, 1, {})
    )
  )
  const invalid = {
    ...SCHEDULES.default,
    sre: "trening",
  } as unknown as Schedule
  mapV.push(
    vec(
      "mapWeek nepoznata vrednost u rasporedu",
      {
        template: "letnji",
        source: "trening",
        templateWeek: getTemplate("letnji")[0].index,
        schedule: invalid,
        weekIndex: 1,
        options: {},
      },
      () => mapWeek(getTemplate("letnji")[0], invalid, 1, {})
    )
  )

  const sections = {
    validateSchedule: validate,
    slotOrder: order,
    deHeavyBlock: deHeavy,
    deHeavyDay: deHeavyDays,
    emomOnlyDay: emomDays,
    enforceMinEmom: enforce,
    slotModifiersCapPct: caps,
    mapWeek: mapV,
  }
  for (const v of Object.values(sections))
    for (const c of v)
      if (c.error && c.error.type !== "EngineError")
        engineErrors.push({
          file: "parity/schedule.json",
          code: c.error.code ?? null,
          type: c.error.type,
        })
  emit(
    "parity/schedule.json",
    {
      description:
        "Raspored (schedule.ts). mapWeek: template = id šablona, source = trening | deload | bezAZ, templateWeek = TemplateWeek.index (iz parity/templates/*.json), weekIndex = kalendarska nedelja (naizmenični slot).",
      constants: {
        PRE_HEAVY_PULL_CAP,
        DE_HEAVY_PCT,
        DE_HEAVY_SETS,
        DE_HEAVY_MYO,
        DE_HEAVY_PENALTY_PCT,
        PRE_HEAVY_MAX_GAP,
        ELBOW_MIN_EMOM_SEC,
        OMITTED_REASON,
        SCHEDULE_RULES,
      },
      schedules: Object.fromEntries(allSchedules),
      sections,
    },
    Object.values(sections).reduce((a, v) => a + v.length, 0)
  )
}

// ---------------------------------------------------------------------------
// parity/elbow.json
// ---------------------------------------------------------------------------

const PAIN_START = "2026-11-23"

function pl(
  id: string,
  planDayId: string,
  date: string,
  moment: "tokom" | "sutradan",
  score: number,
  exerciseCode?: ExerciseCode | null,
  arm: "levi" | "desni" = "levi",
  side: "spolja" | "unutra" = "spolja"
): PainLogEntry {
  return {
    id,
    planDayId,
    date,
    moment,
    arm,
    side,
    score,
    ...(exerciseCode === undefined ? {} : { exerciseCode }),
  }
}

/** n treninga na 7 dana razmaka od PAIN_START, sa tokom/sutradan skorom. */
function trainings(
  n: number,
  during: number,
  nextDay: number | null,
  exercise?: ExerciseCode | null,
  step = 7
): PainLogEntry[] {
  const out: PainLogEntry[] = []
  for (let i = 0; i < n; i++) {
    const date = addDays(PAIN_START, i * step)
    out.push(pl(`d${i}`, `day${i}`, date, "tokom", during, exercise))
    if (nextDay !== null)
      out.push(
        pl(`n${i}`, `day${i}`, addDays(date, 0), "sutradan", nextDay, exercise)
      )
  }
  return out
}

function proposePhaseVectors(): Vec<unknown>[] {
  const h = (kind: "L" | "P", phase: string, effectiveFrom: string) =>
    ({ kind, phase, effectiveFrom }) as PhaseHistoryEntry
  const cases: [
    string,
    PainLogEntry[],
    PhaseHistoryEntry[],
    string,
    { startDate: string; startPhases?: { elbow: ElbowPhase; dips: DipsPhase } },
  ][] = [
    ["nema unosa", [], [], "2026-12-30", { startDate: PAIN_START }],
    [
      "3 dobra treninga, 14 dana → napred L i P",
      trainings(3, 2, 2),
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "isto, 13 dana → nema predloga",
      trainings(3, 2, 2),
      [],
      "2026-12-06",
      { startDate: PAIN_START },
    ],
    [
      "samo 2 treninga → nema predloga",
      trainings(2, 2, 2),
      [],
      "2026-12-30",
      { startDate: PAIN_START },
    ],
    [
      "≤ 3 tokom, sutradan isto ili bolje",
      trainings(4, 3, 1),
      [],
      "2026-12-30",
      { startDate: PAIN_START },
    ],
    [
      "tokom 6 → nazad odmah (jedan trening), L0 ostaje",
      trainings(1, 6, 2),
      [],
      "2026-11-24",
      { startDate: PAIN_START },
    ],
    [
      "tokom 6 → nazad sa L2",
      trainings(1, 6, 2),
      [],
      "2026-11-24",
      { startDate: PAIN_START, startPhases: { elbow: "L2", dips: "P1" } },
    ],
    [
      "sutradan 6 → nazad",
      trainings(1, 2, 6),
      [],
      "2026-11-24",
      { startDate: PAIN_START },
    ],
    [
      "sutradan gore za 3 → nazad",
      trainings(1, 2, 5),
      [],
      "2026-11-24",
      { startDate: PAIN_START },
    ],
    [
      "sutradan gore za 3 (1 → 4)",
      trainings(1, 1, 4),
      [],
      "2026-11-24",
      { startDate: PAIN_START },
    ],
    [
      "4 tokom posle 14 dana → ponovi",
      [
        ...trainings(2, 2, 2),
        ...trainings(1, 4, 4).map((l) => ({
          ...l,
          id: `x${l.id}`,
          planDayId: "dayx",
          date: "2026-12-07",
        })),
      ],
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "4 tokom pre 14 dana → nema predloga",
      trainings(3, 4, 4, null, 3),
      [],
      "2026-12-01",
      { startDate: PAIN_START },
    ],
    [
      "sutradan malo gore (2 → 3) → ponovi",
      trainings(3, 2, 3),
      [],
      "2026-12-30",
      { startDate: PAIN_START },
    ],
    [
      "samo tokom (bez sutradan)",
      trainings(3, 3, null),
      [],
      "2026-12-30",
      { startDate: PAIN_START },
    ],
    [
      "samo sutradan",
      [
        pl("a", "d0", "2026-11-23", "sutradan", 2),
        pl("b", "d1", "2026-11-30", "sutradan", 2),
        pl("c", "d2", "2026-12-07", "sutradan", 3),
      ],
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "samo L (zgib)",
      trainings(3, 2, 2, "zgib"),
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "samo P (propadanje)",
      trainings(3, 2, 2, "propadanje"),
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "P pred-vežba (zadržaj) važi za P",
      trainings(3, 2, 2, "zadrzaj_gore_propadanje"),
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "P guma (p_prevezba) važi za P",
      trainings(3, 2, 2, "propadanje_guma"),
      [],
      "2026-12-07",
      { startDate: PAIN_START, startPhases: { elbow: "L0", dips: "P3" } },
    ],
    [
      "P3 → P4 napred",
      trainings(3, 1, 1, "propadanje"),
      [],
      "2026-12-07",
      { startDate: PAIN_START, startPhases: { elbow: "L0", dips: "P3" } },
    ],
    [
      "P4 napred → nema sledeće faze",
      trainings(3, 1, 1, "propadanje"),
      [],
      "2026-12-07",
      { startDate: PAIN_START, startPhases: { elbow: "L0", dips: "P4" } },
    ],
    [
      "L4 napred → nema sledeće faze",
      trainings(3, 1, 1, "zgib"),
      [],
      "2026-12-07",
      { startDate: PAIN_START, startPhases: { elbow: "L4", dips: "P0" } },
    ],
    [
      "P2 nazad → P1 (ne P0)",
      trainings(1, 7, 3, "propadanje"),
      [],
      "2026-11-24",
      { startDate: PAIN_START, startPhases: { elbow: "L0", dips: "P2" } },
    ],
    [
      "P4 nazad → P3",
      trainings(1, 2, 7, "propadanje_na_sipci"),
      [],
      "2026-11-24",
      { startDate: PAIN_START, startPhases: { elbow: "L0", dips: "P4" } },
    ],
    [
      "mešano: zgib loše (L nazad), propadanje dobro (P napred)",
      [
        ...trainings(3, 2, 2, "propadanje"),
        pl("z", "dayz", "2026-12-01", "tokom", 7, "zgib"),
      ],
      [],
      "2026-12-07",
      { startDate: PAIN_START, startPhases: { elbow: "L1", dips: "P1" } },
    ],
    [
      "istorija: potvrđena promena L resetuje prozor",
      trainings(5, 2, 2),
      [h("L", "L1", "2026-12-07")],
      "2026-12-30",
      { startDate: PAIN_START },
    ],
    [
      "istorija: promena posle today se ignoriše",
      trainings(3, 2, 2),
      [h("L", "L3", "2027-02-01")],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "istorija: promena P ne dira L prozor",
      trainings(5, 2, 2),
      [h("P", "P2", "2026-12-14")],
      "2026-12-30",
      { startDate: PAIN_START },
    ],
    [
      "istorija: dva unosa istog dana",
      trainings(6, 2, 2),
      [h("L", "L1", "2026-12-07"), h("L", "L2", "2026-12-07")],
      "2027-01-30",
      { startDate: PAIN_START },
    ],
    [
      "obe ruke i strane: gori određuje",
      [
        pl("a", "d0", "2026-11-23", "tokom", 2, null, "levi", "spolja"),
        pl("b", "d0", "2026-11-23", "tokom", 5, null, "desni", "unutra"),
        pl("c", "d0", "2026-11-23", "sutradan", 1, null, "levi", "unutra"),
      ],
      [],
      "2026-11-24",
      { startDate: PAIN_START },
    ],
    [
      "unosi pre početka prozora se ignorišu",
      [pl("a", "dx", "2026-11-01", "tokom", 8), ...trainings(3, 2, 2)],
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "unosi posle today se ignorišu",
      [...trainings(3, 2, 2), pl("f", "df", "2027-03-01", "tokom", 9)],
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "neispravan skor 11",
      [pl("a", "d0", "2026-11-23", "tokom", 11)],
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "neispravan skor -1",
      [pl("a", "d0", "2026-11-23", "tokom", -1)],
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "razlomljen skor",
      [pl("a", "d0", "2026-11-23", "tokom", 2.5)],
      [],
      "2026-12-07",
      { startDate: PAIN_START },
    ],
    [
      "neispravan datum today",
      trainings(3, 2, 2),
      [],
      "2026-12-32",
      { startDate: PAIN_START },
    ],
    [
      "neispravan startDate",
      trainings(3, 2, 2),
      [],
      "2026-12-07",
      { startDate: "nije" },
    ],
  ]
  return cases.map(([name, logs, history, today, opts]) =>
    vec(
      `proposePhase: ${name}`,
      { painLogs: logs, history, today, options: opts },
      () => proposePhase(logs, history, today, opts)
    )
  )
}

function exportElbow(): void {
  const mx: Record<string, MaxTable> = {
    golden: maxTable({ ...MAXES_BY_GOAL.izgled, P_GUMA: 10 }),
    noP: maxTable({ Z: 20, N: 16, A: 40, S: 60, B: 20 }),
    smallZ: maxTable({ Z: 6, N: 5, A: 20, P: 20, Ps: 24, S: 40, B: 20 }, {}),
    bandedZ: maxTable(
      { Z: 6, N: 5, A: 20, P: 20, S: 40, B: 20 },
      { Z: "plava" }
    ),
  }

  const phaseCombos: [ElbowPhase, DipsPhase][] = [
    ["L0", "P0"],
    ["L1", "P1"],
    ["L2", "P2"],
    ["L2", "P3"],
    ["L3", "P3"],
    ["L3", "P4"],
    ["L4", "P4"],
    ["L0", "P4"],
  ]

  // Pomoćne tabele funkcija faze.
  const weeks = [0, 1, 2, 3, 4, 6]
  const pullCap: Vec<unknown>[] = []
  const az: Vec<unknown>[] = []
  for (const phase of ELBOW_PHASES) {
    for (const w of weeks) {
      pullCap.push(
        vec(`pullCapFor(${phase}, ${w})`, { phase, weekInPhase: w }, () =>
          pullCapFor(phase, w)
        )
      )
      az.push(
        vec(`azAllowed(${phase}, ${w})`, { phase, weekInPhase: w }, () =>
          azAllowed(phase, w)
        )
      )
    }
  }
  const fullDips: Vec<unknown>[] = []
  for (const phase of DIPS_PHASES)
    for (const w of weeks)
      fullDips.push(
        vec(`fullDipsAllowed(${phase}, ${w})`, { phase, weekInPhase: w }, () =>
          fullDipsAllowed(phase, w)
        )
      )
  const byWeekV: Vec<unknown>[] = [
    [[0.65, 0.7], 0],
    [[0.65, 0.7], 1],
    [[0.65, 0.7], 5],
    [[0.85, 0.9, 0.95, 1], 3],
    [[0.6], 4],
    [[0.6], 0],
    [[10, 20, 30], -1],
  ].map(([values, weekInPhase]) =>
    vec(
      `byWeek(${JSON.stringify(values)}, ${weekInPhase})`,
      { values, weekInPhase },
      () => byWeek(values as number[], weekInPhase as number)
    )
  )

  // Modifikatori (modifiers.ts).
  const volume: Vec<unknown>[] = []
  const exs: ExerciseCode[] = [
    "zgib",
    "neutralni_zgib",
    "australijski_zgib",
    "apsolutni_zgib",
    "sklek",
    "incline_sklek",
    "pike_sklek",
    "propadanje",
    "propadanje_na_sipci",
    "bench_dips",
    "propadanje_guma",
    "zadrzaj_gore_propadanje",
    "bugarski_cucanj",
    "cucanj",
    "crunch",
    "burpi",
    "rehab_podlaktice",
  ]
  for (const elbow of ELBOW_PHASES) {
    for (const exercise of exs) {
      volume.push(
        vec(`exerciseVolume(${elbow}, ${exercise})`, { elbow, exercise }, () =>
          exerciseVolume({ elbow }, exercise)
        )
      )
      volume.push(
        vec(
          `exerciseVolume(${elbow}, ${exercise}, substitutedFrom propadanje)`,
          { elbow, exercise, substitutedFrom: "propadanje" },
          () => exerciseVolume({ elbow }, exercise, "propadanje")
        )
      )
    }
  }
  const capV: Vec<unknown>[] = []
  for (const [elbow, dips] of phaseCombos) {
    for (const elbowWeek of [0, 1, 3]) {
      for (const dipsWeek of [0, 2]) {
        for (const exercise of exs.slice(0, 12)) {
          const env = { elbow, elbowWeek, dips, dipsWeek }
          capV.push(
            vec(
              `capFor ${elbow}/${dips} w${elbowWeek}/${dipsWeek} ${exercise}`,
              { env, exercise },
              () => capFor(env, exercise)
            )
          )
        }
      }
    }
  }
  const floorV: Vec<unknown>[] = []
  for (const [target, max] of [
    [5, 40],
    [6, 16],
    [1, 10],
    [10, 10],
    [20, 45],
    [7, 20],
    [3, 5],
    [8, 86],
  ] as const) {
    floorV.push(
      vec(`floorPct(${target}, ${max})`, { target, max }, () =>
        floorPct(target, max)
      )
    )
  }
  const capPctV: Vec<unknown>[] = []
  const tolerated: ToleratedVolume[] = TOLERATED
  for (const [elbow, dips] of phaseCombos.slice(0, 6)) {
    for (const withTol of [false, true]) {
      for (const [exercise, base] of [
        ["zgib", "Z"],
        ["sklek", "S"],
        ["propadanje", "P"],
        ["zgib", null],
      ] as const) {
        for (const pct of [0.45, 0.7, 0.9]) {
          for (const blockKind of [
            "ravne",
            "talas",
            "piramida_puna",
          ] as const) {
            const env = {
              elbow,
              elbowWeek: 0,
              dips,
              dipsWeek: 1,
              maxes: "golden",
              ...(withTol ? { tolerated } : {}),
            }
            const q: PctQuery = {
              blockKind,
              exercise,
              pattern: getExercise(exercise).pattern,
              base,
              pct,
            }
            capPctV.push(
              vec(
                `elbowCapPct ${elbow}/${dips} tol=${withTol} ${exercise}/${base} ${pct} ${blockKind}`,
                { env, query: q },
                () =>
                  elbowCapPct(
                    {
                      elbow,
                      elbowWeek: 0,
                      dips,
                      dipsWeek: 1,
                      maxes: mx.golden,
                      ...(withTol ? { tolerated } : {}),
                    },
                    q
                  )
              )
            )
          }
        }
      }
    }
  }
  const restF: Vec<unknown>[] = []
  const vqs: VolumeQuery[] = [
    { blockKind: "ravne", patterns: ["vuca"], exercises: ["zgib"] },
    { blockKind: "ravne", patterns: ["potisak"], exercises: ["propadanje"] },
    {
      blockKind: "superset",
      patterns: ["vuca", "potisak"],
      exercises: ["zgib", "propadanje"],
    },
    {
      blockKind: "ravne",
      patterns: ["potisak"],
      exercises: ["propadanje", "propadanje_guma"],
    },
    { blockKind: "ravne", patterns: ["noge"], exercises: ["bugarski_cucanj"] },
    { blockKind: "abs", patterns: ["core"], exercises: ["crunch"] },
    { blockKind: "tekst", patterns: [], exercises: [] },
  ]
  for (const [elbow, dips] of phaseCombos) {
    for (const q of vqs) {
      restF.push(
        vec(
          `elbowRestFactor ${elbow}/${dips} ${q.exercises.join("+") || "nista"}`,
          { env: { elbow, elbowWeek: 0, dips, dipsWeek: 0 }, query: q },
          () => elbowRestFactor({ elbow, elbowWeek: 0, dips, dipsWeek: 0 }, q)
        )
      )
    }
  }

  // Zamene (substitutions.ts).
  const subItems: ItemSpec[] = [
    it("chin_up", { pct: 0.5 }),
    it("siroki_neutralni_zgib", { pct: 0.5 }),
    it("australijski_chin_up", { pct: 0.4 }),
    it("propadanje", { pct: 0.6 }),
    it("propadanje", { base: "Ps", pct: 0.5, note: "napomena" }),
    it("propadanje_na_sipci", { pct: 0.5 }),
    it("bench_dips", { pct: 0.4 }),
    it("skullcrusher", { pct: 0.3 }),
    it("burpi", { pct: 0.2, base: "BUR" }),
    it("burpi_sa_sklekom", { fixedReps: 5 }),
    it("polu_burpi", { pct: 0.2 }),
    it("zgib", { pct: 0.6 }),
    it("zgib", { pct: 0.5, note: "nota" }),
    it("sklek", { pct: 0.5 }),
    it("apsolutni_zgib", { fixedReps: 1 }),
    it("propadanje", {
      pct: 0.5,
      pctFactor: 0.9,
      substitutedFrom: "bench_dips",
    }),
  ]
  const subCtxs: {
    elbow: ElbowPhase
    dips: DipsPhase
    dipsWeek: number
    maxes?: string
  }[] = []
  for (const [elbow, dips] of phaseCombos)
    for (const dipsWeek of [0, 2])
      for (const maxes of ["golden", "noP", "smallZ"])
        subCtxs.push({ elbow, dips, dipsWeek, maxes })
  subCtxs.push(
    { elbow: "L1", dips: "P2", dipsWeek: 0 },
    { elbow: "L3", dips: "P4", dipsWeek: 5 },
    { elbow: "L0", dips: "P3", dipsWeek: 0, maxes: "bandedZ" }
  )
  const subItemV: Vec<unknown>[] = []
  for (const item of subItems) {
    for (const c of subCtxs) {
      subItemV.push(
        vec(
          `substituteItem ${item.exercise}${item.base ? `/${item.base}` : ""} ${c.elbow}/${c.dips} w${c.dipsWeek} ${c.maxes ?? "bez maxeva"}`,
          { item, ctx: c },
          () =>
            substituteItem(item, {
              elbow: c.elbow,
              dips: c.dips,
              dipsWeek: c.dipsWeek,
              ...(c.maxes ? { maxes: mx[c.maxes] } : {}),
            })
        )
      )
    }
  }

  // Blokovi iz šablona + ručni.
  const blockPool = collectCandidates().map((c) => c.spec)
  const uniq = new Map<string, BlockSpec>()
  for (const b of blockPool) uniq.set(canonicalJson(b), b)
  const pool = [...uniq.values()]
  const dipsOrPull = pool.filter((b) =>
    blockItems(b).some(
      (i) =>
        isDipsFamily(i.exercise) ||
        getExercise(i.exercise).family === "zgib" ||
        ["burpi", "burpi_sa_sklekom", "polu_burpi", "chin_up"].includes(
          i.exercise
        )
    )
  )
  const subBlockCtxs = [
    { elbow: "L0", dips: "P0", dipsWeek: 0, maxes: "golden" },
    { elbow: "L1", dips: "P1", dipsWeek: 1, maxes: "golden" },
    { elbow: "L2", dips: "P2", dipsWeek: 2, maxes: "noP" },
    { elbow: "L2", dips: "P3", dipsWeek: 0, maxes: "golden" },
    { elbow: "L3", dips: "P4", dipsWeek: 0, maxes: "golden" },
    { elbow: "L4", dips: "P4", dipsWeek: 3, maxes: "smallZ" },
  ] as const
  const subBlockV: Vec<unknown>[] = []
  for (const spec of pickEvenGlobal(dipsOrPull, 60)) {
    for (const c of subBlockCtxs) {
      subBlockV.push(
        vec(
          `substituteBlock ${spec.kind} ${blockItems(spec)
            .map((i) => i.exercise)
            .join("+")} ${c.elbow}/${c.dips} w${c.dipsWeek} ${c.maxes}`,
          { spec, ctx: c },
          () =>
            substituteBlock(spec, {
              elbow: c.elbow,
              dips: c.dips,
              dipsWeek: c.dipsWeek,
              maxes: mx[c.maxes],
            })
        )
      )
    }
  }
  const prohibitV: Vec<unknown>[] = []
  for (const spec of pickEvenGlobal(pool, 70)) {
    for (const phase of ELBOW_PHASES) {
      for (const elbowWeek of [0, 3]) {
        prohibitV.push(
          vec(
            `prohibitBlock ${spec.kind} ${blockItems(spec)
              .map((i) => i.exercise)
              .join("+")} ${phase} w${elbowWeek}`,
            { spec, phase, elbowWeek },
            () => prohibitBlock(spec, elbowParams(phase), elbowWeek)
          )
        )
      }
    }
  }
  const pullRest = pool.filter(
    (b) =>
      "rest" in b &&
      blockItems(b).some((i) => getExercise(i.exercise).pattern === "vuca")
  )
  const noMinV: Vec<unknown>[] = []
  const minRestSpecs: BlockSpec[] = [
    {
      kind: "ravne",
      sets: 4,
      item: it("zgib", { pct: 0.4 }),
      rest: { kind: "minimalna" },
    },
    {
      kind: "silazne",
      from: 0.5,
      to: 0.3,
      item: it("zgib"),
      rest: { kind: "minimalna" },
    },
    {
      kind: "ravne",
      sets: 4,
      item: it("sklek", { pct: 0.4 }),
      rest: { kind: "minimalna" },
    },
    {
      kind: "piramida_puna",
      peak: { pct: 0.3 },
      items: [it("zgib")],
      rest: { kind: "auto" },
    },
    {
      kind: "kruzni",
      rounds: 3,
      items: [it("zgib", { pct: 0.3 })],
      rest: { kind: "auto" },
    },
    {
      kind: "talas",
      groups: [3],
      pcts: [0.3],
      items: [it("zgib")],
      rest: { perRepSec: 5 },
    },
  ]
  for (const spec of [...pickEvenGlobal(pullRest, 24), ...minRestSpecs]) {
    for (const template of [undefined, "zimski", "beast"] as const) {
      noMinV.push(
        vec(
          `noMinimalPullRest ${spec.kind} ${template ?? "bez šablona"}`,
          { spec, template: template ?? null },
          () => noMinimalPullRest(spec, template)
        )
      )
    }
  }

  // Projekcija faza.
  const calendar = (elbowMode: boolean, tpl: TemplateId = "letnji") =>
    cycleCalendar({
      goal: TEMPLATE_GOAL[tpl],
      template: tpl,
      startDate: START_DATE,
      elbowMode,
    }).map((w) => ({ weekStart: w.startDate, weekKind: w.weekKind }))
  const calEl = calendar(true)
  const calNo = calendar(false)
  const histories: [string, PhaseHistoryEntry[]][] = [
    ["bez istorije", []],
    [
      "L1 od 2026-12-07",
      [{ kind: "L", phase: "L1", effectiveFrom: "2026-12-07" }],
    ],
    [
      "L i P promene",
      [
        { kind: "L", phase: "L2", effectiveFrom: "2026-12-14" },
        { kind: "P", phase: "P3", effectiveFrom: "2026-12-21" },
      ],
    ],
    [
      "isti dan dva unosa",
      [
        { kind: "L", phase: "L1", effectiveFrom: "2026-12-14" },
        { kind: "L", phase: "L3", effectiveFrom: "2026-12-14" },
      ],
    ],
    ["nazad", [{ kind: "L", phase: "L0", effectiveFrom: "2027-01-04" }]],
  ]
  const projV: Vec<unknown>[] = []
  const tableV: Vec<unknown>[] = []
  const phasesAtV: Vec<unknown>[] = []
  for (const [hname, history] of histories) {
    for (const [sname, start] of [
      ["L0P0", { elbow: "L0", dips: "P0" }],
      ["L2P1", { elbow: "L2", dips: "P1" }],
      ["L4P4", { elbow: "L4", dips: "P4" }],
    ] as const) {
      const pin = {
        start,
        trainingStart: addDays(START_DATE, 7),
        history,
        calendar: calEl,
      }
      tableV.push(
        vec(`projectionTable ${sname} ${hname}`, pin, () =>
          projectionTable(pin)
        )
      )
      const pinNoCal = { start, trainingStart: addDays(START_DATE, 7), history }
      for (let i = 0; i < 12; i++) {
        const date = addDays(START_DATE, i * 7 + (i % 3))
        projV.push(
          vec(`projectPhases ${sname} ${hname} ${date}`, { ...pin, date }, () =>
            projectPhases(pin, date)
          )
        )
        if (i % 2 === 0)
          projV.push(
            vec(
              `projectPhases bez kalendara ${sname} ${hname} ${date}`,
              { ...pinNoCal, date },
              () => projectPhases(pinNoCal, date)
            )
          )
        phasesAtV.push(
          vec(
            `phasesAt ${sname} ${hname} ${date}`,
            { start, history, date },
            () => phasesAt(start, history, date)
          )
        )
      }
    }
  }
  projV.push(
    vec(
      "projectPhases neispravan trainingStart",
      {
        start: { elbow: "L0", dips: "P0" },
        trainingStart: "xx",
        history: [],
        date: START_DATE,
      },
      () =>
        projectPhases(
          {
            start: { elbow: "L0", dips: "P0" },
            trainingStart: "xx",
            history: [],
          },
          START_DATE
        )
    )
  )
  void calNo

  // Politika: phasesFor / scheduleOptions / minEmom / transformDay nad pravim danima šablona.
  const policyV: Vec<unknown>[] = []
  for (const tpl of TEMPLATES) {
    const weeks = getTemplate(tpl)
    const cal = calendar(true, tpl)
    for (const [sname, start] of [
      ["L0P0", { elbow: "L0", dips: "P0" }],
      ["L2P2", { elbow: "L2", dips: "P2" }],
      ["L4P4", { elbow: "L4", dips: "P4" }],
    ] as const) {
      const policyInput = {
        elbowMode: true,
        startPhases: start,
        maxes: mx.golden,
        trainingStart: addDays(START_DATE, 7),
        calendar: cal,
      }
      const policy = elbowPolicyFactory(policyInput, [])
      for (const [wi, kind, tw] of [
        [1, "trening", weeks[0]],
        [4, "lakat_deload", weeks[3]],
        [weeks.length + 1, "trening", weeks[weeks.length - 1]],
      ] as const) {
        const weekStart = cal[wi]?.weekStart ?? addDays(START_DATE, 7 * wi)
        const wctx: ElbowWeekContext = {
          template: tpl,
          weekIndex: wi,
          weekKind: kind,
          templateWeek: tw.index,
          trainingOrdinal: wi - 1,
          weekStart,
        }
        const phases = policy.phasesFor(wctx, weekStart)
        policyV.push(
          vec(
            `policy.phasesFor ${tpl} ${sname} w${wi} ${kind}`,
            { policyInput, week: wctx, date: weekStart },
            () => policy.phasesFor(wctx, weekStart)
          )
        )
        policyV.push(
          vec(
            `policy.scheduleOptions ${tpl} ${sname} w${wi} ${kind}`,
            { policyInput, week: wctx, phases },
            () => policy.scheduleOptions(wctx, phases)
          )
        )
        for (const d of tw.days.slice(0, 4)) {
          const dctx: ElbowDayContext = {
            ...wctx,
            date: weekStart,
            weekday: weekdayOf(weekStart),
            role: d.role,
            slot: d.priority,
            templateDay: d.day,
            phases: phases as ElbowPhases,
          }
          policyV.push(
            vec(
              `policy.transformDay+minEmom ${tpl} ${sname} w${wi} ${kind} dan${d.day}`,
              { policyInput, ctx: dctx, day: d },
              () => ({
                day: policy.transformDay(d, dctx),
                minEmomIntervalSec: policy.minEmomIntervalSec(dctx),
              })
            )
          )
        }
      }
    }
  }

  // Pravilo bola.
  const classify: Vec<unknown>[] = []
  for (const during of [null, 0, 2, 3, 4, 5, 6] as const) {
    for (const nextDay of [null, 0, 2, 3, 4, 5, 6, 8] as const) {
      classify.push(
        vec(
          `classifyTraining(${during}, ${nextDay})`,
          { during, nextDay },
          () => classifyTraining(during, nextDay)
        )
      )
    }
  }
  const logSets: [string, PainLogEntry[]][] = [
    ["prazno", []],
    ["tri treninga ok", trainings(3, 2, 2)],
    [
      "mešani izvori",
      [
        ...trainings(2, 2, 2, "zgib"),
        ...trainings(2, 3, 3, "propadanje").map((l) => ({
          ...l,
          id: `p${l.id}`,
          planDayId: `p${l.planDayId}`,
        })),
        pl("n", "nn", "2026-12-01", "tokom", 5, null),
      ],
    ],
    [
      "obe ruke",
      [
        pl("a", "d", "2026-11-23", "tokom", 2, null, "levi"),
        pl("b", "d", "2026-11-23", "tokom", 4, null, "desni", "unutra"),
        pl("c", "d", "2026-11-23", "sutradan", 1),
      ],
    ],
    [
      "isti dan dva treninga",
      [
        pl("a", "d1", "2026-11-23", "tokom", 3),
        pl("b", "d2", "2026-11-23", "tokom", 3),
        pl("c", "d2", "2026-11-24", "sutradan", 6),
      ],
    ],
    ["neispravan skor", [pl("a", "d", "2026-11-23", "tokom", 12)]],
  ]
  const pains: Vec<unknown>[] = []
  const worst: Vec<unknown>[] = []
  for (const [name, logs] of logSets) {
    for (const kind of ["L", "P"] as const) {
      pains.push(
        vec(`trainingPains ${name} ${kind}`, { logs, kind }, () =>
          trainingPains(logs, kind)
        )
      )
      worst.push(
        vec(`worstTraining ${name} ${kind}`, { logs, kind }, () =>
          worstTraining(trainingPains(logs, kind))
        )
      )
    }
  }
  worst.push(
    vec("worstTraining prazno", { logs: [], kind: "L" }, () =>
      worstTraining([])
    )
  )

  const sections = {
    pullCapFor: pullCap,
    azAllowed: az,
    fullDipsAllowed: fullDips,
    byWeek: byWeekV,
    exerciseVolume: volume,
    capFor: capV,
    floorPct: floorV,
    elbowCapPct: capPctV,
    elbowRestFactor: restF,
    substituteItem: subItemV,
    substituteBlock: subBlockV,
    prohibitBlock: prohibitV,
    noMinimalPullRest: noMinV,
    projectPhases: projV,
    projectionTable: tableV,
    phasesAt: phasesAtV,
    policy: policyV,
    classifyTraining: classify,
    trainingPains: pains,
    worstTraining: worst,
    proposePhase: proposePhaseVectors(),
  }
  for (const v of Object.values(sections))
    for (const c of v)
      if (
        c.error &&
        c.error.type !== "EngineError" &&
        c.error.type !== "RangeError"
      )
        engineErrors.push({
          file: "parity/elbow.json",
          code: c.error.code ?? null,
          type: c.error.type,
        })
  emit(
    "parity/elbow.json",
    {
      description:
        "Lakat modul: tabele L0–L4 / P0–P4, zamene, zabrane, modifikatori, projekcija faza, politika i pravilo bola. maxes u env/ctx = ime iz maxSets.",
      maxSets: mx,
      tables: {
        ELBOW_PHASE_TABLE,
        DIPS_PHASE_TABLE,
        GRIP_SUBSTITUTIONS,
        NARROW_INCLINE,
        NARROW_PUSHUP,
        DEFAULT_START_PHASES,
        PAIN_RULE,
        PAIN_MOMENTS,
      },
      constants: {
        PHASE_MIN_WEEKS,
        PHASE_MIN_DAYS,
        MAX_WEEKLY_GROWTH,
        MIN_VOLUME_FACTOR,
        ELBOW_DELOAD_PHASE,
        EMOM_ONLY_UNTIL,
        L3_TOP_LIMIT,
        PULL_MIN_REST_SEC,
        BAND_PULL_BELOW,
        ELBOW_DELOAD_EVERY,
      },
      sections,
    },
    Object.values(sections).reduce((a, v) => a + v.length, 0)
  )
}

function pickEvenGlobal<T>(arr: T[], n: number): T[] {
  return arr.length <= n
    ? arr
    : Array.from({ length: n }, (_, i) => arr[Math.floor((i * arr.length) / n)])
}

// @@SECTIONS@@

// ---------------------------------------------------------------------------
// Glavni tok
// ---------------------------------------------------------------------------

function main(): void {
  const outDir = parseOut()
  exportCycles()
  exportUnits()
  exportCanonical()
  exportGolden()
  exportCatalog()
  exportTemplates()
  exportBases()
  exportAbsHiit()
  exportBlocks()
  exportSchedule()
  exportElbow()
  writeAll(outDir)
}

function writeAll(outDir: string): void {
  const manifestPath = path.join(outDir, "manifest.json")
  // Stari fajlovi iz prethodnog manifesta koji se više ne generišu se brišu (ništa drugo u folderu se ne dira).
  if (existsSync(manifestPath)) {
    try {
      const old = JSON.parse(readFileSync(manifestPath, "utf8")) as {
        files?: { path: string }[]
      }
      for (const f of old.files ?? [])
        if (!emitted.has(f.path))
          rmSync(path.join(outDir, f.path), { force: true })
    } catch {
      /* neispravan stari manifest se prepisuje */
    }
  }
  const files = [...emitted.entries()]
    .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
    .map(([rel, e]) => ({
      path: rel,
      cases: e.cases,
      bytes: Buffer.byteLength(e.content, "utf8"),
      sha256: createHash("sha256").update(e.content, "utf8").digest("hex"),
    }))
  const manifest = {
    format: FIXTURE_FORMAT,
    generator: GENERATOR,
    tsEngineVersion: TS_ENGINE_VERSION,
    tsEngineCommit: gitCommit(),
    totalCases: files.reduce((a, f) => a + f.cases, 0),
    files,
    skipped,
    engineErrors,
  }
  for (const [rel, e] of emitted) {
    const p = path.join(outDir, rel)
    mkdirSync(path.dirname(p), { recursive: true })
    writeFileSync(p, e.content, "utf8")
  }
  mkdirSync(outDir, { recursive: true })
  writeFileSync(manifestPath, serialize(manifest, true), "utf8")
  console.log(
    `Izvezeno ${files.length} fajlova, ${manifest.totalCases} slučajeva → ${outDir}`
  )
  void sha256Hex
}

main()

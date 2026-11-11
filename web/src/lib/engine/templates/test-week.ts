// Test nedelja (Sistem 2.2, 2.3), retest (9.5) i lakat varijanta (PRD F2.6, Sistem 13.3).

import { MINIMUMS, RIR_BONUS } from "../bases"
import { EngineError } from "../errors"
import { getExercise } from "../exercises"
import {
  type BlockSpec,
  type ExerciseCode,
  type Goal,
  SCHEDULE_DAYS,
  type Schedule,
  type ScheduleDay,
  type TestCode,
  type TestDaySpec,
  type TestProtocol,
} from "../types"

export interface TestDef {
  code: TestCode
  exercise: ExerciseCode
  protocol: TestProtocol
  /** Kratak naziv za naslov dana. */
  name: string
  paused?: boolean
  intervalSec?: number
  perLeg?: boolean
  /** Vuča: u lakat varijanti se testira sa 2 u rezervi. */
  pull?: boolean
}

/** Sistem 2.1, 2.3 (beep: Z 60s, S 30s, P 45s). */
export const TEST_DEFS: Readonly<Record<TestCode, TestDef>> = {
  AZ: { code: "AZ", exercise: "apsolutni_zgib", protocol: "max", name: "apsolutni zgib", pull: true },
  Z: { code: "Z", exercise: "zgib", protocol: "max", name: "zgib", pull: true },
  Zs: { code: "Zs", exercise: "zgib", protocol: "max", name: "zgib sa zastajanjem", paused: true, pull: true },
  N: { code: "N", exercise: "neutralni_zgib", protocol: "max", name: "neutralni zgib", pull: true },
  Ns: { code: "Ns", exercise: "neutralni_zgib", protocol: "max", name: "neutralni zgib sa zastajanjem", paused: true, pull: true },
  A: { code: "A", exercise: "australijski_zgib", protocol: "max", name: "australijski zgib", pull: true },
  P: { code: "P", exercise: "propadanje", protocol: "max", name: "propadanje" },
  Ps: { code: "Ps", exercise: "propadanje", protocol: "max", name: "propadanje sa zastajanjem", paused: true },
  S: { code: "S", exercise: "sklek", protocol: "max", name: "sklek" },
  B: { code: "B", exercise: "bugarski_cucanj", protocol: "max_60s", name: "bugarski čučanj", perLeg: true },
  BUR: { code: "BUR", exercise: "burpi", protocol: "max_60s", name: "burpi" },
  BEEP_Z: { code: "BEEP_Z", exercise: "zgib", protocol: "beep", name: "beep zgib", intervalSec: 60, pull: true },
  BEEP_S: { code: "BEEP_S", exercise: "sklek", protocol: "beep", name: "beep sklek", intervalSec: 30 },
  BEEP_P: { code: "BEEP_P", exercise: "propadanje", protocol: "beep", name: "beep propadanje", intervalSec: 45 },
  P_GUMA: { code: "P_GUMA", exercise: "propadanje_guma", protocol: "max", name: "propadanje sa gumom" },
}

/** Sistem 2.2 / 9.5: dani 1–6, dan 7 odmor. Burpi (BUR) ide na dan 3 (D21-engine). */
const NORMAL_DAYS: readonly TestCode[][] = [
  ["AZ", "P", "A"],
  ["Z", "Ps"],
  ["Zs", "B"],
  ["Ns", "S"],
  ["N", "BEEP_P"],
  ["BEEP_Z", "BEEP_S"],
]

/** Lakat varijanta (PRD F2.6): ne testira se AZ, Zs, Ns, P, Ps, beep Z, beep P. */
export const ELBOW_EXCLUDED_TESTS: readonly TestCode[] = [
  "AZ",
  "Zs",
  "Ns",
  "P",
  "Ps",
  "BEEP_Z",
  "BEEP_P",
]

/** Uputstvo za test (PRD F2.1). */
export function testInstructions(code: TestCode, opts: { rir?: number } = {}): string {
  const def = TEST_DEFS[code]
  const ex = getExercise(def.exercise).name
  const parts: string[] = []
  if (def.protocol === "beep") {
    parts.push(
      `${ex}, beep test: EMOM ${def.intervalSec}s. U 1. intervalu 1 ponavljanje, u 2. 2, u 3. 3 i tako dalje, svaki interval jedno više dok ne propustiš seriju. Rezultat = poslednji nivo koji si uspešno završio.`
    )
  } else if (def.protocol === "max_60s") {
    parts.push(
      def.perLeg
        ? `${ex}: MAX za 60s, posebno leva i desna noga. Upiši slabiju nogu.`
        : `${ex}: MAX za 60s.`
    )
  } else if (opts.rir !== undefined) {
    parts.push(
      `${ex}: 1 serija do tehničkog otkaza sa ${opts.rir} ponavljanja u rezervi${def.paused ? ", dozvoljeno zastajanje" : ", bez zastajanja"}. Upiši koliko si uradio, aplikacija dodaje ${opts.rir}.`
    )
  } else {
    parts.push(
      `${ex}: 1 × MAX ${def.paused ? "sa zastajanjem (dozvoljeno višenje)" : "bez zastajanja"}.`
    )
  }
  if (code === "AZ") parts.push("Ako je manje od 5 ili ne želiš, upiši 0 (plan bez apsolutnog zgiba).")
  const min = MINIMUMS[code]
  if (min !== undefined && def.protocol === "max") {
    parts.push(`Ako uradiš manje od ${min}, ponovi test sa gumom i upiši oznaku gume (ista guma ide kroz ceo ciklus).`)
  }
  return parts.join(" ")
}

function testBlock(code: TestCode, rir?: number): BlockSpec {
  const def = TEST_DEFS[code]
  return {
    kind: "test",
    test: code,
    exercise: def.exercise,
    protocol: def.protocol,
    ...(def.intervalSec !== undefined ? { intervalSec: def.intervalSec } : {}),
    ...(def.paused ? { paused: true } : {}),
    ...(def.perLeg ? { perLeg: true } : {}),
    ...(rir !== undefined ? { rir } : {}),
    text: testInstructions(code, rir === undefined ? {} : { rir }),
  }
}

function testDay(day: number, tests: TestCode[], rirFor: (c: TestCode) => number | undefined, weekday?: ScheduleDay): TestDaySpec {
  return {
    day,
    ...(weekday ? { weekday } : {}),
    dayType: "test",
    title: `Testovi: ${tests.map((t) => TEST_DEFS[t].name).join(", ")}`,
    tests,
    blocks: tests.map((t) => testBlock(t, rirFor(t))),
  }
}

function restDay(day: number, kind: "test" | "retest", weekday?: ScheduleDay): TestDaySpec {
  const text =
    kind === "retest"
      ? "Odmor. Proveri rezultate i zaključaj nove maxeve (sledeći ciklus)."
      : "Odmor. Proveri rezultate i zaključaj maxeve."
  return {
    day,
    ...(weekday ? { weekday } : {}),
    dayType: "odmor",
    title: "Odmor",
    tests: [],
    blocks: day === 7 ? [{ kind: "tekst", text }] : [],
  }
}

export interface TestWeekOptions {
  kind: "test" | "retest"
  /** Test nedelja: cilj ciklusa (BUR samo za izdržljivost, PRD F2.5). */
  goal?: Goal
  /** Retest: sledeći planirani cilj (BUR samo ako je izdržljivost, PRD F3.3). */
  nextGoal?: Goal
  elbowMode?: boolean
  /** Obavezan u lakat varijanti: testovi idu samo na upper slotove. */
  schedule?: Schedule
}

/** Da li je dan rasporeda `a` neposredno pre `b` (sa prelazom ned → pon). */
function consecutive(a: number, b: number): boolean {
  return (a + 1) % 7 === b || (b + 1) % 7 === a
}

/**
 * Lakat raspodela (PRD F2.6, D21-engine): vuča (Z, A, N, sa 2 u rezervi) ide redom po upper slotovima
 * (Z na slot 1), S na slot 1, B i BUR na slot 2, beep S na poslednji slot. Ostali dani su odmor.
 * Dva dana sa testom vuče nikad nisu zaredom (inače `EngineError`).
 */
function elbowWeek(schedule: Schedule, includeBurpi: boolean, kind: "test" | "retest"): TestDaySpec[] {
  const slots = SCHEDULE_DAYS.map((d, i) => ({ d, i })).filter(({ d }) => schedule[d] === "upper")
  const k = slots.length
  if (k === 0) throw new EngineError("invalid_schedule", "Raspored nema upper dan za testove")
  const byslot: TestCode[][] = slots.map(() => [])
  const pull: TestCode[] = ["Z", "A", "N"]
  pull.forEach((t, i) => byslot[i % k].push(t))
  byslot[0].push("S")
  const mid = Math.min(1, k - 1)
  byslot[mid].push("B")
  if (includeBurpi) byslot[mid].push("BUR")
  byslot[k - 1].push("BEEP_S")

  const pullDays = slots.filter((_, si) => byslot[si].some((t) => TEST_DEFS[t].pull)).map((s) => s.i)
  for (let a = 0; a < pullDays.length; a++) {
    for (let b = a + 1; b < pullDays.length; b++) {
      if (consecutive(pullDays[a], pullDays[b])) {
        throw new EngineError(
          "invalid_schedule",
          `Testovi vuče bi bili dva dana zaredom (${SCHEDULE_DAYS[pullDays[a]]}, ${SCHEDULE_DAYS[pullDays[b]]})`
        )
      }
    }
  }

  const rir = (c: TestCode) => (TEST_DEFS[c].pull ? RIR_BONUS : undefined)
  return SCHEDULE_DAYS.map((d, i) => {
    const si = slots.findIndex((s) => s.d === d)
    return si >= 0 ? testDay(i + 1, byslot[si], rir, d) : restDay(i + 1, kind, d)
  })
}

/**
 * Test nedelja ili retest (7 dana). Normalna varijanta: Sistem 2.2 (retest 9.5 ima isti redosled).
 * Burpi 60s se dodaje samo ako je (sledeći) cilj izdržljivost. Lakat varijanta: PRD F2.6.
 */
export function getTestWeek(opts: TestWeekOptions): TestDaySpec[] {
  const goal = opts.kind === "retest" ? opts.nextGoal : opts.goal
  const includeBurpi = goal === "izdrzljivost"
  if (opts.elbowMode) {
    if (!opts.schedule) {
      throw new EngineError("invalid_spec", "Lakat test nedelja traži raspored")
    }
    return elbowWeek(opts.schedule, includeBurpi, opts.kind)
  }
  const days = NORMAL_DAYS.map((tests, i) =>
    testDay(i + 1, i === 2 && includeBurpi ? [...tests, "BUR"] : [...tests], () => undefined)
  )
  return [...days, restDay(7, opts.kind)]
}

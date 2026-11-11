// Efektivni maxevi: testirani, izvedeni, RIR korigovani, preneti (Sistem 2.4, 3, 13.3; PRD F2.4–F2.6).

import { ceilSafe } from "./formula"
import type { EffectiveMax, MaxTable, TemplateId, TestCode } from "./types"

export interface TestInput {
  code: TestCode
  /** Upisani rezultat; null = nije testirano. */
  value: number | null
  /** Oznaka gume (PRD F2.4). */
  band?: string | null
  /** Prenet iz retesta prethodnog ciklusa: vrednost je već efektivna (DB `prenet`). */
  carried?: boolean
}

export interface ResolveOptions {
  template: TemplateId
  elbowMode?: boolean
  /** Stari efektivni maxevi: u lakat režimu, ako vuča nije mogla da se testira, koristi se ⌈0.8 × stari⌉ (Sistem 13.3). */
  previous?: Partial<Record<TestCode, number>>
}

export interface BandRequirement {
  code: TestCode
  value: number
  min: number
}

export interface ResolvedMaxes {
  values: MaxTable
  /** Plan "bez apsolutnog zgiba" (AZ < 5, prazno, ili lakat režim). */
  bezAZ: boolean
  /** Beast bez BUR: burpi u EMOM-u je fiksno `BUR_FALLBACK_REPS`. */
  burFallback: boolean
  /** Lakat režim bez P: P0 sa zamenama od S (PRD F2.6). */
  noDipsMax: boolean
  /** Uneti testovi koji se ne koriste (lakat varijanta test nedelje). */
  ignored: TestCode[]
  /** Obavezne baze bez vrednosti. */
  missing: TestCode[]
  /** Baze ispod minimuma bez gume: traže ponovni test sa gumom. */
  bandRetest: BandRequirement[]
}

/** PRD F2.5: izvedeni maxevi (Ns se ne koristi). */
export const DERIVATIONS: ReadonlyArray<{
  code: TestCode
  from: TestCode
  factor: number
}> = [
  { code: "N", from: "Z", factor: 0.8 },
  { code: "Zs", from: "Z", factor: 1.1 },
  { code: "Ps", from: "P", factor: 1.2 },
]

/** PRD F2.5: Beast EMOM sa burpijem bez BUR testa. */
export const BUR_FALLBACK_REPS = 5

/** AZ ispod ovoga = plan bez apsolutnog zgiba (PRD F2.5). */
export const AZ_MIN = 5

/** Sistem 2.4 / PRD F2.4: ispod minimuma se traži ponovni test sa gumom. */
export const MINIMUMS: Readonly<Partial<Record<TestCode, number>>> = {
  Z: 5,
  Zs: 5,
  N: 5,
  P: 5,
  S: 15,
  A: 10,
}

/** Sistem 13.3: test do tehničkog otkaza sa 2 u rezervi, upisuje se rezultat + 2. */
export const RIR_BONUS = 2
/** Lakat režim: baze koje se testiraju sa 2 u rezervi (PRD F2.6; P samo ako se testira u P4, Sistem 13.6). */
export const RIR_CODES: readonly TestCode[] = ["Z", "N", "A", "P"]
/** Lakat režim: ne testira se (PRD F2.6). */
export const ELBOW_NOT_TESTED: readonly TestCode[] = [
  "AZ",
  "Zs",
  "Ns",
  "Ps",
  "BEEP_Z",
  "BEEP_P",
]
/** Sistem 13.3: ako ni test sa rezervom ne ide, stari max × 0.8. */
export const ELBOW_FALLBACK_FACTOR = 0.8
const ELBOW_FALLBACK_CODES: readonly TestCode[] = ["Z", "N", "A"]

const REQUIRED: readonly TestCode[] = ["Z", "A", "P", "S", "B"]

/** Redosled testova (Sistem 2.2): normalna i lakat varijanta (PRD F2.6). */
export function testedCodes(opts: {
  elbowMode?: boolean
  includeBurpi?: boolean
}): TestCode[] {
  const normal: TestCode[] = [
    "AZ",
    "P",
    "A",
    "Z",
    "Ps",
    "Zs",
    "B",
    "Ns",
    "S",
    "N",
    "BEEP_P",
    "BEEP_Z",
    "BEEP_S",
  ]
  const list = opts.elbowMode
    ? normal.filter((c) => c !== "P" && !ELBOW_NOT_TESTED.includes(c))
    : normal
  return opts.includeBurpi ? [...list, "BUR"] : list
}

function assertValue(code: TestCode, v: number): void {
  if (!Number.isInteger(v) || v < 0 || v > 500) {
    throw new RangeError(
      `Rezultat ${code} mora biti ceo broj 0–500, dobijeno ${v}`
    )
  }
}

/** Baze ispod minimuma (Sistem 2.4) za koje nije upisana guma. */
export function bandRetestRequired(
  tests: readonly TestInput[],
  opts: { elbowMode?: boolean } = {}
): BandRequirement[] {
  const out: BandRequirement[] = []
  for (const t of tests) {
    const min = MINIMUMS[t.code]
    if (min === undefined || t.value === null || t.band) continue
    if (opts.elbowMode && ELBOW_NOT_TESTED.includes(t.code)) continue
    const value =
      opts.elbowMode && !t.carried && RIR_CODES.includes(t.code)
        ? t.value + RIR_BONUS
        : t.value
    if (value < min) out.push({ code: t.code, value, min })
  }
  return out
}

/** Izvedena baza: ⌈factor × from⌉, guma se nasleđuje. */
export function deriveMax(
  code: TestCode,
  from: EffectiveMax,
  factor: number
): EffectiveMax {
  return {
    code,
    value: ceilSafe(factor * from.value),
    source: "izvedeno",
    raw: null,
    band: from.band,
    derivedFrom: from.code,
    factor,
  }
}

/** Efektivni maxevi za računanje (PRD F2.4–F2.6). */
export function resolveMaxes(
  tests: readonly TestInput[],
  opts: ResolveOptions
): ResolvedMaxes {
  const elbow = opts.elbowMode ?? false
  const values: MaxTable = {}
  const ignored: TestCode[] = []
  const seen = new Set<TestCode>()

  for (const t of tests) {
    if (seen.has(t.code)) throw new RangeError(`Dupli test: ${t.code}`)
    seen.add(t.code)
    if (t.value === null) continue
    assertValue(t.code, t.value)
    if (elbow && ELBOW_NOT_TESTED.includes(t.code)) {
      ignored.push(t.code)
      continue
    }
    const band = t.band ? t.band : null
    if (t.carried) {
      values[t.code] = {
        code: t.code,
        value: t.value,
        source: "prenet",
        raw: t.value,
        band,
      }
    } else if (elbow && RIR_CODES.includes(t.code)) {
      values[t.code] = {
        code: t.code,
        value: t.value + RIR_BONUS,
        source: "rir_korigovano",
        raw: t.value,
        band,
      }
    } else {
      values[t.code] = {
        code: t.code,
        value: t.value,
        source: "testirano",
        raw: t.value,
        band,
      }
    }
  }

  // Lakat: vuča koja nije mogla da se testira → ⌈0.8 × stari max⌉ (Sistem 13.3).
  if (elbow && opts.previous) {
    for (const code of ELBOW_FALLBACK_CODES) {
      const old = opts.previous[code]
      if (values[code] || old === undefined) continue
      assertValue(code, old)
      values[code] = {
        code,
        value: ceilSafe(ELBOW_FALLBACK_FACTOR * old),
        source: "izvedeno",
        raw: null,
        band: null,
        derivedFrom: code,
        factor: ELBOW_FALLBACK_FACTOR,
      }
    }
  }

  // Izvedeni (PRD F2.5), redom: N i Zs iz Z, Ps iz P.
  for (const d of DERIVATIONS) {
    const from = values[d.from]
    if (values[d.code] || !from) continue
    values[d.code] = deriveMax(d.code, from, d.factor)
  }

  const az = values.AZ
  const bezAZ = elbow || !az || az.value < AZ_MIN
  const burFallback = opts.template === "beast" && !values.BUR
  const noDipsMax = elbow && !values.P
  const missing = REQUIRED.filter(
    (c) => !values[c] && !(c === "P" && noDipsMax)
  )
  const bandRetest = bandRetestRequired(tests, { elbowMode: elbow })

  return { values, bezAZ, burFallback, noDipsMax, ignored, missing, bandRetest }
}

/** Pomoćna za testove i šablone: tabela maxeva iz prostih brojeva (sve `testirano`). */
export function maxTable(
  input: Partial<Record<TestCode, number>>,
  bands: Partial<Record<TestCode, string>> = {}
): MaxTable {
  const out: MaxTable = {}
  for (const [code, value] of Object.entries(input) as [TestCode, number][]) {
    out[code] = {
      code,
      value,
      source: "testirano",
      raw: value,
      band: bands[code] ?? null,
    }
  }
  return out
}

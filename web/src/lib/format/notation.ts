import { DERIVATIONS } from "@/lib/engine/bases"
import { EXERCISES } from "@/lib/engine/exercises"
import { TEST_DEFS } from "@/lib/engine/templates/test-week"
import { MAX_SOURCE_LABEL } from "./labels"
import type {
  BlockKind,
  BlockMeta,
  DipsPhase,
  ElbowPhase,
  GeneratedBlock,
  GeneratedItem,
  MaxSource,
  SetFormula,
  TestCode,
} from "@/lib/engine/types"

export * from "./labels"

// Prikaz notacije plana (PRD F4.4, F4.5). Samo formatira sačuvane brojeve; ništa se ne računa
// ponovo (F3.7). Uvozi samo podatke engine-a (nazivi, izvođenja), bez generatora.

/** Blok bez stavki + stavke (radi i za `PlanBlockView` sa id-jevima). */
export type BlockLike = Omit<GeneratedBlock, "items"> & {
  items: readonly GeneratedItem[]
}

// ---------------------------------------------------------------------------
// Nazivi
// ---------------------------------------------------------------------------

export function exerciseName(code: string): string {
  return (EXERCISES as Record<string, { name: string }>)[code]?.name ?? code
}

function capitalize(s: string): string {
  return s ? s[0].toUpperCase() + s.slice(1) : s
}

/** Naziv testa na srpskom ("Zgib sa zastajanjem"). */
export function testName(code: TestCode): string {
  return capitalize(TEST_DEFS[code]?.name ?? code)
}

/** Kratka oznaka baze za formulu (Sistem 2.1: Z, Zs, beep Z…). */
export function baseLabel(code: TestCode): string {
  switch (code) {
    case "BEEP_Z":
      return "beep Z"
    case "BEEP_S":
      return "beep S"
    case "BEEP_P":
      return "beep P"
    case "P_GUMA":
      return "P guma"
    default:
      return code
  }
}

const BLOCK_KIND_LABEL: Partial<Record<BlockKind, string>> = {
  ravne: "Ravne serije",
  top_backoff: "Top serija + back-off",
  superset: "Superset",
  kompleks: "Kompleks",
  silazne: "Silazne serije",
  piramida_silazna: "Silazna piramida",
  piramida_puna: "Puna piramida",
  lestvica: "Lestvica",
  emom: "EMOM",
  talas: "Talas",
  tempo: "Tempo",
  myo: "Myo",
  jr: "JR",
  ladder: "Ladder",
  kruzni: "Kružni",
  active_rest: "Active rest",
  abs: "ABS",
  hiit: "HIIT",
  tekst: "Napomena",
  test: "Test",
  th_bh: "Serije sa izdržajem",
  penalty: "Penalty serije",
}

/** Naslov bloka: natpis iz plana ili naziv vrste (ravne serije nemaju natpis). */
export function blockTitle(block: Pick<BlockLike, "label" | "kind">): string {
  return block.label ?? BLOCK_KIND_LABEL[block.kind] ?? block.kind
}

// ---------------------------------------------------------------------------
// Brojevi
// ---------------------------------------------------------------------------

/** 0.6 → "60%", 0.128 → "12.8%" (najviše 1 decimala). */
export function pctLabel(p: number): string {
  const v = Math.round(p * 1000) / 10
  return `${Number.isInteger(v) ? v : v.toFixed(1)}%`
}

export function secLabel(sec: number): string {
  return `${sec}s`
}

function isArithmetic(xs: readonly number[]): number | null {
  if (xs.length < 2) return null
  const step = xs[1] - xs[0]
  if (step === 0) return null
  for (let i = 2; i < xs.length; i++)
    if (xs[i] - xs[i - 1] !== step) return null
  return step
}

/** Uzastopni isti brojevi: [[vrednost, broj], …]. */
function runs(xs: readonly number[]): [number, number][] {
  const out: [number, number][] = []
  for (const x of xs) {
    const last = out[out.length - 1]
    if (last && last[0] === x) last[1]++
    else out.push([x, 1])
  }
  return out
}

/** Najmanje dužine za "…" notaciju (kraće šeme se pišu sa "/", F4.5: `30 / 27 / 24 / 21 / 18`). */
const ELLIPSIS_MIN = 6

/**
 * Šema ponavljanja (F4.5): `1…14…1` (puna piramida), `15…1` (silazna), `1…17` (lestvica),
 * `2…34 (po 2)`, talas `5 × 12 · 4 × 18`, ostalo `46 / 36 / 32 / 30`.
 */
export function formatScheme(scheme: readonly number[]): string {
  const n = scheme.length
  if (n === 0) return ""
  if (n === 1) return String(scheme[0])
  const r = runs(scheme)
  if (r.length === 1) return `${n} × ${scheme[0]}`

  const step = isArithmetic(scheme)
  if (step !== null && n >= ELLIPSIS_MIN) {
    const by = Math.abs(step) > 1 ? ` (po ${Math.abs(step)})` : ""
    return `${scheme[0]}…${scheme[n - 1]}${by}`
  }

  // Puna piramida: rastuće do vrha (vrh može 2×), pa opadajuće istim korakom.
  const peak = Math.max(...scheme)
  const first = scheme.indexOf(peak)
  const last = scheme.lastIndexOf(peak)
  if (first > 0 && last < n - 1 && last - first <= 1) {
    const up = scheme.slice(0, first + 1)
    const down = scheme.slice(last)
    const s1 = isArithmetic(up)
    const s2 = isArithmetic(down)
    if (s1 !== null && s2 !== null && s1 > 0 && s2 === -s1) {
      const by = s1 > 1 ? ` (po ${s1})` : ""
      const twice = last > first ? " (vrh 2×)" : ""
      return `${up[0]}…${peak}…${down[down.length - 1]}${by}${twice}`
    }
  }

  if (n > ELLIPSIS_MIN && r.length < n) {
    return r.map(([v, k]) => `${k} × ${v}`).join(" · ")
  }
  return scheme.join(" / ")
}

/** Krug(a)/runda — srpski oblik uz broj. */
export function plural(
  n: number,
  one: string,
  few: string,
  many: string
): string {
  const m10 = n % 10
  const m100 = n % 100
  if (m10 === 1 && m100 !== 11) return one
  if (m10 >= 2 && m10 <= 4 && (m100 < 12 || m100 > 14)) return few
  return many
}

/** Vrste blokova gde je broj serija u natpisu, pa stavka nosi samo ponavljanja po seriji/krugu. */
const ROUNDS_IN_HEADER: ReadonlySet<BlockKind> = new Set([
  "superset",
  "kompleks",
  "kruzni",
  "emom",
  "abs",
  "hiit",
  "talas",
])

/** Vrste gde se šema ponavlja `sets` puta (JR/ladder, piramida 1-N-N-1, TH/BH delovi). */
const REPEATED_SCHEME: ReadonlySet<BlockKind> = new Set([
  "jr",
  "ladder",
  "th_bh",
])

interface Holds {
  code: string
  sec: number
  position?: string
}

function holdsOf(meta: BlockMeta): Holds | null {
  const h = meta.holds
  return h && typeof h.code === "string" && typeof h.sec === "number" ? h : null
}

/** Penalty serija (Zimski MAXXING): opciona stavka bloka (`meta.penalty.position`). */
export function isPenaltyItem(
  block: Pick<BlockLike, "meta">,
  item: Pick<GeneratedItem, "position">
): boolean {
  return block.meta.penalty?.position === item.position
}

/** Delovi jedne TH/BH serije: "4 + 5s TH + 3 + 5s TH + 2". */
export function holdSeries(scheme: readonly number[], holds: Holds): string {
  return scheme.join(` + ${secLabel(holds.sec)} ${holds.code} + `)
}

/** "Penalty set: Sklek 23 (posle svakog sečenja)" */
export function penaltyLine(block: BlockLike, item: GeneratedItem): string {
  return `Penalty set: ${exerciseName(item.exerciseCode)} ${formatItemDose(block, item)} (posle svakog sečenja)`
}

/** EMOM po krugovima: šema je broj ponavljanja po krugu (dužina = broj krugova). */
function isRoundScheme(block: BlockLike, item: GeneratedItem): boolean {
  return (
    block.kind === "emom" &&
    !!item.repsScheme &&
    item.repsScheme.length > 1 &&
    block.sets === item.repsScheme.length
  )
}

/**
 * Doziranje stavke (F4.5): `5 × 27`, `8/n`, `4 × 60s`, `1…14…1`, `4 × (1…6)`, `17 / 15 / 13 +3+2`.
 * Za superset, kompleks, EMOM, ABS/HIIT i talas broj krugova je u zaglavlju bloka.
 */
export function formatItemDose(block: BlockLike, item: GeneratedItem): string {
  const perLeg = item.perLeg ? "/n" : ""
  const sets = block.sets ?? 1
  const prefix =
    sets > 1 && !ROUNDS_IN_HEADER.has(block.kind) ? `${sets} × ` : ""

  if (item.repsScheme) {
    const holds = block.kind === "th_bh" ? holdsOf(block.meta) : null
    if (holds) {
      const series = `${holdSeries(item.repsScheme, holds)}${perLeg}`
      return sets > 1 ? `${sets} × (${series})` : series
    }
    if (isRoundScheme(block, item)) {
      return `Krug 1–${item.repsScheme.length}: ${item.repsScheme.join(" / ")}${perLeg}`
    }
    const s = formatScheme(item.repsScheme)
    const tail = Array.isArray(block.meta.myoTail)
      ? ` ${(block.meta.myoTail as number[]).map((t) => `+${t}`).join("")}`
      : ""
    // JR/ladder (i piramida 1-N-N-1) uvek, active rest kad broj serija ≠ dužina šeme:
    // šema se ponavlja `sets` puta.
    const repeated =
      block.sets !== null &&
      block.sets > 1 &&
      (REPEATED_SCHEME.has(block.kind) ||
        block.sets !== item.repsScheme.length) &&
      !ROUNDS_IN_HEADER.has(block.kind)
    const body = repeated
      ? `${block.sets} × (${s.replace(" (vrh 2×)", ", vrh 2×")}${perLeg})`
      : `${s}${perLeg}`
    return `${body}${tail}`
  }
  if (item.reps !== null) {
    // Kaznena serija: broj ponavljanja jedne serije (broj serija zavisi od sečenja).
    if (isPenaltyItem(block, item)) return `${item.reps}${perLeg}`
    if (item.note === "MAX") return `${prefix}MAX (${item.reps}${perLeg})`
    return `${prefix}${item.reps}${perLeg}`
  }
  if (item.durationSec !== null)
    return `${prefix}${secLabel(item.durationSec)}${perLeg}`
  return ""
}

// ---------------------------------------------------------------------------
// Pauze
// ---------------------------------------------------------------------------

/** Pauza bloka (F4.5): "300s", "120–150s", "Do 90s", "min", "EMOM 40s × 15", "5s po pon.". */
export function formatRest(block: BlockLike): string | null {
  const meta = block.meta
  const max = typeof meta.restMaxSec === "number" ? meta.restMaxSec : null
  switch (block.restKind) {
    case "fiksna": {
      if (typeof meta.restNote === "string") return meta.restNote
      if (block.restSec === null) return null
      if (block.kind === "hiit" && typeof meta.workSec === "number") {
        return `${meta.workSec}s rad / ${block.restSec}s odmor`
      }
      return max !== null && max > block.restSec
        ? `${block.restSec}–${max}s`
        : secLabel(block.restSec)
    }
    case "do":
      return block.restSec !== null ? `Do ${block.restSec}s` : null
    case "minimalna":
      return "min"
    case "emom": {
      const interval = block.emomIntervalSec
      if (interval === null) return "EMOM"
      if (block.sets === null) return `EMOM ${interval}s`
      // Vežbe se smenjuju po intervalu (rotacija, kružni EMOM): broj krugova, ne intervala.
      if (meta.rotate === true || meta.circuit === true) {
        return `EMOM ${interval}s, ${block.sets} ${plural(block.sets, "krug", "kruga", "krugova")}`
      }
      return `EMOM ${interval}s × ${block.sets}`
    }
    case "po_ponavljanju":
      return block.restPerRepSec !== null
        ? `${block.restPerRepSec}s po pon.`
        : null
    case "active_rest":
      return block.restSec !== null
        ? `Active rest (${block.restSec}s)`
        : "Active rest"
    case "nema":
      return null
  }
}

/** Dodatne linije uz pauzu (talas: pauza posle grupe; EMOM krug: pauza posle kruga). */
export function restDetails(block: BlockLike): string[] {
  const out: string[] = []
  const meta = block.meta
  if (Array.isArray(meta.groupRestSec) && meta.groupRestSec.length) {
    out.push(`Posle talasa: ${(meta.groupRestSec as number[]).join(" / ")}s`)
  }
  if (typeof meta.circuitRestText === "string") out.push(meta.circuitRestText)
  return out
}

// ---------------------------------------------------------------------------
// Formula (F4.4)
// ---------------------------------------------------------------------------

export interface MaxInfo {
  value: number
  source: MaxSource
  band?: string | null
}

export type MaxInfoTable = Partial<Record<TestCode, MaxInfo>>

/** `⌈60% × Z 45⌉ = 27` */
export function formulaText(
  pct: number,
  base: TestCode,
  baseValue: number,
  result: number | string
): string {
  return `⌈${pctLabel(pct)} × ${baseLabel(base)} ${baseValue}⌉ = ${result}`
}

function sameFormula(a: SetFormula, b: SetFormula): boolean {
  return (
    a.base === b.base &&
    a.baseValue === b.baseValue &&
    a.pct === b.pct &&
    a.plannedPct === b.plannedPct
  )
}

function seriesLabel(from: number, to: number, rounds = false): string {
  if (rounds) return from === to ? `Krug ${from}` : `Krugovi ${from}–${to}`
  return from === to ? `${from}. serija` : `Serije ${from}–${to}`
}

/** Formule po seriji (top + back-off, myo, talas) ili po krugu (EMOM), uzastopne iste spojene. */
function setFormulaLines(
  formulas: readonly SetFormula[],
  scheme: readonly number[],
  rounds = false
): string[] {
  const out: string[] = []
  let i = 0
  while (i < formulas.length) {
    let j = i
    while (
      j + 1 < formulas.length &&
      sameFormula(formulas[j + 1], formulas[i]) &&
      scheme[j + 1] === scheme[i]
    ) {
      j++
    }
    const f = formulas[i]
    out.push(
      `${seriesLabel(i + 1, j + 1, rounds)}: ${formulaText(f.pct, f.base, f.baseValue, scheme[i] ?? "?")}`
    )
    if (f.plannedPct !== f.pct) {
      out.push(`  plan ${pctLabel(f.plannedPct)}, plafon ${pctLabel(f.pct)}`)
    }
    i = j + 1
  }
  return out
}

type Peak = NonNullable<BlockMeta["peak"]>

function peakLines(peak: Peak, item: GeneratedItem): string[] {
  const base = item.baseCode
  const v = item.baseValue
  const plus = peak.plus
    ? ` ${peak.plus > 0 ? "+" : "−"} ${Math.abs(peak.plus)}`
    : ""
  switch (peak.source) {
    case "pct":
      return base && v !== null && item.pct !== null
        ? [
            `Vrh: ⌈${pctLabel(item.pct)} × ${baseLabel(base)} ${v}⌉${plus} = ${peak.value}`,
          ]
        : [`Vrh: ${peak.value}`]
    case "volumeX":
      return [
        `Vrh ${peak.value}: ukupno ≈ ${peak.target ?? "?"} ponavljanja${base && v !== null ? ` (od ${baseLabel(base)} ${v})` : ""}`,
      ]
    case "sumPct":
      if (!(base && v !== null && item.pct !== null))
        return [`Vrh: ${peak.value}`]
      // Piramida 1-N-N-1: zbir cele šeme (gore i dole), vrh 2×.
      if (peak.shape === "puna") {
        return [
          `Zbir ≤ ${formulaText(item.pct, base, v, peak.target ?? "?")}`,
          `Vrh ${peak.value}${peak.repeatPeak ? " (2×)" : ""}`,
        ]
      }
      return [
        `Zbir 1…${peak.value} ≤ ${formulaText(item.pct, base, v, peak.target ?? "?")}`,
      ]
    case "fixed":
      return [`Vrh ${peak.value} (fiksno)`]
    case "toFailure":
      return ["Do otkaza"]
  }
}

/**
 * Linije formule stavke (F4.4). Brojevi su iz plana; ovde se samo ispisuju.
 * Primer: `⌈60% × Z 45⌉ = 27`, top + back-off po seriji, vrh piramide, silazne odozdo.
 */
export function formulaLines(block: BlockLike, item: GeneratedItem): string[] {
  const meta = block.meta
  const base = item.baseCode
  const v = item.baseValue
  const out: string[] = []

  const perSet = meta.setFormulas?.[String(item.position)]
  if (perSet?.length && item.repsScheme) {
    return setFormulaLines(perSet, item.repsScheme, isRoundScheme(block, item))
  }

  if (item.repsScheme) {
    if (meta.peak) {
      out.push(...peakLines(meta.peak, item))
    } else if (meta.descending && base && v !== null) {
      const d = meta.descending
      const bottom = item.repsScheme[item.repsScheme.length - 1]
      const step = block.kind === "th_bh" ? "svaki deo" : "svaka serija"
      out.push(
        `Odozdo: ${formulaText(d.pBottom, base, v, bottom)}, ${step} +${d.stepReps}`,
        `Gore do ${pctLabel(d.pTop)} (korak ${pctLabel(d.stepPct)})`
      )
      if (typeof d.capReps === "number") {
        out.push(`Plafon: najviše ${d.capReps} po seriji`)
      }
      const holds = block.kind === "th_bh" ? holdsOf(meta) : null
      if (holds) {
        out.push(
          `Između delova ${secLabel(holds.sec)} ${holds.code}${holds.position ? ` (${holds.position})` : ""}; svi delovi su jedna serija`
        )
      }
    } else if (base && v !== null && item.pct !== null) {
      out.push(formulaText(item.pct, base, v, item.repsScheme[0]))
    }
  } else if (item.reps !== null && base && v !== null && item.pct !== null) {
    out.push(
      item.note === "MAX"
        ? `MAX = ${baseLabel(base)} ${v}${item.pct < 1 ? ` (plafon ${pctLabel(item.pct)})` : ""}`
        : formulaText(item.pct, base, v, item.reps)
    )
  }

  if (
    item.plannedPct !== null &&
    item.pct !== null &&
    item.plannedPct !== item.pct &&
    !perSet
  ) {
    out.push(`Plan ${pctLabel(item.plannedPct)}, plafon ${pctLabel(item.pct)}`)
  }
  if (isPenaltyItem(block, item)) {
    out.push("Jedna kaznena serija posle svakog sečenja; cilj: što manje")
  }
  if (!out.length) {
    out.push(
      item.durationSec !== null || item.reps !== null
        ? "Fiksno (ne računa se iz maxa)"
        : "Bez formule"
    )
  }
  return out
}

/** Opis izvora maxa baze (F2.5: izvedeni su vidljivo označeni). */
export function maxSourceText(code: TestCode, info: MaxInfo): string {
  if (info.source === "izvedeno") {
    const d = DERIVATIONS.find((x) => x.code === code)
    return d
      ? `izveden: ⌈${pctLabel(d.factor)} × ${baseLabel(d.from)}⌉`
      : "izveden (nije testiran)"
  }
  return MAX_SOURCE_LABEL[info.source]
}

/**
 * Napomena zamene ("umesto propadanja: P1 …"). Engine piše `<kod> umesto …`; kod se uklanja.
 */
export function substitutionText(item: GeneratedItem): string | null {
  if (!item.substitutedFrom) return null
  const note = item.note?.trim()
  if (note) {
    const stripped = note.startsWith(`${item.substitutedFrom} `)
      ? note.slice(item.substitutedFrom.length + 1)
      : note
    return capitalize(stripped)
  }
  return `Umesto: ${exerciseName(item.substitutedFrom)}`
}

/**
 * Napomena stavke za prikaz (bez "MAX", koji je već u doziranju, bez teksta zamene i bez
 * delova TH/BH serije, koji su već u doziranju).
 */
export function itemNote(
  item: GeneratedItem,
  block?: BlockLike
): string | null {
  if (!item.note || item.note === "MAX" || item.substitutedFrom) return null
  if (block?.kind === "th_bh" && holdsOf(block.meta)) return null
  return item.note
}

/** Oznake lakat i raspored izmena bloka (meta), za kratke natpise. */
export function blockHints(block: BlockLike): string[] {
  const m = block.meta
  const out: string[] = []
  if (typeof m.tempo === "string" && !block.label?.includes(m.tempo)) {
    out.push(`Tempo ${m.tempo}`)
  }
  if (typeof m.hold === "string") out.push(`Zadržaj: ${m.hold}`)
  if (m.rotate === true && block.kind === "emom") {
    out.push("Svaki interval sledeća vežba")
  }
  if (m.circuit === true) out.push("Svaka vežba na svoj minut")
  if (Array.isArray(m.roundOffsets)) out.push("Ponavljanja opadaju po krugu")
  if (typeof m.descending?.capReps === "number") {
    out.push(`Plafon: ≤ ${m.descending.capReps} po seriji`)
  }
  if (m.deHeavy === "penalty") out.push("Penalty → ravne serije (raspored)")
  else if (typeof m.deHeavy === "string")
    out.push("Najteži hvat spušten (raspored)")
  if (m.elbowHoldFrom === "BH") out.push("BH → TH, lakat")
  if (m.elbowNoTop === true) out.push("Lakat: bez top serije")
  if (typeof m.emomFrom === "string") out.push("Lakat: EMOM umesto serija")
  if (typeof m.emomIntervalRaisedFrom === "number") {
    out.push(`Lakat: interval podignut sa ${m.emomIntervalRaisedFrom}s`)
  }
  const vol = m.elbowVolume as { factor?: number } | undefined
  if (vol && typeof vol.factor === "number" && vol.factor < 1) {
    out.push(`Lakat: volumen ${pctLabel(vol.factor)}`)
  }
  return out
}

/** `plan_day.notes` → pojedinačne napomene ("Izostavljeno zbog rasporeda: …"). */
export function dayNotes(notes: string | null): string[] {
  if (!notes) return []
  return notes
    .split(/\.\s+(?=[A-ZČĆŠŽĐ])/)
    .map((s) => s.trim().replace(/\.$/, ""))
    .filter(Boolean)
}

export function phaseBadges(
  elbow: ElbowPhase | null,
  dips: DipsPhase | null
): string[] {
  return [elbow, dips].filter((p): p is ElbowPhase | DipsPhase => !!p)
}

/** Redovi maxeva (npr. `test_result`) → tabela za formulu. */
export function maxInfoTable(
  rows: readonly {
    code: TestCode
    value: number
    source: MaxSource
    band: string | null
  }[]
): MaxInfoTable {
  const out: MaxInfoTable = {}
  for (const r of rows)
    out[r.code] = { value: r.value, source: r.source, band: r.band }
  return out
}

const NBSP = String.fromCharCode(0xa0)

/** Kratak sadržaj dana za nedeljni pregled: vežbe redom (bez ponavljanja) + ABS/HIIT natpisi. */
export function daySummary(blocks: readonly BlockLike[]): string {
  const parts: string[] = []
  for (const b of blocks) {
    if (b.kind === "tekst" || b.kind === "test") continue
    if (b.kind === "abs" || b.kind === "hiit") {
      // "ABS 1" ne sme da se prelomi (nivo sam u novom redu).
      parts.push(blockTitle(b).replace(/ ([0-9]+)$/, `${NBSP}$1`))
      continue
    }
    for (const i of b.items) {
      const name = exerciseName(i.exerciseCode)
      if (!parts.includes(name)) parts.push(name)
    }
  }
  return parts.join(" · ")
}

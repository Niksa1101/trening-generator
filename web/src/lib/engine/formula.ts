// Formule iz Sistema 1 i 4. Sve je ceil (PRD D4), sa zaštitom od float greške.

import type { Pct } from "./types"

/** Preciznost na koju se zaokružuje pre ceil-a (0.6 × 45 = 27.000000000000004 → 27). */
export const FLOAT_PRECISION = 1e9

/** Uklanja float šum (npr. 27.000000000000004 → 27). */
export function normalize(x: number): number {
  return Math.round(x * FLOAT_PRECISION) / FLOAT_PRECISION
}

/** Procenat na 2 decimale (DB `numeric(4,2)`), npr. lakat zamena 16% × 0.8 = 12.8% → 13%. */
export function roundPct(x: number): number {
  return Math.round(normalize(x * 100)) / 100
}

/** ⌈x⌉ posle uklanjanja float šuma. */
export function ceilSafe(x: number): number {
  return Math.ceil(normalize(x))
}

function assertPct(p: number, name = "p"): void {
  if (!Number.isFinite(p) || p < 0) {
    throw new RangeError(`${name} mora biti broj ≥ 0, dobijeno ${p}`)
  }
}

function assertMax(max: number): void {
  if (!Number.isInteger(max) || max < 0) {
    throw new RangeError(`MAX mora biti ceo broj ≥ 0, dobijeno ${max}`)
  }
}

/** Da li je procenat u koraku od 5% (Sistem 0). */
export function isPctStep(p: Pct): boolean {
  return Number.isInteger(normalize(p * 20))
}

/** Sistem 1.1: `reps = ⌈p × MAX⌉`. */
export function reps(p: Pct, max: number): number {
  assertPct(p)
  assertMax(max)
  return ceilSafe(p * max)
}

/** Broj serija za silazne od `pTop` do `pBottom` u koraku `step` (uključivo). */
export function descendingCount(pBottom: Pct, pTop: Pct, step: Pct): number {
  if (!(step > 0)) throw new RangeError("Korak mora biti > 0")
  if (pTop < pBottom) throw new RangeError("pTop mora biti ≥ pBottom")
  return Math.round(normalize((pTop - pBottom) / step)) + 1
}

/**
 * Sistem 1.3: silazne serije se grade odozdo.
 * dno = ⌈pBottom × MAX⌉, korak = ⌈step × MAX⌉, serije (od vrha): dno + (k−1)·korak … dno.
 * `sets` zamenjuje broj serija dobijen iz (pTop − pBottom) / step (Sistem 4C: uvek 5 serija).
 */
export function descendingFromBottom(
  pBottom: Pct,
  pTop: Pct,
  step: Pct,
  max: number,
  sets?: number
): number[] {
  const count = sets ?? descendingCount(pBottom, pTop, step)
  if (!Number.isInteger(count) || count < 1) {
    throw new RangeError(`Broj serija mora biti ≥ 1, dobijeno ${count}`)
  }
  const bottom = reps(pBottom, max)
  const stepReps = reps(step, max)
  return Array.from(
    { length: count },
    (_, i) => bottom + (count - 1 - i) * stepReps
  )
}

export type PyramidKind = "silazna" | "puna" | "lestvica"

/**
 * Šema piramide/lestvice za vrh `peak` (Sistem 4D):
 * - silazna `peak…step`, lestvica `step…peak`, puna `1…peak…1` (`repeatPeak`: vrh 2×).
 * Za `step` 2 vrh mora biti paran (2, 4, 6…).
 */
export function pyramidScheme(
  peak: number,
  kind: PyramidKind,
  step: 1 | 2 = 1,
  repeatPeak = false
): number[] {
  if (!Number.isInteger(peak) || peak < 0) {
    throw new RangeError(`Vrh mora biti ceo broj ≥ 0, dobijeno ${peak}`)
  }
  if (peak % step !== 0) {
    throw new RangeError(`Vrh ${peak} nije deljiv korakom ${step}`)
  }
  const up: number[] = []
  for (let v = step; v <= peak; v += step) up.push(v)
  if (kind === "lestvica") return repeatPeak ? [...up, peak] : up
  const down = [...up].reverse()
  if (kind === "silazna") return repeatPeak ? [peak, ...down] : down
  return repeatPeak ? [...up, ...down] : [...up, ...down.slice(1)]
}

export function schemeSum(scheme: readonly number[]): number {
  return scheme.reduce((a, b) => a + b, 0)
}

/** Zbir šeme za vrh (bez gradnje niza). */
export function pyramidSum(
  peak: number,
  kind: PyramidKind,
  step: 1 | 2 = 1,
  repeatPeak = false
): number {
  return schemeSum(pyramidScheme(peak, kind, step, repeatPeak))
}

/**
 * Sistem 4D: vrh čiji je zbir najbliži ciljnom volumenu (npr. 3.5 × Z).
 * Silazna i lestvica: zbir n(n+1)/2 (korak 2: k(k+1), vrh 2k); puna: n² (vrh 2×: n(n+1)).
 * Kod jednake udaljenosti bira se manji vrh (opreznije).
 */
export function pyramidPeakByVolume(
  targetVolume: number,
  kind: PyramidKind,
  step: 1 | 2 = 1,
  repeatPeak = false
): number {
  if (!Number.isFinite(targetVolume) || targetVolume < 0) {
    throw new RangeError(
      `Ciljni volumen mora biti ≥ 0, dobijeno ${targetVolume}`
    )
  }
  const target = normalize(targetVolume)
  let best = 0
  let bestDiff = target
  for (let peak = step; ; peak += step) {
    const sum = pyramidSum(peak, kind, step, repeatPeak)
    const diff = Math.abs(sum - target)
    if (diff < bestDiff) {
      best = peak
      bestDiff = diff
    }
    if (sum > target) return best
  }
}

/** n(n+1)/2 */
export function triangular(n: number): number {
  return (n * (n + 1)) / 2
}

/**
 * Sistem 4G / PRD 3.2: JR/ladder vrh je najveći n za koji je n(n+1)/2 ≤ ⌈p × MAX⌉.
 * Npr. P 40, 55% → cilj 22 → n = 6 (zbir 21).
 */
export function ladderPeakByPercent(p: Pct, max: number): number {
  const target = reps(p, max)
  let n = 0
  while (triangular(n + 1) <= target) n++
  return n
}

/**
 * Uopštenje `ladderPeakByPercent` za bilo koji oblik (D69-engine): najveći vrh čiji je zbir šeme
 * ≤ ⌈p × MAX⌉. Npr. MAXXING piramida 1-N-N-1 (zbir n(n+1)), 75% P 40 → cilj 30 → n = 5.
 */
export function peakBySumPct(
  p: Pct,
  max: number,
  kind: PyramidKind = "lestvica",
  repeatPeak = false
): number {
  const target = reps(p, max)
  let n = 0
  while (pyramidSum(n + 1, kind, 1, repeatPeak) <= target) n++
  return n
}

/** Svaki stepenik × faktor, ceil (npr. Šir. N = pola skleka: 2,4…34 → 1,2…17). */
export function scaleScheme(
  scheme: readonly number[],
  factor: number
): number[] {
  assertPct(factor, "factor")
  return scheme.map((v) => ceilSafe(v * factor))
}

/** Sistem 4F: talas, grupe [5,4,3,2,1] sa vrednostima po grupi → niz po seriji. */
export function expandGroups<T>(
  groups: readonly number[],
  values: readonly T[]
): T[] {
  if (groups.length !== values.length) {
    throw new RangeError("Grupe i vrednosti moraju imati istu dužinu")
  }
  return groups.flatMap((count, i) => Array<T>(count).fill(values[i]))
}

/** Sistem 4F / 5: pauza = s po ponavljanju × ponavljanja (+ dodatak). */
export function restPerRep(
  repCount: number,
  perRepSec: number,
  extraSec = 0
): number {
  return repCount * perRepSec + extraSec
}

/** Sistem 4G: myo serija `a + b + c` se računa kao jedna serija. */
export function myoTotals(
  mains: readonly number[],
  tail: readonly number[]
): number[] {
  const t = schemeSum(tail)
  return mains.map((m) => m + t)
}

/** Sistem 12.1: volumen u "max jedinicama" = Σ (serije × %). */
export function volumeMaxUnits(sets: number, p: Pct): number {
  return normalize(sets * p)
}

/** Volumen šeme u max jedinicama (zbir / MAX). */
export function schemeMaxUnits(scheme: readonly number[], max: number): number {
  if (max <= 0) return 0
  return normalize(schemeSum(scheme) / max)
}

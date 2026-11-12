// Istorija (PRD F10): prikaz poređenja maxeva i odrađenih serija. Čiste funkcije, bez I/O.

const ONE_DECIMAL = new Intl.NumberFormat("sr-Latn", {
  maximumFractionDigits: 1,
  minimumFractionDigits: 0,
})

/** Predznak sa pravim minusom: "+3", "−2", "0". */
export function formatSigned(n: number): string {
  if (n === 0) return "0"
  const abs = ONE_DECIMAL.format(Math.abs(n))
  return n > 0 ? `+${abs}` : `−${abs}`
}

/** Promena u procentima: "+12,5 %", "−4 %", "0 %". */
export function formatPctChange(pct: number): string {
  return `${formatSigned(pct)} %`
}

export interface MaxChangeLike {
  before: number | null
  after: number | null
  diff: number | null
  pct: number | null
}

export type MaxTrend = "gore" | "dole" | "isto" | "nepoznato"

export function maxTrend(m: MaxChangeLike): MaxTrend {
  if (m.diff === null) return "nepoznato"
  return m.diff > 0 ? "gore" : m.diff < 0 ? "dole" : "isto"
}

/** "12 → 15 (+3, +25 %)", "12 → —" (bez retesta), "— → 15". */
export function formatMaxChange(m: MaxChangeLike): string {
  const before = m.before ?? "—"
  const after = m.after ?? "—"
  const base = `${before} → ${after}`
  if (m.diff === null) return base
  const parts = [formatSigned(m.diff)]
  if (m.pct !== null) parts.push(formatPctChange(m.pct))
  return `${base} (${parts.join(", ")})`
}

/** "412 / 520 serija (79,2 %)"; bez plana "Nema serija u planu". */
export function formatSetCompletion(s: {
  done: number
  total: number
  pct: number | null
}): string {
  if (s.total === 0 || s.pct === null) return "Nema serija u planu"
  return `${s.done} / ${s.total} serija (${ONE_DECIMAL.format(s.pct)} %)`
}

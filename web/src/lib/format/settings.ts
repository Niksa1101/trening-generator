// Podešavanja (PRD F11): čiste pomoćne funkcije forme tolerisanog volumena. Bez I/O.

/** "" → null, ceo broj ≥ 0 → broj, ostalo → NaN (forma prijavljuje grešku). */
export function parseOptionalInt(v: string): number | null {
  const t = v.trim()
  if (t === "") return null
  if (!/^\d+$/.test(t)) return Number.NaN
  return Number(t)
}

/** "5 po seriji · 170 ukupno" (F7.4). */
export function toleratedSummary(t: {
  repsPerSet: number | null
  totalPerSession: number | null
}): string {
  const parts: string[] = []
  if (t.repsPerSet !== null) parts.push(`${t.repsPerSet} po seriji`)
  if (t.totalPerSession !== null)
    parts.push(`${t.totalPerSession} ukupno po treningu`)
  return parts.join(" · ") || "—"
}

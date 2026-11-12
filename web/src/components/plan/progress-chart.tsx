import type { ProgressData, ProgressPattern } from "@/server/services/sets"
import { formatIsoRange } from "@/lib/format/date"
import { WEEK_KIND_LABEL } from "@/lib/format/labels"

// Napredak ciklusa (PRD F5.4): volumen (ponavljanja) po obrascu vuča / potisak / noge po
// nedeljama, plan naspram urađenog. Mali višestruki prikazi (jedan po obrascu, ista skala unutar
// obrasca), CSS trake bez biblioteke; tabela je i sam prikaz, pa je čitljiva i čitačima ekrana.

const PATTERNS: { key: ProgressPattern; label: string }[] = [
  { key: "vuca", label: "Vuča" },
  { key: "potisak", label: "Potisak" },
  { key: "noge", label: "Noge" },
]

const fmt = (n: number) => n.toLocaleString("sr-Latn")

function pct(value: number, max: number): number {
  return max > 0 ? Math.min(100, (100 * value) / max) : 0
}

export function ProgressChart({
  data,
  currentWeekIndex,
}: {
  data: ProgressData
  currentWeekIndex?: number | null
}) {
  // Nedelje bez volumena (test, retest) se ne crtaju.
  const weeks = data.weeks.filter((w) =>
    PATTERNS.some((p) => w.planned[p.key] > 0 || w.actual[p.key] > 0)
  )
  const { sets } = data.totals
  const setsPct =
    sets.total > 0 ? Math.round((100 * sets.done) / sets.total) : 0

  if (weeks.length === 0) {
    return (
      <p className="rounded-xl border border-dashed px-4 py-5 text-sm text-muted-foreground">
        Napredak se prikazuje kad plan ima trening nedelje.
      </p>
    )
  }

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-wrap items-center justify-between gap-3 text-sm">
        <p>
          Serije:{" "}
          <span className="font-mono font-semibold tabular-nums">
            {fmt(sets.done)} / {fmt(sets.total)}
          </span>{" "}
          <span className="text-muted-foreground">({setsPct}%)</span>
        </p>
        <ul
          className="flex items-center gap-4 text-xs text-muted-foreground"
          aria-label="Legenda"
        >
          <li className="flex items-center gap-1.5">
            <span aria-hidden className="h-2.5 w-4 rounded-sm bg-primary" />
            Urađeno
          </li>
          <li className="flex items-center gap-1.5">
            <span
              aria-hidden
              className="h-2.5 w-4 rounded-sm bg-muted-foreground/25 ring-1 ring-muted-foreground/40 ring-inset"
            />
            Plan
          </li>
        </ul>
      </div>

      {PATTERNS.map(({ key, label }) => {
        const max = Math.max(
          1,
          ...weeks.map((w) => Math.max(w.planned[key], w.actual[key]))
        )
        const planned = data.totals.planned[key]
        const actual = data.totals.actual[key]
        if (planned === 0 && actual === 0) return null
        return (
          <table
            key={key}
            className="w-full border-separate border-spacing-y-1 text-sm"
          >
            <caption className="mb-1 text-left">
              <span className="font-heading text-base font-semibold">
                {label}
              </span>{" "}
              <span className="text-muted-foreground">
                · ukupno {fmt(actual)} od {fmt(planned)} pon.
              </span>
            </caption>
            <thead className="sr-only">
              <tr>
                <th scope="col">Nedelja</th>
                <th scope="col">Grafik</th>
                <th scope="col">Urađeno / plan (ponavljanja)</th>
              </tr>
            </thead>
            <tbody>
              {weeks.map((w) => {
                const p = w.planned[key]
                const a = w.actual[key]
                const current = w.weekIndex === currentWeekIndex
                return (
                  <tr
                    key={w.weekIndex}
                    title={`${WEEK_KIND_LABEL[w.weekKind]} · ${formatIsoRange(w.startDate, w.endDate)}: ${fmt(a)} od ${fmt(p)}`}
                  >
                    <th
                      scope="row"
                      className={
                        current
                          ? "w-14 pr-2 text-left font-medium whitespace-nowrap"
                          : "w-14 pr-2 text-left font-normal whitespace-nowrap text-muted-foreground"
                      }
                    >
                      Ned. {w.weekIndex + 1}
                    </th>
                    <td className="w-full" aria-hidden>
                      <div className="relative h-4 rounded-sm">
                        <div
                          className="absolute inset-y-0 left-0 rounded-sm bg-muted-foreground/25 ring-1 ring-muted-foreground/40 ring-inset"
                          style={{ width: `${pct(p, max)}%` }}
                        />
                        <div
                          className="absolute inset-y-0.5 left-0 rounded-sm bg-primary"
                          style={{ width: `${pct(a, max)}%` }}
                        />
                      </div>
                    </td>
                    <td className="pl-2 text-right font-mono text-xs whitespace-nowrap tabular-nums">
                      {fmt(a)}
                      <span className="text-muted-foreground"> / {fmt(p)}</span>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        )
      })}
      <p className="text-xs text-muted-foreground">
        Volumen = zbir ponavljanja (stvarni broj ako je izmenjen, inače cilj).
        Zadržaji na vreme ne ulaze u volumen; core, ABS/HIIT i burpi se ne
        prikazuju.
      </p>
    </div>
  )
}

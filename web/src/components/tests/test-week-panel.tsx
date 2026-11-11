import { CalendarBlankIcon, WarningIcon } from "@phosphor-icons/react/ssr"
import type { ReactNode } from "react"

import { Badge } from "@/components/ui/badge"
import { formatIsoDate } from "@/lib/format/date"
import { cn } from "@/lib/utils"

import type { TestWeekData } from "./load-test-week"
import { TestEntry } from "./test-entry"

/** Vođena test nedelja / retest (F2): dani sa testovima, unos, pregled maxeva i akcija na dnu. */
export function TestWeekPanel({
  data,
  today,
  actions,
}: {
  data: TestWeekData
  today: string
  /** "Zaključaj maxeve" ili završetak retesta. */
  actions?: ReactNode
}) {
  const bandByCode = new Map(data.preview.bandRetest.map((b) => [b.code, b]))
  return (
    <div className="flex flex-col gap-6">
      {data.days.length > 0 && (
        <ol className="flex flex-col gap-5">
          {data.days.map((d) => {
            const isToday = d.date === today
            return (
              <li key={d.date} className="flex flex-col gap-3">
                <h2
                  className={cn(
                    "flex flex-wrap items-center gap-2 text-sm font-medium",
                    isToday ? "text-foreground" : "text-muted-foreground"
                  )}
                >
                  <CalendarBlankIcon aria-hidden className="size-4" />
                  <time dateTime={d.date}>
                    {formatIsoDate(d.date, "medium")}
                  </time>
                  {isToday && <Badge>Danas</Badge>}
                  <span className="text-foreground">
                    {d.rest ? "Odmor" : d.title}
                  </span>
                </h2>
                {d.rest ? (
                  d.restText && (
                    <p className="rounded-xl border border-dashed px-4 py-3 text-sm text-muted-foreground">
                      {d.restText}
                    </p>
                  )
                ) : (
                  <div className="flex flex-col gap-3">
                    {d.tests.map((t) => {
                      const band = bandByCode.get(t.code)
                      return (
                        <TestEntry
                          key={t.code}
                          cycleId={data.cycle.id}
                          test={t}
                          result={data.results[t.code]}
                          editable={data.editable}
                          needsBand={
                            band ? { value: band.value, min: band.min } : null
                          }
                        />
                      )
                    })}
                  </div>
                )}
              </li>
            )
          })}
        </ol>
      )}

      <section
        aria-labelledby="pregled-maxeva"
        className="flex flex-col gap-3 rounded-xl bg-card px-4 py-4 ring-1 ring-foreground/10"
      >
        <h2 id="pregled-maxeva" className="font-heading text-lg font-semibold">
          {data.kind === "retest" ? "Novi maxevi" : "Maxevi za plan"}
        </h2>
        {data.preview.maxes.length > 0 ? (
          <ul className="grid grid-cols-1 gap-x-6 gap-y-1.5 sm:grid-cols-2">
            {data.preview.maxes.map((m) => (
              <li
                key={m.code}
                className="flex items-baseline justify-between gap-3 border-b border-border/50 py-1 text-sm"
              >
                <span>
                  {m.name}{" "}
                  <span className="font-mono text-muted-foreground">
                    {m.code}
                  </span>
                  {m.band && (
                    <span className="text-muted-foreground">
                      {" "}
                      · guma: {m.band}
                    </span>
                  )}
                </span>
                <span className="flex items-baseline gap-2">
                  {m.derived && (
                    <Badge
                      variant="outline"
                      className="border-sky-400/40 text-sky-200"
                      title={m.source}
                    >
                      {m.source}
                    </Badge>
                  )}
                  {!m.derived && m.raw !== null && m.raw !== m.value && (
                    <span className="text-xs text-muted-foreground">
                      {m.raw} + {m.value - m.raw}
                    </span>
                  )}
                  <span className="font-mono text-base font-semibold tabular-nums">
                    {m.value}
                  </span>
                </span>
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-sm text-muted-foreground">
            Još nema unetih rezultata.
          </p>
        )}
        {data.preview.missing.length > 0 && (
          <p className="flex gap-2 text-sm text-amber-100">
            <WarningIcon
              aria-hidden
              className="mt-0.5 size-4 shrink-0 text-amber-300"
            />
            <span>
              Nedostaje za plan:{" "}
              {data.preview.missing
                .map((m) => `${m.name} (${m.code})`)
                .join(", ")}
            </span>
          </p>
        )}
        {data.preview.bandRetest.length > 0 && (
          <p className="flex gap-2 text-sm text-amber-100">
            <WarningIcon
              aria-hidden
              className="mt-0.5 size-4 shrink-0 text-amber-300"
            />
            <span>
              Ponovni test sa gumom:{" "}
              {data.preview.bandRetest
                .map((b) => `${b.name} (${b.value} < ${b.min})`)
                .join(", ")}
            </span>
          </p>
        )}
        {data.preview.bezAZ && (
          <p className="text-sm text-muted-foreground">
            Plan bez apsolutnog zgiba (AZ manji od 5, prazan ili lakat režim).
          </p>
        )}
        {data.preview.noDipsMax && (
          <p className="text-sm text-muted-foreground">
            Bez maxa propadanja: plan kreće od P0, zamene se računaju od skleka.
          </p>
        )}
        <p className="text-xs text-muted-foreground">
          Izvedeni maxevi (N, Zs, Ps) se računaju iz testiranih ako ih ne
          testiraš. Preporuka: testiraj Zs i Ps.
        </p>
      </section>

      {actions}
    </div>
  )
}

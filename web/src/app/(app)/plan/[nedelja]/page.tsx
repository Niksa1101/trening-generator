import { CaretLeftIcon, CaretRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"
import { notFound } from "next/navigation"

import { DayStatusBadge, PhaseBadges, WeekKindBadge } from "@/components/plan"
import { Badge } from "@/components/ui/badge"
import { buttonVariants } from "@/components/ui/button"
import { requireUser } from "@/lib/auth/require-user"
import { formatIsoDate, formatIsoRange, todayIso } from "@/lib/format/date"
import { DAY_TYPE_LABEL, dayNotes, daySummary } from "@/lib/format/notation"
import { cn } from "@/lib/utils"
import { getCycleDayBounds, getWeek } from "@/server/services"

export const metadata: Metadata = { title: "Nedelja · Trening generator" }

/** URL nedelje je 1-based (`/plan/1` = test nedelja); u bazi je `week_index` od 0. */
function parseWeek(raw: string): number | null {
  if (!/^\d{1,3}$/.test(raw)) return null
  const n = Number(raw)
  return n >= 1 ? n - 1 : null
}

// Nedelja (PRD F4.2): 7 dana sa statusom, oznakom faze i izostavljenim danima.
export default async function NedeljaPage(props: {
  params: Promise<{ nedelja: string }>
}) {
  const { user } = await requireUser()
  const { nedelja } = await props.params
  const weekIndex = parseWeek(nedelja)
  if (weekIndex === null) notFound()
  const data = await getWeek(user.id, weekIndex)
  if (!data) notFound()
  const next = await getWeek(user.id, weekIndex + 1)
  // Ciklus iz retesta nema dane test nedelje (D35): bez linka na nepostojeću nedelju.
  const bounds = await getCycleDayBounds(user.id, data.cycle.id)
  const hasPrev =
    weekIndex > 0 && !!bounds && bounds.first < data.week.startDate
  const today = todayIso()
  const { week, days } = data

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-col gap-2">
        <Link
          href="/plan"
          className="flex min-h-11 w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground"
        >
          <CaretLeftIcon aria-hidden /> Plan ciklusa
        </Link>
        <h1 className="font-heading text-2xl font-semibold">
          Nedelja {weekIndex + 1}
        </h1>
        <div className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
          <WeekKindBadge kind={week.weekKind} />
          {week.phase && <span>{week.phase}</span>}
          <span>{formatIsoRange(week.startDate, week.endDate)}</span>
        </div>
      </div>

      <ol className="flex flex-col gap-2">
        {days.map((d) => {
          const isToday = d.date === today
          const notes = dayNotes(d.notes)
          const rest = d.dayType === "odmor"
          return (
            <li key={d.id}>
              <Link
                href={`/plan/dan/${d.date}`}
                className={cn(
                  "flex min-h-16 items-center gap-3 rounded-xl border bg-card px-4 py-3 hover:bg-muted",
                  isToday && "border-primary/60",
                  rest && "bg-transparent"
                )}
                aria-current={isToday ? "date" : undefined}
              >
                <span className="flex min-w-0 flex-1 flex-col gap-1">
                  <span className="flex flex-wrap items-center gap-2 text-sm">
                    <time dateTime={d.date} className="text-muted-foreground">
                      {formatIsoDate(d.date, "short")}
                    </time>
                    {isToday && <Badge>Danas</Badge>}
                    {!rest && <DayStatusBadge status={d.status} />}
                    <PhaseBadges elbow={d.elbowPhase} dips={d.dipsPhase} />
                  </span>
                  <span className="font-medium">
                    {rest ? "Odmor" : d.title}
                  </span>
                  {!rest && d.blocks.length > 0 && (
                    <span className="text-xs text-muted-foreground">
                      {DAY_TYPE_LABEL[d.dayType]}: {daySummary(d.blocks)}
                    </span>
                  )}
                  {notes.map((n) => (
                    <span key={n} className="text-xs text-amber-200">
                      {n}
                    </span>
                  ))}
                </span>
                <CaretRightIcon
                  aria-hidden
                  className="size-5 shrink-0 text-muted-foreground"
                />
              </Link>
            </li>
          )
        })}
      </ol>

      <nav aria-label="Nedelje" className="flex gap-3">
        {hasPrev && (
          <Link
            href={`/plan/${weekIndex}`}
            className={buttonVariants({
              variant: "outline",
              className: "h-11 flex-1",
            })}
          >
            <CaretLeftIcon aria-hidden /> Nedelja {weekIndex}
          </Link>
        )}
        {next && (
          <Link
            href={`/plan/${weekIndex + 2}`}
            className={buttonVariants({
              variant: "outline",
              className: "h-11 flex-1",
            })}
          >
            Nedelja {weekIndex + 2} <CaretRightIcon aria-hidden />
          </Link>
        )}
      </nav>
    </div>
  )
}

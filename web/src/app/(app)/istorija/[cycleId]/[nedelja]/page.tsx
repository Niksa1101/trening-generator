import { CaretLeftIcon, CaretRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"
import { notFound } from "next/navigation"

import { orNotFound, parseCycleId } from "@/components/history/load-history"
import { DayStatusBadge, PhaseBadges, WeekKindBadge } from "@/components/plan"
import { buttonVariants } from "@/components/ui/button"
import { requireUser } from "@/lib/auth/require-user"
import { formatIsoDate, formatIsoRange } from "@/lib/format/date"
import { DAY_TYPE_LABEL, dayNotes, daySummary } from "@/lib/format/notation"
import { cn } from "@/lib/utils"
import { getWeek } from "@/server/services"

export const metadata: Metadata = {
  title: "Nedelja · Istorija · Trening generator",
}

// Nedelja starog ciklusa (F10, samo čitanje). URL je 1-based kao `/plan/[nedelja]`.
export default async function IstorijaNedeljaPage(props: {
  params: Promise<{ cycleId: string; nedelja: string }>
}) {
  const { user } = await requireUser()
  const params = await props.params
  const cycleId = parseCycleId(params.cycleId)
  if (!/^\d{1,3}$/.test(params.nedelja) || Number(params.nedelja) < 1)
    notFound()
  const weekIndex = Number(params.nedelja) - 1
  const data = await orNotFound(() => getWeek(user.id, weekIndex, { cycleId }))
  if (!data) notFound()
  const next = await getWeek(user.id, weekIndex + 1, { cycleId })
  const base = `/istorija/${cycleId}`

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-col gap-2">
        <Link
          href={base}
          className="flex min-h-11 w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground"
        >
          <CaretLeftIcon aria-hidden /> Ciklus
        </Link>
        <h1 className="font-heading text-2xl font-semibold">
          Nedelja {weekIndex + 1}
        </h1>
        <div className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
          <WeekKindBadge kind={data.week.weekKind} />
          {data.week.phase && <span>{data.week.phase}</span>}
          <span>{formatIsoRange(data.week.startDate, data.week.endDate)}</span>
        </div>
      </div>

      <ol className="flex flex-col gap-2">
        {data.days.map((d) => {
          const rest = d.dayType === "odmor"
          return (
            <li key={d.id}>
              <Link
                href={`${base}/dan/${d.date}`}
                className={cn(
                  "flex min-h-16 items-center gap-3 rounded-xl border bg-card px-4 py-3 hover:bg-muted",
                  rest && "bg-transparent"
                )}
              >
                <span className="flex min-w-0 flex-1 flex-col gap-1">
                  <span className="flex flex-wrap items-center gap-2 text-sm">
                    <time dateTime={d.date} className="text-muted-foreground">
                      {formatIsoDate(d.date, "short")}
                    </time>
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
                  {dayNotes(d.notes).map((n) => (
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
        {weekIndex > 0 && (
          <Link
            href={`${base}/${weekIndex}`}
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
            href={`${base}/${weekIndex + 2}`}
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

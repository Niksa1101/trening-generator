import { CaretLeftIcon, CaretRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"
import { notFound } from "next/navigation"

import { DayView } from "@/components/plan"
import { buttonVariants } from "@/components/ui/button"
import { requireUser } from "@/lib/auth/require-user"
import { addDaysIso, formatIsoDate, isIsoDate } from "@/lib/format/date"
import { maxInfoTable } from "@/lib/format/notation"
import {
  getActiveCycleSummary,
  getCycleMaxes,
  getDay,
  phaseLabel,
} from "@/server/services"

export const metadata: Metadata = { title: "Dan · Trening generator" }

// Bilo koji dan aktivnog ciklusa iz sačuvanog plana (F4.1–F4.4), bez računanja.
export default async function DanPage(props: {
  params: Promise<{ datum: string }>
}) {
  const { user } = await requireUser()
  const { datum } = await props.params
  if (!isIsoDate(datum)) notFound()
  const day = await getDay(user.id, datum)
  if (!day) notFound()
  const maxes = maxInfoTable(await getCycleMaxes(user.id, day.cycleId))
  const cycle = await getActiveCycleSummary(user.id)
  // Susedni dani unutar ciklusa (pre zaključavanja postoji samo test nedelja).
  const first = cycle?.startDate ?? datum
  const last =
    cycle?.endDate ?? (cycle ? addDaysIso(cycle.startDate, 6) : datum)
  const prev = addDaysIso(datum, -1)
  const next = addDaysIso(datum, 1)

  return (
    <div className="flex flex-col gap-5">
      <Link
        href={`/plan/${day.weekIndex + 1}`}
        className="flex min-h-11 w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground"
      >
        <CaretLeftIcon aria-hidden /> Nedelja {day.weekIndex + 1}
      </Link>
      <DayView
        day={day}
        maxes={maxes}
        headingLevel={1}
        phase={
          cycle
            ? phaseLabel(cycle.template, day.weekKind, day.templateWeek)
            : null
        }
      />
      <nav aria-label="Dani" className="flex gap-3">
        {prev >= first && (
          <Link
            href={`/plan/dan/${prev}`}
            className={buttonVariants({
              variant: "outline",
              className: "h-11 flex-1",
            })}
          >
            <CaretLeftIcon aria-hidden /> {formatIsoDate(prev, "short")}
          </Link>
        )}
        {next <= last && (
          <Link
            href={`/plan/dan/${next}`}
            className={buttonVariants({
              variant: "outline",
              className: "h-11 flex-1",
            })}
          >
            {formatIsoDate(next, "short")} <CaretRightIcon aria-hidden />
          </Link>
        )}
      </nav>
    </div>
  )
}

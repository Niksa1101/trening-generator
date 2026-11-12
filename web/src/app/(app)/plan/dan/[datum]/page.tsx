import { CaretLeftIcon, CaretRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"
import { notFound } from "next/navigation"

import { TrackedDayView } from "@/components/plan"
import { buttonVariants } from "@/components/ui/button"
import { requireUser } from "@/lib/auth/require-user"
import { addDaysIso, formatIsoDate, isIsoDate } from "@/lib/format/date"
import { maxInfoTable } from "@/lib/format/notation"
import {
  getActiveCycleSummary,
  getCycleDayBounds,
  getCycleMaxes,
  getDay,
  phaseLabel,
} from "@/server/services"

export const metadata: Metadata = { title: "Dan · Trening generator" }

// Bilo koji dan aktivnog ciklusa iz sačuvanog plana (F4.1–F4.4) sa čekiranjem serija (F5) i
// tajmerima (F6). Dani zatvorenih ciklusa su u /istorija (samo za čitanje).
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
  // Susedni dani samo unutar upisanog plana: ciklus iz retesta nema dane test nedelje (D35),
  // pa `start_date` ne sme biti granica (link bi vodio na 404).
  const bounds = await getCycleDayBounds(user.id, day.cycleId)
  const first = bounds?.first ?? datum
  const last = bounds?.last ?? datum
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
      <TrackedDayView
        day={day}
        maxes={maxes}
        headingLevel={1}
        editable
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

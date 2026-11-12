import { CaretLeftIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"
import { notFound } from "next/navigation"

import { orNotFound, parseCycleId } from "@/components/history/load-history"
import { DayView } from "@/components/plan"
import { requireUser } from "@/lib/auth/require-user"
import { isIsoDate } from "@/lib/format/date"
import { maxInfoTable } from "@/lib/format/notation"
import {
  getCycleMaxes,
  getDay,
  getHistoryCycle,
  phaseLabel,
} from "@/server/services"

export const metadata: Metadata = {
  title: "Dan · Istorija · Trening generator",
}

// Dan starog ciklusa (F10): `DayView` bez kontrola serija i tajmera, samo za čitanje.
export default async function IstorijaDanPage(props: {
  params: Promise<{ cycleId: string; datum: string }>
}) {
  const { user } = await requireUser()
  const params = await props.params
  const cycleId = parseCycleId(params.cycleId)
  if (!isIsoDate(params.datum)) notFound()
  const detail = await orNotFound(() => getHistoryCycle(user.id, cycleId))
  const day = await getDay(user.id, params.datum, { cycleId })
  if (!day) notFound()
  const maxes = maxInfoTable(await getCycleMaxes(user.id, cycleId))

  return (
    <div className="flex flex-col gap-5">
      <Link
        href={`/istorija/${cycleId}/${day.weekIndex + 1}`}
        className="flex min-h-11 w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground"
      >
        <CaretLeftIcon aria-hidden /> Nedelja {day.weekIndex + 1}
      </Link>
      <DayView
        day={day}
        maxes={maxes}
        headingLevel={1}
        phase={phaseLabel(
          detail.cycle.template,
          day.weekKind,
          day.templateWeek
        )}
      />
    </div>
  )
}

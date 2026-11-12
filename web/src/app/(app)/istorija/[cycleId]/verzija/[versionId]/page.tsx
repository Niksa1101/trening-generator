import { CaretLeftIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"
import { notFound } from "next/navigation"

import { orNotFound, parseCycleId } from "@/components/history/load-history"
import { DayView } from "@/components/plan"
import { Badge } from "@/components/ui/badge"
import { requireUser } from "@/lib/auth/require-user"
import { formatIsoDate, todayIso } from "@/lib/format/date"
import { maxInfoTable } from "@/lib/format/notation"
import { planVersionRefSchema } from "@/lib/validation/history"
import {
  getCycleMaxes,
  getHistoryCycle,
  getPlanVersionDays,
} from "@/server/services"

export const metadata: Metadata = {
  title: "Verzija plana · Istorija · Trening generator",
}

// Dani jedne verzije plana (DB §5.2), i zamenjeni; samo za čitanje.
export default async function VerzijaPage(props: {
  params: Promise<{ cycleId: string; versionId: string }>
}) {
  const { user } = await requireUser()
  const params = await props.params
  const cycleId = parseCycleId(params.cycleId)
  const ref = planVersionRefSchema.safeParse({
    cycleId,
    versionId: params.versionId,
  })
  if (!ref.success) notFound()
  const detail = await orNotFound(() => getHistoryCycle(user.id, cycleId))
  const version = detail.versions.find((v) => v.id === ref.data.versionId)
  if (!version) notFound()
  const days = await orNotFound(() =>
    getPlanVersionDays(user.id, cycleId, ref.data.versionId)
  )
  const maxes = maxInfoTable(await getCycleMaxes(user.id, cycleId))
  const work = days.filter((d) => d.dayType !== "odmor")

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-col gap-2">
        <Link
          href={`/istorija/${cycleId}#verzije`}
          className="flex min-h-11 w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground"
        >
          <CaretLeftIcon aria-hidden /> Ciklus
        </Link>
        <h1 className="font-heading text-2xl font-semibold">
          Verzija {version.version}
        </h1>
        <p className="text-sm text-muted-foreground">
          {version.reason === "inicijalno" ? "Početni plan" : "Promena faze"} ·
          od {formatIsoDate(version.fromDate, "medium")} · {work.length} dana sa
          treningom
        </p>
      </div>

      <ol className="flex flex-col gap-2">
        {work.map((d) => (
          <li key={d.id}>
            <details className="group rounded-xl border bg-card px-4">
              <summary className="flex min-h-14 cursor-pointer flex-wrap items-center gap-2 py-2">
                <time
                  dateTime={d.date}
                  className="text-sm text-muted-foreground"
                >
                  {formatIsoDate(d.date, "short")}
                </time>
                <span className="font-medium">{d.title}</span>
                {d.supersededAt ? (
                  <Badge
                    variant="outline"
                    className="border-border bg-muted text-muted-foreground"
                  >
                    Zamenjen{" "}
                    {formatIsoDate(
                      todayIso(new Date(d.supersededAt)),
                      "dayMonth"
                    )}
                  </Badge>
                ) : (
                  <Badge variant="outline">Važeći</Badge>
                )}
              </summary>
              <div className="pb-4">
                <DayView day={d} maxes={maxes} />
              </div>
            </details>
          </li>
        ))}
      </ol>
    </div>
  )
}

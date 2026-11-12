import { CaretLeftIcon, CaretRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"

import {
  CycleStatusBadge,
  cycleDates,
  MaxComparisonTable,
  SetCompletionBar,
} from "@/components/history/history-parts"
import { orNotFound, parseCycleId } from "@/components/history/load-history"
import { WeekKindBadge } from "@/components/plan"
import { Badge } from "@/components/ui/badge"
import { requireUser } from "@/lib/auth/require-user"
import { formatIsoDate, formatIsoRange, todayIso } from "@/lib/format/date"
import { PHASE_DECISION_LABEL, phaseChangeText } from "@/lib/format/elbow"
import { GOAL_LABEL, plural, TEMPLATE_LABEL } from "@/lib/format/notation"
import { getCycleOverview, getHistoryCycle } from "@/server/services"

export const metadata: Metadata = {
  title: "Ciklus · Istorija · Trening generator",
}

// Ciklus samo za čitanje (PRD F10): sažetak, maxevi pre/posle, nedelje i verzije plana.
export default async function IstorijaCiklusPage(props: {
  params: Promise<{ cycleId: string }>
}) {
  const { user } = await requireUser()
  const cycleId = parseCycleId((await props.params).cycleId)
  const detail = await orNotFound(() => getHistoryCycle(user.id, cycleId))
  const overview = await getCycleOverview(user.id, { cycleId })
  const { cycle } = detail
  const closed = cycle.status === "zavrsen" || cycle.status === "prekinut"
  const weeks = (overview?.weeks ?? []).filter((w) => w.generated)

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-col gap-2">
        <Link
          href="/istorija"
          className="flex min-h-11 w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground"
        >
          <CaretLeftIcon aria-hidden /> Istorija
        </Link>
        <h1 className="font-heading text-2xl font-semibold">
          {GOAL_LABEL[cycle.goal]} · {TEMPLATE_LABEL[cycle.template]}
        </h1>
        <div className="flex flex-wrap items-center gap-2 text-sm text-muted-foreground">
          <CycleStatusBadge status={cycle.status} />
          {cycle.elbowMode && (
            <Badge
              variant="outline"
              className="border-amber-400/40 text-amber-200"
            >
              Lakat
            </Badge>
          )}
          <span>{cycleDates(cycle, detail.completedAt)}</span>
        </div>
        <p className="text-sm text-muted-foreground">
          {closed ? (
            "Samo za čitanje: zatvoren ciklus se ne može menjati."
          ) : (
            <>
              Ciklus je još aktivan;{" "}
              <Link href="/plan" className="underline underline-offset-4">
                plan
              </Link>{" "}
              se menja na stranici Plan.
            </>
          )}
        </p>
      </div>

      <section className="flex flex-col gap-3" aria-labelledby="maxevi">
        <h2 id="maxevi" className="font-heading text-lg font-semibold">
          Maxevi i serije
        </h2>
        <MaxComparisonTable maxes={detail.maxes} />
        <SetCompletionBar sets={detail.sets} />
      </section>

      <section className="flex flex-col gap-3" aria-labelledby="nedelje">
        <h2 id="nedelje" className="font-heading text-lg font-semibold">
          Nedelje
        </h2>
        {weeks.length === 0 ? (
          <p className="text-sm text-muted-foreground">Plan nije generisan.</p>
        ) : (
          <ol className="flex flex-col gap-2">
            {weeks.map((w) => (
              <li key={w.weekIndex}>
                <Link
                  href={`/istorija/${cycle.id}/${w.weekIndex + 1}`}
                  className="flex min-h-14 items-center gap-3 rounded-xl border bg-card px-4 py-2 hover:bg-muted"
                >
                  <span className="flex min-w-0 flex-1 flex-col gap-1">
                    <span className="flex flex-wrap items-center gap-2">
                      <span className="font-medium">
                        Nedelja {w.weekIndex + 1}
                      </span>
                      <WeekKindBadge kind={w.weekKind} />
                    </span>
                    <span className="text-xs text-muted-foreground">
                      {w.phase ? `${w.phase} · ` : ""}
                      {formatIsoRange(w.startDate, w.endDate)} ·{" "}
                      {w.progress.completed}/{w.progress.workDays} završeno
                    </span>
                  </span>
                  <CaretRightIcon
                    aria-hidden
                    className="size-5 shrink-0 text-muted-foreground"
                  />
                </Link>
              </li>
            ))}
          </ol>
        )}
      </section>

      <section
        className="flex scroll-mt-20 flex-col gap-3"
        aria-labelledby="verzije-naslov"
        id="verzije"
      >
        <div>
          <h2
            id="verzije-naslov"
            className="font-heading text-lg font-semibold"
          >
            Verzije plana
          </h2>
          <p className="text-sm text-muted-foreground">
            Posle potvrde faze plan se preračunava od prvog nezapočetog dana;
            stari budući dani ostaju ovde.
          </p>
        </div>
        <ol className="flex flex-col gap-2">
          {detail.versions.map((v) => (
            <li
              key={v.id}
              className="flex flex-col gap-2 rounded-xl border px-4 py-3"
            >
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-medium">Verzija {v.version}</span>
                <Badge variant="outline">
                  {v.reason === "inicijalno" ? "Početni plan" : "Promena faze"}
                </Badge>
              </div>
              <p className="text-sm text-muted-foreground">
                Od {formatIsoDate(v.fromDate, "medium")} · napravljena{" "}
                {formatIsoDate(todayIso(new Date(v.createdAt)), "dayMonth")}
                {v.decision &&
                  ` · ${v.decision.kind}: ${phaseChangeText(v.decision.from, v.decision.to)} (${PHASE_DECISION_LABEL[v.decision.decision].toLowerCase()})`}
              </p>
              <p className="text-sm text-muted-foreground">
                {v.currentDays}{" "}
                {plural(
                  v.currentDays,
                  "važeći dan",
                  "važeća dana",
                  "važećih dana"
                )}
                {v.supersededDays.length > 0 &&
                  ` · ${v.supersededDays.length} ${plural(v.supersededDays.length, "zamenjen dan", "zamenjena dana", "zamenjenih dana")}`}
              </p>
              <Link
                href={`/istorija/${cycle.id}/verzija/${v.id}`}
                className="flex min-h-11 w-fit items-center gap-1 text-sm text-primary hover:underline"
              >
                Dani ove verzije{" "}
                <CaretRightIcon aria-hidden className="size-4" />
              </Link>
            </li>
          ))}
        </ol>
      </section>
    </div>
  )
}

import { CaretRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"

import { NoCycleCard } from "@/components/cycle/no-cycle-card"
import { ProgressChart, WeekKindBadge } from "@/components/plan"
import { Badge } from "@/components/ui/badge"
import { requireUser } from "@/lib/auth/require-user"
import { formatIsoDate, formatIsoRange } from "@/lib/format/date"
import { GOAL_LABEL, plural, TEMPLATE_LABEL } from "@/lib/format/notation"
import { cn } from "@/lib/utils"
import { getCycleOverview, getProgress } from "@/server/services"

export const metadata: Metadata = { title: "Plan · Trening generator" }

const STATUS_LABEL = {
  testiranje: "test nedelja",
  trening: "trening",
  deload: "deload",
  retest: "retest",
  zavrsen: "završen",
  prekinut: "prekinut",
} as const

// Ciklus (PRD F4.3): sve nedelje sa vrstom i napretkom. URL nedelje je 1-based (Sistem: ned. 1 = test).
export default async function PlanPage() {
  const { user } = await requireUser()
  const overview = await getCycleOverview(user.id)
  if (!overview) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-heading text-2xl font-semibold">Plan</h1>
        <NoCycleCard />
      </div>
    )
  }
  const { cycle, weeks, currentWeekIndex } = overview
  const progress = cycle.maxesLockedAt
    ? await getProgress(user.id, cycle.id)
    : null
  // Ciklus nastao iz retesta (D35): njegova test nedelja je retest prethodnog ciklusa.
  const fromRetest = !!cycle.maxesLockedAt && (weeks[0]?.weekIndex ?? 0) > 0

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-col gap-1">
        <h1 className="font-heading text-2xl font-semibold">Plan ciklusa</h1>
        <p className="text-sm text-muted-foreground">
          {GOAL_LABEL[cycle.goal]} · {TEMPLATE_LABEL[cycle.template]} ·{" "}
          {STATUS_LABEL[cycle.status]}
          {cycle.elbowMode && " · lakat režim"}
        </p>
        <p className="text-sm text-muted-foreground">
          {formatIsoDate(cycle.startDate, "medium")}
          {cycle.endDate && ` – ${formatIsoDate(cycle.endDate, "medium")}`}
        </p>
      </div>

      {fromRetest && (
        <p className="rounded-xl border border-dashed px-4 py-3 text-sm text-muted-foreground">
          Nedelja 1 (test) ovog ciklusa je retest prethodnog ciklusa; rezultati
          su u{" "}
          <Link
            href="/istorija"
            className="text-foreground underline underline-offset-4"
          >
            istoriji
          </Link>
          .
        </p>
      )}

      <ol className="flex flex-col gap-2">
        {weeks.map((w) => {
          const current = w.weekIndex === currentWeekIndex
          const omitted = w.days.filter((d) =>
            d.notes?.includes("Izostavljeno zbog rasporeda")
          ).length
          const content = (
            <>
              <span className="flex min-w-0 flex-1 flex-col gap-1.5">
                <span className="flex flex-wrap items-center gap-2">
                  <span className="font-medium">Nedelja {w.weekIndex + 1}</span>
                  <WeekKindBadge kind={w.weekKind} />
                  {current && <Badge>Ova nedelja</Badge>}
                </span>
                <span className="text-sm text-muted-foreground">
                  {w.phase ?? ""}
                  {w.phase ? " · " : ""}
                  {formatIsoRange(w.startDate, w.endDate)}
                </span>
                {w.generated && w.progress.workDays > 0 && (
                  <span className="flex items-center gap-3">
                    <span
                      className="h-1.5 flex-1 overflow-hidden rounded-full bg-muted"
                      role="progressbar"
                      aria-valuemin={0}
                      aria-valuemax={100}
                      aria-valuenow={w.progress.percent}
                      aria-label={`Napredak nedelje ${w.weekIndex + 1}`}
                    >
                      <span
                        className="block h-full rounded-full bg-primary"
                        style={{ width: `${w.progress.percent}%` }}
                      />
                    </span>
                    <span className="text-xs text-muted-foreground tabular-nums">
                      {w.progress.completed}/{w.progress.workDays}
                      {w.progress.partial
                        ? ` · ${w.progress.partial} delim.`
                        : ""}
                      {w.progress.skipped
                        ? ` · ${w.progress.skipped} presk.`
                        : ""}
                    </span>
                  </span>
                )}
                {!w.generated && (
                  <span className="text-xs text-muted-foreground">
                    Generiše se posle zaključavanja maxeva
                  </span>
                )}
                {omitted > 0 && (
                  <span className="text-xs text-amber-200">
                    {omitted}{" "}
                    {plural(
                      omitted,
                      "dan izostavljen",
                      "dana izostavljena",
                      "dana izostavljeno"
                    )}{" "}
                    zbog rasporeda
                  </span>
                )}
              </span>
              {w.generated && (
                <CaretRightIcon
                  aria-hidden
                  className="size-5 shrink-0 text-muted-foreground"
                />
              )}
            </>
          )
          const cls = cn(
            "flex min-h-16 items-center gap-3 rounded-xl border bg-card px-4 py-3",
            current && "border-primary/60"
          )
          return (
            <li key={w.weekIndex}>
              {w.generated ? (
                <Link
                  href={`/plan/${w.weekIndex + 1}`}
                  className={cn(cls, "hover:bg-muted")}
                  aria-current={current ? "date" : undefined}
                >
                  {content}
                </Link>
              ) : (
                <div className={cn(cls, "opacity-80")}>{content}</div>
              )}
            </li>
          )
        })}
      </ol>

      {progress && (
        <section aria-labelledby="napredak" className="flex flex-col gap-3">
          <h2 id="napredak" className="font-heading text-xl font-semibold">
            Napredak
          </h2>
          <p className="text-sm text-muted-foreground">
            Volumen po obrascu po nedeljama: plan naspram urađenog.
          </p>
          <ProgressChart data={progress} currentWeekIndex={currentWeekIndex} />
        </section>
      )}
    </div>
  )
}

import { CaretRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"

import {
  CycleStatusBadge,
  cycleDates,
  MaxComparisonTable,
  SetCompletionBar,
} from "@/components/history/history-parts"
import { Badge } from "@/components/ui/badge"
import { requireUser } from "@/lib/auth/require-user"
import { GOAL_LABEL, TEMPLATE_LABEL } from "@/lib/format/labels"
import { listCycleHistory } from "@/server/services"

export const metadata: Metadata = { title: "Istorija · Trening generator" }

// Istorija (PRD F10): završeni i prekinuti ciklusi, najnoviji prvi; detalj je samo za čitanje.
export default async function IstorijaPage() {
  const { user } = await requireUser()
  const items = await listCycleHistory(user.id)

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-col gap-1">
        <h1 className="font-heading text-2xl font-semibold">Istorija</h1>
        <p className="text-sm text-muted-foreground">
          Završeni i prekinuti ciklusi. Izvoz svih podataka je u{" "}
          <Link
            href="/podesavanja#izvoz"
            className="underline underline-offset-4"
          >
            podešavanjima
          </Link>
          .
        </p>
      </div>

      {items.length === 0 ? (
        <p className="rounded-xl border border-dashed px-4 py-6 text-center text-muted-foreground">
          Još nema završenih ciklusa.
        </p>
      ) : (
        <ol className="flex flex-col gap-3">
          {items.map(({ cycle, completedAt, maxes, sets }) => (
            <li
              key={cycle.id}
              className="flex flex-col gap-3 rounded-xl bg-card px-4 py-4 ring-1 ring-foreground/10"
            >
              <Link
                href={`/istorija/${cycle.id}`}
                className="-mx-2 -my-1 flex min-h-11 items-center gap-3 rounded-lg px-2 py-1 hover:bg-muted"
              >
                <span className="flex min-w-0 flex-1 flex-col gap-1">
                  <span className="flex flex-wrap items-center gap-2">
                    <span className="font-heading text-lg font-semibold">
                      {GOAL_LABEL[cycle.goal]}
                    </span>
                    <span className="text-sm text-muted-foreground">
                      {TEMPLATE_LABEL[cycle.template]}
                    </span>
                    <CycleStatusBadge status={cycle.status} />
                    {cycle.elbowMode && (
                      <Badge
                        variant="outline"
                        className="border-amber-400/40 text-amber-200"
                      >
                        Lakat
                      </Badge>
                    )}
                  </span>
                  <span className="text-sm text-muted-foreground">
                    {cycleDates(cycle, completedAt)}
                  </span>
                </span>
                <CaretRightIcon
                  aria-hidden
                  className="size-5 shrink-0 text-muted-foreground"
                />
              </Link>
              <MaxComparisonTable maxes={maxes} />
              <SetCompletionBar sets={sets} />
            </li>
          ))}
        </ol>
      )}
    </div>
  )
}

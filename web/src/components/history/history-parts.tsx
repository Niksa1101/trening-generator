import {
  ArrowDownIcon,
  ArrowUpIcon,
  MinusIcon,
} from "@phosphor-icons/react/ssr"

import { Badge } from "@/components/ui/badge"
import type { CycleStatus } from "@/lib/db/schema/enums"
import { formatIsoDate, formatIsoRange, todayIso } from "@/lib/format/date"
import {
  formatMaxChange,
  formatPctChange,
  formatSetCompletion,
  formatSigned,
  maxTrend,
} from "@/lib/format/history"
import { baseLabel, testName } from "@/lib/format/notation"
import { cn } from "@/lib/utils"
import type {
  CycleSummary,
  MaxComparison,
  SetCompletion,
} from "@/server/services"

// Delovi prikaza istorije (PRD F10). Serverske komponente bez I/O.

export const CYCLE_STATUS_LABEL: Record<CycleStatus, string> = {
  testiranje: "Test nedelja",
  trening: "U toku",
  deload: "Deload",
  retest: "Retest",
  zavrsen: "Završen",
  prekinut: "Prekinut",
}

export function CycleStatusBadge({ status }: { status: CycleStatus }) {
  return (
    <Badge
      variant="outline"
      className={cn(
        status === "zavrsen" &&
          "border-primary/50 bg-primary/15 text-green-200",
        status === "prekinut" && "border-border bg-muted text-muted-foreground"
      )}
    >
      {CYCLE_STATUS_LABEL[status]}
    </Badge>
  )
}

/** "2. nov – 13. dec 2026." (isti oblik za početak i kraj). */
export function cycleDates(
  cycle: CycleSummary,
  completedAt: string | null
): string {
  // Prekinut ciklus: dan prekida (planirani kraj nije dostignut).
  const closedOn = completedAt ? todayIso(new Date(completedAt)) : null
  const end =
    cycle.status === "prekinut"
      ? (closedOn ?? cycle.endDate)
      : (cycle.endDate ?? closedOn)
  return end
    ? `${formatIsoRange(cycle.startDate, end)} ${end.slice(0, 4)}.`
    : formatIsoDate(cycle.startDate, "long")
}

const TREND = {
  gore: { Icon: ArrowUpIcon, cls: "text-green-300", label: "više" },
  dole: { Icon: ArrowDownIcon, cls: "text-red-300", label: "manje" },
  isto: { Icon: MinusIcon, cls: "text-muted-foreground", label: "isto" },
  nepoznato: {
    Icon: MinusIcon,
    cls: "text-muted-foreground",
    label: "bez retesta",
  },
} as const

/** Maxevi pre → posle sa razlikom i % (F10). */
export function MaxComparisonTable({
  maxes,
}: {
  maxes: readonly MaxComparison[]
}) {
  if (!maxes.length)
    return (
      <p className="text-sm text-muted-foreground">Nema upisanih maxeva.</p>
    )
  return (
    <table className="w-full text-sm">
      <caption className="sr-only">Maxevi pre i posle ciklusa</caption>
      <thead>
        <tr className="text-left text-xs text-muted-foreground">
          <th scope="col" className="py-1 font-normal">
            Test
          </th>
          <th scope="col" className="py-1 text-right font-normal">
            Pre
          </th>
          <th scope="col" className="py-1 text-right font-normal">
            Posle
          </th>
          <th scope="col" className="py-1 text-right font-normal">
            Razlika
          </th>
        </tr>
      </thead>
      <tbody>
        {maxes.map((m) => {
          const t = TREND[maxTrend(m)]
          return (
            <tr
              key={m.code}
              className="border-t border-border/60"
              title={formatMaxChange(m)}
            >
              <th scope="row" className="py-1.5 text-left font-normal">
                <span className="font-mono font-medium">
                  {baseLabel(m.code)}
                </span>{" "}
                <span className="hidden text-muted-foreground sm:inline">
                  {testName(m.code)}
                </span>
              </th>
              <td className="py-1.5 text-right tabular-nums">
                {m.before ?? "—"}
              </td>
              <td className="py-1.5 text-right tabular-nums">
                {m.after ?? "—"}
              </td>
              <td className={cn("py-1.5 text-right tabular-nums", t.cls)}>
                <span className="inline-flex items-center gap-1">
                  <t.Icon aria-hidden className="size-3.5" />
                  {m.diff === null ? (
                    <span className="sr-only">{t.label}</span>
                  ) : (
                    <>
                      {formatSigned(m.diff)}
                      {m.pct !== null && (
                        <span className="text-xs">
                          ({formatPctChange(m.pct)})
                        </span>
                      )}
                    </>
                  )}
                </span>
              </td>
            </tr>
          )
        })}
      </tbody>
    </table>
  )
}

/** Procenat odrađenih serija (F10). */
export function SetCompletionBar({ sets }: { sets: SetCompletion }) {
  const pct = sets.pct ?? 0
  return (
    <div className="flex flex-col gap-1">
      <span
        className="h-1.5 overflow-hidden rounded-full bg-muted"
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(pct)}
        aria-label="Odrađene serije"
      >
        <span
          className="block h-full rounded-full bg-primary"
          style={{ width: `${pct}%` }}
        />
      </span>
      <span className="text-xs text-muted-foreground">
        Odrađeno: {formatSetCompletion(sets)}
      </span>
    </div>
  )
}

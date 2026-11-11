import { Badge } from "@/components/ui/badge"
import type { DayStatus } from "@/lib/db/schema/enums"
import type { DipsPhase, ElbowPhase, WeekKind } from "@/lib/engine/types"
import { WEEK_KIND_LABEL } from "@/lib/format/notation"
import { cn } from "@/lib/utils"

const STATUS: Record<DayStatus, { label: string; className: string }> = {
  planiran: {
    label: "Planiran",
    className: "border-border text-muted-foreground",
  },
  delimicno: {
    label: "Delimično",
    className: "border-amber-400/40 bg-amber-400/10 text-amber-200",
  },
  zavrsen: {
    label: "Završen",
    className: "border-primary/50 bg-primary/20 text-green-200",
  },
  preskocen: {
    label: "Preskočen",
    className: "border-border bg-muted text-muted-foreground line-through",
  },
}

/** Status dana (F4.2): planiran / završen / delimično / preskočen. */
export function DayStatusBadge({
  status,
  className,
}: {
  status: DayStatus
  className?: string
}) {
  const s = STATUS[status]
  return (
    <Badge variant="outline" className={cn(s.className, className)}>
      {s.label}
    </Badge>
  )
}

const WEEK_KIND_CLASS: Record<WeekKind, string> = {
  test: "border-sky-400/40 bg-sky-400/10 text-sky-200",
  trening: "border-border text-foreground",
  lakat_deload: "border-amber-400/40 bg-amber-400/10 text-amber-200",
  deload: "border-violet-400/40 bg-violet-400/10 text-violet-200",
  retest: "border-sky-400/40 bg-sky-400/10 text-sky-200",
}

export function WeekKindBadge({ kind }: { kind: WeekKind }) {
  return (
    <Badge variant="outline" className={WEEK_KIND_CLASS[kind]}>
      {WEEK_KIND_LABEL[kind]}
    </Badge>
  )
}

/** L/P faza (lakat režim, F4.2). */
export function PhaseBadges({
  elbow,
  dips,
}: {
  elbow: ElbowPhase | null
  dips: DipsPhase | null
}) {
  if (!elbow && !dips) return null
  return (
    <>
      {elbow && (
        <Badge
          variant="outline"
          className="border-amber-400/40 text-amber-200"
          title="Faza lakta"
        >
          {elbow}
        </Badge>
      )}
      {dips && (
        <Badge
          variant="outline"
          className="border-amber-400/40 text-amber-200"
          title="Faza propadanja"
        >
          {dips}
        </Badge>
      )}
    </>
  )
}

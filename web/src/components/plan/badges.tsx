import { Badge } from "@/components/ui/badge"
import type { DipsPhase, ElbowPhase, WeekKind } from "@/lib/engine/types"
import { WEEK_KIND_LABEL } from "@/lib/format/notation"

export { DayStatusBadge } from "./status-badge"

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

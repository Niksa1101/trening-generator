import { Badge } from "@/components/ui/badge"
import type { DayStatus } from "@/lib/db/schema/enums"
import { cn } from "@/lib/utils"

// Bez uvoza notacije (engine podaci), da je mogu koristiti i klijentske komponente.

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

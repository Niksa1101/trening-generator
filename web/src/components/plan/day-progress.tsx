"use client"

import {
  ArrowCounterClockwiseIcon,
  SkipForwardIcon,
} from "@phosphor-icons/react"

import { Button } from "@/components/ui/button"
import type { DayStatus } from "@/lib/db/schema/enums"

import { useDayTracker } from "./day-tracker"
import { DayStatusBadge } from "./status-badge"

/** Status dana koji prati čekiranje (F5.2); bez `DayTracker`-a statični iz plana. */
export function LiveDayStatus({ fallback }: { fallback: DayStatus }) {
  const tracker = useDayTracker()
  return <DayStatusBadge status={tracker?.status ?? fallback} />
}

/** Napredak dana (X / Y serija) i "Preskoči dan" / "Vrati dan" (F5.2). */
export function DayProgress() {
  const tracker = useDayTracker()
  if (!tracker || tracker.totalSets === 0) return null
  const { doneSets, totalSets, status, editable, busy } = tracker
  const percent = Math.round((100 * doneSets) / totalSets)
  const skipped = status === "preskocen"

  return (
    <div className="flex flex-col gap-2 rounded-xl bg-muted/40 px-4 py-3">
      <div className="flex items-center justify-between gap-3 text-sm">
        <span>
          Serije:{" "}
          <span className="font-mono font-semibold tabular-nums">
            {doneSets} / {totalSets}
          </span>
        </span>
        {editable && (
          <Button
            variant="ghost"
            className="h-11"
            disabled={busy}
            onClick={() => void tracker.setSkipped(!skipped)}
          >
            {skipped ? (
              <>
                <ArrowCounterClockwiseIcon aria-hidden /> Vrati dan
              </>
            ) : (
              <>
                <SkipForwardIcon aria-hidden /> Preskoči dan
              </>
            )}
          </Button>
        )}
      </div>
      <div
        className="h-1.5 overflow-hidden rounded-full bg-muted"
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={totalSets}
        aria-valuenow={doneSets}
        aria-label="Čekirane serije"
      >
        <div
          className="h-full rounded-full bg-primary transition-[width]"
          style={{ width: `${percent}%` }}
        />
      </div>
      {skipped && (
        <p className="text-xs text-muted-foreground">
          Dan je preskočen. Čekirana serija ga vraća u automatski status.
        </p>
      )}
      {!editable && (
        <p className="text-xs text-muted-foreground">
          Ciklus je završen: serije su samo za pregled.
        </p>
      )}
    </div>
  )
}

import type { ReactNode } from "react"

import type { MaxInfoTable } from "@/lib/format/notation"
import type { PlanDayView } from "@/server/services/plan-mapper"

import { DayProgress } from "./day-progress"
import { DayTracker } from "./day-tracker"
import { DayView } from "./day-view"
import { SetControls } from "./set-controls"
import { trackerDay } from "./tracker-data"

/**
 * Dan sa čekiranjem serija (F5) i tajmerima (F6): `DayView` u `DayTracker`-u, kvadratići ispod
 * svake stavke, napredak i "Preskoči dan". `editable = false` (zatvoren ciklus) samo prikazuje.
 */
export function TrackedDayView({
  day,
  editable,
  maxes,
  phase,
  headingLevel,
  children,
}: {
  day: PlanDayView
  editable: boolean
  maxes?: MaxInfoTable
  phase?: string | null
  headingLevel?: 1 | 2
  children?: ReactNode
}) {
  const training = day.dayType !== "odmor"
  return (
    <DayTracker day={trackerDay(day, editable)}>
      <DayView
        day={day}
        maxes={maxes}
        phase={phase}
        headingLevel={headingLevel}
        showTimer={editable && training}
        renderSetControls={(item) => <SetControls itemId={item.id} />}
      >
        {children}
        {training && <DayProgress />}
      </DayView>
    </DayTracker>
  )
}

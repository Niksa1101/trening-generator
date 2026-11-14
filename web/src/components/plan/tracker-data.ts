import type { DayStatus } from "@/lib/db/schema/enums"
import type { RestKind } from "@/lib/engine/types"
import { blockTitle, exerciseName, formatRest } from "@/lib/format/notation"
import { isOptionalItem, itemSetCount } from "@/lib/plan/set-count"
import type { PlanDayView, SetLogView } from "@/server/services/plan-mapper"

// Podaci za čekiranje serija (F5) u klijentskom stablu: samo ono što `DayTracker` i tajmeri
// trebaju, sa nazivima formatiranim na serveru (klijent ne vuče katalog vežbi iz engine-a).

export interface TrackerItem {
  id: string
  position: number
  name: string
  reps: number | null
  repsScheme: number[] | null
  durationSec: number | null
  perLeg: boolean
  /** Broj serija za čekiranje (`set-count.ts`, D44). */
  count: number
  /** Penalty serija (D70-ui): brojač kaznenih serija po seriji glavne vežbe, ne ulazi u status. */
  optional: boolean
  logs: SetLogView[]
}

export interface TrackerBlock {
  id: string
  kind: string
  title: string
  /** Pauza u notaciji plana ("Do 90s", "EMOM 40s × 15"). */
  restLabel: string | null
  restKind: RestKind
  restSec: number | null
  restPerRepSec: number | null
  emomIntervalSec: number | null
  sets: number | null
  meta: Record<string, unknown>
  items: TrackerItem[]
}

export interface TrackerDay {
  id: string
  date: string
  status: DayStatus
  /** Tekući ciklus: čekiranje dozvoljeno; zatvoren ciklus: samo za čitanje. */
  editable: boolean
  blocks: TrackerBlock[]
}

/** Ključevi `meta` koje koriste pauza i EMOM (ostatak ne ide u klijent). */
const META_KEYS = [
  "groups",
  "restExtraSec",
  "groupRestSec",
  "restMaxSec",
  "rotate",
  "circuits",
  "circuit",
  "holds",
  "hold",
  "penalty",
] as const

export function trackerDay(day: PlanDayView, editable: boolean): TrackerDay {
  return {
    id: day.id,
    date: day.date,
    status: day.status,
    editable,
    blocks: day.blocks
      .filter((b) => b.items.length > 0)
      .map((b) => {
        const meta: Record<string, unknown> = {}
        for (const k of META_KEYS)
          if (b.meta[k] !== undefined) meta[k] = b.meta[k]
        return {
          id: b.id,
          kind: b.kind,
          title: blockTitle(b),
          restLabel: formatRest(b),
          restKind: b.restKind,
          restSec: b.restSec,
          restPerRepSec: b.restPerRepSec,
          emomIntervalSec: b.emomIntervalSec,
          sets: b.sets,
          meta,
          items: b.items.map((it) => ({
            id: it.id,
            position: it.position,
            name: exerciseName(it.exerciseCode),
            reps: it.reps,
            repsScheme: it.repsScheme,
            durationSec: it.durationSec,
            perLeg: it.perLeg,
            count: itemSetCount(b, it, b.items.length),
            optional: isOptionalItem(b, it),
            logs: it.logs,
          })),
        }
      }),
  }
}

import { CalendarBlankIcon, WarningCircleIcon } from "@phosphor-icons/react/ssr"
import type { ReactNode } from "react"

import type { DayStatus } from "@/lib/db/schema/enums"
import type { GeneratedDay } from "@/lib/engine/types"
import { formatIsoDate } from "@/lib/format/date"
import {
  DAY_TYPE_LABEL,
  dayNotes,
  type MaxInfoTable,
} from "@/lib/format/notation"

import { PhaseBadges, WeekKindBadge } from "./badges"
import { BlockCard, type PlanBlockLike } from "./block-card"
import { LiveDayStatus } from "./day-progress"
import type { PlanItemLike } from "./item-row"

export type PlanDayLike<I extends PlanItemLike = PlanItemLike> = Omit<
  GeneratedDay,
  "blocks"
> & {
  id?: string
  status?: DayStatus
  blocks: PlanBlockLike<I>[]
}

export interface DayViewProps<I extends PlanItemLike = PlanItemLike> {
  day: PlanDayLike<I>
  /** Naziv faze nedelje ("Blok 2: …"), ako je poznat. */
  phase?: string | null
  maxes?: MaxInfoTable
  /** Naslov kao h1 (stranica dana) ili h2 (deo stranice). */
  headingLevel?: 1 | 2
  /** Dugme tajmera po bloku (pauza / EMOM, F6). */
  showTimer?: boolean
  renderSetControls?: (item: I, block: PlanBlockLike<I>) => ReactNode
  /** Dodatni sadržaj ispod zaglavlja (npr. link na test nedelju). */
  children?: ReactNode
}

/** Ceo dan iz sačuvanog plana (F4.1, F4.2): zaglavlje, oznake faze, napomene i blokovi. */
export function DayView<I extends PlanItemLike>({
  day,
  phase,
  maxes,
  headingLevel = 2,
  showTimer = false,
  renderSetControls,
  children,
}: DayViewProps<I>) {
  const Heading = headingLevel === 1 ? "h1" : "h2"
  const notes = dayNotes(day.notes)
  const rest = day.dayType === "odmor"

  return (
    <article className="flex flex-col gap-4" aria-label={day.title}>
      <header className="flex flex-col gap-2">
        <p className="flex items-center gap-1.5 text-sm text-muted-foreground">
          <CalendarBlankIcon aria-hidden className="size-4" />
          <time dateTime={day.date}>{formatIsoDate(day.date, "medium")}</time>
          <span aria-hidden>·</span>
          <span>{DAY_TYPE_LABEL[day.dayType]}</span>
        </p>
        <Heading className="font-heading text-2xl leading-tight font-semibold">
          {day.title}
        </Heading>
        <div className="flex flex-wrap items-center gap-1.5">
          <WeekKindBadge kind={day.weekKind} />
          {phase && (
            <span className="text-sm text-muted-foreground">{phase}</span>
          )}
          <PhaseBadges elbow={day.elbowPhase} dips={day.dipsPhase} />
          {day.status && !rest && <LiveDayStatus fallback={day.status} />}
        </div>
        {notes.length > 0 && (
          <ul className="flex flex-col gap-1 rounded-lg bg-muted/50 px-3 py-2 text-sm">
            {notes.map((n) => (
              <li key={n} className="flex items-start gap-2">
                <WarningCircleIcon
                  aria-hidden
                  className="mt-0.5 size-4 shrink-0 text-amber-300"
                />
                <span>{n}</span>
              </li>
            ))}
          </ul>
        )}
      </header>
      {children}
      {day.blocks.length > 0 ? (
        <div className="flex flex-col gap-3">
          {day.blocks.map((block) => (
            <BlockCard
              key={block.id ?? block.position}
              block={block}
              maxes={maxes}
              showTimer={showTimer}
              renderSetControls={renderSetControls}
            />
          ))}
        </div>
      ) : (
        rest && (
          <p className="rounded-xl border border-dashed px-4 py-6 text-center text-muted-foreground">
            Dan odmora.
          </p>
        )
      )}
    </article>
  )
}

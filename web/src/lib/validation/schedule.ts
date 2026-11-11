import { z } from "zod"

import {
  SCHEDULE_DAYS,
  SCHEDULE_SLOTS,
  type Schedule,
  type ScheduleDay,
} from "@/lib/db/schema/enums"

// Raspored nedelje (DB.md §3.3, PRD F11): pon…ned → upper / noge / odmor.

export const UPPER_MIN = 2
export const UPPER_MAX = 4
export const LEGS_MIN = 1
export const LEGS_MAX = 2

const slotSchema = z.enum(SCHEDULE_SLOTS)

const baseShape = Object.fromEntries(
  SCHEDULE_DAYS.map((d) => [d, slotSchema])
) as Record<ScheduleDay, typeof slotSchema>

function countSlots(schedule: Schedule, slot: Schedule[ScheduleDay]): number {
  return SCHEDULE_DAYS.filter((d) => schedule[d] === slot).length
}

/**
 * Parovi uzastopnih upper dana, ciklično (uključujući prelaz ned → pon,
 * jer se nedelje nižu jedna za drugom).
 */
export function consecutiveUpperPairs(
  schedule: Schedule
): [ScheduleDay, ScheduleDay][] {
  const pairs: [ScheduleDay, ScheduleDay][] = []
  SCHEDULE_DAYS.forEach((day, i) => {
    const next = SCHEDULE_DAYS[(i + 1) % SCHEDULE_DAYS.length]
    if (schedule[day] === "upper" && schedule[next] === "upper") {
      pairs.push([day, next])
    }
  })
  return pairs
}

/** Osnovni raspored: tačno 7 dana, 2–4 upper, 1–2 noge. */
export const scheduleSchema = z
  .strictObject(baseShape)
  .superRefine((schedule, ctx) => {
    const upper = countSlots(schedule, "upper")
    const legs = countSlots(schedule, "noge")
    if (upper < UPPER_MIN || upper > UPPER_MAX) {
      ctx.addIssue({
        code: "custom",
        message: `Broj upper dana mora biti ${UPPER_MIN}–${UPPER_MAX} (sada ${upper}).`,
      })
    }
    if (legs < LEGS_MIN || legs > LEGS_MAX) {
      ctx.addIssue({
        code: "custom",
        message: `Broj dana za noge mora biti ${LEGS_MIN}–${LEGS_MAX} (sada ${legs}).`,
      })
    }
  })

/** Lakat režim: kao osnovni, plus bez dva upper dana zaredom (i ned → pon). */
export const elbowScheduleSchema = scheduleSchema.superRefine(
  (schedule, ctx) => {
    for (const [a, b] of consecutiveUpperPairs(schedule)) {
      ctx.addIssue({
        code: "custom",
        path: [b],
        message: `U lakat režimu upper dani ne smeju biti zaredom (${a} → ${b}).`,
      })
    }
  }
)

export function scheduleSchemaFor(elbowMode: boolean) {
  return elbowMode ? elbowScheduleSchema : scheduleSchema
}

export type ScheduleInput = z.input<typeof scheduleSchema>

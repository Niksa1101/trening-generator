import { z } from "zod"

import { GOALS, TEST_CODES } from "@/lib/db/schema/enums"
import { EXERCISE_CODES } from "@/lib/engine/types"
import { isIsoDate } from "@/lib/format/date"

import { elbowScheduleSchema, scheduleSchema } from "./schedule"

// Ciklus i testovi (PRD §5, F2, F3.3, F7.4; TECH §6.7). Server ne prima ništa što se računa.

/** TECH §6.7: maxevi 0–500. */
export const MAX_VALUE = 500
/** Oznaka gume je kratak tekst ("crvena"). */
export const BAND_MAX = 60
export const TOLERATED_MAX_ITEMS = 50

export const isoDateSchema = z
  .string()
  .trim()
  .refine(isIsoDate, "Datum mora biti oblika GGGG-MM-DD")

export const cycleIdSchema = z.uuid("Ciklus ne postoji")
export const goalSchema = z.enum(GOALS)
export const testCodeSchema = z.enum(TEST_CODES)

export const toleratedVolumeSchema = z
  .object({
    exercise: z.enum(EXERCISE_CODES),
    repsPerSet: z.number().int().min(1).max(200).nullable().optional(),
    totalPerSession: z.number().int().min(1).max(2000).nullable().optional(),
  })
  .refine((v) => v.repsPerSet != null || v.totalPerSession != null, {
    message: "Unesi ponavljanja po seriji ili ukupno po treningu",
  })

/** Čarobnjak za novi ciklus (PRD §5). */
export const createCycleSchema = z
  .object({
    goal: goalSchema,
    elbowMode: z.boolean(),
    tolerated: z
      .array(toleratedVolumeSchema)
      .max(TOLERATED_MAX_ITEMS)
      .refine(
        (list) => new Set(list.map((t) => t.exercise)).size === list.length,
        "Vežba se ponavlja"
      )
      .optional(),
    schedule: scheduleSchema,
    startDate: isoDateSchema,
  })
  .superRefine((v, ctx) => {
    if (!v.elbowMode) return
    const parsed = elbowScheduleSchema.safeParse(v.schedule)
    for (const issue of parsed.error?.issues ?? []) {
      ctx.addIssue({
        code: "custom",
        path: ["schedule", ...issue.path.map(String)],
        message: issue.message,
      })
    }
  })
export type CreateCycleFormInput = z.infer<typeof createCycleSchema>

export const cycleRefSchema = z.object({ cycleId: cycleIdSchema })

export const completeRetestSchema = z.object({
  cycleId: cycleIdSchema,
  nextGoal: goalSchema,
  elbowMode: z.boolean(),
  startDate: isoDateSchema.optional(),
})

export const setNextGoalSchema = z.object({
  cycleId: cycleIdSchema,
  nextGoal: goalSchema,
})

/** Unos rezultata testa (F2.2, F2.4). */
export const saveTestResultSchema = z.object({
  cycleId: cycleIdSchema,
  code: testCodeSchema,
  rawValue: z
    .number({ error: "Unesi broj" })
    .int("Unesi ceo broj")
    .min(0, "Rezultat ne može biti negativan")
    .max(MAX_VALUE, `Rezultat je najviše ${MAX_VALUE}`),
  band: z
    .string()
    .trim()
    .max(BAND_MAX, `Oznaka gume ima najviše ${BAND_MAX} znakova`)
    .nullable()
    .optional(),
})
export type SaveTestResultFormInput = z.infer<typeof saveTestResultSchema>

export const deleteTestResultSchema = z.object({
  cycleId: cycleIdSchema,
  code: testCodeSchema,
})

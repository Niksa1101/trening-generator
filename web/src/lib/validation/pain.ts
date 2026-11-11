import { z } from "zod"

import { ARMS, ELBOW_SIDES, PAIN_MOMENTS } from "@/lib/db/schema/enums"
import { EXERCISE_CODES } from "@/lib/engine/types"

import { clientTimestampSchema, uuidSchema } from "./sets"

// Bol log (PRD F7.7, DB §3.7, TECH §6.7): skor 0–10, tekst ≤ 2000.

export const PAIN_MAX = 10
export const TEXT_MAX = 2000

export const painLogPayloadSchema = z.object({
  planDayId: uuidSchema,
  moment: z.enum(PAIN_MOMENTS),
  arm: z.enum(ARMS),
  side: z.enum(ELBOW_SIDES),
  score: z
    .number({ error: "Unesi ocenu bola" })
    .int("Ocena je ceo broj")
    .min(0, "Ocena je 0–10")
    .max(PAIN_MAX, "Ocena je 0–10"),
  exerciseCode: z.enum(EXERCISE_CODES).nullable().optional(),
  note: z
    .string()
    .trim()
    .max(TEXT_MAX, `Beleška ima najviše ${TEXT_MAX} znakova`)
    .nullable()
    .optional()
    .transform((v) => (v ? v : null)),
})

export const upsertPainLogSchema = painLogPayloadSchema.extend({
  clientId: uuidSchema,
  clientUpdatedAt: clientTimestampSchema,
})
export type UpsertPainLogInput = z.output<typeof upsertPainLogSchema>

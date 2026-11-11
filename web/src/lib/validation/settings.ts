import { z } from "zod"

import { EXERCISE_CODES } from "@/lib/engine/types"

import { toleratedVolumeSchema } from "./cycle"
import { TEXT_MAX } from "./pain"
import { scheduleSchema } from "./schedule"

// Podešavanja (PRD F11, DB §3.3). Raspored važi za sledeći ciklus; lakat pravilo (bez dva upper
// dana zaredom) se proverava pri kreiranju lakat ciklusa, jer se ovde ne zna režim sledećeg ciklusa.

/** Tekst rehab/prehab stavke: kratak natpis, ne prazan. */
export const FIXED_TEXT_MAX = 200

const fixedText = z
  .string()
  .trim()
  .min(1, "Tekst ne može biti prazan")
  .max(FIXED_TEXT_MAX, `Najviše ${FIXED_TEXT_MAX} znakova`)

export const updateSettingsSchema = z
  .object({
    schedule: scheduleSchema,
    rehabEnabled: z.boolean(),
    rehabText: fixedText,
    prehabEnabled: z.boolean(),
    prehabText: fixedText,
    soundEnabled: z.boolean(),
    vibrationEnabled: z.boolean(),
  })
  .partial()
  .refine((v) => Object.keys(v).length > 0, "Nema izmena")
export type UpdateSettingsInput = z.output<typeof updateSettingsSchema>

/** Tolerisani volumen (F7.4): vežba iz kataloga, bar jedno polje, opciona beleška. */
export const upsertToleratedSchema = toleratedVolumeSchema.and(
  z.object({
    note: z
      .string()
      .trim()
      .max(TEXT_MAX, `Beleška ima najviše ${TEXT_MAX} znakova`)
      .nullable()
      .optional()
      .transform((v) => (v ? v : null)),
  })
)
export type UpsertToleratedInput = z.output<typeof upsertToleratedSchema>

export const deleteToleratedSchema = z.object({
  exercise: z.enum(EXERCISE_CODES),
})

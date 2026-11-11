import { z } from "zod"

// Čekiranje serija (PRD F5, DB §3.6, TECH §6.7): server ne prima ciljni broj ni procente,
// samo šta je urađeno. Isti oblik koristi i offline outbox (`/api/sync`).

/** TECH §6.7: stvarni broj 0–999. */
export const ACTUAL_REPS_MAX = 999
/** Najduže trajanje serije (s): 2 h, dovoljno za bilo koji zadržaj ili interval. */
export const ACTUAL_DURATION_MAX = 7200
/** Najveći indeks serije (smallint, a nijedna stavka nema ni blizu toliko stepenika). */
export const SET_INDEX_MAX = 999

export const uuidSchema = z.uuid("Neispravan identifikator")

/** ISO trenutak sa zonom (`2026-11-23T08:00:00.000Z`) → `Date`. */
export const clientTimestampSchema = z.iso
  .datetime({ offset: true, error: "Neispravno vreme izmene" })
  .transform((s) => new Date(s))

export const setLogPayloadSchema = z.object({
  planItemId: uuidSchema,
  setIndex: z.number().int().min(0).max(SET_INDEX_MAX),
  actualReps: z
    .number({ error: "Unesi broj" })
    .int("Unesi ceo broj")
    .min(0, "Broj ne može biti negativan")
    .max(ACTUAL_REPS_MAX, `Najviše ${ACTUAL_REPS_MAX}`)
    .nullable()
    .optional(),
  actualDurationSec: z
    .number({ error: "Unesi broj sekundi" })
    .int()
    .min(0)
    .max(ACTUAL_DURATION_MAX)
    .nullable()
    .optional(),
  done: z.boolean(),
})

/** Server akcija i outbox: `clientId` (UUID v4) čini ponovno slanje idempotentnim. */
export const upsertSetLogSchema = setLogPayloadSchema.extend({
  clientId: uuidSchema,
  clientUpdatedAt: clientTimestampSchema,
})
export type UpsertSetLogInput = z.output<typeof upsertSetLogSchema>

export const setDaySkippedSchema = z.object({
  planDayId: uuidSchema,
  skipped: z.boolean(),
})

export const progressSchema = z.object({
  cycleId: uuidSchema.optional(),
})

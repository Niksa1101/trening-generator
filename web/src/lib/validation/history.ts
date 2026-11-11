import { z } from "zod"

import { uuidSchema } from "./sets"

// Istorija (PRD F10): ciklus samo za čitanje i verzije plana.

export const historyCycleSchema = z.object({ cycleId: uuidSchema })

export const planVersionRefSchema = z.object({
  cycleId: uuidSchema,
  versionId: uuidSchema,
})

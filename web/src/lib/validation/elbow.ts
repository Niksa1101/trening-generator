import { z } from "zod"

import { uuidSchema } from "./sets"

// Lakat: predlozi faza (PRD F7.8–F7.9).

export const phaseDecisionRefSchema = z.object({ decisionId: uuidSchema })

export const elbowCycleRefSchema = z.object({ cycleId: uuidSchema })

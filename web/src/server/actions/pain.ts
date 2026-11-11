"use server"

import { revalidatePath } from "next/cache"

import { requireUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import { upsertPainLogSchema } from "@/lib/validation/pain"
import {
  type ActionResult,
  actionFailure,
  invalidInput,
  ok,
} from "@/server/action-result"
import {
  type PhaseDecisionView,
  refreshPhaseProposals,
  upsertPainLog,
  type UpsertPainLogResult,
} from "@/server/services"

// Bol log (PRD F7.7): requireUser → Zod → rate limit → upis → osvežavanje predloga faze (F7.8).

export interface PainLogActionResult extends UpsertPainLogResult {
  /** Otvoreni predlozi faza posle unosa (za baner na "Danas" i /lakat). */
  proposals: PhaseDecisionView[]
}

export async function upsertPainLogAction(
  input: unknown
): Promise<ActionResult<PainLogActionResult>> {
  const { user } = await requireUser()
  const parsed = upsertPainLogSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await upsertPainLog(user.id, parsed.data)
    const proposals = await refreshPhaseProposals(user.id, result.log.cycleId)
    revalidatePath("/danas")
    revalidatePath("/lakat")
    return ok({ ...result, proposals })
  } catch (error) {
    return actionFailure(error)
  }
}

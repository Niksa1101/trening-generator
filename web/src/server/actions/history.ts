"use server"

import { requireUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import {
  historyCycleSchema,
  planVersionRefSchema,
} from "@/lib/validation/history"
import {
  type ActionResult,
  actionFailure,
  invalidInput,
  ok,
} from "@/server/action-result"
import {
  getHistoryCycle,
  getPlanVersionDays,
  type HistoryCycleDetail,
  type VersionDayView,
} from "@/server/services"

// Istorija (PRD F10): samo čitanje, za klijentske komponente koje lenjo učitavaju detalje
// (stranice mogu da zovu servise direktno). Bez revalidatePath, ništa se ne menja.

export async function getHistoryCycleAction(
  input: unknown
): Promise<ActionResult<HistoryCycleDetail>> {
  const { user } = await requireUser()
  const parsed = historyCycleSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    return ok(await getHistoryCycle(user.id, parsed.data.cycleId))
  } catch (error) {
    return actionFailure(error)
  }
}

/** Dani jedne verzije plana, uključujući zamenjene (DB §5.2). */
export async function getPlanVersionDaysAction(
  input: unknown
): Promise<ActionResult<VersionDayView[]>> {
  const { user } = await requireUser()
  const parsed = planVersionRefSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    return ok(
      await getPlanVersionDays(
        user.id,
        parsed.data.cycleId,
        parsed.data.versionId
      )
    )
  } catch (error) {
    return actionFailure(error)
  }
}

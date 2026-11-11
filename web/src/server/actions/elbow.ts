"use server"

import { revalidatePath } from "next/cache"
import { headers } from "next/headers"

import { requireUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import { requestMeta } from "@/lib/security/request-meta"
import {
  elbowCycleRefSchema,
  phaseDecisionRefSchema,
} from "@/lib/validation/elbow"
import {
  type ActionResult,
  actionFailure,
  invalidInput,
  ok,
} from "@/server/action-result"
import {
  type ConfirmPhaseResult,
  confirmPhase,
  dismissPhase,
  type PhaseDecisionView,
  refreshPhaseProposals,
} from "@/server/services"

// Lakat faze (PRD F7.8–F7.9): potvrda preračunava buduće dane (nova verzija plana), odbacivanje
// ostavlja plan. requireUser → Zod → rate limit → servis → revalidatePath.

/** Preračun menja plan na Danas, Plan i Lakat: osveži ceo app layout. */
function revalidateApp(): void {
  revalidatePath("/", "layout")
}

export async function confirmPhaseAction(
  input: unknown
): Promise<ActionResult<ConfirmPhaseResult>> {
  const { user } = await requireUser()
  const parsed = phaseDecisionRefSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await confirmPhase(
      user.id,
      parsed.data.decisionId,
      undefined,
      { meta: requestMeta(await headers()) }
    )
    revalidateApp()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

export async function dismissPhaseAction(
  input: unknown
): Promise<ActionResult> {
  const { user } = await requireUser()
  const parsed = phaseDecisionRefSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    await dismissPhase(user.id, parsed.data.decisionId)
    revalidatePath("/danas")
    revalidatePath("/lakat")
    return ok()
  } catch (error) {
    return actionFailure(error)
  }
}

/** Ručno osvežavanje predloga (npr. posle sinhronizacije offline unosa). */
export async function refreshPhaseProposalsAction(
  input: unknown
): Promise<ActionResult<PhaseDecisionView[]>> {
  const { user } = await requireUser()
  const parsed = elbowCycleRefSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const proposals = await refreshPhaseProposals(user.id, parsed.data.cycleId)
    revalidatePath("/danas")
    revalidatePath("/lakat")
    return ok(proposals)
  } catch (error) {
    return actionFailure(error)
  }
}

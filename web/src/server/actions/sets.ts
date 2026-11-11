"use server"

import { revalidatePath } from "next/cache"

import { requireUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import {
  progressSchema,
  setDaySkippedSchema,
  upsertSetLogSchema,
} from "@/lib/validation/sets"
import {
  type ActionResult,
  actionFailure,
  invalidInput,
  ok,
} from "@/server/action-result"
import {
  type DayStatusView,
  getProgress,
  type ProgressData,
  setDaySkipped,
  upsertSetLog,
  type UpsertSetLogResult,
} from "@/server/services"

// Izvršenje (PRD F5): requireUser → Zod → rate limit `actions` → servis → revalidatePath.
// Offline klijent šalje iste stavke kroz `POST /api/sync`.

/** Status dana se vidi na Danas, Plan (nedelja, dan, pregled) i Istoriji. */
function revalidatePlan(): void {
  revalidatePath("/", "layout")
}

/** Čekiranje serije sa stvarnim brojem (F5.1); idempotentno po `clientId`. */
export async function upsertSetLogAction(
  input: unknown
): Promise<ActionResult<UpsertSetLogResult>> {
  const { user } = await requireUser()
  const parsed = upsertSetLogSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await upsertSetLog(user.id, parsed.data)
    revalidatePlan()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

/** Ručno preskakanje dana (F5.2) ili vraćanje u automatski status. */
export async function setDaySkippedAction(
  input: unknown
): Promise<ActionResult<DayStatusView>> {
  const { user } = await requireUser()
  const parsed = setDaySkippedSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await setDaySkipped(
      user.id,
      parsed.data.planDayId,
      parsed.data.skipped
    )
    revalidatePlan()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

/** Napredak (F5.4) za klijentske komponente; stranice mogu da zovu servis direktno. */
export async function getProgressAction(
  input: unknown
): Promise<ActionResult<ProgressData | null>> {
  const { user } = await requireUser()
  const parsed = progressSchema.safeParse(input ?? {})
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    return ok(await getProgress(user.id, parsed.data.cycleId))
  } catch (error) {
    return actionFailure(error)
  }
}

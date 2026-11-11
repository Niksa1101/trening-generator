"use server"

import { revalidatePath } from "next/cache"

import { requireUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import {
  deleteToleratedSchema,
  updateSettingsSchema,
  upsertToleratedSchema,
} from "@/lib/validation/settings"
import {
  type ActionResult,
  actionFailure,
  invalidInput,
  ok,
} from "@/server/action-result"
import {
  deleteTolerated,
  type SettingsView,
  type ToleratedView,
  updateSettings,
  upsertTolerated,
} from "@/server/services"

// Podešavanja (PRD F11): requireUser → Zod → rate limit → servis → revalidatePath.
// Raspored i rehab/prehab važe za sledeći ciklus; tolerisani volumen i za sledeći preračun faze.

function revalidateSettings(): void {
  revalidatePath("/podesavanja")
  revalidatePath("/novi-ciklus")
  revalidatePath("/lakat")
}

export async function updateSettingsAction(
  input: unknown
): Promise<ActionResult<SettingsView>> {
  const { user } = await requireUser()
  const parsed = updateSettingsSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await updateSettings(user.id, parsed.data)
    revalidateSettings()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

export async function upsertToleratedAction(
  input: unknown
): Promise<ActionResult<ToleratedView>> {
  const { user } = await requireUser()
  const parsed = upsertToleratedSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await upsertTolerated(user.id, parsed.data)
    revalidateSettings()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

export async function deleteToleratedAction(
  input: unknown
): Promise<ActionResult> {
  const { user } = await requireUser()
  const parsed = deleteToleratedSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    await deleteTolerated(user.id, parsed.data.exercise)
    revalidateSettings()
    return ok()
  } catch (error) {
    return actionFailure(error)
  }
}

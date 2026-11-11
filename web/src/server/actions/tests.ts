"use server"

import { revalidatePath } from "next/cache"

import { requireUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import {
  deleteTestResultSchema,
  saveTestResultSchema,
} from "@/lib/validation/cycle"
import {
  type ActionResult,
  actionFailure,
  invalidInput,
  ok,
} from "@/server/action-result"
import {
  deleteTestResult,
  saveTestResult,
  type SaveTestResultResult,
} from "@/server/services"
import type { BandRequirement } from "@/lib/engine"

// Rezultati testova (F2.2–F2.4): requireUser → Zod → rate limit → servis → revalidatePath.

function revalidateTests(): void {
  revalidatePath("/test-nedelja")
  revalidatePath("/danas")
}

export async function saveTestResultAction(
  input: unknown
): Promise<ActionResult<SaveTestResultResult>> {
  const { user } = await requireUser()
  const parsed = saveTestResultSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  const { cycleId, ...value } = parsed.data
  try {
    await enforceRateLimit("actions", user.id)
    const result = await saveTestResult(user.id, cycleId, value)
    revalidateTests()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

export async function deleteTestResultAction(
  input: unknown
): Promise<ActionResult<{ bandRetest: BandRequirement[] }>> {
  const { user } = await requireUser()
  const parsed = deleteTestResultSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await deleteTestResult(
      user.id,
      parsed.data.cycleId,
      parsed.data.code
    )
    revalidateTests()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

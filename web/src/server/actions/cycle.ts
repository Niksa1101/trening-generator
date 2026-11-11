"use server"

import { revalidatePath } from "next/cache"
import { headers } from "next/headers"

import { requireUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import { requestMeta } from "@/lib/security/request-meta"
import {
  completeRetestSchema,
  createCycleSchema,
  cycleRefSchema,
  setNextGoalSchema,
} from "@/lib/validation/cycle"
import {
  type ActionResult,
  actionFailure,
  invalidInput,
  ok,
} from "@/server/action-result"
import {
  abandonCycle,
  type CompleteRetestResult,
  completeRetest,
  createCycle,
  type CreateCycleResult,
  type LockMaxesResult,
  lockMaxes,
  type SetNextGoalResult,
  setNextGoal,
} from "@/server/services"

// Ciklus (PRD §5, F2.7, F3.3; TECH §5): requireUser → Zod → rate limit `actions` → servis →
// revalidatePath. Servisi uvek filtriraju po korisniku.

/** Plan se vidi na više stranica (Danas, Plan, Test nedelja, Istorija): osveži ceo app layout. */
function revalidateApp(): void {
  revalidatePath("/", "layout")
}

async function context() {
  return { meta: requestMeta(await headers()) }
}

export async function createCycleAction(
  input: unknown
): Promise<ActionResult<CreateCycleResult>> {
  const { user } = await requireUser()
  const parsed = createCycleSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await createCycle(user.id, parsed.data, await context())
    revalidateApp()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

/** "Zaključaj maxeve" (F2.7): generiše i upisuje plan. */
export async function lockMaxesAction(
  input: unknown
): Promise<ActionResult<LockMaxesResult>> {
  const { user } = await requireUser()
  const parsed = cycleRefSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await lockMaxes(
      user.id,
      parsed.data.cycleId,
      await context()
    )
    revalidateApp()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

/** "Zaključaj nove maxeve" posle retesta: završava ciklus i pravi sledeći (bez test nedelje). */
export async function completeRetestAction(
  input: unknown
): Promise<ActionResult<CompleteRetestResult>> {
  const { user } = await requireUser()
  const parsed = completeRetestSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  const { cycleId, ...rest } = parsed.data
  try {
    await enforceRateLimit("actions", user.id)
    const result = await completeRetest(user.id, cycleId, rest, await context())
    revalidateApp()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

export async function abandonCycleAction(
  input: unknown
): Promise<ActionResult> {
  const { user } = await requireUser()
  const parsed = cycleRefSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    await abandonCycle(user.id, parsed.data.cycleId)
    revalidateApp()
    return ok()
  } catch (error) {
    return actionFailure(error)
  }
}

/** Sledeći cilj (F3.3), bira se na kraju deloada. */
export async function setNextGoalAction(
  input: unknown
): Promise<ActionResult<SetNextGoalResult>> {
  const { user } = await requireUser()
  const parsed = setNextGoalSchema.safeParse(input)
  if (!parsed.success) return invalidInput(parsed.error)
  try {
    await enforceRateLimit("actions", user.id)
    const result = await setNextGoal(
      user.id,
      parsed.data.cycleId,
      parsed.data.nextGoal
    )
    revalidateApp()
    return ok(result)
  } catch (error) {
    return actionFailure(error)
  }
}

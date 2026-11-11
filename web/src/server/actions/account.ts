"use server"

import { isAPIError } from "better-auth/api"
import { headers } from "next/headers"

import { auth } from "@/lib/auth/auth"
import { AUTH_MESSAGES } from "@/lib/auth/messages"
import { requireUser } from "@/lib/auth/require-user"
import { enforceRateLimit, RateLimitError } from "@/lib/ratelimit"
import {
  changePasswordSchema,
  regenerateBackupCodesSchema,
  sessionIdSchema,
} from "@/lib/validation/auth"

// Nalog i bezbednost (F1.5). Tok svake akcije (TECH.md §5): requireUser → Zod → rate limit → posao.
// Better Auth pozivi idu kroz `auth.api.*`, pa hookovi (lockout, audit) važe i ovde.

export type ActionResult<T = undefined> =
  | ({ ok: true } & (T extends undefined ? object : { data: T }))
  | { ok: false; error: string }

function failure(
  error: unknown,
  fallback: string
): { ok: false; error: string } {
  if (error instanceof RateLimitError) {
    return { ok: false, error: AUTH_MESSAGES.tooManyAttempts }
  }
  if (isAPIError(error)) {
    if (error.statusCode === 429) {
      return { ok: false, error: AUTH_MESSAGES.tooManyAttempts }
    }
    if (error.statusCode >= 500) throw error
    return { ok: false, error: fallback }
  }
  throw error
}

/** Ponovna provera TOTP koda uz postojeću sesiju (Better Auth verify-totp, režim sesije). */
async function verifyTotp(
  code: string,
  requestHeaders: Headers
): Promise<void> {
  await auth.api.verifyTOTP({ body: { code }, headers: requestHeaders })
}

export async function changePasswordAction(
  input: unknown
): Promise<ActionResult> {
  const { user } = await requireUser()
  const parsed = changePasswordSchema.safeParse(input)
  if (!parsed.success) return { ok: false, error: "Proveri unete podatke" }
  const { currentPassword, newPassword, code } = parsed.data
  const requestHeaders = await headers()
  try {
    await enforceRateLimit("actions", user.id)
    await verifyTotp(code, requestHeaders)
    // Ostale sesije se opozivaju; tekuća dobija novi token (nextCookies postavlja cookie).
    await auth.api.changePassword({
      body: { currentPassword, newPassword, revokeOtherSessions: true },
      headers: requestHeaders,
    })
    return { ok: true }
  } catch (error) {
    return failure(error, "Pogrešna lozinka ili kod")
  }
}

export async function regenerateBackupCodesAction(
  input: unknown
): Promise<ActionResult<{ codes: string[] }>> {
  const { user } = await requireUser()
  const parsed = regenerateBackupCodesSchema.safeParse(input)
  if (!parsed.success) return { ok: false, error: "Proveri unete podatke" }
  const requestHeaders = await headers()
  try {
    await enforceRateLimit("actions", user.id)
    await verifyTotp(parsed.data.code, requestHeaders)
    const res = await auth.api.generateBackupCodes({
      body: { password: parsed.data.password },
      headers: requestHeaders,
    })
    return { ok: true, data: { codes: res.backupCodes } }
  } catch (error) {
    return failure(error, "Pogrešna lozinka ili kod")
  }
}

export async function revokeSessionAction(
  sessionId: unknown
): Promise<ActionResult> {
  const { user, session } = await requireUser()
  const parsed = sessionIdSchema.safeParse(sessionId)
  if (!parsed.success) return { ok: false, error: "Sesija ne postoji" }
  const requestHeaders = await headers()
  try {
    await enforceRateLimit("actions", user.id)
    // Token se nikad ne šalje klijentu: traži se po id-u među sesijama ovog korisnika.
    const sessions = await auth.api.listSessions({ headers: requestHeaders })
    const target = sessions.find(
      (s) => s.id === parsed.data && s.userId === user.id
    )
    if (!target) return { ok: false, error: "Sesija ne postoji" }
    if (target.id === session.id) {
      return { ok: false, error: "Za ovu sesiju koristi Odjava" }
    }
    await auth.api.revokeSession({
      body: { token: target.token },
      headers: requestHeaders,
    })
    return { ok: true }
  } catch (error) {
    return failure(error, AUTH_MESSAGES.generic)
  }
}

export async function revokeOtherSessionsAction(): Promise<ActionResult> {
  const { user } = await requireUser()
  const requestHeaders = await headers()
  try {
    await enforceRateLimit("actions", user.id)
    await auth.api.revokeOtherSessions({ headers: requestHeaders })
    return { ok: true }
  } catch (error) {
    return failure(error, AUTH_MESSAGES.generic)
  }
}

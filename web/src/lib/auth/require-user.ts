import { headers } from "next/headers"
import { redirect } from "next/navigation"
import { cache } from "react"

import { HttpError } from "@/lib/security/http-error"

import { auth, type AuthSession } from "./auth"

// Prava provera pristupa (TECH.md §5, §6.1, §6.4). Proxy proverava samo prisustvo cookie-ja.
// Svaka stranica u (app), server akcija i route handler poziva jednu od ovih funkcija: layout nije
// dovoljan, jer se pri klijentskoj navigaciji layout ne renderuje ponovo.

export const TWO_FACTOR_SETUP_PATH = "/podesavanja/2fa"
export const LOGIN_PATH = "/login"

export type SessionUser = AuthSession["user"]
export type UserSession = AuthSession

/** Sesija tekućeg zahteva (jednom po renderu, React `cache`). */
export const getCurrentSession = cache(
  async (): Promise<AuthSession | null> => {
    return auth.api.getSession({ headers: await headers() })
  }
)

export interface RequireUserOptions {
  /** Samo za /podesavanja/2fa: sesija bez uključenog 2FA je dozvoljena. */
  allowPendingTwoFactor?: boolean
}

/**
 * Stranice, layouti i server akcije: nema sesije → `/login`; 2FA nije uključen →
 * `/podesavanja/2fa` (obavezan TOTP, F1.2). Vraća sesiju sa korisnikom.
 */
export async function requireUser(
  options: RequireUserOptions = {}
): Promise<AuthSession> {
  const session = await getCurrentSession()
  if (!session) redirect(LOGIN_PATH)
  if (!session.user.twoFactorEnabled && !options.allowPendingTwoFactor) {
    redirect(TWO_FACTOR_SETUP_PATH)
  }
  return session
}

/**
 * Route handleri: 401 bez sesije, 403 dok 2FA nije uključen (baca `HttpError`,
 * `httpErrorResponse` ga pretvara u odgovor).
 */
export async function requireApiUser(request: Request): Promise<AuthSession> {
  const session = await auth.api.getSession({ headers: request.headers })
  if (!session) throw new HttpError(401, "Nije prijavljen")
  if (!session.user.twoFactorEnabled) {
    throw new HttpError(403, "Potrebno je podešavanje dvofaktorske prijave")
  }
  return session
}

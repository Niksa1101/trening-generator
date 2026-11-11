import { betterAuth, type BetterAuthOptions } from "better-auth"
import { drizzleAdapter } from "better-auth/adapters/drizzle"
import { nextCookies } from "better-auth/next-js"
import { twoFactor, username } from "better-auth/plugins"

import { db } from "@/lib/db"
import * as schema from "@/lib/db/schema"

import { authAfterHook, authBeforeHook } from "./hooks"
import { hashPassword, verifyPassword } from "./password"
import { upstashSecondaryStorage } from "./secondary-storage"

// Better Auth (TECH.md §6.1). Jedan nalog, bez registracije; seed koristi `createAuth({ allowSignUp: true })`.

const DAY = 60 * 60 * 24

export const TWO_FACTOR_ISSUER = "Trening generator"

function trustedOrigins(): string[] {
  const url = process.env.BETTER_AUTH_URL
  return url ? [new URL(url).origin] : []
}

/**
 * HTTP putanje koje aplikacija ne koristi ili koje zaobilaze pravila (D26-auth). Važi samo za
 * router; serverski pozivi `auth.api.*` (seed, server akcije) i dalje rade, uz hookove.
 * - `/sign-in/email`: email je `<username>@local.invalid`, pa bi zaobišao lockout po username-u.
 * - `/change-password`, `/two-factor/generate-backup-codes`: F1.5 traži i TOTP → server akcije.
 * - `/two-factor/disable`, `/two-factor/get-totp-uri`: 2FA je obavezan; reset ide skriptom.
 * - `/list-sessions`: vraća tokene svih sesija; lista se pravi na serveru.
 */
export const DISABLED_PATHS = [
  "/sign-in/email",
  "/sign-in/social",
  "/sign-up/email",
  "/verify-password",
  "/change-password",
  "/change-email",
  "/update-user",
  "/delete-user",
  "/request-password-reset",
  "/reset-password",
  "/send-verification-email",
  "/verify-email",
  "/list-sessions",
  "/list-accounts",
  "/account-info",
  "/link-social",
  "/unlink-account",
  "/get-access-token",
  "/refresh-token",
  "/update-session",
  "/two-factor/disable",
  "/two-factor/get-totp-uri",
  "/two-factor/generate-backup-codes",
  "/two-factor/send-otp",
  "/two-factor/verify-otp",
]

export interface CreateAuthOptions {
  /** Samo za `scripts/seed.ts`: privremeno dozvoljava `signUpEmail`. */
  allowSignUp?: boolean
}

export function createAuth({ allowSignUp = false }: CreateAuthOptions = {}) {
  return betterAuth({
    appName: TWO_FACTOR_ISSUER,
    baseURL: process.env.BETTER_AUTH_URL,
    secret: process.env.BETTER_AUTH_SECRET,
    trustedOrigins: trustedOrigins(),
    disabledPaths: DISABLED_PATHS,
    database: drizzleAdapter(db, { provider: "pg", schema }),
    secondaryStorage: upstashSecondaryStorage,
    emailAndPassword: {
      enabled: true,
      disableSignUp: !allowSignUp,
      // Registracija postoji samo u seed skripti i ne pravi sesiju.
      autoSignIn: false,
      minPasswordLength: 12,
      maxPasswordLength: 128,
      password: { hash: hashPassword, verify: verifyPassword },
    },
    session: {
      expiresIn: 30 * DAY,
      updateAge: DAY,
      // Redis je brzi sloj; `session` tabela ostaje izvor za listu sesija (DB.md §3.1).
      storeSessionInDatabase: true,
    },
    verification: { storeInDatabase: true },
    rateLimit: { enabled: true, storage: "secondary-storage" },
    advanced: {
      // Lokalno je http (localhost), pa __Secure- cookie ne bi radio.
      useSecureCookies: process.env.NODE_ENV === "production",
      cookiePrefix: "tg",
      defaultCookieAttributes: { httpOnly: true, sameSite: "lax" },
    },
    telemetry: { enabled: false },
    hooks: { before: authBeforeHook, after: authAfterHook },
    // nextCookies mora biti poslednji.
    plugins: [
      username(),
      twoFactor({ issuer: TWO_FACTOR_ISSUER }),
      nextCookies(),
    ],
  } satisfies BetterAuthOptions)
}

export const auth = createAuth()

export type Auth = typeof auth
export type AuthSession = typeof auth.$Infer.Session

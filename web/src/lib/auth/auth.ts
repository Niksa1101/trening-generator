import { betterAuth, type BetterAuthOptions } from "better-auth"
import { drizzleAdapter } from "better-auth/adapters/drizzle"
import { nextCookies } from "better-auth/next-js"
import { twoFactor, username } from "better-auth/plugins"

import { db } from "@/lib/db"
import * as schema from "@/lib/db/schema"
import { lockoutCheck, lockoutRecord } from "@/lib/security/lockout"

import { hashPassword, verifyPassword } from "./password"
import { upstashSecondaryStorage } from "./secondary-storage"

// Better Auth (TECH.md §6.1). Jedan nalog, bez registracije; seed koristi `createAuth({ allowSignUp: true })`.

const DAY = 60 * 60 * 24

export const TWO_FACTOR_ISSUER = "Trening generator"

function trustedOrigins(): string[] {
  const url = process.env.BETTER_AUTH_URL
  return url ? [new URL(url).origin] : []
}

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
    hooks: { before: lockoutCheck, after: lockoutRecord },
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

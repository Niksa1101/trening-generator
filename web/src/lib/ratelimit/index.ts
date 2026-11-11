import { createHash } from "node:crypto"

import { Ratelimit } from "@upstash/ratelimit"

import { HttpError } from "@/lib/security/http-error"

import { getRatelimitRedis } from "./redis"

// Rate limit (TECH.md §6.3): Upstash sliding window, svaki limiter ima svoj prefiks u Redisu.
// Ugrađeni Better Auth limit ostaje drugi sloj (ključevi `ba:`).

type Window = `${number} ${"s" | "m" | "h"}`

export const LIMITS = {
  login_ip: { tokens: 10, window: "15 m" },
  login_user: { tokens: 5, window: "15 m" },
  twofa: { tokens: 5, window: "5 m" },
  actions: { tokens: 120, window: "1 m" },
  sync: { tokens: 60, window: "1 m" },
  export: { tokens: 5, window: "1 h" },
} as const satisfies Record<string, { tokens: number; window: Window }>

export type LimiterName = keyof typeof LIMITS

export const RATE_LIMIT_PREFIX = "rl"

const limiters = new Map<LimiterName, Ratelimit>()

/** Lenji limiter (env se čita pri prvoj upotrebi). */
export function getLimiter(name: LimiterName): Ratelimit {
  let limiter = limiters.get(name)
  if (!limiter) {
    const { tokens, window } = LIMITS[name]
    limiter = new Ratelimit({
      redis: getRatelimitRedis(),
      limiter: Ratelimit.slidingWindow(tokens, window),
      prefix: `${RATE_LIMIT_PREFIX}:${name}`,
      analytics: false,
      // Na timeout Redisa limiter propušta zahtev (fail-open); lockout u bazi ostaje zaštita.
      timeout: 3000,
    })
    limiters.set(name, limiter)
  }
  return limiter
}

/** Ključ koji ne čuva osetljivu vrednost (npr. 2FA cookie) u Redisu u čistom obliku. */
export function hashKey(...parts: string[]): string {
  return createHash("sha256")
    .update(parts.join("\u0000"))
    .digest("base64url")
    .slice(0, 32)
}

export interface RateLimitResult {
  success: boolean
  limit: number
  remaining: number
  /** Sekunde do sledećeg dozvoljenog pokušaja (≥ 1 kad je odbijeno). */
  retryAfter: number
}

/** Troši jedan token. Greška Redisa → propušta (fail-open) uz log. */
export async function checkRateLimit(
  name: LimiterName,
  key: string
): Promise<RateLimitResult> {
  try {
    const res = await getLimiter(name).limit(key)
    const retryAfter = res.success
      ? 0
      : Math.max(1, Math.ceil((res.reset - Date.now()) / 1000))
    return {
      success: res.success,
      limit: res.limit,
      remaining: res.remaining,
      retryAfter,
    }
  } catch (error) {
    console.error(
      `rate limit ${name} nedostupan:`,
      error instanceof Error ? error.message : String(error)
    )
    return {
      success: true,
      limit: LIMITS[name].tokens,
      remaining: 0,
      retryAfter: 0,
    }
  }
}

export const RATE_LIMIT_MESSAGE = "Previše pokušaja, pokušaj kasnije"

export class RateLimitError extends HttpError {
  constructor(
    readonly limiter: LimiterName,
    readonly retryAfter: number
  ) {
    super(429, RATE_LIMIT_MESSAGE, { "Retry-After": String(retryAfter) })
    this.name = "RateLimitError"
  }
}

/**
 * Za server akcije i route handlere: baca `RateLimitError` (429 + `Retry-After`) kad je limit
 * prekoračen. U route handleru `httpErrorResponse(error)` pravi odgovor.
 */
export async function enforceRateLimit(
  name: LimiterName,
  key: string
): Promise<void> {
  const res = await checkRateLimit(name, key)
  if (!res.success) throw new RateLimitError(name, res.retryAfter)
}

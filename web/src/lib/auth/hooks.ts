import {
  APIError,
  createAuthMiddleware,
  getSessionFromCtx,
  isAPIError,
} from "better-auth/api"

import type { AuditEvent } from "@/lib/db/schema/enums"
import {
  checkRateLimit,
  hashKey,
  RATE_LIMIT_MESSAGE,
  type LimiterName,
} from "@/lib/ratelimit"
import { audit } from "@/lib/security/audit"
import {
  getLockState,
  normalizeUsernameKey,
  recordLoginFailure,
  recordLoginSuccess,
  secondsUntil,
  type FailureResult,
} from "@/lib/security/lockout"
import { requestMeta, type RequestMeta } from "@/lib/security/request-meta"

// Better Auth hookovi (TECH.md §6.2, §6.3, §6.8): lockout, rate limit i audit za auth tokove.
// Korisnički `hooks.before/after` se izvršavaju PRE hookova pluginova (better-auth 1.7 dispatch),
// pa `after` na /sign-in/username vidi originalnu sesiju pre nego što je twoFactor plugin obriše.

export const SIGN_IN_PATH = "/sign-in/username"
const TWO_FACTOR_VERIFY_PATHS = new Set([
  "/two-factor/verify-totp",
  "/two-factor/verify-backup-code",
])
/** Putanje sa sesijom koje proveravaju lozinku: neuspeh se broji u lockout. */
const REAUTH_PATHS = new Set([
  "/two-factor/enable",
  "/two-factor/generate-backup-codes",
  "/change-password",
])
const SESSION_REVOKE_EVENTS: Record<string, AuditEvent> = {
  "/revoke-session": "sesija_opozvana",
  "/revoke-sessions": "odjava_sve",
  "/revoke-other-sessions": "odjava_sve",
}

/** Kako je korisnik identifikovan u zahtevu. */
type Mode = "password" | "challenge" | "session"

interface Identity {
  mode: Mode
  usernameKey: string
  userId: string | null
  /** Stanje 2FA pre zahteva (za `2fa_ukljucen`). */
  twoFactorEnabled: boolean
  /** Ključ za `twofa` limiter (heš, bez sirovog cookie-ja). */
  challengeKey: string | null
}

type HookCtx = Parameters<Parameters<typeof createAuthMiddleware>[0]>[0]

// Isti `ctx.context` objekat stiže u before i after hook istog zahteva.
const identities = new WeakMap<object, Identity>()

function isGuarded(path: string): boolean {
  return (
    path === SIGN_IN_PATH ||
    TWO_FACTOR_VERIFY_PATHS.has(path) ||
    REAUTH_PATHS.has(path)
  )
}

function headersOf(ctx: HookCtx): Headers | undefined {
  return ctx.headers ?? ctx.request?.headers
}

interface UserLike {
  id: string
  username?: string | null
  twoFactorEnabled?: boolean | null
}

function fromUser(
  mode: Mode,
  user: UserLike,
  challengeKey: string | null
): Identity | null {
  if (!user.username) return null
  return {
    mode,
    usernameKey: normalizeUsernameKey(user.username),
    userId: user.id,
    twoFactorEnabled: !!user.twoFactorEnabled,
    challengeKey,
  }
}

/** Korisnik iz privremenog 2FA cookie-ja (`tg.two_factor` → verification.value = user id). */
async function identityFromChallenge(ctx: HookCtx): Promise<Identity | null> {
  const cookie = ctx.context.createAuthCookie("two_factor")
  const identifier = await ctx.getSignedCookie(cookie.name, ctx.context.secret)
  if (!identifier) return null
  const verification =
    await ctx.context.internalAdapter.findVerificationValue(identifier)
  if (!verification || verification.expiresAt.getTime() < Date.now())
    return null
  const user = (await ctx.context.internalAdapter.findUserById(
    verification.value
  )) as UserLike | null
  return user ? fromUser("challenge", user, hashKey("c", identifier)) : null
}

async function identityFromSession(ctx: HookCtx): Promise<Identity | null> {
  const session = await getSessionFromCtx(ctx)
  if (!session) return null
  return fromUser(
    "session",
    session.user as UserLike,
    hashKey("s", session.session.id)
  )
}

async function resolveIdentity(ctx: HookCtx): Promise<Identity | null> {
  if (ctx.path === SIGN_IN_PATH) {
    const raw: unknown = (ctx.body as Record<string, unknown> | undefined)
      ?.username
    if (typeof raw !== "string" || raw.trim() === "") return null
    return {
      mode: "password",
      usernameKey: normalizeUsernameKey(raw),
      userId: null,
      twoFactorEnabled: false,
      challengeKey: null,
    }
  }
  if (TWO_FACTOR_VERIFY_PATHS.has(ctx.path)) {
    // Isti redosled kao better-auth `verifyTwoFactor`: prvo sesija, pa 2FA cookie.
    return (
      (await identityFromSession(ctx)) ?? (await identityFromChallenge(ctx))
    )
  }
  return identityFromSession(ctx)
}

function tooManyRequests(retryAfter: number): APIError {
  return new APIError(
    "TOO_MANY_REQUESTS",
    { message: RATE_LIMIT_MESSAGE, code: "TOO_MANY_ATTEMPTS" },
    { "Retry-After": String(Math.max(1, retryAfter)) }
  )
}

function auditBase(identity: Identity | null, meta: RequestMeta) {
  return {
    userId: identity?.userId ?? null,
    usernameKey: identity?.usernameKey ?? null,
    ip: meta.ip,
    userAgent: meta.userAgent,
  }
}

function stepOf(path: string): string {
  if (path === SIGN_IN_PATH) return "lozinka"
  if (path === "/two-factor/verify-backup-code") return "backup_kod"
  if (path === "/two-factor/verify-totp") return "totp"
  return path.replace(/^\//, "")
}

async function limit(
  name: LimiterName,
  key: string
): Promise<{ name: LimiterName; retryAfter: number } | null> {
  const res = await checkRateLimit(name, key)
  return res.success ? null : { name, retryAfter: res.retryAfter }
}

/**
 * `before`: za login, 2FA verifikaciju i ponovnu proveru lozinke. Zaključan ključ → 429 bez
 * provere lozinke/koda. Zatim limiteri `login_ip`/`login_user` ili `twofa`.
 */
export const authBeforeHook = createAuthMiddleware(
  async function authBefore(ctx) {
    if (!isGuarded(ctx.path)) return
    const meta = requestMeta(headersOf(ctx))
    const identity = await resolveIdentity(ctx)
    // Bez identiteta Better Auth sam odbija zahtev (nema korisnika/cookie-ja); after hook beleži.
    if (!identity) return
    identities.set(ctx.context, identity)

    const lock = await getLockState(identity.usernameKey)
    if (lock.locked) {
      await audit("login_zakljucan", {
        ...auditBase(identity, meta),
        metadata: {
          step: stepOf(ctx.path),
          lockedUntil: lock.lockedUntil?.toISOString(),
        },
      })
      throw tooManyRequests(secondsUntil(lock.lockedUntil))
    }

    let limited: { name: LimiterName; retryAfter: number } | null = null
    if (ctx.path === SIGN_IN_PATH) {
      limited =
        (await limit("login_ip", meta.ip ?? "unknown")) ??
        (await limit("login_user", identity.usernameKey))
    } else {
      const subject = identity.challengeKey ?? `u:${identity.userId ?? ""}`
      limited = await limit("twofa", hashKey(meta.ip ?? "unknown", subject))
    }
    if (limited) {
      await audit(ctx.path === SIGN_IN_PATH ? "login_neuspeh" : "2fa_neuspeh", {
        ...auditBase(identity, meta),
        metadata: {
          step: stepOf(ctx.path),
          reason: "rate_limit",
          limiter: limited.name,
        },
      })
      throw tooManyRequests(limited.retryAfter)
    }

    // F1.3: sesija tek posle koda pri SVAKOJ prijavi, zato se "trust device" ne dozvoljava.
    const body = ctx.body as Record<string, unknown> | undefined
    if (TWO_FACTOR_VERIFY_PATHS.has(ctx.path) && body?.trustDevice) {
      return { context: { body: { ...body, trustDevice: false } } }
    }
  }
)

function errorInfo(returned: unknown): { status?: number; code?: string } {
  if (!isAPIError(returned)) return {}
  const body = returned.body as { code?: unknown } | undefined
  return {
    status: returned.statusCode,
    code: typeof body?.code === "string" ? body.code : undefined,
  }
}

async function failure(
  ctx: HookCtx,
  identity: Identity | null,
  meta: RequestMeta,
  event: AuditEvent,
  extra: Record<string, unknown>
): Promise<void> {
  let result: FailureResult | null = null
  if (identity) result = await recordLoginFailure(identity.usernameKey)
  await audit(event, {
    ...auditBase(identity, meta),
    metadata: { step: stepOf(ctx.path), ...extra },
  })
  if (result?.lockedNow) {
    await audit("login_zakljucan", {
      ...auditBase(identity, meta),
      metadata: {
        step: stepOf(ctx.path),
        lockedUntil: result.lockedUntil?.toISOString(),
        lockouts: result.lockouts,
      },
    })
  }
}

/** `after`: ishod (uspeh/neuspeh) → `login_lockout` i `audit_log`. */
export const authAfterHook = createAuthMiddleware(
  async function authAfter(ctx) {
    const path = ctx.path
    const revokeEvent = SESSION_REVOKE_EVENTS[path]
    if (!isGuarded(path) && !revokeEvent) return

    const returned: unknown = ctx.context.returned
    const failed = isAPIError(returned) || returned instanceof Error
    const meta = requestMeta(headersOf(ctx))
    const identity = identities.get(ctx.context) ?? null

    if (revokeEvent) {
      if (failed) return
      const user = ctx.context.session?.user as UserLike | undefined
      await audit(revokeEvent, {
        userId: user?.id ?? null,
        usernameKey: user?.username
          ? normalizeUsernameKey(user.username)
          : null,
        ip: meta.ip,
        userAgent: meta.userAgent,
      })
      return
    }

    if (path === SIGN_IN_PATH) {
      if (failed) {
        await failure(ctx, identity, meta, "login_neuspeh", errorInfo(returned))
        return
      }
      const user = ctx.context.newSession?.user as UserLike | undefined
      const redirect =
        !!returned &&
        typeof returned === "object" &&
        "twoFactorRedirect" in returned
      // Lozinka je tačna, ali sesija nastaje tek posle koda: ništa se ne resetuje (D10).
      if (user?.twoFactorEnabled || redirect || !identity) return
      await recordLoginSuccess(identity.usernameKey)
      await audit("login_uspeh", {
        ...auditBase(identity, meta),
        userId: user?.id ?? null,
        metadata: { step: "lozinka", twoFactor: false },
      })
      return
    }

    if (TWO_FACTOR_VERIFY_PATHS.has(path)) {
      if (failed) {
        await failure(ctx, identity, meta, "2fa_neuspeh", {
          mode: identity?.mode,
          ...errorInfo(returned),
        })
        return
      }
      if (!identity) return
      await recordLoginSuccess(identity.usernameKey)
      if (identity.mode === "challenge") {
        await audit("login_uspeh", {
          ...auditBase(identity, meta),
          metadata: { step: stepOf(path), twoFactor: true },
        })
      } else if (!identity.twoFactorEnabled) {
        // Prvi ispravan TOTP posle `twoFactor.enable`: Better Auth tada uključuje 2FA.
        await audit("2fa_ukljucen", auditBase(identity, meta))
      }
      return
    }

    // REAUTH_PATHS
    if (failed) {
      const info = errorInfo(returned)
      // Broji se samo pogrešna lozinka (ne npr. "2FA već uključen").
      if (info.code === "INVALID_PASSWORD") {
        await failure(ctx, identity, meta, "login_neuspeh", {
          reason: "reauth",
          ...info,
        })
      }
      return
    }
    if (path === "/two-factor/generate-backup-codes") {
      await audit("backup_kodovi_novi", auditBase(identity, meta))
    } else if (path === "/change-password") {
      await audit("lozinka_promenjena", auditBase(identity, meta))
    }
  }
)

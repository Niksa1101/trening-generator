import { eq, sql } from "drizzle-orm"

import { db as defaultDb, type Db } from "@/lib/db"
import { loginLockout } from "@/lib/db/schema"

// Brute-force lockout (TECH.md §6.2, DB.md §3.2 `login_lockout`). Logika nad bazom;
// Better Auth hookovi koji je koriste su u `src/lib/auth/hooks.ts`.
//
// Pravilo: neuspeh → failed_count++. Kad failed_count dostigne 5: locked_until = now + 15 min × 2^lockouts
// (najviše 24 h), lockouts++, failed_count = 0. Potpuna uspešna prijava → reset (DECISIONS D25-auth).

export const LOCKOUT_THRESHOLD = 5
export const LOCKOUT_BASE_MINUTES = 15
export const LOCKOUT_MAX_MINUTES = 24 * 60
/** Ključ username-a se seče (username plugin dozvoljava najviše 30 znakova). */
const USERNAME_KEY_MAX = 64

/** Normalizovan ključ: trim + lowercase (isto kao seed i username plugin). */
export function normalizeUsernameKey(raw: string): string {
  return raw.trim().toLowerCase().slice(0, USERNAME_KEY_MAX)
}

/** Trajanje zaključavanja u minutima za dati broj prethodnih zaključavanja. */
export function lockDurationMinutes(previousLockouts: number): number {
  const exp = Math.min(Math.max(0, previousLockouts), 10)
  return Math.min(LOCKOUT_BASE_MINUTES * 2 ** exp, LOCKOUT_MAX_MINUTES)
}

export interface LockState {
  locked: boolean
  lockedUntil: Date | null
  failedCount: number
  lockouts: number
}

const UNLOCKED: LockState = {
  locked: false,
  lockedUntil: null,
  failedCount: 0,
  lockouts: 0,
}

export async function getLockState(
  usernameKey: string,
  now: Date = new Date(),
  database: Db = defaultDb
): Promise<LockState> {
  const [row] = await database
    .select({
      lockedUntil: loginLockout.lockedUntil,
      failedCount: loginLockout.failedCount,
      lockouts: loginLockout.lockouts,
    })
    .from(loginLockout)
    .where(eq(loginLockout.usernameKey, usernameKey))
    .limit(1)
  if (!row) return UNLOCKED
  return {
    locked: !!row.lockedUntil && row.lockedUntil.getTime() > now.getTime(),
    lockedUntil: row.lockedUntil,
    failedCount: row.failedCount,
    lockouts: row.lockouts,
  }
}

export interface FailureResult extends LockState {
  /** Ovaj neuspeh je upravo zaključao nalog. */
  lockedNow: boolean
}

/** Atomično beleži neuspeh (jedan upsert, bezbedno i za paralelne zahteve). */
export async function recordLoginFailure(
  usernameKey: string,
  now: Date = new Date(),
  database: Db = defaultDb
): Promise<FailureResult> {
  const nowIso = now.toISOString()
  const count = sql.raw(`"login_lockout"."failed_count"`)
  const lockouts = sql.raw(`"login_lockout"."lockouts"`)
  const reached = sql`${count} + 1 >= ${LOCKOUT_THRESHOLD}`
  const lockMinutes = sql`LEAST(${LOCKOUT_BASE_MINUTES} * power(2, LEAST(${lockouts}, 10)), ${LOCKOUT_MAX_MINUTES})::int`

  const [row] = await database
    .insert(loginLockout)
    .values({
      usernameKey,
      failedCount: 1,
      lastFailedAt: now,
      updatedAt: now,
    })
    .onConflictDoUpdate({
      target: loginLockout.usernameKey,
      set: {
        failedCount: sql`CASE WHEN ${reached} THEN 0 ELSE ${count} + 1 END`,
        lockedUntil: sql`CASE WHEN ${reached} THEN ${nowIso}::timestamptz + make_interval(mins => ${lockMinutes}) ELSE "login_lockout"."locked_until" END`,
        lockouts: sql`CASE WHEN ${reached} THEN ${lockouts} + 1 ELSE ${lockouts} END`,
        lastFailedAt: sql`${nowIso}::timestamptz`,
        updatedAt: sql`${nowIso}::timestamptz`,
      },
    })
    .returning({
      lockedUntil: loginLockout.lockedUntil,
      failedCount: loginLockout.failedCount,
      lockouts: loginLockout.lockouts,
    })

  if (!row) throw new Error("login_lockout upsert nije vratio red")
  const locked = !!row.lockedUntil && row.lockedUntil.getTime() > now.getTime()
  return {
    locked,
    lockedUntil: row.lockedUntil,
    failedCount: row.failedCount,
    lockouts: row.lockouts,
    // Brojač je upravo vraćen na 0 uz novo zaključavanje.
    lockedNow: locked && row.failedCount === 0,
  }
}

/** Potpuna uspešna prijava: brisanje brojača i zaključavanja (red ostaje, ako postoji). */
export async function recordLoginSuccess(
  usernameKey: string,
  database: Db = defaultDb
): Promise<void> {
  await database
    .update(loginLockout)
    .set({ failedCount: 0, lockouts: 0, lockedUntil: null })
    .where(eq(loginLockout.usernameKey, usernameKey))
}

/** Sekunde do isteka zaključavanja (za `Retry-After`). */
export function secondsUntil(
  date: Date | null,
  now: Date = new Date()
): number {
  if (!date) return 0
  return Math.max(1, Math.ceil((date.getTime() - now.getTime()) / 1000))
}

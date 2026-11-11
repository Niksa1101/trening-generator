import { subDays, subMonths } from "date-fns"
import { and, isNull, lt, or, sql } from "drizzle-orm"

import { auditLog, loginLockout } from "@/lib/db/schema"

import { resolveContext, type ServiceContext } from "./context"

// Retencija (DB §7, TECH §6.8): `audit_log` 12 meseci; `login_lockout` redovi bez neuspeha 30 dana
// (i bez aktivnog zaključavanja). Pokreće je zaštićena cron ruta `GET /api/cron/retention`.

export const AUDIT_RETENTION_MONTHS = 12
export const LOCKOUT_RETENTION_DAYS = 30

export interface RetentionResult {
  auditDeleted: number
  lockoutDeleted: number
  /** Granice (ISO): obrisano je sve starije. */
  auditBefore: string
  lockoutBefore: string
}

export async function runRetention(
  context?: ServiceContext
): Promise<RetentionResult> {
  const { db, now } = resolveContext(context)
  const auditBefore = subMonths(now, AUDIT_RETENTION_MONTHS)
  const lockoutBefore = subDays(now, LOCKOUT_RETENTION_DAYS)
  const audits = await db
    .delete(auditLog)
    .where(lt(auditLog.createdAt, auditBefore))
    .returning({ id: auditLog.id })
  const lockouts = await db
    .delete(loginLockout)
    .where(
      and(
        lt(
          sql`coalesce(${loginLockout.lastFailedAt}, ${loginLockout.updatedAt})`,
          lockoutBefore
        ),
        or(isNull(loginLockout.lockedUntil), lt(loginLockout.lockedUntil, now))
      )
    )
    .returning({ key: loginLockout.usernameKey })
  return {
    auditDeleted: audits.length,
    lockoutDeleted: lockouts.length,
    auditBefore: auditBefore.toISOString(),
    lockoutBefore: lockoutBefore.toISOString(),
  }
}

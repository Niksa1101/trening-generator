import { asc, eq, inArray } from "drizzle-orm"

import {
  auditLog,
  cycle,
  painLog,
  phaseDecision,
  planBlock,
  planDay,
  planItem,
  planVersion,
  setLog,
  testResult,
  toleratedVolume,
  user,
  userSettings,
} from "@/lib/db/schema"
import { APP_TIMEZONE } from "@/lib/format/date"
import { audit } from "@/lib/security/audit"

import { resolveContext, type ServiceContext } from "./context"
import { ServiceError } from "./errors"

// JSON izvoz svih podataka korisnika (PRD F10, TECH §6.9). Bez tajni: ne čitaju se `account`
// (heš lozinke, tokeni), `two_factor` (TOTP tajna, backup kodovi), `session`, `verification`
// ni `login_lockout`. Kolone korisnika se biraju eksplicitno (bez placeholder email-a).

export const EXPORT_FORMAT = "trening-generator-izvoz"
export const EXPORT_VERSION = 1

function groupBy<T, K>(rows: readonly T[], key: (r: T) => K): Map<K, T[]> {
  const out = new Map<K, T[]>()
  for (const r of rows) {
    const k = key(r)
    const list = out.get(k)
    if (list) list.push(r)
    else out.set(k, [r])
  }
  return out
}

/** Ceo izvoz kao običan objekat (`Date` → ISO kroz `JSON.stringify`). */
export async function buildExport(userId: string, context?: ServiceContext) {
  const { db, now } = resolveContext(context)
  const [account] = await db
    .select({
      id: user.id,
      username: user.username,
      displayUsername: user.displayUsername,
      name: user.name,
      twoFactorEnabled: user.twoFactorEnabled,
      createdAt: user.createdAt,
    })
    .from(user)
    .where(eq(user.id, userId))
    .limit(1)
  if (!account) throw new ServiceError("not_found", "Nalog ne postoji")

  const [settings] = await db
    .select()
    .from(userSettings)
    .where(eq(userSettings.userId, userId))
  const tolerated = await db
    .select()
    .from(toleratedVolume)
    .where(eq(toleratedVolume.userId, userId))
    .orderBy(asc(toleratedVolume.exerciseCode))
  const cycles = await db
    .select()
    .from(cycle)
    .where(eq(cycle.userId, userId))
    .orderBy(asc(cycle.createdAt))
  const cycleIds = cycles.map((c) => c.id)
  const none = ["00000000-0000-0000-0000-000000000000"]
  const ids = cycleIds.length ? cycleIds : none

  const tests = await db
    .select()
    .from(testResult)
    .where(inArray(testResult.cycleId, ids))
  const versions = await db
    .select()
    .from(planVersion)
    .where(inArray(planVersion.cycleId, ids))
    .orderBy(asc(planVersion.version))
  const decisions = await db
    .select()
    .from(phaseDecision)
    .where(inArray(phaseDecision.cycleId, ids))
    .orderBy(asc(phaseDecision.proposedAt))
  const pains = await db
    .select()
    .from(painLog)
    .where(eq(painLog.userId, userId))
    .orderBy(asc(painLog.loggedAt))
  const days = await db
    .select()
    .from(planDay)
    .where(inArray(planDay.cycleId, ids))
    .orderBy(asc(planDay.date), asc(planDay.supersededAt))
  const dayIds = days.length ? days.map((d) => d.id) : none
  const blocks = await db
    .select()
    .from(planBlock)
    .where(inArray(planBlock.planDayId, dayIds))
    .orderBy(asc(planBlock.position))
  const blockIds = blocks.length ? blocks.map((b) => b.id) : none
  const items = await db
    .select()
    .from(planItem)
    .where(inArray(planItem.planBlockId, blockIds))
    .orderBy(asc(planItem.position))
  const itemIds = items.length ? items.map((i) => i.id) : none
  const logs = await db
    .select()
    .from(setLog)
    .where(inArray(setLog.planItemId, itemIds))
    .orderBy(asc(setLog.setIndex))
  const audits = await db
    .select({
      event: auditLog.event,
      ip: auditLog.ip,
      userAgent: auditLog.userAgent,
      metadata: auditLog.metadata,
      createdAt: auditLog.createdAt,
    })
    .from(auditLog)
    .where(eq(auditLog.userId, userId))
    .orderBy(asc(auditLog.createdAt))

  const logsByItem = groupBy(logs, (l) => l.planItemId)
  const itemsByBlock = groupBy(items, (i) => i.planBlockId)
  const blocksByDay = groupBy(blocks, (b) => b.planDayId)
  const daysByCycle = groupBy(days, (d) => d.cycleId)
  const testsByCycle = groupBy(tests, (t) => t.cycleId)
  const versionsByCycle = groupBy(versions, (v) => v.cycleId)
  const decisionsByCycle = groupBy(decisions, (d) => d.cycleId)
  const painsByCycle = groupBy(pains, (p) => p.cycleId)

  return {
    format: EXPORT_FORMAT,
    version: EXPORT_VERSION,
    exportedAt: now.toISOString(),
    timezone: APP_TIMEZONE,
    user: account,
    settings: settings
      ? {
          schedule: settings.schedule,
          rehabEnabled: settings.rehabEnabled,
          rehabText: settings.rehabText,
          prehabEnabled: settings.prehabEnabled,
          prehabText: settings.prehabText,
          soundEnabled: settings.soundEnabled,
          vibrationEnabled: settings.vibrationEnabled,
          timezone: settings.timezone,
          updatedAt: settings.updatedAt,
        }
      : null,
    toleratedVolume: tolerated.map((t) => ({
      exerciseCode: t.exerciseCode,
      repsPerSet: t.repsPerSet,
      totalPerSession: t.totalPerSession,
      note: t.note,
      updatedAt: t.updatedAt,
    })),
    cycles: cycles.map((c) => ({
      ...c,
      testResults: testsByCycle.get(c.id) ?? [],
      planVersions: versionsByCycle.get(c.id) ?? [],
      phaseDecisions: decisionsByCycle.get(c.id) ?? [],
      painLogs: painsByCycle.get(c.id) ?? [],
      days: (daysByCycle.get(c.id) ?? []).map((d) => ({
        ...d,
        blocks: (blocksByDay.get(d.id) ?? []).map((b) => ({
          ...b,
          items: (itemsByBlock.get(b.id) ?? []).map((i) => ({
            ...i,
            setLogs: logsByItem.get(i.id) ?? [],
          })),
        })),
      })),
    })),
    auditLog: audits,
  }
}

export type ExportData = Awaited<ReturnType<typeof buildExport>>

/** Izvoz + audit `izvoz` (TECH §6.8). */
export async function exportUserData(
  userId: string,
  context?: ServiceContext
): Promise<ExportData> {
  const ctx = resolveContext(context)
  const data = await buildExport(userId, ctx)
  await audit(
    "izvoz",
    {
      userId,
      ...ctx.meta,
      metadata: {
        cycles: data.cycles.length,
        days: data.cycles.reduce((n, c) => n + c.days.length, 0),
      },
    },
    ctx.db
  )
  return data
}

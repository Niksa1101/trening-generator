import { db as defaultDb, type Db } from "@/lib/db"
import { auditLog } from "@/lib/db/schema"
import type { AuditEvent } from "@/lib/db/schema/enums"

import { errorSummary } from "./log"
import { USER_AGENT_MAX_LENGTH } from "./request-meta"

// Audit log (TECH.md §6.8). Bez tajni u metadata: ključevi koji liče na tajnu se odbacuju.

export interface AuditInput {
  userId?: string | null
  usernameKey?: string | null
  ip?: string | null
  userAgent?: string | null
  metadata?: Record<string, unknown>
}

// Ključevi (case-insensitive) koji sadrže neki od ovih delova se nikad ne upisuju.
const SECRET_KEY_PATTERN =
  /password|passwd|secret|token|cookie|totp|otp$|^code$|codes$|backupcode|uri$|apikey|signature/i

/** Uklanja ključeve koji mogu nositi tajnu (lozinka, kod, token...), rekurzivno. */
export function sanitizeMetadata(
  metadata: Record<string, unknown> | undefined
): Record<string, unknown> {
  if (!metadata) return {}
  const out: Record<string, unknown> = {}
  for (const [key, value] of Object.entries(metadata)) {
    if (SECRET_KEY_PATTERN.test(key) || value === undefined) continue
    if (value && typeof value === "object" && !Array.isArray(value)) {
      out[key] =
        value instanceof Date
          ? value.toISOString()
          : sanitizeMetadata(value as Record<string, unknown>)
    } else {
      out[key] = value
    }
  }
  return out
}

/**
 * Upis događaja u `audit_log`. Greška upisa se loguje i ne prekida tok
 * (prijava ne sme da padne zbog audita); u testovima koristiti `auditOrThrow`.
 */
export async function audit(
  event: AuditEvent,
  input: AuditInput = {},
  database: Db = defaultDb
): Promise<void> {
  try {
    await auditOrThrow(event, input, database)
  } catch (error) {
    console.error(
      `audit(${event}) nije upisan:`,
      errorSummary(error)
    )
  }
}

export async function auditOrThrow(
  event: AuditEvent,
  input: AuditInput = {},
  database: Db = defaultDb
): Promise<void> {
  await database.insert(auditLog).values({
    event,
    userId: input.userId ?? null,
    usernameKey: input.usernameKey ?? null,
    ip: input.ip ?? null,
    userAgent: input.userAgent?.slice(0, USER_AGENT_MAX_LENGTH) ?? null,
    metadata: sanitizeMetadata(input.metadata),
  })
}

import { desc, sql } from "drizzle-orm"
import {
  check,
  index,
  inet,
  integer,
  jsonb,
  pgTable,
  text,
  timestamp,
  uuid,
} from "drizzle-orm/pg-core"

import { user } from "./auth"
import { auditEventEnum } from "./enums"

const tz = { withTimezone: true } as const

/** Brojač neuspelih prijava po normalizovanom username-u (TECH.md §6.2). */
export const loginLockout = pgTable("login_lockout", {
  usernameKey: text().primaryKey(),
  failedCount: integer().notNull().default(0),
  lockouts: integer().notNull().default(0),
  lockedUntil: timestamp(tz),
  lastFailedAt: timestamp(tz),
  updatedAt: timestamp(tz)
    .notNull()
    .defaultNow()
    .$onUpdate(() => new Date()),
})

export const auditLog = pgTable(
  "audit_log",
  {
    id: uuid().primaryKey().defaultRandom(),
    userId: text().references(() => user.id, { onDelete: "set null" }),
    event: auditEventEnum().notNull(),
    usernameKey: text(),
    ip: inet(),
    userAgent: text(),
    metadata: jsonb()
      .$type<Record<string, unknown>>()
      .notNull()
      .default(sql`'{}'::jsonb`),
    createdAt: timestamp(tz).notNull().defaultNow(),
  },
  (t) => [
    index("audit_log_user_created_idx").on(t.userId, desc(t.createdAt)),
    index("audit_log_event_created_idx").on(t.event, desc(t.createdAt)),
    index("audit_log_created_idx").on(t.createdAt),
    check(
      "audit_log_user_agent_len",
      sql`${t.userAgent} IS NULL OR char_length(${t.userAgent}) <= 512`
    ),
  ]
)

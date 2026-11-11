import { sql } from "drizzle-orm"
import {
  boolean,
  check,
  integer,
  pgTable,
  smallint,
  timestamp,
  unique,
  uuid,
} from "drizzle-orm/pg-core"

import { planItem } from "./plan"

const tz = { withTimezone: true } as const

/**
 * Izvršene serije (DB.md §3.6). Offline sync: idempotentno po `client_id`, last-write-wins po
 * `client_updated_at` (`ON CONFLICT (plan_item_id, set_index) DO UPDATE ... WHERE excluded.client_updated_at > ...`).
 */
export const setLog = pgTable(
  "set_log",
  {
    id: uuid().primaryKey().defaultRandom(),
    planItemId: uuid()
      .notNull()
      .references(() => planItem.id, { onDelete: "cascade" }),
    setIndex: smallint().notNull(),
    targetReps: integer(),
    actualReps: integer(),
    actualDurationSec: integer(),
    done: boolean().notNull().default(true),
    clientId: uuid().notNull().unique("set_log_client_id_uq"),
    clientUpdatedAt: timestamp(tz).notNull(),
    createdAt: timestamp(tz).notNull().defaultNow(),
    updatedAt: timestamp(tz)
      .notNull()
      .defaultNow()
      .$onUpdate(() => new Date()),
  },
  (t) => [
    unique("set_log_item_set_uq").on(t.planItemId, t.setIndex),
    check("set_log_set_index_nonneg", sql`${t.setIndex} >= 0`),
    check(
      "set_log_actual_reps_range",
      sql`${t.actualReps} IS NULL OR ${t.actualReps} BETWEEN 0 AND 999`
    ),
    check(
      "set_log_duration_nonneg",
      sql`${t.actualDurationSec} IS NULL OR ${t.actualDurationSec} >= 0`
    ),
  ]
)

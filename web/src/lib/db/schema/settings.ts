import { sql } from "drizzle-orm"
import {
  boolean,
  check,
  integer,
  jsonb,
  pgTable,
  text,
  timestamp,
  unique,
  uuid,
} from "drizzle-orm/pg-core"

import { user } from "./auth"
import { DEFAULT_SCHEDULE, type Schedule } from "./enums"

const tz = { withTimezone: true } as const

/** Podešavanja (1:1 sa `user`, DB.md §3.3). Raspored se validira Zod-om (`src/lib/validation/schedule.ts`). */
export const userSettings = pgTable("user_settings", {
  userId: text()
    .primaryKey()
    .references(() => user.id, { onDelete: "cascade" }),
  schedule: jsonb().$type<Schedule>().notNull().default(DEFAULT_SCHEDULE),
  rehabEnabled: boolean().notNull().default(true),
  rehabText: text().notNull().default("Rehab podlaktice"),
  prehabEnabled: boolean().notNull().default(true),
  prehabText: text().notNull().default("Prehab ramena"),
  soundEnabled: boolean().notNull().default(true),
  vibrationEnabled: boolean().notNull().default(true),
  timezone: text().notNull().default("Europe/Belgrade"),
  updatedAt: timestamp(tz)
    .notNull()
    .defaultNow()
    .$onUpdate(() => new Date()),
})

/** Trenutni bezbolni volumen po vežbi (PRD F7.4). */
export const toleratedVolume = pgTable(
  "tolerated_volume",
  {
    id: uuid().primaryKey().defaultRandom(),
    userId: text()
      .notNull()
      .references(() => user.id, { onDelete: "cascade" }),
    exerciseCode: text().notNull(),
    repsPerSet: integer(),
    totalPerSession: integer(),
    note: text(),
    updatedAt: timestamp(tz)
      .notNull()
      .defaultNow()
      .$onUpdate(() => new Date()),
  },
  (t) => [
    unique("tolerated_volume_user_exercise_uq").on(t.userId, t.exerciseCode),
    check(
      "tolerated_volume_reps_per_set_range",
      sql`${t.repsPerSet} IS NULL OR ${t.repsPerSet} BETWEEN 1 AND 200`
    ),
    check(
      "tolerated_volume_total_range",
      sql`${t.totalPerSession} IS NULL OR ${t.totalPerSession} BETWEEN 1 AND 2000`
    ),
    check(
      "tolerated_volume_any_value",
      sql`${t.repsPerSet} IS NOT NULL OR ${t.totalPerSession} IS NOT NULL`
    ),
  ]
)

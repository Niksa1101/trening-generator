import { sql } from "drizzle-orm"
import {
  boolean,
  check,
  date,
  index,
  integer,
  jsonb,
  pgTable,
  smallint,
  text,
  timestamp,
  unique,
  uniqueIndex,
  uuid,
  type AnyPgColumn,
} from "drizzle-orm/pg-core"

import { user } from "./auth"
import {
  cycleStatusEnum,
  dipsPhaseEnum,
  elbowPhaseEnum,
  goalEnum,
  maxSourceEnum,
  templateIdEnum,
  testCodeEnum,
  testKindEnum,
  type Schedule,
} from "./enums"
import { planDay } from "./plan"

const tz = { withTimezone: true } as const
// Kalendarski dani (Europe/Belgrade) se čuvaju kao 'YYYY-MM-DD' stringovi.
const day = { mode: "string" } as const

export const cycle = pgTable(
  "cycle",
  {
    id: uuid().primaryKey().defaultRandom(),
    userId: text()
      .notNull()
      .references(() => user.id, { onDelete: "cascade" }),
    goal: goalEnum().notNull(),
    template: templateIdEnum().notNull(),
    elbowMode: boolean().notNull(),
    status: cycleStatusEnum().notNull().default("testiranje"),
    startDate: date(day).notNull(),
    endDate: date(day),
    trainingWeeks: smallint().notNull(),
    scheduleSnapshot: jsonb().$type<Schedule>().notNull(),
    inputs: jsonb()
      .$type<Record<string, unknown>>()
      .notNull()
      .default(sql`'{}'::jsonb`),
    startElbowPhase: elbowPhaseEnum(),
    startDipsPhase: dipsPhaseEnum(),
    engineVersion: text(),
    previousCycleId: uuid().references((): AnyPgColumn => cycle.id, {
      onDelete: "set null",
    }),
    maxesLockedAt: timestamp(tz),
    createdAt: timestamp(tz).notNull().defaultNow(),
    completedAt: timestamp(tz),
  },
  (t) => [
    // Najviše jedan aktivan ciklus po korisniku.
    uniqueIndex("cycle_one_active")
      .on(t.userId)
      .where(sql`${t.status} NOT IN ('zavrsen', 'prekinut')`),
    index("cycle_user_created_idx").on(t.userId, t.createdAt),
    check(
      "cycle_elbow_mode_phase",
      sql`${t.elbowMode} = (${t.startElbowPhase} IS NOT NULL)`
    ),
    check("cycle_training_weeks_positive", sql`${t.trainingWeeks} > 0`),
    check(
      "cycle_end_after_start",
      sql`${t.endDate} IS NULL OR ${t.endDate} >= ${t.startDate}`
    ),
  ]
)

/** Rezultati test nedelje i retesta + efektivni maxevi (DB.md §3.4). */
export const testResult = pgTable(
  "test_result",
  {
    id: uuid().primaryKey().defaultRandom(),
    cycleId: uuid()
      .notNull()
      .references(() => cycle.id, { onDelete: "cascade" }),
    kind: testKindEnum().notNull(),
    testCode: testCodeEnum().notNull(),
    rawValue: integer(),
    effectiveValue: integer().notNull(),
    source: maxSourceEnum().notNull(),
    band: text(),
    planDayId: uuid().references((): AnyPgColumn => planDay.id, {
      onDelete: "set null",
    }),
    testedOn: date(day),
    updatedAt: timestamp(tz)
      .notNull()
      .defaultNow()
      .$onUpdate(() => new Date()),
  },
  (t) => [
    unique("test_result_cycle_kind_code_uq").on(t.cycleId, t.kind, t.testCode),
    check(
      "test_result_raw_range",
      sql`${t.rawValue} IS NULL OR ${t.rawValue} BETWEEN 0 AND 500`
    ),
    check("test_result_effective_nonneg", sql`${t.effectiveValue} >= 0`),
  ]
)

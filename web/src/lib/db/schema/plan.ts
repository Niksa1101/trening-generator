import { sql } from "drizzle-orm"
import {
  boolean,
  check,
  date,
  index,
  integer,
  jsonb,
  numeric,
  pgTable,
  smallint,
  text,
  timestamp,
  unique,
  uniqueIndex,
  uuid,
  type AnyPgColumn,
} from "drizzle-orm/pg-core"

import { cycle } from "./cycle"
import { phaseDecision } from "./elbow"
import {
  blockKindEnum,
  dayStatusEnum,
  dayTypeEnum,
  dipsPhaseEnum,
  elbowPhaseEnum,
  planVersionReasonEnum,
  restKindEnum,
  testCodeEnum,
  weekKindEnum,
} from "./enums"

// Plan je snapshot: svi brojevi su izračunati u engine-u i samo se čitaju (DB.md §3.5).

const tz = { withTimezone: true } as const
const day = { mode: "string" } as const
// numeric(4,2): 0.00–99.99 (npr. 0.60, 1.05). `mode: "number"` vraća JS broj umesto stringa.
const pctType = { precision: 4, scale: 2, mode: "number" } as const

export const planVersion = pgTable(
  "plan_version",
  {
    id: uuid().primaryKey().defaultRandom(),
    cycleId: uuid()
      .notNull()
      .references(() => cycle.id, { onDelete: "cascade" }),
    version: integer().notNull(),
    reason: planVersionReasonEnum().notNull(),
    fromDate: date(day).notNull(),
    engineVersion: text().notNull(),
    inputsHash: text().notNull(),
    phaseDecisionId: uuid().references((): AnyPgColumn => phaseDecision.id, {
      onDelete: "set null",
    }),
    createdAt: timestamp(tz).notNull().defaultNow(),
  },
  (t) => [
    unique("plan_version_cycle_version_uq").on(t.cycleId, t.version),
    check("plan_version_positive", sql`${t.version} >= 1`),
  ]
)

export const planDay = pgTable(
  "plan_day",
  {
    id: uuid().primaryKey().defaultRandom(),
    cycleId: uuid()
      .notNull()
      .references(() => cycle.id, { onDelete: "cascade" }),
    planVersionId: uuid()
      .notNull()
      .references(() => planVersion.id, { onDelete: "cascade" }),
    date: date(day).notNull(),
    weekIndex: smallint().notNull(),
    weekKind: weekKindEnum().notNull(),
    templateWeek: smallint(),
    templateDay: smallint(),
    dayType: dayTypeEnum().notNull(),
    title: text().notNull(),
    elbowPhase: elbowPhaseEnum(),
    dipsPhase: dipsPhaseEnum(),
    status: dayStatusEnum().notNull().default("planiran"),
    completedAt: timestamp(tz),
    supersededAt: timestamp(tz),
    notes: text(),
  },
  (t) => [
    // Jedan važeći (nezamenjen) dan po datumu u ciklusu.
    uniqueIndex("plan_day_current")
      .on(t.cycleId, t.date)
      .where(sql`${t.supersededAt} IS NULL`),
    index("plan_day_cycle_week_idx").on(t.cycleId, t.weekIndex),
    index("plan_day_version_idx").on(t.planVersionId),
    check("plan_day_week_index_nonneg", sql`${t.weekIndex} >= 0`),
  ]
)

export const planBlock = pgTable(
  "plan_block",
  {
    id: uuid().primaryKey().defaultRandom(),
    planDayId: uuid()
      .notNull()
      .references(() => planDay.id, { onDelete: "cascade" }),
    position: smallint().notNull(),
    kind: blockKindEnum().notNull(),
    label: text(),
    sets: smallint(),
    restKind: restKindEnum().notNull(),
    restSec: integer(),
    restPerRepSec: smallint(),
    emomIntervalSec: smallint(),
    text: text(),
    meta: jsonb()
      .$type<Record<string, unknown>>()
      .notNull()
      .default(sql`'{}'::jsonb`),
  },
  (t) => [
    unique("plan_block_day_position_uq").on(t.planDayId, t.position),
    check("plan_block_sets_positive", sql`${t.sets} IS NULL OR ${t.sets} >= 1`),
    check(
      "plan_block_rest_nonneg",
      sql`(${t.restSec} IS NULL OR ${t.restSec} >= 0)
        AND (${t.restPerRepSec} IS NULL OR ${t.restPerRepSec} >= 0)
        AND (${t.emomIntervalSec} IS NULL OR ${t.emomIntervalSec} > 0)`
    ),
  ]
)

export const planItem = pgTable(
  "plan_item",
  {
    id: uuid().primaryKey().defaultRandom(),
    planBlockId: uuid()
      .notNull()
      .references(() => planBlock.id, { onDelete: "cascade" }),
    position: smallint().notNull(),
    exerciseCode: text().notNull(),
    baseCode: testCodeEnum(),
    baseValue: integer(),
    pct: numeric(pctType),
    plannedPct: numeric(pctType),
    reps: integer(),
    repsScheme: integer().array(),
    durationSec: integer(),
    perLeg: boolean().notNull().default(false),
    band: text(),
    substitutedFrom: text(),
    note: text(),
  },
  (t) => [
    unique("plan_item_block_position_uq").on(t.planBlockId, t.position),
    // Tačno jedno od: ravne serije, šema po seriji, trajanje.
    check(
      "plan_item_one_target",
      sql`num_nonnulls(${t.reps}, ${t.repsScheme}, ${t.durationSec}) = 1`
    ),
    check(
      "plan_item_pct_range",
      sql`(${t.pct} IS NULL OR ${t.pct} >= 0) AND (${t.plannedPct} IS NULL OR ${t.plannedPct} >= 0)`
    ),
    check(
      "plan_item_values_nonneg",
      sql`(${t.reps} IS NULL OR ${t.reps} >= 0)
        AND (${t.durationSec} IS NULL OR ${t.durationSec} >= 0)
        AND (${t.baseValue} IS NULL OR ${t.baseValue} >= 0)`
    ),
  ]
)

import { sql } from "drizzle-orm"
import {
  check,
  date,
  index,
  jsonb,
  pgTable,
  smallint,
  text,
  timestamp,
  unique,
  uniqueIndex,
  uuid,
} from "drizzle-orm/pg-core"

import { user } from "./auth"
import { cycle } from "./cycle"
import {
  armEnum,
  elbowSideEnum,
  painMomentEnum,
  phaseDecisionKindEnum,
  phaseKindEnum,
} from "./enums"
import { planDay } from "./plan"

// Lakat režim (DB.md §3.7).

const tz = { withTimezone: true } as const

export const painLog = pgTable(
  "pain_log",
  {
    id: uuid().primaryKey().defaultRandom(),
    userId: text()
      .notNull()
      .references(() => user.id, { onDelete: "cascade" }),
    cycleId: uuid()
      .notNull()
      .references(() => cycle.id, { onDelete: "cascade" }),
    planDayId: uuid()
      .notNull()
      .references(() => planDay.id, { onDelete: "cascade" }),
    moment: painMomentEnum().notNull(),
    arm: armEnum().notNull(),
    side: elbowSideEnum().notNull(),
    score: smallint().notNull(),
    exerciseCode: text(),
    note: text(),
    clientId: uuid().notNull().unique("pain_log_client_id_uq"),
    clientUpdatedAt: timestamp(tz).notNull(),
    loggedAt: timestamp(tz).notNull(),
  },
  (t) => [
    // Do 8 unosa po treningu: 2 momenta × 2 ruke × 2 strane.
    unique("pain_log_day_moment_arm_side_uq").on(
      t.planDayId,
      t.moment,
      t.arm,
      t.side
    ),
    index("pain_log_cycle_logged_idx").on(t.cycleId, t.loggedAt),
    check("pain_log_score_range", sql`${t.score} BETWEEN 0 AND 10`),
  ]
)

/** Evidencija uz predlog faze: id-jevi `pain_log` unosa i najgori skorovi. */
export interface PhaseDecisionEvidence {
  painLogIds: string[]
  [key: string]: unknown
}

export const phaseDecision = pgTable(
  "phase_decision",
  {
    id: uuid().primaryKey().defaultRandom(),
    cycleId: uuid()
      .notNull()
      .references(() => cycle.id, { onDelete: "cascade" }),
    phaseKind: phaseKindEnum().notNull(),
    fromPhase: text().notNull(),
    toPhase: text().notNull(),
    decision: phaseDecisionKindEnum().notNull(),
    evidence: jsonb().$type<PhaseDecisionEvidence>().notNull(),
    proposedAt: timestamp(tz).notNull().defaultNow(),
    confirmedAt: timestamp(tz),
    dismissedAt: timestamp(tz),
    effectiveFrom: date({ mode: "string" }),
  },
  (t) => [
    // Najviše jedan otvoren predlog po vrsti faze.
    uniqueIndex("phase_decision_one_open")
      .on(t.cycleId, t.phaseKind)
      .where(sql`${t.confirmedAt} IS NULL AND ${t.dismissedAt} IS NULL`),
    check(
      "phase_decision_phase_values",
      sql`(${t.phaseKind} = 'L'
          AND ${t.fromPhase} IN ('L0', 'L1', 'L2', 'L3', 'L4')
          AND ${t.toPhase} IN ('L0', 'L1', 'L2', 'L3', 'L4'))
        OR (${t.phaseKind} = 'P'
          AND ${t.fromPhase} IN ('P0', 'P1', 'P2', 'P3', 'P4')
          AND ${t.toPhase} IN ('P0', 'P1', 'P2', 'P3', 'P4'))`
    ),
    check(
      "phase_decision_not_both",
      sql`${t.confirmedAt} IS NULL OR ${t.dismissedAt} IS NULL`
    ),
  ]
)

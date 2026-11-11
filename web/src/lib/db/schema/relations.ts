import { relations } from "drizzle-orm"

import { account, session, twoFactor, user } from "./auth"
import { cycle, testResult } from "./cycle"
import { painLog, phaseDecision } from "./elbow"
import { setLog } from "./log"
import { planBlock, planDay, planItem, planVersion } from "./plan"
import { auditLog } from "./security"
import { toleratedVolume, userSettings } from "./settings"

// Relacije za relacione upite (`db.query.x.findMany({ with: ... })`). Ne utiču na SQL šemu.

export const userRelations = relations(user, ({ one, many }) => ({
  sessions: many(session),
  accounts: many(account),
  twoFactors: many(twoFactor),
  settings: one(userSettings),
  toleratedVolumes: many(toleratedVolume),
  auditLogs: many(auditLog),
  cycles: many(cycle),
  painLogs: many(painLog),
}))

export const sessionRelations = relations(session, ({ one }) => ({
  user: one(user, { fields: [session.userId], references: [user.id] }),
}))

export const accountRelations = relations(account, ({ one }) => ({
  user: one(user, { fields: [account.userId], references: [user.id] }),
}))

export const twoFactorRelations = relations(twoFactor, ({ one }) => ({
  user: one(user, { fields: [twoFactor.userId], references: [user.id] }),
}))

export const auditLogRelations = relations(auditLog, ({ one }) => ({
  user: one(user, { fields: [auditLog.userId], references: [user.id] }),
}))

export const userSettingsRelations = relations(userSettings, ({ one }) => ({
  user: one(user, { fields: [userSettings.userId], references: [user.id] }),
}))

export const toleratedVolumeRelations = relations(
  toleratedVolume,
  ({ one }) => ({
    user: one(user, {
      fields: [toleratedVolume.userId],
      references: [user.id],
    }),
  })
)

export const cycleRelations = relations(cycle, ({ one, many }) => ({
  user: one(user, { fields: [cycle.userId], references: [user.id] }),
  previousCycle: one(cycle, {
    fields: [cycle.previousCycleId],
    references: [cycle.id],
    relationName: "cycle_previous",
  }),
  nextCycles: many(cycle, { relationName: "cycle_previous" }),
  testResults: many(testResult),
  planVersions: many(planVersion),
  planDays: many(planDay),
  painLogs: many(painLog),
  phaseDecisions: many(phaseDecision),
}))

export const testResultRelations = relations(testResult, ({ one }) => ({
  cycle: one(cycle, { fields: [testResult.cycleId], references: [cycle.id] }),
  planDay: one(planDay, {
    fields: [testResult.planDayId],
    references: [planDay.id],
  }),
}))

export const planVersionRelations = relations(planVersion, ({ one, many }) => ({
  cycle: one(cycle, { fields: [planVersion.cycleId], references: [cycle.id] }),
  phaseDecision: one(phaseDecision, {
    fields: [planVersion.phaseDecisionId],
    references: [phaseDecision.id],
  }),
  days: many(planDay),
}))

export const planDayRelations = relations(planDay, ({ one, many }) => ({
  cycle: one(cycle, { fields: [planDay.cycleId], references: [cycle.id] }),
  planVersion: one(planVersion, {
    fields: [planDay.planVersionId],
    references: [planVersion.id],
  }),
  blocks: many(planBlock),
  painLogs: many(painLog),
  testResults: many(testResult),
}))

export const planBlockRelations = relations(planBlock, ({ one, many }) => ({
  day: one(planDay, {
    fields: [planBlock.planDayId],
    references: [planDay.id],
  }),
  items: many(planItem),
}))

export const planItemRelations = relations(planItem, ({ one, many }) => ({
  block: one(planBlock, {
    fields: [planItem.planBlockId],
    references: [planBlock.id],
  }),
  setLogs: many(setLog),
}))

export const setLogRelations = relations(setLog, ({ one }) => ({
  item: one(planItem, {
    fields: [setLog.planItemId],
    references: [planItem.id],
  }),
}))

export const painLogRelations = relations(painLog, ({ one }) => ({
  user: one(user, { fields: [painLog.userId], references: [user.id] }),
  cycle: one(cycle, { fields: [painLog.cycleId], references: [cycle.id] }),
  planDay: one(planDay, {
    fields: [painLog.planDayId],
    references: [planDay.id],
  }),
}))

export const phaseDecisionRelations = relations(
  phaseDecision,
  ({ one, many }) => ({
    cycle: one(cycle, {
      fields: [phaseDecision.cycleId],
      references: [cycle.id],
    }),
    planVersions: many(planVersion),
  })
)

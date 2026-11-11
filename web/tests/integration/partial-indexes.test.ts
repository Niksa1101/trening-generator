import { eq } from "drizzle-orm"
import { afterAll, beforeAll, beforeEach, describe, expect, it } from "vitest"

import {
  cycle,
  DEFAULT_SCHEDULE,
  planDay,
  planVersion,
  user,
} from "@/lib/db/schema"

import {
  connectTestDb,
  expectConstraintViolation,
  migrateTestDb,
  testDatabaseUrl,
  truncateAll,
  type TestDbHandle,
} from "../helpers/db"

const UNIQUE_VIOLATION = "23505"
const CHECK_VIOLATION = "23514"

describe.skipIf(!testDatabaseUrl)(
  "parcijalni unique indeksi (DB.md §3.4–3.5)",
  () => {
    let handle: TestDbHandle

    beforeAll(async () => {
      handle = connectTestDb()
      await migrateTestDb(handle.db)
    })

    afterAll(async () => {
      await truncateAll(handle.db)
      await handle.close()
    })

    beforeEach(async () => {
      await truncateAll(handle.db)
      await handle.db.insert(user).values({
        id: "u1",
        name: "Test",
        email: "test@local.invalid",
        username: "test",
      })
    })

    function newCycle(
      status: (typeof cycle.$inferInsert)["status"] = "testiranje"
    ) {
      return {
        userId: "u1",
        goal: "max" as const,
        template: "zimski" as const,
        elbowMode: false,
        status,
        startDate: "2026-11-16",
        trainingWeeks: 6,
        scheduleSnapshot: DEFAULT_SCHEDULE,
      }
    }

    it("cycle_one_active: najviše jedan aktivan ciklus po korisniku", async () => {
      const { db } = handle
      const [first] = await db.insert(cycle).values(newCycle()).returning()

      const code = await expectConstraintViolation(
        db.insert(cycle).values(newCycle("trening")),
        "cycle_one_active"
      )
      expect(code).toBe(UNIQUE_VIOLATION)

      // Završeni i prekinuti ne smetaju.
      await db
        .update(cycle)
        .set({ status: "zavrsen" })
        .where(eq(cycle.id, first!.id))
      await db.insert(cycle).values(newCycle("prekinut"))
      await db.insert(cycle).values(newCycle("prekinut"))
      await db.insert(cycle).values(newCycle("testiranje"))

      const rows = await db.select().from(cycle).where(eq(cycle.userId, "u1"))
      expect(rows).toHaveLength(4)
    })

    it("plan_day_current: jedan nezamenjen dan po datumu", async () => {
      const { db } = handle
      const [c] = await db.insert(cycle).values(newCycle()).returning()
      const [v1] = await db
        .insert(planVersion)
        .values({
          cycleId: c!.id,
          version: 1,
          reason: "inicijalno",
          fromDate: "2026-11-16",
          engineVersion: "test",
          inputsHash: "x",
        })
        .returning()

      const day = {
        cycleId: c!.id,
        planVersionId: v1!.id,
        date: "2026-11-16",
        weekIndex: 0,
        weekKind: "test" as const,
        dayType: "test" as const,
        title: "Test dan",
      }
      const [d1] = await db.insert(planDay).values(day).returning()

      const code = await expectConstraintViolation(
        db.insert(planDay).values(day),
        "plan_day_current"
      )
      expect(code).toBe(UNIQUE_VIOLATION)

      // Posle zamene (superseded_at) nova verzija dana sme da postoji, a stare ostaju za istoriju.
      await db
        .update(planDay)
        .set({ supersededAt: new Date() })
        .where(eq(planDay.id, d1!.id))
      const [d2] = await db.insert(planDay).values(day).returning()
      await db
        .update(planDay)
        .set({ supersededAt: new Date() })
        .where(eq(planDay.id, d2!.id))
      await db.insert(planDay).values(day)

      const rows = await db
        .select()
        .from(planDay)
        .where(eq(planDay.cycleId, c!.id))
      expect(rows).toHaveLength(3)
      expect(rows.filter((r) => r.supersededAt === null)).toHaveLength(1)
    })

    it("cycle_elbow_mode_phase: lakat režim zahteva startnu L fazu", async () => {
      const code = await expectConstraintViolation(
        handle.db.insert(cycle).values({ ...newCycle(), elbowMode: true }),
        "cycle_elbow_mode_phase"
      )
      expect(code).toBe(CHECK_VIOLATION)
    })
  }
)

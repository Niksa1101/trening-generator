// Integracija izvršenja (M4): čekiranje serija (LWW, idempotencija), status dana, napredak,
// offline sync, vlasništvo, izvoz bez tajni i retencija.
import { and, count, eq, inArray } from "drizzle-orm"
import { afterAll, beforeAll, beforeEach, describe, expect, it } from "vitest"

import {
  account,
  auditLog,
  loginLockout,
  planBlock,
  planItem,
  session,
  setLog,
  twoFactor,
} from "@/lib/db/schema"
import {
  type BlockSpec,
  expandBlock,
  getTemplate,
  maxTable,
} from "@/lib/engine"
import { EXERCISES } from "@/lib/engine/exercises"
import { isOptionalItem, itemSetCount, setTarget } from "@/lib/plan/set-count"
import {
  abandonCycle,
  buildExport,
  exportUserData,
  getDay,
  getProgress,
  type PlanDayView,
  processSync,
  runRetention,
  setDaySkipped,
  upsertSetLog,
} from "@/server/services"

import {
  at,
  clientId,
  dayCtx,
  FIRST_TRAINING,
  lockedLetnji,
  OTHER,
  seedUsers,
  USER,
} from "../helpers/cycles"
import {
  connectTestDb,
  migrateTestDb,
  testDatabaseUrl,
  truncateAll,
  type TestDbHandle,
} from "../helpers/db"

/** Sve serije dana: (stavka, indeks serije, cilj). */
function daySets(day: PlanDayView) {
  return day.blocks.flatMap((b) =>
    b.items.flatMap((it) =>
      Array.from({ length: itemSetCount(b, it, b.items.length) }, (_, i) => ({
        item: it,
        setIndex: i,
        target: setTarget(it, i),
      }))
    )
  )
}

describe.skipIf(!testDatabaseUrl)(
  "izvršenje, sync, izvoz (integracija)",
  () => {
    let handle: TestDbHandle
    const ctx = (today: string) => dayCtx(handle.db, today)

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
      await seedUsers(handle.db)
    })

    async function firstDay(): Promise<PlanDayView> {
      const day = await getDay(USER, FIRST_TRAINING, {}, ctx(FIRST_TRAINING))
      if (!day) throw new Error("nema prvog trening dana")
      return day
    }

    it("upsertSetLog: cilj iz plana, last-write-wins i idempotencija po client_id", async () => {
      await lockedLetnji(handle.db)
      const day = await firstDay()
      const [first, second] = daySets(day).filter((s) => s.target.reps !== null)
      const a = clientId()
      const input = {
        clientId: a,
        planItemId: first.item.id,
        setIndex: first.setIndex,
        actualReps: 5,
        done: true,
        clientUpdatedAt: at(1),
      }
      const r1 = await upsertSetLog(USER, input, ctx(FIRST_TRAINING))
      expect(r1.status).toBe("prihvaceno")
      expect(r1.log).toMatchObject({
        targetReps: first.target.reps,
        actualReps: 5,
        clientId: a,
      })

      // Isti client_id ponovo: idempotentno, bez novog reda.
      const r2 = await upsertSetLog(USER, input, ctx(FIRST_TRAINING))
      expect(r2.status).toBe("prihvaceno")
      expect(r2.log).toEqual(r1.log)

      // Stariji unos sa drugog uređaja ne pregazi noviji.
      const stale = await upsertSetLog(
        USER,
        {
          ...input,
          clientId: clientId(),
          actualReps: 9,
          clientUpdatedAt: at(0),
        },
        ctx(FIRST_TRAINING)
      )
      expect(stale.status).toBe("zastarelo")
      expect(stale.log.actualReps).toBe(5)

      // Noviji pobeđuje i preuzima client_id.
      const c = clientId()
      const newer = await upsertSetLog(
        USER,
        { ...input, clientId: c, actualReps: 7, clientUpdatedAt: at(2) },
        ctx(FIRST_TRAINING)
      )
      expect(newer.status).toBe("prihvaceno")
      expect(newer.log).toMatchObject({ actualReps: 7, clientId: c })

      // Stari client_id ponovo poslat posle novijeg: zastarelo, vrednost ostaje.
      const replay = await upsertSetLog(USER, input, ctx(FIRST_TRAINING))
      expect(replay.status).toBe("zastarelo")
      expect(replay.log.actualReps).toBe(7)

      // client_id upotrebljen za drugu seriju se odbija.
      await expect(
        upsertSetLog(
          USER,
          {
            ...input,
            clientId: c,
            planItemId: second.item.id,
            setIndex: second.setIndex,
            clientUpdatedAt: at(3),
          },
          ctx(FIRST_TRAINING)
        )
      ).rejects.toMatchObject({ code: "conflict" })

      // Serija van plana.
      await expect(
        upsertSetLog(
          USER,
          { ...input, clientId: clientId(), setIndex: 500 },
          ctx(FIRST_TRAINING)
        )
      ).rejects.toMatchObject({ code: "not_found" })

      // Vreme iz budućnosti se svodi na `now`.
      const future = await upsertSetLog(
        USER,
        {
          ...input,
          clientId: clientId(),
          actualReps: 8,
          clientUpdatedAt: new Date("2030-01-01T00:00:00Z"),
        },
        ctx(FIRST_TRAINING)
      )
      expect(future.status).toBe("prihvaceno")
      expect(future.log.clientUpdatedAt).toBe(
        ctx(FIRST_TRAINING).now!.toISOString()
      )

      const [{ n }] = await handle.db
        .select({ n: count() })
        .from(setLog)
        .where(eq(setLog.planItemId, first.item.id))
      expect(n).toBe(1)
    })

    it("status dana: delimicno → zavrsen po čekiranim serijama, ručno preskocen", async () => {
      await lockedLetnji(handle.db)
      const day = await firstDay()
      const sets = daySets(day)
      expect(sets.length).toBeGreaterThan(5)
      let last = null
      for (const [i, s] of sets.entries()) {
        last = await upsertSetLog(
          USER,
          {
            clientId: clientId(),
            planItemId: s.item.id,
            setIndex: s.setIndex,
            actualDurationSec: s.target.durationSec,
            done: true,
            clientUpdatedAt: at(1),
          },
          ctx(FIRST_TRAINING)
        )
        expect(last.day.status).toBe(
          i === sets.length - 1 ? "zavrsen" : "delimicno"
        )
      }
      expect(last!.day).toMatchObject({
        doneSets: sets.length,
        totalSets: sets.length,
      })
      expect(last!.day.completedAt).not.toBeNull()

      // Odčekiranje (noviji unos, done = false) vraća u delimicno.
      const off = await upsertSetLog(
        USER,
        {
          clientId: clientId(),
          planItemId: sets[0].item.id,
          setIndex: sets[0].setIndex,
          done: false,
          clientUpdatedAt: at(2),
        },
        ctx(FIRST_TRAINING)
      )
      expect(off.day).toMatchObject({ status: "delimicno", completedAt: null })

      const skipped = await setDaySkipped(
        USER,
        day.id,
        true,
        ctx(FIRST_TRAINING)
      )
      expect(skipped.status).toBe("preskocen")
      const back = await setDaySkipped(USER, day.id, false, ctx(FIRST_TRAINING))
      expect(back.status).toBe("delimicno")

      // Dan odmora se ne preskače; tuđi dan ne postoji.
      const rest = (await getDay(USER, "2026-11-25", {}, ctx(FIRST_TRAINING)))!
      expect(rest.dayType).toBe("odmor")
      await expect(
        setDaySkipped(USER, rest.id, true, ctx(FIRST_TRAINING))
      ).rejects.toMatchObject({ code: "invalid" })
      await expect(
        setDaySkipped(OTHER, day.id, true, ctx(FIRST_TRAINING))
      ).rejects.toMatchObject({ code: "not_found" })
    })

    /** Dodaje penalty blok (engine izlaz Zimski ned. 6, dan 4, slot 1) na kraj dana. */
    async function addPenaltyBlock(day: PlanDayView): Promise<void> {
      const spec = getTemplate("zimski")
        .find((w) => w.index === 6)!
        .days.find((d) => d.day === 4)!
        .blocks.find((b): b is BlockSpec => b.kind === "penalty")!
      const b = expandBlock(
        spec,
        maxTable({ Z: 16, Zs: 21, N: 15, A: 38, P: 40, S: 58, B: 30 }),
        { template: "zimski", position: day.blocks.length }
      )
      const [row] = await handle.db
        .insert(planBlock)
        .values({
          planDayId: day.id,
          position: b.position,
          kind: b.kind,
          label: b.label,
          sets: b.sets,
          restKind: b.restKind,
          restSec: b.restSec,
          restPerRepSec: b.restPerRepSec,
          emomIntervalSec: b.emomIntervalSec,
          text: b.text,
          meta: { ...b.meta },
        })
        .returning({ id: planBlock.id })
      await handle.db.insert(planItem).values(
        b.items.map((it) => ({
          planBlockId: row.id,
          position: it.position,
          exerciseCode: it.exerciseCode,
          baseCode: it.baseCode,
          baseValue: it.baseValue,
          pct: it.pct,
          plannedPct: it.plannedPct,
          reps: it.reps,
          repsScheme: it.repsScheme,
          durationSec: it.durationSec,
          perLeg: it.perLeg,
          band: it.band,
          substitutedFrom: it.substitutedFrom,
          note: it.note,
        }))
      )
    }

    it("penalty serija: opciona (ne ulazi u status dana), brojač po seriji glavne vežbe", async () => {
      const cycleId = await lockedLetnji(handle.db)
      await addPenaltyBlock(await firstDay())
      const day = await firstDay()
      const pen = day.blocks.find((b) => b.kind === "penalty")!
      const extra = pen.items.find((it) => isOptionalItem(pen, it))!
      expect(itemSetCount(pen, extra, pen.items.length)).toBe(4)
      const required = daySets(day).filter(
        (s) =>
          !day.blocks.some(
            (b) => b.items.includes(s.item) && isOptionalItem(b, s.item)
          )
      )

      // Kaznene serije posle 1. i 4. serije glavne vežbe: upis prolazi, status se ne menja.
      const first = await upsertSetLog(
        USER,
        {
          clientId: clientId(),
          planItemId: extra.id,
          setIndex: 0,
          actualReps: 2,
          done: true,
          clientUpdatedAt: at(1),
        },
        ctx(FIRST_TRAINING)
      )
      expect(first.log).toMatchObject({
        setIndex: 0,
        actualReps: 2,
        targetReps: extra.reps,
      })
      expect(first.day).toMatchObject({
        status: "planiran",
        doneSets: 0,
        totalSets: required.length,
      })
      await upsertSetLog(
        USER,
        {
          clientId: clientId(),
          planItemId: extra.id,
          setIndex: 3,
          actualReps: 1,
          done: true,
          clientUpdatedAt: at(1),
        },
        ctx(FIRST_TRAINING)
      )
      // Van broja serija glavne vežbe: ne postoji.
      await expect(
        upsertSetLog(
          USER,
          {
            clientId: clientId(),
            planItemId: extra.id,
            setIndex: 4,
            actualReps: 1,
            done: true,
            clientUpdatedAt: at(1),
          },
          ctx(FIRST_TRAINING)
        )
      ).rejects.toMatchObject({ code: "not_found" })

      // Sve obavezne serije → završen dan, iako penalty stavka nema sva mesta popunjena.
      let last = null
      for (const s of required) {
        last = await upsertSetLog(
          USER,
          {
            clientId: clientId(),
            planItemId: s.item.id,
            setIndex: s.setIndex,
            actualDurationSec: s.target.durationSec,
            done: true,
            clientUpdatedAt: at(2),
          },
          ctx(FIRST_TRAINING)
        )
      }
      expect(last!.day).toMatchObject({
        status: "zavrsen",
        doneSets: required.length,
        totalSets: required.length,
      })

      // Napredak: kaznene serije ulaze u urađen volumen (broj × ponavljanja), ne u broj serija.
      const progress = (await getProgress(USER, cycleId, ctx(FIRST_TRAINING)))!
      const week1 = progress.weeks.find((w) => w.weekIndex === 1)!
      const pushPlanned = required
        .filter((s) => EXERCISES[s.item.exerciseCode].pattern === "potisak")
        .reduce((sum, s) => sum + (s.target.reps ?? 0), 0)
      expect(EXERCISES[extra.exerciseCode].pattern).toBe("potisak")
      expect(week1.actual.potisak).toBe(pushPlanned + 3 * extra.reps!)
      expect(week1.sets.done).toBe(required.length)
    })

    it("napredak: plan naspram stvarnog po obrascu i nedelji", async () => {
      const cycleId = await lockedLetnji(handle.db)
      const day = await firstDay()
      const sets = daySets(day)
      // Planirano po obrascu za prvi dan (deo nedelje 1).
      const pulls = sets.filter(
        (s) =>
          s.target.reps !== null &&
          EXERCISES[s.item.exerciseCode].pattern === "vuca"
      )
      expect(pulls.length).toBeGreaterThan(0)
      let actual = 0
      for (const [i, s] of pulls.slice(0, 3).entries()) {
        const reps = i === 0 ? 3 : null // prva serija sa izmenjenim brojem, ostale = cilj
        actual += reps ?? s.target.reps!
        await upsertSetLog(
          USER,
          {
            clientId: clientId(),
            planItemId: s.item.id,
            setIndex: s.setIndex,
            actualReps: reps,
            done: true,
            clientUpdatedAt: at(1),
          },
          ctx(FIRST_TRAINING)
        )
      }
      const progress = (await getProgress(USER, cycleId, ctx(FIRST_TRAINING)))!
      const week1 = progress.weeks.find((w) => w.weekIndex === 1)!
      expect(week1.weekKind).toBe("trening")
      expect(week1.actual.vuca).toBe(actual)
      expect(week1.actual.potisak).toBe(0)
      expect(week1.sets.done).toBe(3)
      expect(week1.planned.vuca).toBeGreaterThan(week1.actual.vuca)
      expect(week1.planned.noge).toBeGreaterThan(0)
      expect(progress.totals.actual.vuca).toBe(actual)
      // Test nedelja nema serija.
      expect(progress.weeks.find((w) => w.weekIndex === 0)?.sets.total).toBe(0)
      // Tuđi ciklus ne postoji.
      await expect(getProgress(OTHER, cycleId)).rejects.toMatchObject({
        code: "not_found",
      })
    })

    it("sync: status po stavci, loša stavka ne obara ostale, vlasništvo", async () => {
      await lockedLetnji(handle.db)
      const day = await firstDay()
      const [s0, s1] = daySets(day).filter((s) => s.target.reps !== null)
      const id0 = clientId()
      const item = (
        id: string,
        s: typeof s0,
        minute: number,
        reps: number
      ) => ({
        type: "set_log",
        clientId: id,
        clientUpdatedAt: at(minute).toISOString(),
        payload: {
          planItemId: s.item.id,
          setIndex: s.setIndex,
          actualReps: reps,
          done: true,
        },
      })
      const { results } = await processSync(
        USER,
        [
          item(id0, s0, 5, 4),
          item(id0, s0, 5, 4), // duplikat u istoj seriji
          item(clientId(), s0, 1, 9), // stariji
          { type: "set_log", clientId: "nije-uuid", payload: {} },
          "smeće",
          item(clientId(), s1, 5, 1000), // stvarni broj van opsega
          {
            type: "pain_log",
            clientId: clientId(),
            clientUpdatedAt: at(5).toISOString(),
            payload: {
              planDayId: day.id,
              moment: "tokom",
              arm: "levi",
              side: "spolja",
              score: 3,
            },
          }, // Letnji bez lakta: bol log ne postoji
          item(clientId(), s1, 5, 6),
        ],
        ctx(FIRST_TRAINING)
      )
      expect(results.map((r) => r.status)).toEqual([
        "prihvaceno",
        "prihvaceno",
        "zastarelo",
        "odbijeno",
        "odbijeno",
        "odbijeno",
        "odbijeno",
        "prihvaceno",
      ])
      expect(results[0]).toMatchObject({ clientId: id0, type: "set_log" })
      expect(results[0].setLog).toMatchObject({ actualReps: 4 })
      expect(results[2].setLog).toMatchObject({ actualReps: 4 })
      expect(results[3]).toMatchObject({
        type: "set_log",
        clientId: "nije-uuid",
      })
      expect(results[6].error).toMatch(/lakat/)
      expect(results[7].day?.status).toBe("delimicno")

      // Drugi korisnik ne može da upiše tuđi plan_item_id.
      const other = await processSync(
        OTHER,
        [item(clientId(), s0, 9, 1)],
        ctx(FIRST_TRAINING)
      )
      expect(other.results[0]).toMatchObject({ status: "odbijeno" })
      await expect(
        upsertSetLog(
          OTHER,
          {
            clientId: clientId(),
            planItemId: s0.item.id,
            setIndex: s0.setIndex,
            done: true,
            clientUpdatedAt: at(9),
          },
          ctx(FIRST_TRAINING)
        )
      ).rejects.toMatchObject({ code: "not_found" })

      const rows = await handle.db
        .select()
        .from(setLog)
        .where(inArray(setLog.planItemId, [s0.item.id, s1.item.id]))
      expect(rows).toHaveLength(2)
      expect(rows.find((r) => r.planItemId === s0.item.id)?.actualReps).toBe(4)
    })

    it("zatvoren ciklus je samo za čitanje", async () => {
      const cycleId = await lockedLetnji(handle.db)
      const day = await firstDay()
      const [s] = daySets(day)
      await abandonCycle(USER, cycleId, ctx(FIRST_TRAINING))
      await expect(
        upsertSetLog(
          USER,
          {
            clientId: clientId(),
            planItemId: s.item.id,
            setIndex: s.setIndex,
            done: true,
            clientUpdatedAt: at(1),
          },
          ctx(FIRST_TRAINING)
        )
      ).rejects.toMatchObject({ code: "locked" })
    })

    it("izvoz: svi podaci korisnika bez lozinke, 2FA tajne i sesija; audit izvoz", async () => {
      await lockedLetnji(handle.db)
      const day = await firstDay()
      const [s] = daySets(day)
      const logId = clientId()
      await upsertSetLog(
        USER,
        {
          clientId: logId,
          planItemId: s.item.id,
          setIndex: s.setIndex,
          done: true,
          clientUpdatedAt: at(1),
        },
        ctx(FIRST_TRAINING)
      )
      const secrets = {
        password: "$argon2id$v=19$m=19456,t=2,p=1$TAJNA-LOZINKA-HES",
        totp: "TOTPTAJNAJBSWY3DPEHPK3PXP",
        backup: "BACKUP-KODOVI-TAJNA",
        token: "SESIJA-TOKEN-TAJNA-123",
        access: "ACCESS-TOKEN-TAJNA",
      }
      await handle.db.insert(account).values({
        id: "acc-1",
        accountId: USER,
        providerId: "credential",
        userId: USER,
        password: secrets.password,
        accessToken: secrets.access,
        updatedAt: new Date(),
      })
      await handle.db.insert(twoFactor).values({
        id: "tf-1",
        userId: USER,
        secret: secrets.totp,
        backupCodes: secrets.backup,
      })
      await handle.db.insert(session).values({
        id: "ses-1",
        userId: USER,
        token: secrets.token,
        expiresAt: new Date("2027-01-01T00:00:00Z"),
        updatedAt: new Date(),
      })

      const data = await exportUserData(USER, ctx(FIRST_TRAINING))
      const json = JSON.stringify(data)
      for (const value of Object.values(secrets))
        expect(json).not.toContain(value)
      expect(json).not.toContain("local.invalid")
      expect(data.user).toMatchObject({ id: USER, username: "exec" })
      expect(data.cycles).toHaveLength(1)
      expect(json).toContain(logId)
      expect(data.cycles[0].days.length).toBeGreaterThan(40)
      expect(data.settings?.schedule).toBeDefined()

      const [{ n }] = await handle.db
        .select({ n: count() })
        .from(auditLog)
        .where(and(eq(auditLog.event, "izvoz"), eq(auditLog.userId, USER)))
      expect(n).toBe(1)

      // Drugi korisnik dobija samo svoje (prazno).
      const other = await buildExport(OTHER, ctx(FIRST_TRAINING))
      expect(other.cycles).toHaveLength(0)
      expect(JSON.stringify(other)).not.toContain(logId)
    })

    it("retencija: audit_log > 12 meseci i login_lockout bez neuspeha 30 dana", async () => {
      const now = new Date("2027-06-15T12:00:00Z")
      await handle.db.insert(auditLog).values([
        {
          event: "login_uspeh",
          userId: USER,
          createdAt: new Date("2026-06-14T00:00:00Z"),
        },
        {
          event: "login_uspeh",
          userId: USER,
          createdAt: new Date("2026-06-16T00:00:00Z"),
        },
        {
          event: "izvoz",
          userId: USER,
          createdAt: new Date("2027-06-01T00:00:00Z"),
        },
      ])
      await handle.db.insert(loginLockout).values([
        // Star neuspeh: briše se.
        {
          usernameKey: "stari",
          failedCount: 2,
          lastFailedAt: new Date("2027-05-01T00:00:00Z"),
        },
        // Skoro: ostaje.
        {
          usernameKey: "skorasnji",
          failedCount: 1,
          lastFailedAt: new Date("2027-06-10T00:00:00Z"),
        },
        // Star, ali još zaključan: ostaje.
        {
          usernameKey: "zakljucan",
          failedCount: 0,
          lockouts: 6,
          lastFailedAt: new Date("2027-05-01T00:00:00Z"),
          lockedUntil: new Date("2027-06-16T00:00:00Z"),
        },
      ])
      const result = await runRetention({ db: handle.db, now })
      expect(result).toMatchObject({ auditDeleted: 1, lockoutDeleted: 1 })
      const audits = await handle.db.select().from(auditLog)
      expect(audits).toHaveLength(2)
      const keys = (await handle.db.select().from(loginLockout)).map(
        (r) => r.usernameKey
      )
      expect(keys.sort()).toEqual(["skorasnji", "zakljucan"])
    })
  }
)

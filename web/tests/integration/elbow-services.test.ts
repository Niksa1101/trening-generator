// Integracija lakat režima (M5): bol log (LWW, pravila unosa, podsetnik), predlozi faza iz bola
// (napred / ponovi / nazad, jedan otvoren po vrsti, odbačen se ne ponavlja), potvrda faze sa
// preračunom u jednoj transakciji (prošlost netaknuta), podešavanja i istorija verzija.
import { and, asc, count, eq, isNotNull, isNull, lt, sql } from "drizzle-orm"
import { afterAll, beforeAll, beforeEach, describe, expect, it } from "vitest"

import {
  auditLog,
  cycle,
  painLog,
  phaseDecision,
  planDay,
  planVersion,
  setLog,
} from "@/lib/db/schema"
import { addDaysIso } from "@/lib/format/date"
import { itemSetCount, setTarget } from "@/lib/plan/set-count"
import {
  confirmPhase,
  dismissPhase,
  getDay,
  getElbowState,
  getPainReminders,
  getPlanVersionDays,
  getSettings,
  getToday,
  listPainLogs,
  listPlanVersions,
  listTolerated,
  type PlanDayView,
  refreshPhaseProposals,
  updateSettings,
  upsertPainLog,
  upsertSetLog,
  upsertTolerated,
  deleteTolerated,
} from "@/server/services"

import {
  at,
  clientId,
  dayCtx,
  FIRST_TRAINING,
  lockedElbow,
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

// Lakat raspored: pon/sre/pet upper, uto/sub noge. Nedelje: 1 = 23. 11, 2 = 30. 11, 3 = 7. 12.
const MON_W1 = FIRST_TRAINING
const WED_W1 = "2026-11-25"
const FRI_W1 = "2026-11-27"
const MON_W2 = "2026-11-30"
const WED_W2 = "2026-12-02"
const MON_W3 = "2026-12-07"
const TUE_W3 = "2026-12-08"
const WED_W3 = "2026-12-09"

describe.skipIf(!testDatabaseUrl)(
  "lakat režim: bol, faze, preračun (integracija)",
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

    async function day(date: string): Promise<PlanDayView> {
      const d = await getDay(USER, date, {}, ctx(date))
      if (!d) throw new Error(`nema dana ${date}`)
      return d
    }

    async function pain(
      date: string,
      moment: "tokom" | "sutradan",
      score: number,
      extra: { arm?: "levi" | "desni"; side?: "spolja" | "unutra" } = {}
    ) {
      const d = await day(date)
      const t = moment === "sutradan" ? addDaysIso(date, 1) : date
      return upsertPainLog(
        USER,
        {
          clientId: clientId(),
          planDayId: d.id,
          moment,
          arm: extra.arm ?? "desni",
          side: extra.side ?? "spolja",
          score,
          clientUpdatedAt: at(1),
        },
        ctx(t)
      )
    }

    async function checkFirstSet(date: string, today = date): Promise<void> {
      const d = await day(date)
      const b = d.blocks.find((x) => x.items.length > 0)!
      const it = b.items[0]
      expect(itemSetCount(b, it, b.items.length)).toBeGreaterThan(0)
      await upsertSetLog(
        USER,
        {
          clientId: clientId(),
          planItemId: it.id,
          setIndex: 0,
          actualDurationSec: setTarget(it, 0).durationSec,
          done: true,
          clientUpdatedAt: at(1),
        },
        ctx(today)
      )
    }

    it("bol log: LWW po prirodnom ključu, pravila unosa, lista i podsetnik", async () => {
      const cycleId = await lockedElbow(handle.db)
      const mon = await day(MON_W1)
      const base = {
        planDayId: mon.id,
        moment: "tokom" as const,
        arm: "levi" as const,
        side: "unutra" as const,
        score: 2,
        note: "zgib malo",
      }
      const a = clientId()
      const r1 = await upsertPainLog(
        USER,
        { ...base, clientId: a, clientUpdatedAt: at(1) },
        ctx(MON_W1)
      )
      expect(r1).toMatchObject({
        status: "prihvaceno",
        log: { score: 2, date: MON_W1 },
      })
      const again = await upsertPainLog(
        USER,
        { ...base, clientId: a, clientUpdatedAt: at(1) },
        ctx(MON_W1)
      )
      expect(again.status).toBe("prihvaceno")
      const stale = await upsertPainLog(
        USER,
        { ...base, clientId: clientId(), score: 9, clientUpdatedAt: at(0) },
        ctx(MON_W1)
      )
      expect(stale).toMatchObject({ status: "zastarelo", log: { score: 2 } })
      const newer = await upsertPainLog(
        USER,
        { ...base, clientId: clientId(), score: 4, clientUpdatedAt: at(3) },
        ctx(MON_W1)
      )
      expect(newer).toMatchObject({ status: "prihvaceno", log: { score: 4 } })
      expect(newer.log.loggedAt).toBe(r1.log.loggedAt)

      // Sutradan tek od narednog dana; dan odmora i budući trening se odbijaju.
      await expect(
        upsertPainLog(
          USER,
          {
            ...base,
            moment: "sutradan",
            clientId: clientId(),
            clientUpdatedAt: at(1),
          },
          ctx(MON_W1)
        )
      ).rejects.toMatchObject({ code: "invalid" })
      const rest = await day("2026-11-26")
      expect(rest.dayType).toBe("odmor")
      await expect(
        upsertPainLog(
          USER,
          {
            ...base,
            planDayId: rest.id,
            clientId: clientId(),
            clientUpdatedAt: at(1),
          },
          ctx("2026-11-26")
        )
      ).rejects.toMatchObject({ code: "invalid" })
      const wed = await day(WED_W1)
      await expect(
        upsertPainLog(
          USER,
          {
            ...base,
            planDayId: wed.id,
            clientId: clientId(),
            clientUpdatedAt: at(1),
          },
          ctx(MON_W1)
        )
      ).rejects.toMatchObject({ code: "invalid" })
      // Tuđi dan ne postoji.
      await expect(
        upsertPainLog(
          OTHER,
          { ...base, clientId: clientId(), clientUpdatedAt: at(1) },
          ctx(MON_W1)
        )
      ).rejects.toMatchObject({ code: "not_found" })

      const list = await listPainLogs(USER, cycleId, ctx(MON_W1))
      expect(list).toHaveLength(1)
      expect(list[0]).toMatchObject({ date: MON_W1, moment: "tokom", score: 4 })

      // Podsetnik: odrađen trening bez unosa "sutradan" (i bez "tokom" za sredu).
      expect(await getPainReminders(USER, ctx(MON_W1))).toEqual([])
      await checkFirstSet(MON_W1)
      await checkFirstSet(WED_W1)
      const reminders = await getPainReminders(USER, ctx(WED_W1))
      expect(reminders.map((r) => [r.date, r.missing])).toEqual([
        [MON_W1, ["sutradan"]],
        [WED_W1, ["tokom"]],
      ])
      // Prozor je danas + 2 dana unazad: ponedeljak ispada u petak.
      expect(
        (await getPainReminders(USER, ctx(FRI_W1))).map((r) => [
          r.date,
          r.missing,
        ])
      ).toEqual([[WED_W1, ["tokom", "sutradan"]]])
      expect(
        (await getPainReminders(USER, ctx("2026-11-30"))).map((r) => r.date)
      ).toEqual([])
    })

    it("predlozi: napred posle 14 dana, ponovi, nazad odmah; jedan otvoren po vrsti; odbačen se ne ponavlja", async () => {
      const cycleId = await lockedElbow(handle.db)
      // Rano (manje od 14 dana): bez predloga.
      await pain(MON_W1, "tokom", 2)
      await pain(MON_W1, "sutradan", 1)
      expect(
        await refreshPhaseProposals(USER, cycleId, WED_W1, ctx(WED_W1))
      ).toEqual([])

      for (const d of [WED_W1, FRI_W1]) {
        await pain(d, "tokom", 2)
        await pain(d, "sutradan", 2)
      }
      const napred = await refreshPhaseProposals(
        USER,
        cycleId,
        MON_W2,
        ctx(MON_W2)
      )
      expect(napred.map((p) => [p.kind, p.decision, p.from, p.to])).toEqual([
        ["L", "napred", "L0", "L1"],
        ["P", "napred", "P0", "P1"],
      ])
      expect(napred[0].reason).toMatch(/L faza, napred: L0 → L1/)
      expect(napred[0].evidence.painLogIds).toHaveLength(6)

      // Odbačen L se ne pravi ponovo sa istim dokazom; P ostaje isti red.
      await dismissPhase(USER, napred[0].id, ctx(MON_W2))
      const again = await refreshPhaseProposals(
        USER,
        cycleId,
        MON_W2,
        ctx(MON_W2)
      )
      expect(again.map((p) => p.id)).toEqual([napred[1].id])

      // 4/10 tokom → ponovi (oba, P ažuriran u istom redu).
      await pain(MON_W2, "tokom", 4)
      const ponovi = await refreshPhaseProposals(
        USER,
        cycleId,
        "2026-12-01",
        ctx("2026-12-01")
      )
      expect(ponovi.map((p) => [p.kind, p.decision, p.from, p.to])).toEqual([
        ["L", "ponovi", "L0", "L0"],
        ["P", "ponovi", "P0", "P0"],
      ])
      expect(ponovi[1].id).toBe(napred[1].id)

      // 7/10 → nazad (iz L0 ostaje L0), odmah.
      await pain(WED_W2, "tokom", 7)
      const nazad = await refreshPhaseProposals(
        USER,
        cycleId,
        WED_W2,
        ctx(WED_W2)
      )
      expect(nazad.map((p) => [p.kind, p.decision, p.to])).toEqual([
        ["L", "nazad", "L0"],
        ["P", "nazad", "P0"],
      ])
      expect(nazad[0].reason).toMatch(/ostaje L0/)
      const [{ open }] = await handle.db
        .select({ open: count() })
        .from(phaseDecision)
        .where(
          and(
            eq(phaseDecision.cycleId, cycleId),
            isNull(phaseDecision.confirmedAt),
            isNull(phaseDecision.dismissedAt)
          )
        )
      expect(open).toBe(2)

      // Stanje za /lakat: trenutne faze, predlozi, projekcija, istorija.
      const state = (await getElbowState(USER, undefined, ctx(WED_W2)))!
      expect(state.current).toEqual({ elbow: "L0", dips: "P0" })
      expect(state.proposals.map((p) => p.decision)).toEqual(["nazad", "nazad"])
      expect(state.history.map((h) => h.dismissedAt !== null)).toEqual([true])
      expect(state.projection.length).toBeGreaterThan(8)
      expect(state.projection.find((w) => w.weekStart === MON_W3)?.elbow).toBe(
        "L1"
      )
      expect(await getElbowState(OTHER, undefined, ctx(WED_W2))).toBeNull()
    })

    it("confirmPhase: nova verzija od prvog nezapočetog dana, prošlost netaknuta", async () => {
      const cycleId = await lockedElbow(handle.db)
      await upsertTolerated(
        USER,
        { exercise: "zgib", repsPerSet: 5 },
        ctx(MON_W1)
      )
      // Odrađeno: pon i sre 1. nedelje, bol u sredu 2. nedelje, i serija danas (pon 3. nedelje).
      await checkFirstSet(MON_W1)
      await checkFirstSet(WED_W1)
      await pain(WED_W2, "tokom", 7)
      await pain(WED_W2, "sutradan", 6)
      await checkFirstSet(MON_W3)

      const before = await handle.db
        .select()
        .from(planDay)
        .where(and(eq(planDay.cycleId, cycleId), lt(planDay.date, TUE_W3)))
        .orderBy(asc(planDay.date))
      const logsBefore = await handle.db
        .select()
        .from(setLog)
        .orderBy(asc(setLog.id))
      const painBefore = await handle.db
        .select()
        .from(painLog)
        .orderBy(asc(painLog.id))
      const oldWed = await day(WED_W3)
      expect(oldWed.elbowPhase).toBe("L1") // projekcija: posle 2 trening nedelje L1
      const [{ currentBefore }] = await handle.db
        .select({ currentBefore: count() })
        .from(planDay)
        .where(and(eq(planDay.cycleId, cycleId), isNull(planDay.supersededAt)))

      const proposals = await refreshPhaseProposals(
        USER,
        cycleId,
        MON_W3,
        ctx(MON_W3)
      )
      const l = proposals.find((p) => p.kind === "L")!
      expect(l).toMatchObject({ decision: "nazad", from: "L0", to: "L0" })

      // Tuđi korisnik ne može da potvrdi.
      await expect(
        confirmPhase(OTHER, l.id, MON_W3, ctx(MON_W3))
      ).rejects.toMatchObject({
        code: "not_found",
      })

      const result = await confirmPhase(USER, l.id, MON_W3, ctx(MON_W3))
      expect(result).toMatchObject({
        kind: "L",
        effectiveFrom: TUE_W3, // ponedeljak ima čekiranu seriju
        version: 2,
      })

      // Prošlost (i današnji započeti dan) nepromenjena.
      const after = await handle.db
        .select()
        .from(planDay)
        .where(and(eq(planDay.cycleId, cycleId), lt(planDay.date, TUE_W3)))
        .orderBy(asc(planDay.date))
      expect(after).toEqual(before)
      expect(
        await handle.db.select().from(setLog).orderBy(asc(setLog.id))
      ).toEqual(logsBefore)
      expect(
        await handle.db.select().from(painLog).orderBy(asc(painLog.id))
      ).toEqual(painBefore)

      // Nova verzija, zamenjeni dani i novi dani sa novom fazom.
      const versions = await handle.db
        .select()
        .from(planVersion)
        .where(eq(planVersion.cycleId, cycleId))
        .orderBy(asc(planVersion.version))
      expect(versions.map((v) => [v.version, v.reason, v.fromDate])).toEqual([
        [1, "inicijalno", "2026-11-16"],
        [2, "promena_faze", TUE_W3],
      ])
      expect(versions[1].phaseDecisionId).toBe(l.id)
      const superseded = await handle.db
        .select()
        .from(planDay)
        .where(
          and(eq(planDay.cycleId, cycleId), isNotNull(planDay.supersededAt))
        )
      expect(superseded.length).toBeGreaterThan(30)
      expect(
        superseded.every(
          (d) => d.date >= TUE_W3 && d.planVersionId === versions[0].id
        )
      ).toBe(true)
      const newWed = await day(WED_W3)
      expect(newWed.planVersionId).toBe(versions[1].id)
      expect(newWed.elbowPhase).toBe("L0")
      expect(newWed.dipsPhase).toBe(oldWed.dipsPhase)
      expect(newWed.id).not.toBe(oldWed.id)

      // plan_day_current: jedan važeći dan po datumu, isti broj važećih dana.
      const dup = await handle.db.execute(
        sql`SELECT date FROM plan_day WHERE cycle_id = ${cycleId} AND superseded_at IS NULL GROUP BY date HAVING count(*) > 1`
      )
      expect(dup.rows).toHaveLength(0)
      const [{ currentAfter }] = await handle.db
        .select({ currentAfter: count() })
        .from(planDay)
        .where(and(eq(planDay.cycleId, cycleId), isNull(planDay.supersededAt)))
      expect(currentAfter).toBe(currentBefore)

      // Odluka potvrđena, tolerisano upisano u cycle.inputs, audit, cycle.end_date.
      const [d] = await handle.db
        .select()
        .from(phaseDecision)
        .where(eq(phaseDecision.id, l.id))
      expect(d.confirmedAt).not.toBeNull()
      expect(d.effectiveFrom).toBe(TUE_W3)
      const [c] = await handle.db
        .select()
        .from(cycle)
        .where(eq(cycle.id, cycleId))
      expect(c.inputs.tolerated).toEqual([
        { exercise: "zgib", repsPerSet: 5, totalPerSession: null },
      ])
      expect(c.endDate).toBe(result.endDate)
      const [{ n }] = await handle.db
        .select({ n: count() })
        .from(auditLog)
        .where(eq(auditLog.event, "faza_potvrdjena"))
      expect(n).toBe(1)

      // Ponovna potvrda nije moguća; "Danas" čita novu verziju.
      await expect(
        confirmPhase(USER, l.id, MON_W3, ctx(MON_W3))
      ).rejects.toMatchObject({
        code: "conflict",
      })
      const today = await getToday(USER, WED_W3, { db: handle.db })
      expect(today.days.today?.elbowPhase).toBe("L0")

      // Istorija verzija: zamenjeni dani v1 i svi dani v2.
      const list = await listPlanVersions(USER, cycleId, ctx(MON_W3))
      expect(list.map((v) => v.version)).toEqual([2, 1])
      expect(list[0].decision).toMatchObject({ kind: "L", decision: "nazad" })
      expect(list[1].supersededDays.length).toBe(superseded.length)
      const v1Days = await getPlanVersionDays(
        USER,
        cycleId,
        versions[0].id,
        ctx(MON_W3)
      )
      const oldWedView = v1Days.find((x) => x.id === oldWed.id)!
      expect(oldWedView.supersededAt).not.toBeNull()
      expect(oldWedView.blocks.length).toBe(oldWed.blocks.length)
      await expect(
        getPlanVersionDays(OTHER, cycleId, versions[0].id, ctx(MON_W3))
      ).rejects.toMatchObject({ code: "not_found" })

      // Stanje: trenutna L faza iz potvrđene odluke, istorija sadrži potvrdu.
      const state = (await getElbowState(USER, cycleId, ctx(WED_W3)))!
      expect(state.current.elbow).toBe("L0")
      expect(state.history.some((h) => h.id === l.id && h.confirmedAt)).toBe(
        true
      )
    })

    it("podešavanja: raspored, rehab tekst, tolerisani volumen (katalog, bar jedno polje)", async () => {
      const s = await getSettings(USER, ctx(MON_W1))
      expect(s.rehabText).toBe("Rehab podlaktice")
      const updated = await updateSettings(
        USER,
        { rehabText: "Rehab podlaktice i šake", soundEnabled: false },
        ctx(MON_W1)
      )
      expect(updated).toMatchObject({
        rehabText: "Rehab podlaktice i šake",
        soundEnabled: false,
        vibrationEnabled: true,
      })
      await expect(
        updateSettings(
          USER,
          {
            schedule: {
              pon: "upper",
              uto: "upper",
              sre: "upper",
              cet: "upper",
              pet: "upper",
              sub: "noge",
              ned: "odmor",
            },
          },
          ctx(MON_W1)
        )
      ).rejects.toMatchObject({ code: "invalid" })

      await upsertTolerated(
        USER,
        { exercise: "zgib", repsPerSet: 5 },
        ctx(MON_W1)
      )
      await upsertTolerated(
        USER,
        {
          exercise: "zgib",
          repsPerSet: 6,
          totalPerSession: 40,
          note: "bez bola",
        },
        ctx(MON_W1)
      )
      await expect(
        upsertTolerated(
          USER,
          { exercise: "nepostojeca", repsPerSet: 5 },
          ctx(MON_W1)
        )
      ).rejects.toMatchObject({ code: "invalid" })
      await expect(
        upsertTolerated(USER, { exercise: "sklek" }, ctx(MON_W1))
      ).rejects.toMatchObject({ code: "invalid" })
      expect(await listTolerated(USER, ctx(MON_W1))).toMatchObject([
        {
          exercise: "zgib",
          repsPerSet: 6,
          totalPerSession: 40,
          note: "bez bola",
        },
      ])
      expect(await listTolerated(OTHER, ctx(MON_W1))).toEqual([])
      await deleteTolerated(USER, "zgib", ctx(MON_W1))
      await expect(
        deleteTolerated(USER, "zgib", ctx(MON_W1))
      ).rejects.toMatchObject({
        code: "not_found",
      })
    })

    it("van lakat režima nema stanja ni predloga", async () => {
      const cycleId = await lockedLetnji(handle.db)
      expect(await getElbowState(USER, undefined, ctx(MON_W2))).toBeNull()
      expect(
        await refreshPhaseProposals(USER, cycleId, MON_W2, ctx(MON_W2))
      ).toEqual([])
      expect(await getPainReminders(USER, ctx(MON_W2))).toEqual([])
    })
  }
)

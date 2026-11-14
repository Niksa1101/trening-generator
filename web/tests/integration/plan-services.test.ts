// Integracija servisa ciklusa (M3): createCycle → testovi → lockMaxes → čitanje plana → retest.
// Engine funkcije su obmotane `vi.fn` (prava implementacija), da bi se proverilo da "Danas" ne računa.
import { and, count, eq, isNotNull, isNull } from "drizzle-orm"
import {
  afterAll,
  beforeAll,
  beforeEach,
  describe,
  expect,
  it,
  type Mock,
  vi,
} from "vitest"

import {
  auditLog,
  cycle,
  DEFAULT_SCHEDULE,
  planBlock,
  planDay,
  planItem,
  planVersion,
  testResult,
  user,
  userSettings,
} from "@/lib/db/schema"
import * as engine from "@/lib/engine"
import type { Schedule, SetFormula, TestCode } from "@/lib/engine"
import {
  abandonCycle,
  completeRetest,
  createCycle,
  deleteTestResult,
  getCycleOverview,
  getDay,
  getTestOverview,
  getToday,
  getWeek,
  lockMaxes,
  saveTestResult,
  ServiceError,
  setNextGoal,
  toGeneratedDay,
} from "@/server/services"
import { buildCycleInput } from "@/server/services/cycle-inputs"

import {
  LETNJI_EXCEPTIONS,
  LETNJI_GOLDEN,
  LETNJI_MAXES,
} from "../engine/fixtures/letnji"
import {
  connectTestDb,
  migrateTestDb,
  testDatabaseUrl,
  truncateAll,
  type TestDbHandle,
} from "../helpers/db"

vi.mock("@/lib/engine", async (importOriginal) => {
  const mod = await importOriginal<Record<string, unknown>>()
  const out: Record<string, unknown> = {}
  for (const [key, value] of Object.entries(mod)) {
    // Funkcije (ne klase) dobijaju spy omotač sa pravom implementacijom.
    out[key] =
      typeof value === "function" && /^[a-z]/.test(key)
        ? vi.fn(value as (...args: unknown[]) => unknown)
        : value
  }
  return out
})

const USER = "u-plan"
const OTHER = "u-other"
const START = "2026-11-16" // ponedeljak, test nedelja
const BEFORE = "2026-11-11"
const FIRST_TRAINING = "2026-11-23"
const DELOAD_START = "2027-01-04"
const RETEST_START = "2027-01-18"
const END = "2027-01-24"

/** Lakat raspored: bez dva upper dana zaredom. */
const ELBOW_SCHEDULE: Schedule = {
  pon: "upper",
  uto: "noge",
  sre: "upper",
  cet: "odmor",
  pet: "upper",
  sub: "noge",
  ned: "odmor",
}

const ceil9 = (x: number) => Math.ceil(Math.round(x * 1e9) / 1e9)

function engineMocks(): Mock[] {
  return Object.values(engine).filter(
    (v): v is Mock => typeof v === "function" && vi.isMockFunction(v)
  )
}

describe.skipIf(!testDatabaseUrl)(
  "servisi ciklusa i plana (integracija)",
  () => {
    let handle: TestDbHandle
    const ctx = (today: string) => ({ db: handle.db, today })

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
      await handle.db.insert(user).values([
        {
          id: USER,
          name: "Plan",
          email: "plan@local.invalid",
          username: "plan",
        },
        {
          id: OTHER,
          name: "Drugi",
          email: "drugi@local.invalid",
          username: "drugi",
        },
      ])
      await handle.db
        .insert(userSettings)
        .values([{ userId: USER }, { userId: OTHER }])
    })

    async function newLetnji(): Promise<string> {
      const { cycleId } = await createCycle(
        USER,
        {
          goal: "izgled",
          elbowMode: false,
          schedule: DEFAULT_SCHEDULE,
          startDate: START,
        },
        ctx(BEFORE)
      )
      return cycleId
    }

    async function enterMaxes(cycleId: string, today = START): Promise<void> {
      for (const [code, value] of Object.entries(LETNJI_MAXES) as [
        TestCode,
        number,
      ][]) {
        await saveTestResult(
          USER,
          cycleId,
          { code, rawValue: value },
          ctx(today)
        )
      }
    }

    async function lockedLetnji(): Promise<{ cycleId: string; ms: number }> {
      const cycleId = await newLetnji()
      await enterMaxes(cycleId)
      const t0 = performance.now()
      await lockMaxes(USER, cycleId, ctx("2026-11-22"))
      return { cycleId, ms: performance.now() - t0 }
    }

    it("createCycle: status testiranje, v1 i 7 dana test nedelje, jedan aktivan ciklus", async () => {
      const cycleId = await newLetnji()
      const [c] = await handle.db
        .select()
        .from(cycle)
        .where(eq(cycle.id, cycleId))
      expect(c).toMatchObject({
        status: "testiranje",
        template: "letnji",
        trainingWeeks: 6,
        startDate: START,
        endDate: null,
        startElbowPhase: null,
      })
      expect(c.inputs).toMatchObject({ cycleOrdinal: 1 })
      const versions = await handle.db
        .select()
        .from(planVersion)
        .where(eq(planVersion.cycleId, cycleId))
      expect(versions).toHaveLength(1)
      expect(versions[0]).toMatchObject({
        version: 1,
        reason: "inicijalno",
        fromDate: START,
      })
      const days = await handle.db
        .select()
        .from(planDay)
        .where(eq(planDay.cycleId, cycleId))
      expect(days).toHaveLength(7)
      expect(new Set(days.map((d) => d.weekKind))).toEqual(new Set(["test"]))

      await expect(newLetnji()).rejects.toMatchObject({ code: "conflict" })
      const [{ n }] = await handle.db
        .select({ n: count() })
        .from(auditLog)
        .where(eq(auditLog.event, "ciklus_kreiran"))
      expect(n).toBe(1)
    })

    it("saveTestResult: efektivna vrednost iz engine-a, guma, izmena i brisanje pre zaključavanja", async () => {
      const cycleId = await newLetnji()
      const low = await saveTestResult(
        USER,
        cycleId,
        { code: "Z", rawValue: 3 },
        ctx(START)
      )
      expect(low.result).toMatchObject({
        code: "Z",
        effectiveValue: 3,
        source: "testirano",
      })
      expect(low.result.planDayId).not.toBeNull()
      expect(low.bandRetest).toEqual([{ code: "Z", value: 3, min: 5 }])
      const banded = await saveTestResult(
        USER,
        cycleId,
        { code: "Z", rawValue: 3, band: "crvena" },
        ctx(START)
      )
      expect(banded.bandRetest).toEqual([])
      expect(banded.result.band).toBe("crvena")
      await deleteTestResult(USER, cycleId, "Z", ctx(START))
      const rows = await handle.db
        .select()
        .from(testResult)
        .where(eq(testResult.cycleId, cycleId))
      expect(rows).toHaveLength(0)

      // Tuđi ciklus ne postoji.
      await expect(
        saveTestResult(OTHER, cycleId, { code: "Z", rawValue: 10 }, ctx(START))
      ).rejects.toMatchObject({ code: "not_found" })

      // Nedostajući maxevi → razumljiva poruka, ništa se ne upisuje.
      await saveTestResult(
        USER,
        cycleId,
        { code: "Z", rawValue: 45 },
        ctx(START)
      )
      const err = await lockMaxes(USER, cycleId, ctx(START)).catch(
        (e: unknown) => e
      )
      expect(err).toBeInstanceOf(ServiceError)
      expect((err as ServiceError).message).toMatch(
        /Nedostaju rezultati: .*australijski zgib \(A\)/
      )
      const [c] = await handle.db
        .select()
        .from(cycle)
        .where(eq(cycle.id, cycleId))
      expect(c.status).toBe("testiranje")
    })

    it("lockMaxes: plan Letnjeg (Sistem 7.1) u bazi = engine, ⌈p × MAX⌉ za svaku stavku, golden dani", async () => {
      const { cycleId, ms } = await lockedLetnji()
      console.info(`lockMaxes (generisanje + upis): ${ms.toFixed(0)} ms`)
      expect(ms).toBeLessThan(2000)

      const [c] = await handle.db
        .select()
        .from(cycle)
        .where(eq(cycle.id, cycleId))
      expect(c.status).toBe("trening")
      expect(c.maxesLockedAt).not.toBeNull()
      expect(c.endDate).toBe(END)
      expect(c.engineVersion).toBe(engine.ENGINE_VERSION)

      // Izvedeni maxevi nisu potrebni (Letnji ima Zs, N, Ps), sve je testirano.
      const results = await handle.db
        .select()
        .from(testResult)
        .where(eq(testResult.cycleId, cycleId))
      expect(results.map((r) => [r.testCode, r.effectiveValue]).sort()).toEqual(
        Object.entries(LETNJI_MAXES).sort()
      )

      // Isti ulaz → isti plan (F3.8): poređenje celog upisanog plana sa engine-om.
      const input = buildCycleInput(c, results)
      const plan = (
        engine.generateCycle as unknown as typeof engine.generateCycle
      )(input)
      const [version] = await handle.db
        .select()
        .from(planVersion)
        .where(eq(planVersion.cycleId, cycleId))
      expect(version.inputsHash).toBe(plan.inputsHash)

      const days = await handle.db
        .select({ n: count() })
        .from(planDay)
        .where(and(eq(planDay.cycleId, cycleId), isNull(planDay.supersededAt)))
      expect(days[0].n).toBe(7 + plan.days.length)
      expect(plan.days).toHaveLength(63) // 6 trening + 2 deload + retest

      const overview = await getCycleOverview(
        USER,
        { cycleId },
        ctx(FIRST_TRAINING)
      )
      expect(overview?.weeks.map((w) => w.weekKind)).toEqual([
        "test",
        ...Array<string>(6).fill("trening"),
        "deload",
        "deload",
        "retest",
      ])
      const stored = []
      for (const w of overview!.weeks.slice(1)) {
        const week = await getWeek(
          USER,
          w.weekIndex,
          { cycleId },
          ctx(FIRST_TRAINING)
        )
        expect(week?.days).toHaveLength(7)
        stored.push(...week!.days.map(toGeneratedDay))
      }
      expect(stored).toEqual(plan.days)

      // F3 PK: za svaku stavku u bazi ⌈p × MAX⌉ = reps (i po seriji kroz setFormulas).
      const items = await handle.db
        .select({ item: planItem, meta: planBlock.meta })
        .from(planItem)
        .innerJoin(planBlock, eq(planBlock.id, planItem.planBlockId))
        .innerJoin(planDay, eq(planDay.id, planBlock.planDayId))
        .where(eq(planDay.cycleId, cycleId))
      let checked = 0
      for (const { item, meta } of items) {
        if (
          item.reps !== null &&
          item.pct !== null &&
          item.baseValue !== null
        ) {
          expect(
            item.reps,
            `${item.exerciseCode} ${item.pct} × ${item.baseValue}`
          ).toBe(ceil9(item.pct * item.baseValue))
          checked++
        }
        const formulas = (
          meta.setFormulas as Record<string, SetFormula[]> | undefined
        )?.[String(item.position)]
        if (formulas && item.repsScheme) {
          formulas.forEach((f, s) =>
            expect(item.repsScheme?.[s]).toBe(ceil9(f.pct * f.baseValue))
          )
          checked += formulas.length
        }
        if (item.pct !== null) expect(item.baseValue).not.toBeNull()
      }
      expect(checked).toBeGreaterThan(150)

      // Golden (Sistem 7.1): dani 1, 2, 3, 5 (slotovi bez plafona) iz baze = originalni plan,
      // osim poznatih izuzetaka klasičnog zaokruživanja (D19-engine).
      const exceptions = new Map(
        LETNJI_EXCEPTIONS.map((e) => [
          `${e.week}/${e.day}/${e.block}/${e.item}/${e.set ?? "-"}`,
          e,
        ])
      )
      let compared = 0
      for (const day of stored) {
        if (
          day.weekKind !== "trening" ||
          ![1, 2, 3, 5].includes(day.templateDay ?? 0)
        )
          continue
        const golden = LETNJI_GOLDEN[day.templateWeek!][day.templateDay! - 1]
        const real = day.blocks.filter(
          (b) => !["abs", "hiit", "tekst"].includes(b.kind)
        )
        expect(real).toHaveLength(golden.blocks.length)
        real.forEach((b, bi) => {
          b.items.forEach((it, ii) => {
            const want = golden.blocks[bi].items[ii]
            const at = `${day.templateWeek}/${day.templateDay}/${bi}/${ii}`
            const got =
              it.note === "MAX"
                ? "MAX"
                : it.durationSec !== null
                  ? { sec: it.durationSec }
                  : (it.repsScheme ?? it.reps)
            if (Array.isArray(want)) {
              want.forEach((v, s) => {
                const e = exceptions.get(`${at}/${s}`)
                expect((got as number[])[s], at).toBe(
                  e ? (got as number[])[s] : v
                )
                if (e) expect(Math.abs((got as number[])[s] - e.data)).toBe(1)
                compared++
              })
            } else {
              const e = exceptions.get(`${at}/-`)
              if (e) expect(Math.abs((got as number) - e.data)).toBe(1)
              else expect(got, at).toEqual(want)
              compared++
            }
          })
        })
      }
      expect(compared).toBeGreaterThan(200)
      // Primer iz Sistema 1.1: Z 45 → 5 × 60% = 27 (D8, prvi trening dan).
      const d8 = stored.find((d) => d.date === FIRST_TRAINING)!
      expect(d8.templateDay).toBe(1)
      expect(
        d8.blocks
          .flatMap((b) => b.items)
          .some((i) => i.baseCode === "Z" && i.reps === 27)
      ).toBe(true)
    })

    it("getToday čita sačuvan plan bez engine-a; lenji prelazi trening → deload → retest", async () => {
      const { cycleId } = await lockedLetnji()
      for (const m of engineMocks()) m.mockClear()

      const today = await getToday(USER, FIRST_TRAINING, { db: handle.db })
      expect(engineMocks().filter((m) => m.mock.calls.length > 0)).toEqual([])
      expect(today.cycle).toMatchObject({ id: cycleId, status: "trening" })
      expect(today.days.today).toMatchObject({
        date: FIRST_TRAINING,
        dayType: "upper",
        status: "planiran",
      })
      expect(today.days.today?.blocks.length).toBeGreaterThan(0)
      expect(today.days.today?.blocks[0].id).toEqual(expect.any(String))
      expect(today.days.tomorrow).toMatchObject({
        date: "2026-11-24",
        dayType: "noge",
      })
      expect(today.nextTraining?.date).toBe("2026-11-24")
      expect(JSON.parse(JSON.stringify(today))).toEqual(today) // JSON za offline keš

      const restDay = await getToday(USER, "2026-11-25", { db: handle.db })
      expect(restDay.days.today?.dayType).toBe("odmor")
      expect(restDay.nextTraining?.date).toBe("2026-11-26")

      expect(
        (await getToday(USER, DELOAD_START, { db: handle.db })).cycle?.status
      ).toBe("deload")
      expect(
        (await getToday(USER, RETEST_START, { db: handle.db })).cycle?.status
      ).toBe("retest")
      // Nazad se ne vraća.
      expect(
        (await getToday(USER, FIRST_TRAINING, { db: handle.db })).cycle?.status
      ).toBe("retest")
      expect(engineMocks().filter((m) => m.mock.calls.length > 0)).toEqual([])

      const other = await getToday(OTHER, FIRST_TRAINING, { db: handle.db })
      expect(other.cycle).toBeNull()
      expect(
        await getDay(
          OTHER,
          FIRST_TRAINING,
          { cycleId: undefined },
          ctx(FIRST_TRAINING)
        )
      ).toBeNull()
    })

    it("zaključani maxevi se ne menjaju", async () => {
      const { cycleId } = await lockedLetnji()
      await expect(
        saveTestResult(
          USER,
          cycleId,
          { code: "Z", rawValue: 50 },
          ctx(FIRST_TRAINING)
        )
      ).rejects.toMatchObject({ code: "locked" })
      await expect(
        deleteTestResult(USER, cycleId, "Z", ctx(FIRST_TRAINING))
      ).rejects.toMatchObject({
        code: "locked",
      })
      await expect(
        lockMaxes(USER, cycleId, ctx(FIRST_TRAINING))
      ).rejects.toMatchObject({
        code: "locked",
      })
      const [z] = await handle.db
        .select()
        .from(testResult)
        .where(
          and(eq(testResult.cycleId, cycleId), eq(testResult.testCode, "Z"))
        )
      expect(z.effectiveValue).toBe(45)
      const overview = await getTestOverview(USER, cycleId, ctx(FIRST_TRAINING))
      expect(overview).toMatchObject({ kind: "retest", editable: false })
    })

    it("setNextGoal: izdržljivost dodaje burpi u retest (samo retest dani se zamenjuju)", async () => {
      const { cycleId } = await lockedLetnji()
      const burpiDays = async () =>
        (await getWeek(USER, 9, { cycleId }, ctx(DELOAD_START)))!.days.filter(
          (d) => d.blocks.some((b) => b.meta.testCode === "BUR")
        )
      expect(await burpiDays()).toHaveLength(0)
      const r = await setNextGoal(
        USER,
        cycleId,
        "izdrzljivost",
        ctx(DELOAD_START)
      )
      expect(r.retestRegenerated).toBe(true)
      expect(await burpiDays()).toHaveLength(1)
      const superseded = await handle.db
        .select({ weekKind: planDay.weekKind })
        .from(planDay)
        .where(
          and(eq(planDay.cycleId, cycleId), isNotNull(planDay.supersededAt))
        )
      expect(superseded).toHaveLength(7)
      expect(new Set(superseded.map((d) => d.weekKind))).toEqual(
        new Set(["retest"])
      )
      await expect(
        setNextGoal(USER, cycleId, "izgled", ctx(RETEST_START))
      ).rejects.toMatchObject({ code: "locked" })
    })

    it("completeRetest: stari ciklus završen, novi sa prenetim maxevima, bez test nedelje", async () => {
      const { cycleId } = await lockedLetnji()
      await expect(
        completeRetest(
          USER,
          cycleId,
          { nextGoal: "izgled", elbowMode: false },
          ctx(DELOAD_START)
        )
      ).rejects.toMatchObject({ code: "invalid" })
      const retest: Partial<Record<TestCode, number>> = {
        ...LETNJI_MAXES,
        Z: 48,
        S: 90,
      }
      for (const [code, value] of Object.entries(retest) as [
        TestCode,
        number,
      ][]) {
        await saveTestResult(
          USER,
          cycleId,
          { code, rawValue: value },
          ctx(RETEST_START)
        )
      }
      const res = await completeRetest(
        USER,
        cycleId,
        { nextGoal: "max", elbowMode: false },
        ctx("2027-01-23")
      )
      expect(res.firstTrainingDate).toBe("2027-01-25")
      expect(res.startDate).toBe(RETEST_START)

      const [old] = await handle.db
        .select()
        .from(cycle)
        .where(eq(cycle.id, cycleId))
      expect(old.status).toBe("zavrsen")
      const [next] = await handle.db
        .select()
        .from(cycle)
        .where(eq(cycle.id, res.cycleId))
      expect(next).toMatchObject({
        status: "trening",
        goal: "max",
        template: "zimski",
        previousCycleId: cycleId,
        endDate: res.endDate,
      })
      expect(next.maxesLockedAt).not.toBeNull()
      expect(next.inputs).toMatchObject({ cycleOrdinal: 2 })

      const carried = await handle.db
        .select()
        .from(testResult)
        .where(
          and(
            eq(testResult.cycleId, res.cycleId),
            eq(testResult.kind, "pocetni")
          )
        )
      expect(new Set(carried.map((r) => r.source))).toEqual(new Set(["prenet"]))
      expect(
        Object.fromEntries(carried.map((r) => [r.testCode, r.effectiveValue]))
      ).toEqual(retest)

      const days = await handle.db
        .select()
        .from(planDay)
        .where(eq(planDay.cycleId, res.cycleId))
      expect(days.some((d) => d.weekKind === "test")).toBe(false)
      expect(days.map((d) => d.date).sort()[0]).toBe("2027-01-25")
      expect(days).toHaveLength(res.days)

      // Zimski MAXXING (D69-engine): nove vrste blokova se upisuju (DB enum block_kind).
      const maxxing = await handle.db
        .select({ kind: planBlock.kind, meta: planBlock.meta })
        .from(planBlock)
        .innerJoin(planDay, eq(planDay.id, planBlock.planDayId))
        .where(eq(planDay.cycleId, res.cycleId))
      const kinds = new Set(maxxing.map((b) => b.kind))
      expect(kinds.has("th_bh")).toBe(true)
      expect(
        kinds.has("penalty") ||
          maxxing.some((b) => b.meta.deHeavy === "penalty")
      ).toBe(true)

      // Novi ciklus je aktivan; "Danas" ga čita.
      const today = await getToday(USER, "2027-01-25", { db: handle.db })
      expect(today.cycle?.id).toBe(res.cycleId)
      expect(today.days.today?.weekKind).toBe("trening")

      await abandonCycle(USER, res.cycleId, { db: handle.db })
      expect(
        (await getToday(USER, "2027-01-25", { db: handle.db })).cycle
      ).toBeNull()
    })

    it("lakat režim: L0/P0, vuča +2 (RIR), AZ se ne testira, izvedeni maxevi u test_result", async () => {
      const { cycleId, startPhases } = await createCycle(
        USER,
        {
          goal: "izgled",
          elbowMode: true,
          schedule: ELBOW_SCHEDULE,
          startDate: START,
        },
        ctx(BEFORE)
      )
      expect(startPhases).toEqual({ elbow: "L0", dips: "P0" })
      await expect(
        createCycle(
          OTHER,
          {
            goal: "izgled",
            elbowMode: true,
            schedule: { ...ELBOW_SCHEDULE, ned: "upper" }, // ned → pon zaredom
            startDate: START,
          },
          ctx(BEFORE)
        )
      ).rejects.toMatchObject({ code: "invalid" })

      const z = await saveTestResult(
        USER,
        cycleId,
        { code: "Z", rawValue: 20 },
        ctx(START)
      )
      expect(z.result).toMatchObject({
        effectiveValue: 22,
        source: "rir_korigovano",
      })
      await expect(
        saveTestResult(USER, cycleId, { code: "AZ", rawValue: 5 }, ctx(START))
      ).rejects.toMatchObject({ code: "invalid" })
      for (const [code, value] of [
        ["A", 30],
        // P se u lakat test nedelji ne traži, ali ako je unet (P4) i on dobija +2 (D13-engine).
        ["P", 20],
        ["S", 40],
        ["B", 15],
      ] as const) {
        await saveTestResult(
          USER,
          cycleId,
          { code, rawValue: value },
          ctx(START)
        )
      }
      await lockMaxes(USER, cycleId, ctx(START))
      const rows = await handle.db
        .select()
        .from(testResult)
        .where(eq(testResult.cycleId, cycleId))
      const by = Object.fromEntries(rows.map((r) => [r.testCode, r]))
      expect(by.A).toMatchObject({
        effectiveValue: 32,
        source: "rir_korigovano",
      })
      expect(by.N).toMatchObject({
        effectiveValue: 18,
        source: "izvedeno",
        rawValue: null,
      })
      expect(by.Zs).toMatchObject({ effectiveValue: 25, source: "izvedeno" })
      expect(by.P).toMatchObject({
        effectiveValue: 22,
        source: "rir_korigovano",
      })
      expect(by.Ps).toMatchObject({ effectiveValue: 27, source: "izvedeno" })
      const days = await handle.db
        .select()
        .from(planDay)
        .where(
          and(
            eq(planDay.cycleId, cycleId),
            eq(planDay.weekKind, "lakat_deload")
          )
        )
      expect(days.length).toBeGreaterThan(0)
      const today = await getToday(USER, FIRST_TRAINING, { db: handle.db })
      expect(today.days.today?.elbowPhase).toBe("L0")
    })
  }
)

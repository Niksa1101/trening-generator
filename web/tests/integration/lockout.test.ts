import { eq } from "drizzle-orm"
import { afterAll, beforeAll, beforeEach, describe, expect, it } from "vitest"

import { loginLockout } from "@/lib/db/schema"
import {
  getLockState,
  lockDurationMinutes,
  LOCKOUT_THRESHOLD,
  normalizeUsernameKey,
  recordLoginFailure,
  recordLoginSuccess,
} from "@/lib/security/lockout"

import {
  connectTestDb,
  migrateTestDb,
  testDatabaseUrl,
  truncateAll,
  type TestDbHandle,
} from "../helpers/db"

const MIN = 60_000
const T0 = new Date("2026-03-01T10:00:00.000Z")
const at = (ms: number) => new Date(T0.getTime() + ms)

describe("lockDurationMinutes (TECH.md §6.2)", () => {
  it("15 min × 2^lockouts, najviše 24 h", () => {
    expect([0, 1, 2, 3, 4, 5, 6, 7, 50].map(lockDurationMinutes)).toEqual([
      15, 30, 60, 120, 240, 480, 960, 1440, 1440,
    ])
  })

  it("normalizovan ključ: trim + lowercase", () => {
    expect(normalizeUsernameKey("  Marko.K ")).toBe("marko.k")
  })
})

describe.skipIf(!testDatabaseUrl)("login_lockout (integracija)", () => {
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
  })

  async function fail(key: string, now: Date, times = 1) {
    let last
    for (let i = 0; i < times; i++)
      last = await recordLoginFailure(key, now, handle.db)
    return last!
  }

  it("4 neuspeha ne zaključavaju, 5. zaključava na 15 min", async () => {
    const r4 = await fail("korisnik", T0, LOCKOUT_THRESHOLD - 1)
    expect(r4).toMatchObject({
      locked: false,
      failedCount: 4,
      lockouts: 0,
      lockedNow: false,
    })

    const r5 = await fail("korisnik", T0)
    expect(r5.locked).toBe(true)
    expect(r5.lockedNow).toBe(true)
    expect(r5.lockouts).toBe(1)
    expect(r5.failedCount).toBe(0)
    expect(r5.lockedUntil?.toISOString()).toBe(at(15 * MIN).toISOString())

    expect(
      (await getLockState("korisnik", at(14 * MIN), handle.db)).locked
    ).toBe(true)
    expect(
      (await getLockState("korisnik", at(15 * MIN + 1), handle.db)).locked
    ).toBe(false)
  })

  it("eksponencijalno vreme: 15, 30, 60 min ... do 24 h", async () => {
    let now = T0
    const durations: number[] = []
    for (let round = 0; round < 9; round++) {
      const res = await fail("napadnut", now, LOCKOUT_THRESHOLD)
      expect(res.lockedNow).toBe(true)
      durations.push((res.lockedUntil!.getTime() - now.getTime()) / MIN)
      // Sledeća runda tek posle isteka zaključavanja.
      now = new Date(res.lockedUntil!.getTime() + 1000)
    }
    expect(durations).toEqual([15, 30, 60, 120, 240, 480, 960, 1440, 1440])
  })

  it("uspeh resetuje brojač i zaključavanja", async () => {
    await fail("ana", T0, LOCKOUT_THRESHOLD) // lockouts = 1
    const later = at(16 * MIN)
    await fail("ana", later, 3)
    await recordLoginSuccess("ana", handle.db)

    const [row] = await handle.db
      .select()
      .from(loginLockout)
      .where(eq(loginLockout.usernameKey, "ana"))
    expect(row).toMatchObject({
      failedCount: 0,
      lockouts: 0,
      lockedUntil: null,
    })

    // Posle reseta opet treba punih 5 neuspeha i počinje se od 15 min.
    const r4 = await fail("ana", later, 4)
    expect(r4.locked).toBe(false)
    const r5 = await fail("ana", later)
    expect((r5.lockedUntil!.getTime() - later.getTime()) / MIN).toBe(15)
  })

  it("nepostojeći username takođe dobija red i zaključava se", async () => {
    const key = normalizeUsernameKey("Ne-Postoji-123")
    const res = await fail(key, T0, LOCKOUT_THRESHOLD)
    expect(res.locked).toBe(true)
    const [row] = await handle.db
      .select({
        key: loginLockout.usernameKey,
        lastFailedAt: loginLockout.lastFailedAt,
      })
      .from(loginLockout)
    expect(row?.key).toBe("ne-postoji-123")
    expect(row?.lastFailedAt?.toISOString()).toBe(T0.toISOString())
  })

  it("paralelni neuspesi se ne gube (atomični upsert)", async () => {
    await Promise.all(
      Array.from({ length: 4 }, () =>
        recordLoginFailure("paralelno", T0, handle.db)
      )
    )
    const state = await getLockState("paralelno", T0, handle.db)
    expect(state.failedCount).toBe(4)
  })

  it("uspeh bez reda ne pravi red", async () => {
    await recordLoginSuccess("nikad", handle.db)
    expect(await handle.db.select().from(loginLockout)).toHaveLength(0)
  })
})

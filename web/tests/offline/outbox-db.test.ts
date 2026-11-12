import "fake-indexeddb/auto"

import { afterEach, beforeEach, describe, expect, it } from "vitest"

import { clearLocalData } from "@/lib/offline/clear"
import { closeDbForTests, DB_NAME } from "@/lib/offline/db"
import {
  countOutbox,
  listOutbox,
  purgeOtherUsers,
  putOutboxItem,
  removeOutboxItems,
  subscribeOutbox,
} from "@/lib/offline/outbox"
import { newSetItem, type OutboxItem } from "@/lib/offline/outbox-core"
import {
  loadTodaySnapshot,
  patchTodaySnapshot,
  pickDays,
  saveTodaySnapshot,
  type TodayPayload,
} from "@/lib/offline/today-cache"
import type { PlanDayView } from "@/server/services/plan-mapper"

const ITEM = "11111111-1111-4111-8111-111111111111"
const T = (s: number) => new Date(Date.UTC(2026, 10, 12, 8, 0, s)).toISOString()

function item(
  clientId: string,
  at: string,
  setIndex = 0,
  userId: string | null = "u1"
): OutboxItem {
  return newSetItem(
    { clientId, clientUpdatedAt: at, userId },
    {
      planItemId: ITEM,
      setIndex,
      actualReps: null,
      actualDurationSec: null,
      done: true,
    }
  )
}

beforeEach(async () => {
  await closeDbForTests()
  await new Promise<void>((resolve, reject) => {
    const req = indexedDB.deleteDatabase(DB_NAME)
    req.onsuccess = () => resolve()
    req.onerror = () => reject(req.error)
  })
})

afterEach(async () => {
  await closeDbForTests()
})

describe("outbox (IndexedDB)", () => {
  it("upis kompaktira po prirodnom ključu i čuva redosled slanja", async () => {
    expect(await putOutboxItem(item("a", T(1), 0))).toBe(true)
    expect(await putOutboxItem(item("b", T(2), 1))).toBe(true)
    expect(await putOutboxItem(item("c", T(3), 0))).toBe(true)
    // starija izmena serije 1 ne prepisuje noviju
    expect(await putOutboxItem(item("d", T(0), 1))).toBe(false)
    const list = await listOutbox()
    expect(list.map((i) => i.clientId)).toEqual(["b", "c"])
    expect(await countOutbox()).toBe(2)
  })

  it("uklanjanje po clientId (rezultat sync-a) i obaveštenja", async () => {
    let notified = 0
    const unsub = subscribeOutbox(() => {
      notified += 1
    })
    await putOutboxItem(item("a", T(1), 0))
    await putOutboxItem(item("b", T(2), 1))
    await removeOutboxItems(["a", "nepostoji"])
    expect((await listOutbox()).map((i) => i.clientId)).toEqual(["b"])
    expect(notified).toBe(3)
    unsub()
  })

  it("tuđe stavke: filtriranje i brisanje pri prijavi drugim nalogom", async () => {
    await putOutboxItem(item("a", T(1), 0, "u1"))
    await putOutboxItem(item("b", T(2), 1, "u2"))
    await putOutboxItem(item("c", T(3), 2, null))
    expect((await listOutbox("u1")).map((i) => i.clientId)).toEqual(["a", "c"])
    expect(await purgeOtherUsers("u1")).toBe(1)
    expect((await listOutbox()).map((i) => i.clientId)).toEqual(["a", "c"])
  })

  it("odjava briše outbox i snimak", async () => {
    await putOutboxItem(item("a", T(1)))
    await saveTodaySnapshot("u1", payload("2026-11-12"))
    await clearLocalData()
    expect(await countOutbox()).toBe(0)
    expect(await loadTodaySnapshot()).toBeNull()
  })
})

function day(id: string, date: string): PlanDayView {
  return {
    id,
    date,
    status: "planiran",
    dayType: "upper",
    title: "Upper",
    blocks: [
      {
        id: "blk",
        items: [{ id: ITEM, logs: [] }],
      },
    ],
  } as unknown as PlanDayView
}

function payload(today: string): TodayPayload {
  const tomorrow = today.replace(/\d\d$/, (d) => String(Number(d) + 1))
  return {
    version: 1,
    generatedAt: T(0),
    timezone: "Europe/Belgrade",
    today,
    tomorrow,
    cycle: null,
    days: { today: day("d1", today), tomorrow: day("d2", tomorrow) },
    nextTraining: null,
  }
}

describe("snimak /api/today", () => {
  it("čuva se po korisniku; drugi korisnik ga ne vidi", async () => {
    await saveTodaySnapshot("u1", payload("2026-11-12"))
    expect((await loadTodaySnapshot("u1"))?.payload.today).toBe("2026-11-12")
    expect(await loadTodaySnapshot("u2")).toBeNull()
  })

  it("potvrđena serija i status dana se upisuju u snimak (LWW)", async () => {
    await saveTodaySnapshot("u1", payload("2026-11-12"), new Date(T(0)))
    const log = {
      planItemId: ITEM,
      setIndex: 0,
      targetReps: 10,
      actualReps: null,
      actualDurationSec: null,
      done: true,
      clientId: "x",
      clientUpdatedAt: T(5),
    }
    await patchTodaySnapshot(
      log,
      {
        id: "d1",
        status: "delimicno",
        completedAt: null,
        doneSets: 1,
        totalSets: 3,
      },
      new Date(T(6))
    )
    // starija potvrda se ne primenjuje
    await patchTodaySnapshot(
      { ...log, done: false, clientUpdatedAt: T(4) },
      null
    )
    const snap = await loadTodaySnapshot("u1")
    expect(snap?.savedAt).toBe(T(6))
    const d = snap?.payload.days.today
    expect(d?.status).toBe("delimicno")
    expect(d?.blocks[0].items[0].logs).toEqual([
      {
        setIndex: 0,
        targetReps: 10,
        actualReps: null,
        actualDurationSec: null,
        done: true,
        clientId: "x",
        clientUpdatedAt: T(5),
      },
    ])
  })

  it("pickDays: današnji, sutrašnji koji je postao današnji, ili nepoznat", () => {
    const p = payload("2026-11-12")
    expect(pickDays(p, "2026-11-12").today?.id).toBe("d1")
    const next = pickDays(p, "2026-11-13")
    expect(next.today?.id).toBe("d2")
    expect(next.tomorrow).toBeNull()
    expect(pickDays(p, "2026-11-20").known).toBe(false)
  })
})

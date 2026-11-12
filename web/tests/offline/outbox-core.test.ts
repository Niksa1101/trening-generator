import { describe, expect, it } from "vitest"

import {
  backoffDelay,
  chunk,
  compactAll,
  compactOnPut,
  newPainItem,
  newSetItem,
  type OutboxItem,
  ownedBy,
  resolveBatch,
  sortForSend,
  toWire,
} from "@/lib/offline/outbox-core"
import type { SyncItemResult } from "@/server/services/sync"

const ITEM_A = "11111111-1111-4111-8111-111111111111"
const DAY = "22222222-2222-4222-8222-222222222222"

let seq = 0
function cid(): string {
  seq += 1
  return `00000000-0000-4000-8000-${String(seq).padStart(12, "0")}`
}

function setItem(
  at: string,
  setIndex = 0,
  opts: { done?: boolean; userId?: string | null; clientId?: string } = {}
): OutboxItem {
  return newSetItem(
    {
      clientId: opts.clientId ?? cid(),
      clientUpdatedAt: at,
      userId: opts.userId ?? "u1",
    },
    {
      planItemId: ITEM_A,
      setIndex,
      actualReps: null,
      actualDurationSec: null,
      done: opts.done ?? true,
    }
  )
}

function painItem(at: string, arm: "levi" | "desni" = "levi"): OutboxItem {
  return newPainItem(
    { clientId: cid(), clientUpdatedAt: at, userId: "u1" },
    {
      planDayId: DAY,
      moment: "tokom",
      arm,
      side: "spolja",
      score: 3,
      exerciseCode: null,
      note: null,
    }
  )
}

const T = (s: number) => new Date(Date.UTC(2026, 10, 12, 8, 0, s)).toISOString()

describe("prirodni ključ", () => {
  it("serija: planItemId + setIndex; bol: dan + moment + ruka + strana", () => {
    expect(setItem(T(0), 3).naturalKey).toBe(`set:${ITEM_A}:3`)
    expect(painItem(T(0), "desni").naturalKey).toBe(
      `pain:${DAY}:tokom:desni:spolja`
    )
  })
})

describe("compactOnPut", () => {
  it("nova izmena istog ključa briše starije", () => {
    const old1 = setItem(T(1))
    const old2 = setItem(T(2))
    const other = setItem(T(1), 1)
    const incoming = setItem(T(3), 0, { done: false })
    const r = compactOnPut([old1, old2, other], incoming)
    expect(r.keep).toBe(true)
    expect(r.remove.sort()).toEqual([old1.clientId, old2.clientId].sort())
  })

  it("starija izmena se ne upisuje preko novije (LWW)", () => {
    const newer = setItem(T(5))
    const r = compactOnPut([newer], setItem(T(4)))
    expect(r).toEqual({ keep: false, remove: [] })
  })

  it("ponovni upis iste stavke (isti clientId) je idempotentan", () => {
    const a = setItem(T(1))
    expect(compactOnPut([a], a)).toEqual({ keep: true, remove: [] })
  })

  it("isto vreme: odlučuje veći clientId (determinisano)", () => {
    const a = setItem(T(1), 0, { clientId: "a" })
    const b = setItem(T(1), 0, { clientId: "b" })
    expect(compactOnPut([b], a).keep).toBe(false)
    expect(compactOnPut([a], b)).toEqual({ keep: true, remove: ["a"] })
  })

  it("bol: različite ruke su različiti ključevi", () => {
    const l = painItem(T(1), "levi")
    const d = painItem(T(2), "desni")
    expect(compactOnPut([l], d)).toEqual({ keep: true, remove: [] })
  })
})

describe("compactAll i redosled", () => {
  it("po ključu ostaje najnovija, starije izmene se šalju prve", () => {
    const s0old = setItem(T(1), 0)
    const s1 = setItem(T(2), 1)
    const s0new = setItem(T(3), 0, { done: false })
    const p = painItem(T(0))
    const out = compactAll([s0new, s1, s0old, p])
    expect(out.map((i) => i.clientId)).toEqual([
      p.clientId,
      s1.clientId,
      s0new.clientId,
    ])
  })

  it("sortForSend: isto vreme po clientId", () => {
    const b = setItem(T(1), 0, { clientId: "b" })
    const a = setItem(T(1), 1, { clientId: "a" })
    expect(sortForSend([b, a]).map((i) => i.clientId)).toEqual(["a", "b"])
  })
})

describe("ownedBy", () => {
  it("tuđe stavke se ne šalju; bez vlasnika idu sa svakim nalogom", () => {
    const mine = setItem(T(1), 0, { userId: "u1" })
    const foreign = setItem(T(1), 1, { userId: "u2" })
    const anon = setItem(T(1), 2, { userId: null })
    expect(ownedBy([mine, foreign, anon], "u1")).toEqual([mine, anon])
    expect(ownedBy([mine, foreign], null)).toHaveLength(2)
  })
})

describe("chunk", () => {
  it("serije od najviše 200", () => {
    const items = Array.from({ length: 450 }, (_, i) => i)
    expect(chunk(items).map((c) => c.length)).toEqual([200, 200, 50])
    expect(chunk([])).toEqual([])
    expect(() => chunk([1], 0)).toThrow()
  })
})

describe("toWire", () => {
  it("šalje samo polja ugovora `/api/sync`", () => {
    const it = setItem(T(1))
    expect(toWire(it)).toEqual({
      type: "set_log",
      clientId: it.clientId,
      clientUpdatedAt: it.clientUpdatedAt,
      payload: it.payload,
    })
  })
})

describe("resolveBatch", () => {
  it("sva tri statusa brišu stavku; odbijene se prijavljuju; tuđi rezultati se ignorišu", () => {
    const a = setItem(T(1), 0)
    const b = setItem(T(2), 1)
    const c = painItem(T(3))
    const results: SyncItemResult[] = [
      { clientId: a.clientId, type: "set_log", status: "prihvaceno" },
      { clientId: b.clientId, type: "set_log", status: "zastarelo" },
      {
        clientId: c.clientId,
        type: "pain_log",
        status: "odbijeno",
        error: "x",
      },
      { clientId: "nije-u-seriji", type: "set_log", status: "prihvaceno" },
      { clientId: null, type: null, status: "odbijeno" },
      { clientId: a.clientId, type: "set_log", status: "prihvaceno" },
    ]
    const r = resolveBatch([a, b, c], results)
    expect(r.remove).toEqual([a.clientId, b.clientId, c.clientId])
    expect(r.settled.map((s) => s.clientId)).toEqual([a.clientId, b.clientId])
    expect(r.rejected.map((s) => s.clientId)).toEqual([c.clientId])
  })
})

describe("backoffDelay", () => {
  it("eksponencijalno, sa gornjom granicom", () => {
    expect(backoffDelay(0)).toBe(0)
    expect(backoffDelay(1)).toBe(2000)
    expect(backoffDelay(2)).toBe(4000)
    expect(backoffDelay(5)).toBe(32000)
    expect(backoffDelay(30)).toBe(300_000)
  })
})

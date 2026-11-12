import { describe, expect, it, vi } from "vitest"

import type { OfflineEvent } from "@/lib/offline/events"
import {
  compactAll,
  newSetItem,
  type OutboxItem,
} from "@/lib/offline/outbox-core"
import { SyncClient, type SyncDeps } from "@/lib/offline/sync"
import type { SyncItemResult } from "@/server/services/sync"

const ITEM = "11111111-1111-4111-8111-111111111111"
const T = (s: number) => new Date(Date.UTC(2026, 10, 12, 8, 0, s)).toISOString()

function item(
  clientId: string,
  setIndex: number,
  at = T(setIndex)
): OutboxItem {
  return newSetItem(
    { clientId, clientUpdatedAt: at, userId: "u1" },
    {
      planItemId: ITEM,
      setIndex,
      actualReps: null,
      actualDurationSec: null,
      done: true,
    }
  )
}

/** Outbox u memoriji (isti ugovor kao IndexedDB). */
function memoryStore(initial: OutboxItem[] = []) {
  const items = new Map(initial.map((i) => [i.clientId, i]))
  return {
    items,
    list: vi.fn(async (userId: string | null) =>
      compactAll(
        [...items.values()].filter(
          (i) => userId === null || i.userId === null || i.userId === userId
        )
      )
    ),
    remove: vi.fn(async (ids: readonly string[]) => {
      for (const id of ids) items.delete(id)
    }),
    count: vi.fn(async () => items.size),
  }
}

interface Sent {
  items: { clientId: string; type: string; payload: unknown }[]
}

/** Server: `prihvaceno` za sve, osim zadatog statusa po clientId. */
function okResponse(
  body: Sent,
  status: Record<string, SyncItemResult["status"]> = {}
): Response {
  const results: SyncItemResult[] = body.items.map((i) => {
    const s = status[i.clientId] ?? "prihvaceno"
    return s === "odbijeno"
      ? {
          clientId: i.clientId,
          type: "set_log",
          status: s,
          error: "Ne postoji",
        }
      : {
          clientId: i.clientId,
          type: "set_log",
          status: s,
          setLog: {
            planItemId: ITEM,
            setIndex: (i.payload as { setIndex: number }).setIndex,
            targetReps: 10,
            actualReps: null,
            actualDurationSec: null,
            done: true,
            clientId: i.clientId,
            clientUpdatedAt: T(0),
          },
          day: {
            id: "day",
            status: "delimicno",
            completedAt: null,
            doneSets: 1,
            totalSets: 5,
          },
        }
  })
  return new Response(JSON.stringify({ version: 1, results }), {
    status: 200,
    headers: { "content-type": "application/json" },
  })
}

function setup(
  store: ReturnType<typeof memoryStore>,
  fetchImpl: (body: Sent) => Promise<Response> | Response,
  opts: { online?: boolean; batchSize?: number } = {}
) {
  const timers: { fn: () => void; ms: number }[] = []
  const events: OfflineEvent[] = []
  const bodies: Sent[] = []
  let online = opts.online ?? true
  const fetchMock = vi.fn(async (_url: unknown, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body)) as Sent
    bodies.push(body)
    return fetchImpl(body)
  })
  const deps: SyncDeps = {
    store,
    fetch: fetchMock as unknown as typeof fetch,
    isOnline: () => online,
    now: () => 1_000_000,
    setTimer: (fn, ms) => {
      timers.push({ fn, ms })
      return timers.length
    },
    clearTimer: () => undefined,
    emit: (e) => events.push(e),
    batchSize: opts.batchSize,
  }
  const client = new SyncClient(deps)
  client.setUser("u1")
  return {
    client,
    timers,
    events,
    bodies,
    fetchMock,
    setOnline: (v: boolean) => {
      online = v
    },
  }
}

describe("SyncClient", () => {
  it("šalje outbox, briše potvrđene stavke i emituje stanje servera", async () => {
    const store = memoryStore([item("a", 0), item("b", 1)])
    const { client, events, bodies } = setup(store, (b) => okResponse(b))
    const out = await client.sync()
    expect(out).toEqual({ status: "done", sent: 2 })
    expect(store.items.size).toBe(0)
    expect(bodies[0].items.map((i) => i.clientId)).toEqual(["a", "b"])
    expect(bodies[0].items[0]).toEqual({
      type: "set_log",
      clientId: "a",
      clientUpdatedAt: T(0),
      payload: {
        planItemId: ITEM,
        setIndex: 0,
        actualReps: null,
        actualDurationSec: null,
        done: true,
      },
    })
    expect(events.map((e) => e.kind)).toEqual(["set_log", "set_log"])
    expect(client.getSnapshot()).toMatchObject({
      pending: 0,
      phase: "idle",
      lastSyncAt: new Date(1_000_000).toISOString(),
    })
  })

  it("odbijena i zastarela stavka se takođe brišu; odbijena je greška za UI", async () => {
    const store = memoryStore([item("a", 0), item("b", 1)])
    const { client, events } = setup(store, (b) =>
      okResponse(b, { a: "zastarelo", b: "odbijeno" })
    )
    await client.sync()
    expect(store.items.size).toBe(0)
    expect(events).toContainEqual({
      kind: "rejected",
      clientId: "b",
      type: "set_log",
      error: "Ne postoji",
    })
    expect(events.find((e) => e.clientId === "a")).toMatchObject({
      kind: "set_log",
      status: "zastarelo",
    })
  })

  it("serije od najviše N stavki", async () => {
    const store = memoryStore(
      Array.from({ length: 5 }, (_, i) => item(`c${i}`, i))
    )
    const { client, bodies } = setup(store, (b) => okResponse(b), {
      batchSize: 2,
    })
    await client.sync()
    expect(bodies.map((b) => b.items.length)).toEqual([2, 2, 1])
    expect(store.items.size).toBe(0)
  })

  it("mrežna greška: stavke ostaju, backoff raste; ponovno slanje je idempotentno", async () => {
    const store = memoryStore([item("a", 0)])
    let fail = 2
    const { client, timers, bodies } = setup(store, (b) => {
      if (fail-- > 0) throw new TypeError("Failed to fetch")
      return okResponse(b)
    })
    expect((await client.sync()).status).toBe("offline")
    expect(store.items.size).toBe(1)
    expect(timers.at(-1)?.ms).toBe(2000)
    expect(client.getSnapshot().retryAt).toBe(1_000_000 + 2000)

    timers.at(-1)?.fn()
    await vi.waitFor(() => expect(timers).toHaveLength(2))
    expect(timers[1].ms).toBe(4000)

    timers[1].fn()
    await vi.waitFor(() => expect(store.items.size).toBe(0))
    // isti clientId u sva tri pokušaja (server ga prepoznaje, D45)
    expect(bodies.map((b) => b.items[0].clientId)).toEqual(["a", "a", "a"])
    expect(client.getSnapshot().retryAt).toBeNull()
  })

  it("500: ceo zahtev ponovo kasnije, ništa se ne briše", async () => {
    const store = memoryStore([item("a", 0)])
    const { client, timers } = setup(
      store,
      () => new Response("{}", { status: 500 })
    )
    expect((await client.sync()).status).toBe("error")
    expect(store.items.size).toBe(1)
    expect(client.getSnapshot().phase).toBe("error")
    expect(timers).toHaveLength(1)
  })

  it("401: prestaje, bez ponovnog pokušaja dok korisnik ne pokrene ručno", async () => {
    const store = memoryStore([item("a", 0)])
    let status = 401
    const { client, timers, fetchMock } = setup(store, (b) =>
      status === 401 ? new Response("{}", { status: 401 }) : okResponse(b)
    )
    expect((await client.sync()).status).toBe("auth")
    expect(client.getSnapshot().phase).toBe("auth")
    expect(timers).toHaveLength(0)
    expect(store.items.size).toBe(1)

    // automatski okidači (online, visibilitychange) se preskaču
    expect((await client.sync()).status).toBe("skipped")
    client.handleOnline()
    expect(fetchMock).toHaveBeenCalledTimes(1)

    status = 200
    expect((await client.sync({ manual: true })).status).toBe("done")
    expect(store.items.size).toBe(0)
  })

  it("bez mreže ne šalje; `online` pokreće slanje", async () => {
    const store = memoryStore([item("a", 0)])
    const { client, fetchMock, setOnline } = setup(
      store,
      (b) => okResponse(b),
      { online: false }
    )
    expect((await client.sync()).status).toBe("offline")
    expect(client.getSnapshot()).toMatchObject({ phase: "offline", pending: 1 })
    expect(fetchMock).not.toHaveBeenCalled()
    setOnline(true)
    client.handleOnline()
    await vi.waitFor(() => expect(store.items.size).toBe(0))
  })

  it("jedan sync istovremeno: drugi poziv deli isti krug i šalje nove stavke", async () => {
    const store = memoryStore([item("a", 0)])
    let release: () => void = () => undefined
    const gate = new Promise<void>((r) => {
      release = r
    })
    const { client, bodies } = setup(store, async (b) => {
      if (bodies.length === 1) await gate
      return okResponse(b)
    })
    const first = client.sync()
    const second = client.sync()
    // nova stavka stiže dok prvi zahtev čeka
    await vi.waitFor(() => expect(bodies).toHaveLength(1))
    store.items.set("b", item("b", 1))
    release()
    const [r1, r2] = await Promise.all([first, second])
    expect(r1).toBe(r2)
    expect(bodies.map((b) => b.items.map((i) => i.clientId))).toEqual([
      ["a"],
      ["b"],
    ])
    expect(store.items.size).toBe(0)
  })

  it("server ne vrati nijednu stavku: nema beskonačne petlje", async () => {
    const store = memoryStore([item("a", 0)])
    const { client, fetchMock } = setup(
      store,
      () => new Response(JSON.stringify({ results: [] }), { status: 200 })
    )
    expect((await client.sync()).status).toBe("error")
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it("nova prijava briše 401 stanje", async () => {
    const store = memoryStore([item("a", 0)])
    const { client } = setup(store, () => new Response("{}", { status: 401 }))
    await client.sync()
    client.setUser("u2")
    expect(client.getSnapshot().phase).toBe("idle")
  })
})

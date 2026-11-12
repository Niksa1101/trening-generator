import type { SyncItemResult } from "@/server/services/sync"

import { emitOfflineEvent, type OfflineEvent } from "./events"
import {
  backoffDelay,
  chunk,
  type OutboxItem,
  resolveBatch,
  SYNC_BATCH_SIZE,
  toWire,
} from "./outbox-core"

// Sync klijent (TECH §7, PRD F12): šalje outbox na `POST /api/sync` u serijama ≤ 200, jedan sync
// istovremeno, eksponencijalni backoff na mrežu/5xx/429, 401 zaustavlja slanje (prijava).
// Zavisnosti (fetch, outbox, tajmeri) se ubacuju, pa se klijent testira bez pregledača.

export type SyncPhase = "idle" | "syncing" | "offline" | "error" | "auth"

export interface SyncSnapshot {
  /** Broj nesinhronizovanih stavki korisnika. */
  pending: number
  phase: SyncPhase
  /** ISO trenutak poslednjeg uspešnog kontakta sa `/api/sync`. */
  lastSyncAt: string | null
  /** Kada je zakazan sledeći pokušaj (ms epohe) ili null. */
  retryAt: number | null
}

export interface SyncStore {
  list(userId: string | null): Promise<OutboxItem[]>
  remove(clientIds: readonly string[]): Promise<void>
  count(userId: string | null): Promise<number>
}

export interface SyncDeps {
  store: SyncStore
  fetch: typeof fetch
  isOnline: () => boolean
  now: () => number
  setTimer: (fn: () => void, ms: number) => unknown
  clearTimer: (handle: unknown) => void
  emit: (event: OfflineEvent) => void
  /** Posle uspešne serije (vreme poslednje sinhronizacije, snimak današnjeg dana). */
  onSettled?: (results: SyncItemResult[]) => Promise<void> | void
  batchSize?: number
}

export type SyncRunOutcome =
  | { status: "done"; sent: number }
  | { status: "offline" | "error" | "auth" | "skipped"; sent: number }

const SYNC_URL = "/api/sync"

function toEvent(r: SyncItemResult): OfflineEvent | null {
  if (!r.clientId) return null
  if (r.status === "odbijeno")
    return {
      kind: "rejected",
      clientId: r.clientId,
      type: r.type,
      error: r.error ?? "Unos je odbijen",
    }
  if (r.type === "set_log" && r.setLog && r.day)
    return {
      kind: "set_log",
      clientId: r.clientId,
      status: r.status,
      log: r.setLog,
      day: r.day,
    }
  if (r.type === "pain_log" && r.painLog)
    return {
      kind: "pain_log",
      clientId: r.clientId,
      status: r.status,
      log: r.painLog,
    }
  return null
}

export class SyncClient {
  private readonly deps: SyncDeps
  private userId: string | null = null
  private running: Promise<SyncRunOutcome> | null = null
  private again = false
  private attempts = 0
  private timer: unknown = null
  private snapshot: SyncSnapshot = {
    pending: 0,
    phase: "idle",
    lastSyncAt: null,
    retryAt: null,
  }
  private readonly listeners = new Set<() => void>()

  constructor(deps: SyncDeps) {
    this.deps = deps
  }

  setUser(userId: string | null): void {
    if (this.userId === userId) return
    this.userId = userId
    // Nova prijava: 401 stanje prethodne sesije više ne važi.
    if (this.snapshot.phase === "auth") this.update({ phase: "idle" })
    void this.refreshCount()
  }

  getUser(): string | null {
    return this.userId
  }

  getSnapshot = (): SyncSnapshot => this.snapshot

  subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  private update(patch: Partial<SyncSnapshot>): void {
    const next = { ...this.snapshot, ...patch }
    const same = (Object.keys(next) as (keyof SyncSnapshot)[]).every(
      (k) => next[k] === this.snapshot[k]
    )
    if (same) return
    this.snapshot = next
    for (const l of this.listeners) l()
  }

  setLastSyncAt(iso: string | null): void {
    if (iso && (!this.snapshot.lastSyncAt || iso > this.snapshot.lastSyncAt))
      this.update({ lastSyncAt: iso })
  }

  async refreshCount(): Promise<number> {
    try {
      const pending = await this.deps.store.count(this.userId)
      this.update({ pending })
      return pending
    } catch {
      return this.snapshot.pending
    }
  }

  private cancelRetry(): void {
    if (this.timer !== null) this.deps.clearTimer(this.timer)
    this.timer = null
    if (this.snapshot.retryAt !== null) this.update({ retryAt: null })
  }

  private scheduleRetry(): void {
    this.cancelRetry()
    this.attempts += 1
    const delay = backoffDelay(this.attempts)
    this.update({ retryAt: this.deps.now() + delay })
    this.timer = this.deps.setTimer(() => {
      this.timer = null
      this.update({ retryAt: null })
      void this.sync()
    }, delay)
  }

  /**
   * Pokreće slanje. Dok jedan sync radi, novi poziv vraća isti promise i traži još jedan krug
   * (stavke upisane u međuvremenu). Posle 401 automatski pozivi se preskaču do ručnog (`manual`).
   */
  sync(opts: { manual?: boolean } = {}): Promise<SyncRunOutcome> {
    if (this.running) {
      this.again = true
      return this.running
    }
    if (this.snapshot.phase === "auth" && !opts.manual)
      return Promise.resolve({ status: "skipped", sent: 0 })
    if (opts.manual) this.attempts = 0
    this.cancelRetry()
    this.running = this.loop().finally(() => {
      this.running = null
    })
    return this.running
  }

  private async loop(): Promise<SyncRunOutcome> {
    let sent = 0
    let outcome: SyncRunOutcome
    do {
      this.again = false
      outcome = await this.runOnce()
      sent += outcome.sent
    } while (outcome.status === "done" && this.again)
    await this.refreshCount()
    return { ...outcome, sent }
  }

  private async runOnce(): Promise<SyncRunOutcome> {
    const { deps } = this
    let items: OutboxItem[]
    try {
      items = await deps.store.list(this.userId)
    } catch {
      this.update({ phase: "error" })
      return { status: "error", sent: 0 }
    }
    this.update({ pending: items.length })
    if (items.length === 0) {
      this.attempts = 0
      this.update({ phase: deps.isOnline() ? "idle" : "offline" })
      return { status: "done", sent: 0 }
    }
    if (!deps.isOnline()) {
      // Bez mreže se ne pokušava; `online` događaj pokreće novi sync.
      this.update({ phase: "offline" })
      return { status: "offline", sent: 0 }
    }
    this.update({ phase: "syncing" })
    let sent = 0
    for (const batch of chunk(items, deps.batchSize ?? SYNC_BATCH_SIZE)) {
      let res: Response
      try {
        res = await deps.fetch(SYNC_URL, {
          method: "POST",
          credentials: "same-origin",
          headers: { "content-type": "application/json" },
          body: JSON.stringify({ items: batch.map(toWire) }),
        })
      } catch {
        this.update({ phase: deps.isOnline() ? "error" : "offline" })
        this.scheduleRetry()
        return { status: "offline", sent }
      }
      if (res.status === 401) {
        this.cancelRetry()
        this.update({ phase: "auth" })
        return { status: "auth", sent }
      }
      if (!res.ok) {
        // 5xx (pošalji ponovo, idempotentno), 429, 403/4xx: pokušaj kasnije.
        this.update({ phase: "error" })
        this.scheduleRetry()
        return { status: "error", sent }
      }
      let results: SyncItemResult[]
      try {
        const body = (await res.json()) as { results?: SyncItemResult[] }
        results = Array.isArray(body.results) ? body.results : []
      } catch {
        this.update({ phase: "error" })
        this.scheduleRetry()
        return { status: "error", sent }
      }
      const resolution = resolveBatch(batch, results)
      await deps.store.remove(resolution.remove)
      sent += resolution.remove.length
      this.attempts = 0
      this.setLastSyncAt(new Date(deps.now()).toISOString())
      try {
        await deps.onSettled?.([...resolution.settled, ...resolution.rejected])
      } catch {
        // pomoćno (snimak, vreme); ne obara sync
      }
      for (const r of [...resolution.settled, ...resolution.rejected]) {
        const ev = toEvent(r)
        if (ev) deps.emit(ev)
      }
      if (resolution.remove.length === 0) {
        // Server nije vratio nijednu našu stavku: ne vrti se u krug.
        this.update({ phase: "error" })
        this.scheduleRetry()
        return { status: "error", sent }
      }
    }
    this.update({ phase: "idle" })
    // Stavke upisane tokom slanja idu u sledećem krugu.
    const left = await deps.store.count(this.userId).catch(() => 0)
    if (left > 0) this.again = true
    return { status: "done", sent }
  }

  /** Mreža se vratila: odmah pokušaj (bez čekanja backoff-a). */
  handleOnline(): void {
    this.attempts = 0
    void this.sync()
  }

  handleOffline(): void {
    this.update({ phase: "offline" })
  }

  /** Samo za testove. */
  dispose(): void {
    this.cancelRetry()
    this.listeners.clear()
  }
}

/** Podrazumevani `emit` za klijent u pregledaču. */
export const defaultEmit = emitOfflineEvent

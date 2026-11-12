import type { Arm, ElbowSide, PainMoment } from "@/lib/db/schema/enums"
import type { SyncItemResult } from "@/server/services/sync"

// Čista logika outboxa (TECH §7, PRD F12), bez IndexedDB-a: prirodni ključ, kompaktiranje,
// redosled slanja, podela u serije i obrada rezultata `/api/sync`. Testira se bez pregledača.

/** Najviše stavki po zahtevu (isto kao `SYNC_MAX_ITEMS` na serveru). */
export const SYNC_BATCH_SIZE = 200

export interface SetLogPayload {
  planItemId: string
  setIndex: number
  actualReps: number | null
  actualDurationSec: number | null
  done: boolean
}

export interface PainLogPayload {
  planDayId: string
  moment: PainMoment
  arm: Arm
  side: ElbowSide
  score: number
  exerciseCode: string | null
  note: string | null
}

interface OutboxBase {
  /** UUID v4; ključ u IndexedDB-u i idempotencija na serveru. */
  clientId: string
  /** ISO trenutak (`toISOString`), LWW na serveru. */
  clientUpdatedAt: string
  /** `set:<planItemId>:<setIndex>` ili `pain:<planDayId>:<moment>:<arm>:<side>`. */
  naturalKey: string
  /** Vlasnik unosa (null kad nije poznat, npr. offline stranica bez snimka). */
  userId: string | null
}

export type OutboxItem =
  | (OutboxBase & { type: "set_log"; payload: SetLogPayload })
  | (OutboxBase & { type: "pain_log"; payload: PainLogPayload })

/** Stavka kako ide na `POST /api/sync` (bez lokalnih polja). */
export interface SyncWireItem {
  type: OutboxItem["type"]
  clientId: string
  clientUpdatedAt: string
  payload: SetLogPayload | PainLogPayload
}

export function setNaturalKey(planItemId: string, setIndex: number): string {
  return `set:${planItemId}:${setIndex}`
}

export function painNaturalKey(p: {
  planDayId: string
  moment: string
  arm: string
  side: string
}): string {
  return `pain:${p.planDayId}:${p.moment}:${p.arm}:${p.side}`
}

export function newSetItem(
  base: Omit<OutboxBase, "naturalKey">,
  payload: SetLogPayload
): OutboxItem {
  return {
    ...base,
    type: "set_log",
    naturalKey: setNaturalKey(payload.planItemId, payload.setIndex),
    payload,
  }
}

export function newPainItem(
  base: Omit<OutboxBase, "naturalKey">,
  payload: PainLogPayload
): OutboxItem {
  return {
    ...base,
    type: "pain_log",
    naturalKey: painNaturalKey(payload),
    payload,
  }
}

/** Da li je `a` novija izmena od `b` (LWW; isto vreme → veći `clientId`, determinisano). */
export function isNewer(
  a: Pick<OutboxBase, "clientUpdatedAt" | "clientId">,
  b: Pick<OutboxBase, "clientUpdatedAt" | "clientId">
): boolean {
  if (a.clientUpdatedAt !== b.clientUpdatedAt)
    return a.clientUpdatedAt > b.clientUpdatedAt
  return a.clientId > b.clientId
}

/**
 * Kompaktiranje pri upisu: od stavki sa istim prirodnim ključem ostaje samo najnovija.
 * Vraća da li se nova stavka upisuje i koje postojeće se brišu.
 */
export function compactOnPut(
  existing: readonly OutboxItem[],
  incoming: OutboxItem
): { keep: boolean; remove: string[] } {
  const same = existing.filter(
    (e) =>
      e.naturalKey === incoming.naturalKey && e.clientId !== incoming.clientId
  )
  if (same.some((e) => isNewer(e, incoming))) return { keep: false, remove: [] }
  return { keep: true, remove: same.map((e) => e.clientId) }
}

/** Ceo spisak posle kompaktiranja (po prirodnom ključu najnovija), u redosledu slanja. */
export function compactAll(items: readonly OutboxItem[]): OutboxItem[] {
  const latest = new Map<string, OutboxItem>()
  for (const it of items) {
    const cur = latest.get(it.naturalKey)
    if (!cur || isNewer(it, cur)) latest.set(it.naturalKey, it)
  }
  return sortForSend([...latest.values()])
}

/** Redosled slanja: starije izmene prve (isti redosled kao na uređaju). */
export function sortForSend(items: readonly OutboxItem[]): OutboxItem[] {
  return [...items].sort((a, b) =>
    a.clientUpdatedAt === b.clientUpdatedAt
      ? a.clientId.localeCompare(b.clientId)
      : a.clientUpdatedAt < b.clientUpdatedAt
        ? -1
        : 1
  )
}

/** Stavke korisnika: tuđe se ne šalju; stavke bez vlasnika idu sa bilo kojim nalogom. */
export function ownedBy(
  items: readonly OutboxItem[],
  userId: string | null
): OutboxItem[] {
  if (userId === null) return [...items]
  return items.filter((i) => i.userId === null || i.userId === userId)
}

export function chunk<T>(items: readonly T[], size = SYNC_BATCH_SIZE): T[][] {
  if (size < 1) throw new RangeError("Veličina serije mora biti ≥ 1")
  const out: T[][] = []
  for (let i = 0; i < items.length; i += size)
    out.push(items.slice(i, i + size))
  return out
}

export function toWire(item: OutboxItem): SyncWireItem {
  return {
    type: item.type,
    clientId: item.clientId,
    clientUpdatedAt: item.clientUpdatedAt,
    payload: item.payload,
  }
}

export interface BatchResolution {
  /** `clientId` stavki koje se brišu iz outboxa (sva tri statusa). */
  remove: string[]
  /** Prihvaćene ili zastarele stavke (stanje servera za UI). */
  settled: SyncItemResult[]
  /** Odbijene stavke (greška za UI). */
  rejected: SyncItemResult[]
}

/**
 * Rezultat `/api/sync` za poslatu seriju: `prihvaceno`, `zastarelo` i `odbijeno` brišu stavku
 * (D48); rezultat za `clientId` koji nije u seriji se ignoriše.
 */
export function resolveBatch(
  batch: readonly OutboxItem[],
  results: readonly SyncItemResult[]
): BatchResolution {
  const ids = new Set(batch.map((b) => b.clientId))
  const out: BatchResolution = { remove: [], settled: [], rejected: [] }
  const seen = new Set<string>()
  for (const r of results) {
    if (!r.clientId || !ids.has(r.clientId) || seen.has(r.clientId)) continue
    seen.add(r.clientId)
    out.remove.push(r.clientId)
    if (r.status === "odbijeno") out.rejected.push(r)
    else out.settled.push(r)
  }
  return out
}

/** Eksponencijalni backoff (ms): 2 s, 4 s, 8 s … najviše 5 min. */
export function backoffDelay(
  attempt: number,
  baseMs = 2000,
  maxMs = 300_000
): number {
  if (attempt < 1) return 0
  return Math.min(maxMs, baseMs * 2 ** (attempt - 1))
}

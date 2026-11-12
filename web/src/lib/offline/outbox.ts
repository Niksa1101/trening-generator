import { getDb } from "./db"
import {
  compactAll,
  compactOnPut,
  type OutboxItem,
  ownedBy,
} from "./outbox-core"

// Outbox u IndexedDB-u (TECH §7, PRD F12): svaka izmena serije ili bola se prvo upiše ovde, pa
// se šalje. Za isti prirodni ključ ostaje samo najnovija izmena (LWW kao server).

type Listener = () => void
const listeners = new Set<Listener>()
const CHANNEL = "trening-outbox"
let channel: BroadcastChannel | null = null

function getChannel(): BroadcastChannel | null {
  if (channel || typeof BroadcastChannel === "undefined") return channel
  channel = new BroadcastChannel(CHANNEL)
  // Node (testovi): kanal ne sme da drži proces živim.
  ;(channel as BroadcastChannel & { unref?: () => void }).unref?.()
  channel.onmessage = () => {
    for (const l of listeners) l()
  }
  return channel
}

function notify(): void {
  for (const l of listeners) l()
  getChannel()?.postMessage("changed")
}

/** Promene outboxa (i iz drugih kartica). */
export function subscribeOutbox(listener: Listener): () => void {
  getChannel()
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/**
 * Upis sa kompaktiranjem u jednoj transakciji. Vraća false ako za isti prirodni ključ već postoji
 * novija izmena (stavka se tada ne upisuje).
 */
export async function putOutboxItem(item: OutboxItem): Promise<boolean> {
  const db = await getDb()
  const tx = db.transaction("outbox", "readwrite")
  const existing = await tx.store.index("naturalKey").getAll(item.naturalKey)
  const { keep, remove } = compactOnPut(existing, item)
  if (keep) {
    for (const id of remove) await tx.store.delete(id)
    await tx.store.put(item)
  }
  await tx.done
  if (keep) notify()
  return keep
}

/** Stavke za slanje (kompaktirane, starije prve); `userId` filtrira tuđe stavke. */
export async function listOutbox(
  userId: string | null = null
): Promise<OutboxItem[]> {
  const db = await getDb()
  const all = await db.getAll("outbox")
  const latest = compactAll(all)
  if (latest.length < all.length) {
    // Duplikat iz trke dve kartice: starija izmena istog ključa se briše.
    const keep = new Set(latest.map((i) => i.clientId))
    await removeOutboxItems(
      all.filter((i) => !keep.has(i.clientId)).map((i) => i.clientId)
    )
  }
  return ownedBy(latest, userId)
}

export async function countOutbox(
  userId: string | null = null
): Promise<number> {
  return (await listOutbox(userId)).length
}

export async function removeOutboxItems(
  clientIds: readonly string[]
): Promise<void> {
  if (clientIds.length === 0) return
  const db = await getDb()
  const tx = db.transaction("outbox", "readwrite")
  for (const id of clientIds) await tx.store.delete(id)
  await tx.done
  notify()
}

/** Briše stavke drugih korisnika (prijava drugim nalogom na istom uređaju). */
export async function purgeOtherUsers(userId: string): Promise<number> {
  const db = await getDb()
  const all = await db.getAll("outbox")
  const foreign = all
    .filter((i) => i.userId !== null && i.userId !== userId)
    .map((i) => i.clientId)
  await removeOutboxItems(foreign)
  return foreign.length
}

export async function clearOutbox(): Promise<void> {
  const db = await getDb()
  await db.clear("outbox")
  notify()
}

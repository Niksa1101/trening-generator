import { USER_CACHE_PREFIX } from "./constants"
import { getDb, hasIndexedDb } from "./db"
import { clearOutbox } from "./outbox"
import { clearTodaySnapshot } from "./today-cache"

// Sigurnost keša (TECH §7, PRD F12): lokalni podaci korisnika se brišu pri odjavi, a keš plana i
// na 401. Precache app shell-a (bez podataka korisnika) ostaje.

/** Runtime keševi SW-a sa podacima korisnika (`/api/today`, `/danas`). */
export async function clearUserCaches(): Promise<void> {
  if (typeof caches === "undefined") return
  try {
    const keys = await caches.keys()
    await Promise.all(
      keys
        .filter((k) => k.startsWith(USER_CACHE_PREFIX))
        .map((k) => caches.delete(k))
    )
  } catch {
    // CacheStorage nedostupan (npr. http van localhost-a)
  }
}

/** 401: keš plana (SW keševi i snimak današnjeg dana). Outbox ostaje do sledeće prijave (D61). */
export async function clearCachedPlan(): Promise<void> {
  await clearUserCaches()
  if (!hasIndexedDb()) return
  try {
    await clearTodaySnapshot()
  } catch {
    // ignoriši
  }
}

/** Odjava: sve (SW keševi, outbox, snimak, vreme sinhronizacije). */
export async function clearLocalData(): Promise<void> {
  await clearUserCaches()
  if (!hasIndexedDb()) return
  try {
    await clearOutbox()
    const db = await getDb()
    await db.clear("kv")
  } catch {
    // ignoriši
  }
}

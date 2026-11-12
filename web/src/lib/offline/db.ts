import { type DBSchema, type IDBPDatabase, openDB } from "idb"

import type { OutboxItem } from "./outbox-core"

// IndexedDB baza offline sloja (TECH §7): `outbox` (ključ `clientId`, indeks po prirodnom ključu)
// i `kv` (snimak `/api/today`, vreme poslednje sinhronizacije). Briše se pri odjavi (PRD F12).

export const DB_NAME = "trening-offline"
const DB_VERSION = 1

export interface KvRecord {
  key: string
  value: unknown
}

export interface OfflineDbSchema extends DBSchema {
  outbox: {
    key: string
    value: OutboxItem
    indexes: { naturalKey: string }
  }
  kv: {
    key: string
    value: KvRecord
  }
}

export type OfflineDb = IDBPDatabase<OfflineDbSchema>

let dbPromise: Promise<OfflineDb> | null = null

/** Da li pregledač ima IndexedDB (privatni režim nekih pregledača ga nema). */
export function hasIndexedDb(): boolean {
  return typeof indexedDB !== "undefined"
}

export function getDb(): Promise<OfflineDb> {
  if (!hasIndexedDb())
    return Promise.reject(new Error("IndexedDB nije dostupan"))
  dbPromise ??= openDB<OfflineDbSchema>(DB_NAME, DB_VERSION, {
    upgrade(db) {
      if (!db.objectStoreNames.contains("outbox")) {
        const store = db.createObjectStore("outbox", { keyPath: "clientId" })
        store.createIndex("naturalKey", "naturalKey")
      }
      if (!db.objectStoreNames.contains("kv"))
        db.createObjectStore("kv", { keyPath: "key" })
    },
    blocking() {
      // Druga kartica nadograđuje bazu: zatvori, sledeći poziv otvara ponovo.
      void dbPromise?.then((d) => d.close())
      dbPromise = null
    },
    terminated() {
      dbPromise = null
    },
  }).catch((error: unknown) => {
    dbPromise = null
    throw error
  })
  return dbPromise
}

/** Samo za testove: zatvara vezu (sledeći `getDb` otvara novu). */
export async function closeDbForTests(): Promise<void> {
  const p = dbPromise
  dbPromise = null
  if (p) (await p).close()
}

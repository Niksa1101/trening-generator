"use client"

import { useSyncExternalStore } from "react"

import type { SyncSnapshot } from "@/lib/offline/sync"
import { getSyncClient } from "@/lib/offline/sync-client"

const SERVER_SNAPSHOT: SyncSnapshot = {
  pending: 0,
  phase: "idle",
  lastSyncAt: null,
  retryAt: null,
}

/** Stanje sync klijenta (broj nesinhronizovanih, faza, poslednja sinhronizacija). */
export function useSyncState(): SyncSnapshot {
  return useSyncExternalStore(
    (cb) => getSyncClient().subscribe(cb),
    () => getSyncClient().getSnapshot(),
    () => SERVER_SNAPSHOT
  )
}

/** `navigator.onLine` kao React stanje (na serveru: online). */
export function useOnline(): boolean {
  return useSyncExternalStore(
    (cb) => {
      window.addEventListener("online", cb)
      window.addEventListener("offline", cb)
      return () => {
        window.removeEventListener("online", cb)
        window.removeEventListener("offline", cb)
      }
    },
    () => navigator.onLine !== false,
    () => true
  )
}

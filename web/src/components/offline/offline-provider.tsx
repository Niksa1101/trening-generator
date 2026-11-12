"use client"

import { createContext, type ReactNode, useContext, useEffect } from "react"
import { toast } from "sonner"

import { onOfflineEvent } from "@/lib/offline/events"
import { purgeOtherUsers, subscribeOutbox } from "@/lib/offline/outbox"
import { getSyncClient } from "@/lib/offline/sync-client"
import { getLastSyncAt } from "@/lib/offline/today-cache"

// Offline sloj u layout-u (TECH §7, PRD F12): vlasnik outbox stavki, okidači sync-a (start,
// `online`, `visibilitychange`, promene outboxa) i poruka za odbijene stavke.

const OfflineUserContext = createContext<string | null>(null)

/** Prijavljeni korisnik (null na offline stranici bez sesije). */
export function useOfflineUser(): string | null {
  return useContext(OfflineUserContext)
}

export function OfflineProvider({
  userId,
  children,
}: {
  userId: string | null
  children: ReactNode
}) {
  useEffect(() => {
    const client = getSyncClient()
    client.setUser(userId)
    let cancelled = false
    void (async () => {
      try {
        if (userId) await purgeOtherUsers(userId)
        const last = await getLastSyncAt()
        if (!cancelled) client.setLastSyncAt(last)
      } catch {
        // IndexedDB nedostupan: sync i outbox rade samo dok je stranica otvorena
      }
      if (!cancelled) void client.sync()
    })()

    const onOnline = () => client.handleOnline()
    const onOffline = () => client.handleOffline()
    const onVisible = () => {
      if (document.visibilityState === "visible") void client.sync()
    }
    window.addEventListener("online", onOnline)
    window.addEventListener("offline", onOffline)
    document.addEventListener("visibilitychange", onVisible)
    const unsubOutbox = subscribeOutbox(() => void client.refreshCount())
    const unsubEvents = onOfflineEvent((ev) => {
      if (ev.kind === "rejected") toast.error(`Unos nije sačuvan: ${ev.error}`)
    })
    return () => {
      cancelled = true
      window.removeEventListener("online", onOnline)
      window.removeEventListener("offline", onOffline)
      document.removeEventListener("visibilitychange", onVisible)
      unsubOutbox()
      unsubEvents()
    }
  }, [userId])

  return (
    <OfflineUserContext.Provider value={userId}>
      {children}
    </OfflineUserContext.Provider>
  )
}

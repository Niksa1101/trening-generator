import { countOutbox, listOutbox, removeOutboxItems } from "./outbox"
import { defaultEmit, SyncClient } from "./sync"
import { patchTodaySnapshot, setLastSyncAt } from "./today-cache"

// Jedan sync klijent po kartici (pregledač), sa pravim outboxom i `fetch`-om.

let client: SyncClient | null = null

export function getSyncClient(): SyncClient {
  client ??= new SyncClient({
    store: {
      list: listOutbox,
      remove: removeOutboxItems,
      count: countOutbox,
    },
    fetch: (input, init) => fetch(input, init),
    isOnline: () =>
      typeof navigator === "undefined" ? true : navigator.onLine !== false,
    now: () => Date.now(),
    setTimer: (fn, ms) => setTimeout(fn, ms),
    clearTimer: (h) => clearTimeout(h as ReturnType<typeof setTimeout>),
    emit: defaultEmit,
    async onSettled(results) {
      await setLastSyncAt()
      for (const r of results)
        if (r.status !== "odbijeno" && r.setLog)
          await patchTodaySnapshot(r.setLog, r.day ?? null)
    },
  })
  return client
}

let kickTimer: ReturnType<typeof setTimeout> | null = null

/** Sync posle akcije (kratko odloženo, da se brzi dodiri pošalju zajedno). */
export function kickSync(delayMs = 300): void {
  if (typeof window === "undefined") return
  if (kickTimer) clearTimeout(kickTimer)
  kickTimer = setTimeout(() => {
    kickTimer = null
    void getSyncClient().sync()
  }, delayMs)
}

/** Trenutni korisnik za nove outbox stavke (postavlja `OfflineProvider`). */
export function currentOfflineUser(): string | null {
  return client?.getUser() ?? null
}

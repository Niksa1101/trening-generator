"use client"

import Link from "next/link"
import { useRouter } from "next/navigation"
import { type ReactNode, useEffect, useRef, useState } from "react"

import { buttonVariants } from "@/components/ui/button"
import { todayIso } from "@/lib/format/date"
import { clearCachedPlan } from "@/lib/offline/clear"
import {
  fetchToday,
  loadTodaySnapshot,
  type TodaySnapshot,
} from "@/lib/offline/today-cache"

import { OfflineToday } from "./offline-today"
import { useOfflineUser } from "./offline-provider"

/** HTML stariji od ovoga (keš SW-a) se osvežava čim server odgovori. */
const STALE_HTML_MS = 2 * 60_000

type Mode =
  | { kind: "server" }
  | { kind: "cache"; snapshot: TodaySnapshot | null; localToday: string }
  | { kind: "auth" }

/**
 * Omotač stranice "Danas" (PRD F12, TECH §7). Na mount-u proverava `/api/today`:
 * - server odgovori: snimak se čuva u IndexedDB (offline kopija), prikaz ostaje serverski
 *   (HTML iz keša SW-a se osvežava);
 * - server ne odgovori: prikaz iz snimka ako je noviji od HTML-a ili je HTML od drugog dana;
 * - 401: briše se keš plana i traži prijava.
 */
export function TodayShell({
  today,
  renderedAt,
  children,
}: {
  /** Datum "danas" sa servera (kad je HTML napravljen). */
  today: string
  /** ISO trenutak renderovanja na serveru. */
  renderedAt: string
  children: ReactNode
}) {
  const userId = useOfflineUser()
  const router = useRouter()
  const [mode, setMode] = useState<Mode>({ kind: "server" })
  // Osvežavanje najviše jednom (pogrešan sat uređaja ne sme da napravi petlju).
  const refreshed = useRef(false)

  useEffect(() => {
    let cancelled = false
    void (async () => {
      const res = await fetchToday(userId)
      if (cancelled) return
      if (res.status === "auth") {
        await clearCachedPlan()
        if (!cancelled) setMode({ kind: "auth" })
        return
      }
      const localToday = todayIso()
      if (res.status === "fresh") {
        const age = Date.now() - new Date(renderedAt).getTime()
        if (
          !refreshed.current &&
          (today !== localToday || age > STALE_HTML_MS)
        ) {
          refreshed.current = true
          router.refresh()
        }
        return
      }
      let snapshot = await loadTodaySnapshot(userId)
      if (!snapshot && res.status === "cached" && res.payload)
        snapshot = {
          userId,
          savedAt: res.payload.generatedAt,
          payload: res.payload,
        }
      if (cancelled) return
      const newer = snapshot !== null && snapshot.savedAt > renderedAt
      if (newer || today !== localToday)
        setMode({ kind: "cache", snapshot, localToday })
    })()
    // Mreža se vratila: serverski prikaz (osvežen) umesto snimka.
    const onOnline = () => {
      setMode((m) => (m.kind === "cache" ? { kind: "server" } : m))
      router.refresh()
    }
    window.addEventListener("online", onOnline)
    return () => {
      cancelled = true
      window.removeEventListener("online", onOnline)
    }
  }, [userId, today, renderedAt, router])

  if (mode.kind === "auth") {
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-heading text-2xl font-semibold">Danas</h1>
        <p className="rounded-xl border px-4 py-5">
          Sesija je istekla. Prijavi se ponovo da vidiš plan.
        </p>
        <Link href="/login" className={buttonVariants({ className: "h-11" })}>
          Prijava
        </Link>
      </div>
    )
  }
  if (mode.kind === "cache")
    return (
      <OfflineToday snapshot={mode.snapshot} localToday={mode.localToday} />
    )
  return <>{children}</>
}

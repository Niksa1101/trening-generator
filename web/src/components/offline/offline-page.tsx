"use client"

import { ArrowClockwiseIcon } from "@phosphor-icons/react"
import { useEffect, useState } from "react"

import { TimerProvider } from "@/components/timer/timer-provider"
import { Button } from "@/components/ui/button"
import { Toaster } from "@/components/ui/sonner"
import { todayIso } from "@/lib/format/date"
import {
  loadTodaySnapshot,
  type TodaySnapshot,
} from "@/lib/offline/today-cache"

import { OfflineToday } from "./offline-today"
import { OfflineProvider } from "./offline-provider"
import { SyncStatus } from "./sync-status"

type State =
  | { kind: "loading" }
  | { kind: "ready"; snapshot: TodaySnapshot | null; localToday: string }

/**
 * Offline stranica (SW fallback za navigaciju bez mreže i bez keša, TECH §7): "Danas" iz
 * IndexedDB snimka. Sama stranica nema podataka korisnika (javna je i u precache-u).
 */
export function OfflinePage() {
  const [state, setState] = useState<State>({ kind: "loading" })

  useEffect(() => {
    let cancelled = false
    void loadTodaySnapshot().then((snapshot) => {
      if (!cancelled)
        setState({ kind: "ready", snapshot, localToday: todayIso() })
    })
    const onOnline = () => window.location.reload()
    window.addEventListener("online", onOnline)
    return () => {
      cancelled = true
      window.removeEventListener("online", onOnline)
    }
  }, [])

  const userId =
    state.kind === "ready" ? (state.snapshot?.userId ?? null) : null

  return (
    <OfflineProvider userId={userId}>
      <div className="flex min-h-svh flex-col">
        <header className="sticky top-0 z-30 border-b bg-background/95 backdrop-blur">
          <div className="mx-auto flex h-14 max-w-3xl items-center justify-between gap-2 px-4">
            <span className="font-heading text-lg font-semibold">Trening</span>
            <div className="flex items-center gap-1">
              <SyncStatus />
              <Button
                type="button"
                variant="ghost"
                className="h-11 gap-2"
                onClick={() => window.location.reload()}
              >
                <ArrowClockwiseIcon aria-hidden className="size-5" />
                Pokušaj ponovo
              </Button>
            </div>
          </div>
        </header>
        <main className="mx-auto w-full max-w-3xl flex-1 px-4 pt-4 pb-8">
          <TimerProvider sound vibration>
            {state.kind === "ready" ? (
              <OfflineToday
                snapshot={state.snapshot}
                localToday={state.localToday}
              />
            ) : (
              <p className="text-muted-foreground">Učitavanje…</p>
            )}
          </TimerProvider>
        </main>
        <Toaster position="top-center" />
      </div>
    </OfflineProvider>
  )
}

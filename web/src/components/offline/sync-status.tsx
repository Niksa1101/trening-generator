"use client"

import {
  CloudArrowUpIcon,
  CloudSlashIcon,
  WarningIcon,
} from "@phosphor-icons/react"
import Link from "next/link"

import { Button } from "@/components/ui/button"
import { APP_TIMEZONE } from "@/lib/format/date"
import { getSyncClient } from "@/lib/offline/sync-client"
import { cn } from "@/lib/utils"

import { useOnline, useSyncState } from "./use-sync"

const SYNC_TIME = new Intl.DateTimeFormat("sr-Latn", {
  day: "numeric",
  month: "numeric",
  hour: "2-digit",
  minute: "2-digit",
  timeZone: APP_TIMEZONE,
})

/** "12. 11. 14:05" ili "nikad". */
export function formatSyncTime(iso: string | null): string {
  if (!iso) return "nikad"
  const d = new Date(iso)
  return Number.isNaN(d.getTime()) ? "nikad" : SYNC_TIME.format(d)
}

/**
 * Indikator u headeru (PRD F12): "Nije sinhronizovano (N)" sa ručnim slanjem, "Offline" bez
 * mreže, poruka za prijavu posle 401. Bez nesinhronizovanih stavki i sa mrežom ne prikazuje ništa.
 */
export function SyncStatus({ className }: { className?: string }) {
  const state = useSyncState()
  const online = useOnline()
  const last = `Poslednja sinhronizacija: ${formatSyncTime(state.lastSyncAt)}`

  if (state.phase === "auth") {
    return (
      <Link
        href="/login"
        role="status"
        title={last}
        className={cn(
          "flex min-h-11 items-center gap-1.5 rounded-md px-2 text-sm font-medium text-destructive hover:bg-muted",
          className
        )}
      >
        <WarningIcon aria-hidden className="size-5" />
        <span>
          Prijavi se
          {state.pending > 0 && (
            <span className="hidden sm:inline">
              {" "}
              (nije poslato: {state.pending})
            </span>
          )}
        </span>
      </Link>
    )
  }

  if (state.pending === 0) {
    if (online) return null
    return (
      <span
        role="status"
        title={last}
        className={cn(
          "flex min-h-11 items-center gap-1.5 px-2 text-sm text-muted-foreground",
          className
        )}
      >
        <CloudSlashIcon aria-hidden className="size-5" />
        Offline
      </span>
    )
  }

  const syncing = state.phase === "syncing"
  // Bez mreže dugme je neaktivno, ali broj mora ostati čitljiv (disabled:opacity-100).
  return (
    <Button
      type="button"
      variant="ghost"
      title={`${last}. Dodirni za slanje.`}
      aria-label={`Nije sinhronizovano: ${state.pending}. Sinhronizuj`}
      className={cn(
        "h-11 gap-1.5 px-2 text-amber-500 disabled:opacity-100",
        className
      )}
      disabled={syncing || !online}
      onClick={() => void getSyncClient().sync({ manual: true })}
    >
      {online ? (
        <CloudArrowUpIcon
          aria-hidden
          className={cn("size-5", syncing && "animate-pulse")}
        />
      ) : (
        <CloudSlashIcon aria-hidden className="size-5" />
      )}
      <span role="status">
        <span className="hidden sm:inline">Nije sinhronizovano </span>(
        {state.pending})
      </span>
    </Button>
  )
}

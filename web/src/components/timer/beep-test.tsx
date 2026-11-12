"use client"

import { FlagIcon, PlayIcon, StopIcon } from "@phosphor-icons/react"
import { useSyncExternalStore } from "react"

import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"

import { type IntervalClock, formatClock } from "./clock"
import { unlockAudio } from "./feedback"
import { beepLevel, beepResult } from "./rest"
import { useTimer } from "./timer-context"
import { useIntervalClock } from "./use-interval-clock"

// Beep test (F6.3, Sistem 2.3): interval po testu (Z 60s, S 30s, P 45s), nivo n traži n
// ponavljanja u intervalu. "Nisam stigao" završava test, a rezultat je poslednji završeni nivo.
// Stanje je u `sessionStorage` po testu, pa preživi reload.

const LEAD_IN_MS = 5_000

const listeners = new Set<() => void>()
const cache = new Map<string, IntervalClock | null>()

function read(key: string): IntervalClock | null {
  if (cache.has(key)) return cache.get(key) ?? null
  let value: IntervalClock | null = null
  try {
    const raw = window.sessionStorage.getItem(key)
    value = raw ? (JSON.parse(raw) as IntervalClock) : null
  } catch {
    value = null
  }
  cache.set(key, value)
  return value
}

function write(key: string, value: IntervalClock | null): void {
  cache.set(key, value)
  try {
    if (value) window.sessionStorage.setItem(key, JSON.stringify(value))
    else window.sessionStorage.removeItem(key)
  } catch {
    // bez storage-a test i dalje radi
  }
  for (const l of listeners) l()
}

function subscribe(l: () => void) {
  listeners.add(l)
  return () => listeners.delete(l)
}

export function BeepTest({
  storageKey,
  intervalSec,
  disabled,
  onResult,
}: {
  /** Jedinstven po ciklusu i testu. */
  storageKey: string
  intervalSec: number
  disabled?: boolean
  /** Poslednji završeni nivo (upisuje se u polje rezultata). */
  onResult: (level: number) => void
}) {
  const ctx = useTimer()
  const key = `trening.beep.v1.${storageKey}`
  const clock = useSyncExternalStore(
    subscribe,
    () => read(key),
    () => null
  )
  const { state } = useIntervalClock(clock, {
    sound: ctx?.sound ?? true,
    vibration: ctx?.vibration ?? true,
  })

  const start = () => {
    unlockAudio()
    write(key, {
      mode: "interval",
      startedAt: Date.now() + LEAD_IN_MS,
      pausedAt: null,
      pausedMs: 0,
      intervalMs: intervalSec * 1000,
      rounds: null,
    })
  }
  const stop = (withResult: boolean) => {
    const completed =
      state && state.startsInMs === 0 ? state.completedRounds : 0
    write(key, null)
    if (withResult) onResult(beepResult(completed))
  }

  if (!clock || !state) {
    return (
      <div className="flex flex-col gap-2 rounded-lg bg-muted/40 px-3 py-3">
        <p className="text-sm text-muted-foreground">
          Beep tajmer: interval {intervalSec}s, nivo n = n ponavljanja na
          početku intervala. Kad ne stigneš, pritisni &quot;Nisam stigao&quot;;
          upisuje se poslednji završeni nivo (možeš ga ispraviti).
        </p>
        <Button
          variant="outline"
          className="h-11 self-start"
          onClick={start}
          disabled={disabled}
        >
          <PlayIcon aria-hidden /> Pokreni beep test
        </Button>
      </div>
    )
  }

  const leadIn = state.startsInMs > 0
  const level = beepLevel(state.completedRounds)
  return (
    <div
      className="flex flex-col gap-3 rounded-lg border border-primary/50 bg-muted/40 px-3 py-3"
      role="group"
      aria-label="Beep test u toku"
    >
      <div className="flex items-end justify-between gap-3">
        <div className="flex flex-col">
          <span className="text-xs text-muted-foreground">
            {leadIn ? "Počinje za" : `Nivo ${level}`}
          </span>
          <span className="text-2xl font-semibold" aria-live="polite">
            {leadIn ? "Pripremi se" : `${level} pon.`}
          </span>
        </div>
        <span
          className={cn(
            "font-mono text-4xl leading-none font-semibold tabular-nums",
            !leadIn && (state.remainingMs ?? 0) <= 3_000 && "text-primary"
          )}
        >
          {formatClock(
            leadIn ? state.startsInMs : (state.remainingMs ?? 0),
            true
          )}
        </span>
      </div>
      {!leadIn && (
        <p className="text-sm text-muted-foreground">
          Završeno nivoa: {beepResult(state.completedRounds)}
        </p>
      )}
      <div className="flex gap-2">
        <Button className="h-12 flex-1" onClick={() => stop(true)}>
          <FlagIcon aria-hidden /> Nisam stigao
        </Button>
        <Button
          variant="secondary"
          className="h-12"
          onClick={() => stop(false)}
          aria-label="Prekini beep test bez upisa"
        >
          <StopIcon aria-hidden /> Prekini
        </Button>
      </div>
    </div>
  )
}

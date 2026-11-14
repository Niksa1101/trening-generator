"use client"

import { PauseIcon, PlayIcon, StopIcon, XIcon } from "@phosphor-icons/react"
import { useEffect } from "react"

import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"

import { formatClock, pauseClock, resumeClock } from "./clock"
import { emomProgressLabel } from "./rest"
import { useTimer } from "./timer-context"
import { type EmomTimerState, setActiveTimer } from "./timer-store"
import { useIntervalClock } from "./use-interval-clock"

/**
 * EMOM (F6.2): interval i broj krugova iz plana, trenutna vežba ili par, zvuk na početku intervala
 * i 3-2-1. Završen interval se čekira kroz `recordSet` (D51-ui); prekid ne čekira tekući interval.
 */
export function EmomTimer({ timer }: { timer: EmomTimerState }) {
  const ctx = useTimer()
  const { state } = useIntervalClock(timer.clock, {
    sound: ctx?.sound ?? true,
    vibration: ctx?.vibration ?? true,
  })

  const completed = state
    ? Math.min(state.completedRounds, timer.intervals.length)
    : 0

  // Čekiranje završenih intervala (i posle povratka iz pozadine ili reload-a: `checked` je u storage-u).
  useEffect(() => {
    if (!ctx || completed <= timer.checked) return
    const sets = timer.intervals
      .slice(timer.checked, completed)
      .flatMap((iv) => iv.sets)
    setActiveTimer((prev) =>
      prev?.id === timer.id && prev.kind === "emom"
        ? { ...prev, checked: completed }
        : prev
    )
    ctx.record(timer.dayId, sets, true)
  }, [ctx, completed, timer.checked, timer.dayId, timer.id, timer.intervals])

  if (!state) return null

  const total = timer.intervals.length
  const current = timer.intervals[Math.min(state.round, total - 1)]
  const next = timer.intervals[state.round + 1]
  const leadIn = state.startsInMs > 0
  const intervalIndex = timer.offset + Math.min(state.round, total - 1)
  const progress = emomProgressLabel(
    intervalIndex,
    timer.total,
    timer.perRound ?? 1
  )
  const paused = state.paused

  const togglePause = () =>
    setActiveTimer((prev) =>
      prev?.id === timer.id && prev.kind === "emom"
        ? {
            ...prev,
            clock:
              prev.clock.pausedAt === null
                ? pauseClock(prev.clock, Date.now())
                : resumeClock(prev.clock, Date.now()),
          }
        : prev
    )
  const close = () => setActiveTimer(null)

  if (state.expired) {
    return (
      <section
        aria-label={`EMOM: ${timer.title}`}
        className="flex items-center gap-3 rounded-2xl border border-primary/70 bg-card px-4 py-3 shadow-lg"
      >
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="text-xs text-muted-foreground">
            EMOM · {timer.title}
          </span>
          <span className="font-medium" aria-live="polite">
            Završeno: {timer.checked} od {total}{" "}
            {(timer.perRound ?? 1) > 1 ? "intervala" : "krugova"} čekirano
          </span>
        </div>
        <Button className="h-11 min-w-24" onClick={close}>
          Zatvori
        </Button>
      </section>
    )
  }

  return (
    <section
      aria-label={`EMOM: ${timer.title}`}
      className="flex flex-col gap-2 rounded-2xl border bg-card px-4 py-3 shadow-lg"
    >
      <div className="flex items-center gap-3">
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="truncate text-xs text-muted-foreground">
            EMOM {Math.round(timer.clock.intervalMs / 1000)}s · {timer.title}
          </span>
          <span className="text-sm font-medium tabular-nums">
            {leadIn ? "Pripremi se" : progress}
            {paused && " · pauza"}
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
        <Button
          variant="ghost"
          size="icon"
          className="size-11"
          aria-label="Zatvori EMOM tajmer"
          onClick={close}
        >
          <XIcon aria-hidden className="size-5" />
        </Button>
      </div>
      <p className="text-base font-semibold" aria-live="polite">
        {leadIn ? "Prvi: " : "Sada: "}
        {current?.label}
      </p>
      {next && !leadIn && (
        <p className="text-sm text-muted-foreground">Sledeće: {next.label}</p>
      )}
      <div className="flex gap-2">
        <Button variant="outline" className="h-11 flex-1" onClick={togglePause}>
          {paused ? <PlayIcon aria-hidden /> : <PauseIcon aria-hidden />}
          {paused ? "Nastavi" : "Pauza"}
        </Button>
        <Button variant="secondary" className="h-11 flex-1" onClick={close}>
          <StopIcon aria-hidden /> Prekini
        </Button>
      </div>
    </section>
  )
}

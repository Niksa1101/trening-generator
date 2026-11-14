"use client"

import { TimerIcon, XIcon } from "@phosphor-icons/react"

import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"

import { extendClock, formatClock } from "./clock"
import { useTimer } from "./timer-context"
import { type RestTimerState, setActiveTimer } from "./timer-store"
import { useIntervalClock } from "./use-interval-clock"

/** Pauza između serija (F6.1): odbrojavanje ("300s", "Do 90s", "5s po pon.") ili štoperica ("min"). */
export function RestTimer({ timer }: { timer: RestTimerState }) {
  const ctx = useTimer()
  const { state } = useIntervalClock(timer.clock, {
    sound: ctx?.sound ?? true,
    vibration: ctx?.vibration ?? true,
  })
  const close = () => setActiveTimer(null)
  if (!state) return null

  const clock = timer.clock
  const countdown = clock.mode === "countdown"
  const total = clock.mode === "countdown" ? clock.durationMs : 0
  const expired = countdown && state.expired
  const percent =
    countdown && total > 0
      ? Math.min(
          100,
          Math.round((100 * (total - (state.remainingMs ?? 0))) / total)
        )
      : 0
  const hold = timer.variant === "hold"
  const hint = timer.note
    ? timer.note
    : !countdown
      ? "Minimalna pauza: kreni kad si spreman"
      : timer.upTo
        ? `Najviše ${Math.round(total / 1000)}s`
        : timer.maxSec
          ? `Do ${timer.maxSec}s ako treba`
          : null

  return (
    <section
      aria-label={`${hold ? "Izdržaj" : "Pauza"}: ${timer.title}`}
      className={cn(
        "flex flex-col gap-2 rounded-2xl border bg-card px-4 py-3 shadow-lg",
        expired ? "border-primary/70" : "border-border"
      )}
    >
      <div className="flex items-center gap-3">
        <TimerIcon
          aria-hidden
          className="size-6 shrink-0 text-muted-foreground"
        />
        <div className="flex min-w-0 flex-1 flex-col">
          <span className="truncate text-xs text-muted-foreground">
            {hold ? "Izdržaj" : "Pauza"} · {timer.title}
          </span>
          <span
            className={cn(
              "font-mono text-3xl leading-none font-semibold tabular-nums",
              expired && "text-primary"
            )}
          >
            {countdown
              ? expired
                ? hold
                  ? "Dalje!"
                  : "Kreni!"
                : formatClock(state.remainingMs ?? 0, true)
              : formatClock(state.elapsedMs)}
          </span>
        </div>
        {expired && (
          <span className="font-mono text-sm text-muted-foreground tabular-nums">
            +{formatClock(state.overtimeMs)}
          </span>
        )}
        <Button
          variant="ghost"
          size="icon"
          className="size-11"
          aria-label="Zatvori tajmer"
          onClick={close}
        >
          <XIcon aria-hidden className="size-5" />
        </Button>
      </div>
      {countdown && (
        <div
          className="h-1.5 overflow-hidden rounded-full bg-muted"
          aria-hidden
        >
          <div
            className="h-full rounded-full bg-primary transition-[width] duration-200"
            style={{ width: `${percent}%` }}
          />
        </div>
      )}
      <div className="flex items-center gap-2">
        {hint && (
          <span className="flex-1 text-xs text-muted-foreground">{hint}</span>
        )}
        {countdown && !expired && !hold && (
          <Button
            variant="outline"
            className="h-11 min-w-16"
            onClick={() =>
              setActiveTimer((prev) =>
                prev?.id === timer.id &&
                prev.kind === "rest" &&
                prev.clock.mode === "countdown"
                  ? { ...prev, clock: extendClock(prev.clock, 15_000) }
                  : prev
              )
            }
          >
            +15s
          </Button>
        )}
        <Button
          variant={expired || !countdown ? "default" : "secondary"}
          className={cn("h-11 min-w-24", !hint && "flex-1")}
          onClick={close}
        >
          {expired || !countdown ? "Gotovo" : "Preskoči"}
        </Button>
      </div>
      <p aria-live="polite" className="sr-only">
        {expired ? (hold ? "Izdržaj je gotov." : "Pauza je gotova.") : ""}
      </p>
    </section>
  )
}

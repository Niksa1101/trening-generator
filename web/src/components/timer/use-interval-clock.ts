"use client"

import { useEffect, useRef, useState } from "react"

import {
  type ClockConfig,
  type ClockState,
  clockState,
  upcomingCues,
} from "./clock"
import { CueScheduler, useWakeLock, vibrate } from "./feedback"

// Zajednički hook tajmera (TECH §8): pauza, EMOM i beep test. Stanje je čista funkcija
// `clockState(config, now)`; hook samo osvežava `now` (250 ms i pri povratku iz pozadine),
// zakazuje zvuk unapred, vibrira na signalima i drži ekran budnim dok tajmer radi.

/** Koliko unapred se zakazuju zvučni signali (pregledač u pozadini usporava JS na ~1/min). */
const CUE_HORIZON_MS = 65_000
const TICK_MS = 250

export interface IntervalClockOptions {
  sound: boolean
  vibration: boolean
  /** Ekran ostaje upaljen (podrazumevano dok tajmer postoji i nije pauziran). */
  keepAwake?: boolean
}

export function useIntervalClock(
  config: ClockConfig | null,
  opts: IntervalClockOptions
): { state: ClockState | null; now: number } {
  const [now, setNow] = useState(() => Date.now())
  const optsRef = useRef(opts)
  const scheduler = useRef<CueScheduler | null>(null)
  const lastTick = useRef(0)
  const vibrated = useRef(new Set<string>())

  useEffect(() => {
    optsRef.current = opts
  })

  useEffect(() => {
    scheduler.current ??= new CueScheduler()
    const sched = scheduler.current
    vibrated.current = new Set()
    if (!config) {
      sched.clear()
      return
    }
    lastTick.current = Date.now()
    const tick = () => {
      const t = Date.now()
      const { sound, vibration } = optsRef.current
      sched.sync(upcomingCues(config, t, CUE_HORIZON_MS), sound, t)
      if (vibration) {
        // Signali između prethodnog i ovog otkucaja (samo u prvom planu; najviše jedan).
        const passed = upcomingCues(
          config,
          lastTick.current,
          t - lastTick.current
        )
          .filter((c) => c.at > lastTick.current && c.at <= t)
          .filter((c) => !vibrated.current.has(c.key))
        for (const c of passed) vibrated.current.add(c.key)
        const last = passed[passed.length - 1]
        if (last && t - last.at < 2_000) vibrate(last.tone)
      }
      lastTick.current = t
      setNow(t)
    }
    const first = window.setTimeout(tick, 0)
    const id = window.setInterval(tick, TICK_MS)
    const onVisible = () => {
      if (document.visibilityState === "visible") tick()
    }
    document.addEventListener("visibilitychange", onVisible)
    return () => {
      window.clearTimeout(first)
      window.clearInterval(id)
      document.removeEventListener("visibilitychange", onVisible)
      sched.clear()
    }
  }, [config])

  const state = config ? clockState(config, now) : null
  const running = !!state && !state.paused && !state.expired
  useWakeLock((opts.keepAwake ?? true) && running)
  return { state, now }
}

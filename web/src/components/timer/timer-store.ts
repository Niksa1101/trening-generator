"use client"

import { useSyncExternalStore } from "react"

import type { CountdownClock, IntervalClock, StopwatchClock } from "./clock"

// Aktivan tajmer (jedan u isto vreme) u `sessionStorage` (TECH §8: preživi reload), kao
// spoljašnji store za `useSyncExternalStore` (server i hidratacija vide `null`).

export interface RestTimerState {
  kind: "rest"
  id: string
  dayId: string
  /** Naziv bloka ("Ravne serije", "Talas"). */
  title: string
  clock: CountdownClock | StopwatchClock
  /** "Do Xs": X je najviše. */
  upTo: boolean
  /** Gornja granica opsega ("120–150s"). */
  maxSec: number | null
  /** "hold" = izdržaj između delova serije (TH/BH), ne pauza. */
  variant?: "rest" | "hold"
  /** Napomena ispod tajmera ("Zadržaj: 4s gore", "Sledeći deo: 3"). */
  note?: string | null
}

export interface EmomSet {
  planItemId: string
  setIndex: number
}

export interface EmomIntervalView {
  /** Vežba ili par ("Zgib 8 + Sklek 12"). */
  label: string
  sets: EmomSet[]
}

export interface EmomTimerState {
  kind: "emom"
  id: string
  dayId: string
  blockId: string
  title: string
  clock: IntervalClock
  /** Intervali od mesta gde je tajmer pokrenut (`clock.rounds` = dužina). */
  intervals: EmomIntervalView[]
  /** Broj prvog intervala u bloku (prikaz "krug 4/15"). */
  offset: number
  /** Ukupno intervala u bloku. */
  total: number
  /** Broj vežbi u krugu kad se vežbe smenjuju (kružni EMOM, rotacija); inače 1. */
  perRound?: number
  /** Koliko intervala je već čekirano kroz `recordSet`. */
  checked: number
}

export type ActiveTimer = RestTimerState | EmomTimerState

const KEY = "trening.timer.v1"
/** Istekla pauza ostaje vidljiva najviše ovoliko (posle reload-a se odbacuje). */
const REST_STALE_MS = 10 * 60_000

let current: ActiveTimer | null = null
let loaded = false
const listeners = new Set<() => void>()

function isStale(t: ActiveTimer, now: number): boolean {
  if (t.kind === "rest") {
    if (t.clock.mode === "stopwatch")
      return now - t.clock.startedAt > 60 * 60_000
    return (
      now - t.clock.startedAt - t.clock.pausedMs - t.clock.durationMs >
      REST_STALE_MS
    )
  }
  const end =
    t.clock.startedAt +
    t.clock.pausedMs +
    t.clock.intervalMs * (t.clock.rounds ?? 0)
  return t.clock.pausedAt === null && now - end > REST_STALE_MS
}

function load(): ActiveTimer | null {
  try {
    const raw = window.sessionStorage.getItem(KEY)
    if (!raw) return null
    const t = JSON.parse(raw) as ActiveTimer
    if (!t || (t.kind !== "rest" && t.kind !== "emom") || !t.clock) return null
    return isStale(t, Date.now()) ? null : t
  } catch {
    return null
  }
}

function getSnapshot(): ActiveTimer | null {
  if (!loaded && typeof window !== "undefined") {
    loaded = true
    current = load()
  }
  return current
}

function subscribe(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function setActiveTimer(
  next: ActiveTimer | null | ((prev: ActiveTimer | null) => ActiveTimer | null)
): void {
  const value = typeof next === "function" ? next(getSnapshot()) : next
  current = value
  loaded = true
  try {
    if (value) window.sessionStorage.setItem(KEY, JSON.stringify(value))
    else window.sessionStorage.removeItem(KEY)
  } catch {
    // privatni režim / pun storage: tajmer radi, samo ne preživi reload
  }
  for (const l of listeners) l()
}

export function getActiveTimer(): ActiveTimer | null {
  return getSnapshot()
}

export function useActiveTimer(): ActiveTimer | null {
  return useSyncExternalStore(subscribe, getSnapshot, () => null)
}

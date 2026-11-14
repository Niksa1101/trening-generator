"use client"

import { createContext, useContext } from "react"

import type { RestPlan } from "./rest"
import type { EmomIntervalView, EmomSet } from "./timer-store"

/** Upis serija iz EMOM tajmera; `DayTracker` registruje svoj (optimistički prikaz). */
export type SetRecorder = (sets: EmomSet[], done: boolean) => void

export interface StartRestInput {
  dayId: string
  title: string
  plan: RestPlan
  /** "hold" = izdržaj između delova serije (TH/BH). */
  variant?: "rest" | "hold"
  note?: string | null
}

export interface StartEmomInput {
  dayId: string
  blockId: string
  title: string
  intervalSec: number
  intervals: EmomIntervalView[]
  offset: number
  total: number
  /** Broj vežbi u krugu kad se vežbe smenjuju (kružni EMOM, rotacija). */
  perRound?: number
  /** Priprema pre prvog intervala (ms). */
  leadInMs?: number
}

export interface TimerContextValue {
  sound: boolean
  vibration: boolean
  startRest(input: StartRestInput): void
  startEmom(input: StartEmomInput): void
  /** Da li EMOM trenutno radi (pauza se tada ne pokreće sama). */
  emomActive(): boolean
  registerRecorder(dayId: string, recorder: SetRecorder): () => void
  record(dayId: string, sets: EmomSet[], done: boolean): void
}

export const TimerContext = createContext<TimerContextValue | null>(null)

export function useTimer(): TimerContextValue | null {
  return useContext(TimerContext)
}

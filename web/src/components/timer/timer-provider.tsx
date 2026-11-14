"use client"

import { type ReactNode, useCallback, useMemo, useRef } from "react"

import { recordSet } from "@/lib/offline/record"

import { unlockAudio } from "./feedback"
import { EmomTimer } from "./emom-timer"
import { RestTimer } from "./rest-timer"
import {
  type SetRecorder,
  TimerContext,
  type TimerContextValue,
} from "./timer-context"
import { type EmomSet, setActiveTimer, useActiveTimer } from "./timer-store"

// Jedan aktivan tajmer za celu aplikaciju (pauza ili EMOM), plutajući iznad donje navigacije.
// Stanje je u `sessionStorage` (timer-store), pa tajmer ostaje i pri prelasku između stranica.

const newId = () => crypto.randomUUID()

export function TimerProvider({
  sound,
  vibration,
  children,
}: {
  sound: boolean
  vibration: boolean
  children: ReactNode
}) {
  const active = useActiveTimer()
  const recorders = useRef(new Map<string, SetRecorder>())

  const record = useCallback(
    (dayId: string, sets: EmomSet[], done: boolean) => {
      const recorder = recorders.current.get(dayId)
      if (recorder) {
        recorder(sets, done)
        return
      }
      for (const s of sets) void recordSet({ ...s, done }).result
    },
    []
  )

  const value = useMemo<TimerContextValue>(
    () => ({
      sound,
      vibration,
      startRest({ dayId, title, plan, variant, note }) {
        unlockAudio()
        const now = Date.now()
        const base = { startedAt: now, pausedAt: null, pausedMs: 0 }
        setActiveTimer({
          kind: "rest",
          id: newId(),
          dayId,
          title,
          clock:
            plan.mode === "stopwatch"
              ? { ...base, mode: "stopwatch" }
              : { ...base, mode: "countdown", durationMs: plan.sec * 1000 },
          upTo: plan.mode === "countdown" && plan.upTo,
          maxSec: plan.mode === "countdown" ? plan.maxSec : null,
          variant: variant ?? "rest",
          note: note ?? null,
        })
      },
      startEmom(input) {
        unlockAudio()
        setActiveTimer({
          kind: "emom",
          id: newId(),
          dayId: input.dayId,
          blockId: input.blockId,
          title: input.title,
          clock: {
            mode: "interval",
            startedAt: Date.now() + (input.leadInMs ?? 0),
            pausedAt: null,
            pausedMs: 0,
            intervalMs: input.intervalSec * 1000,
            rounds: input.intervals.length,
          },
          intervals: input.intervals,
          offset: input.offset,
          total: input.total,
          perRound: input.perRound ?? 1,
          checked: 0,
        })
      },
      emomActive() {
        return active?.kind === "emom"
      },
      registerRecorder(dayId, recorder) {
        recorders.current.set(dayId, recorder)
        return () => {
          if (recorders.current.get(dayId) === recorder)
            recorders.current.delete(dayId)
        }
      },
      record,
    }),
    [sound, vibration, active, record]
  )

  return (
    <TimerContext.Provider value={value}>
      {children}
      {active && (
        <>
          {/* Prostor ispod sadržaja da plutajući tajmer ne pokrije poslednji blok. */}
          <div
            aria-hidden
            className={active.kind === "emom" ? "h-52" : "h-28"}
          />
          <div className="fixed inset-x-0 bottom-[calc(3.5rem+env(safe-area-inset-bottom))] z-40 px-3 pb-2 md:bottom-0 md:pb-4">
            <div className="mx-auto max-w-3xl">
              {active.kind === "rest" ? (
                <RestTimer key={active.id} timer={active} />
              ) : (
                <EmomTimer key={active.id} timer={active} />
              )}
            </div>
          </div>
        </>
      )}
    </TimerContext.Provider>
  )
}

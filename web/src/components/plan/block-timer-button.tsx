"use client"

import { PlayIcon, TimerIcon } from "@phosphor-icons/react"

import {
  emomIntervals,
  perRepReferenceIndex,
  restPlan,
} from "@/components/timer/rest"
import { useTimer } from "@/components/timer/timer-context"
import { Button } from "@/components/ui/button"
import { setTarget } from "@/lib/plan/set-count"

import { setKey, useDayTracker } from "./day-tracker"
import type { TrackerItem } from "./tracker-data"

/** Pripremno odbrojavanje pre prvog EMOM intervala. */
const EMOM_LEAD_IN_MS = 10_000

function dose(item: TrackerItem, setIndex: number): string {
  const t = setTarget(item, setIndex)
  const n = t.durationSec !== null ? `${t.durationSec}s` : `${t.reps ?? ""}`
  return `${item.name} ${n}${item.perLeg ? "/n" : ""}`
}

/**
 * Dugme tajmera bloka (F4.1, F6): EMOM pokreće EMOM tajmer od prvog nečekiranog intervala,
 * ostale pauze ručno pokreću tajmer pauze. Bez `DayTracker`-a/`TimerProvider`-a ne prikazuje se.
 */
export function BlockTimerButton({ blockId }: { blockId: string }) {
  const tracker = useDayTracker()
  const timer = useTimer()
  const block = tracker?.block(blockId)
  if (!tracker || !timer || !block || !block.restLabel) return null

  if (block.restKind === "emom") {
    if (!tracker.editable || !block.emomIntervalSec) return null
    const all = emomIntervals(block, block.items.length)
    const offset = all.findIndex((iv) =>
      iv.items.some(
        (i) => !tracker.logs[setKey(block.items[i].id, iv.setIndex)]?.done
      )
    )
    const finished = offset < 0
    const start = () => {
      const rest = all.slice(offset)
      timer.startEmom({
        dayId: tracker.day.id,
        blockId: block.id,
        title: block.title,
        intervalSec: block.emomIntervalSec!,
        offset,
        total: all.length,
        leadInMs: EMOM_LEAD_IN_MS,
        intervals: rest.map((iv) => ({
          label: iv.items
            .map((i) => dose(block.items[i], iv.setIndex))
            .join(" + "),
          sets: iv.items
            .filter((i) => iv.setIndex < block.items[i].count)
            .map((i) => ({
              planItemId: block.items[i].id,
              setIndex: iv.setIndex,
            })),
        })),
      })
    }
    return (
      <div className="px-4">
        <Button className="h-11 w-full" onClick={start} disabled={finished}>
          <PlayIcon aria-hidden />
          {finished
            ? "EMOM odrađen"
            : offset > 0
              ? `Nastavi EMOM (krug ${offset + 1})`
              : `Pokreni EMOM (${block.restLabel})`}
        </Button>
      </div>
    )
  }

  const ref = block.items[perRepReferenceIndex(block.items)]
  const reps = ref ? setTarget(ref, 0).reps : null
  const plan = restPlan(block, { setIndex: 0, reps, manual: true })
  if (!plan) return null
  return (
    <div className="px-4">
      <Button
        variant="outline"
        className="h-11 w-full"
        onClick={() =>
          timer.startRest({ dayId: tracker.day.id, title: block.title, plan })
        }
      >
        <TimerIcon aria-hidden />
        Tajmer pauze ({block.restLabel})
      </Button>
    </div>
  )
}

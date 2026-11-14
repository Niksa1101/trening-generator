"use client"

import {
  CheckIcon,
  MinusIcon,
  PencilSimpleIcon,
  PlusIcon,
} from "@phosphor-icons/react"
import { useId, useRef, useState } from "react"

import { Button } from "@/components/ui/button"
import { setGroups, setSquareLabel, setTarget } from "@/lib/plan/set-count"
import { cn } from "@/lib/utils"
import { ACTUAL_DURATION_MAX, ACTUAL_REPS_MAX } from "@/lib/validation/sets"

import { setKey, useDayTracker } from "./day-tracker"

// Kvadratići za čekiranje (F5.1, F5.3): jedan po seriji / stepeniku / krugu (broj iz
// `set-count.ts`). Dodir čekira sa ciljnim brojem; dugi pritisak, desni klik ili režim
// "Izmeni" otvara unos stvarnog broja (stepper) i poništavanje.

const LONG_PRESS_MS = 450

interface Editing {
  setIndex: number
  value: number
}

export function SetControls({ itemId }: { itemId: string }) {
  const tracker = useDayTracker()
  const id = useId()
  const [editMode, setEditMode] = useState(false)
  const [editing, setEditing] = useState<Editing | null>(null)
  const pressTimer = useRef<number | null>(null)
  const longPressed = useRef(false)

  const found = tracker?.item(itemId)
  if (!tracker || !found || found.item.count === 0) return null
  if (found.item.optional) return <PenaltyControls itemId={itemId} />
  const { item, block } = found
  const groups = setGroups(block.kind, item.count, item.repsScheme)
  const groupSize = groups.length > 1 ? (item.repsScheme?.length ?? null) : null
  const { logs, editable } = tracker
  const timed = item.durationSec !== null && !item.repsScheme
  const unit = timed ? "s" : ""
  const step = timed ? 5 : 1
  const maxValue = timed ? ACTUAL_DURATION_MAX : ACTUAL_REPS_MAX

  const targetOf = (i: number): number => {
    const t = setTarget(item, i)
    return (timed ? t.durationSec : t.reps) ?? 0
  }
  const actualOf = (i: number): number | null => {
    const l = logs[setKey(item.id, i)]
    if (!l) return null
    return timed ? l.actualDurationSec : l.actualReps
  }

  const openEditor = (i: number) => {
    setEditing({ setIndex: i, value: actualOf(i) ?? targetOf(i) })
  }
  const toggle = (i: number) => {
    const done = !!logs[setKey(item.id, i)]?.done
    tracker.record(item.id, i, { done: !done })
  }
  const cancelPress = () => {
    if (pressTimer.current !== null) window.clearTimeout(pressTimer.current)
    pressTimer.current = null
  }

  const saveEdit = () => {
    if (!editing) return
    const target = targetOf(editing.setIndex)
    const v = editing.value === target ? null : editing.value
    tracker.record(
      item.id,
      editing.setIndex,
      timed
        ? { done: true, actualDurationSec: v }
        : { done: true, actualReps: v }
    )
    setEditing(null)
  }
  const undo = () => {
    if (!editing) return
    tracker.record(item.id, editing.setIndex, { done: false })
    setEditing(null)
  }

  const doneCount = Array.from({ length: item.count }, (_, i) => i).filter(
    (i) => logs[setKey(item.id, i)]?.done
  ).length

  return (
    <div className="flex flex-col gap-2 px-2 pb-2">
      <div
        className={cn(
          "flex gap-1.5",
          groupSize === null ? "flex-wrap items-center" : "flex-col"
        )}
        role="group"
        aria-label={`Serije: ${item.name}, urađeno ${doneCount} od ${item.count}`}
      >
        {groups.map((group, g) => (
          <div key={g} className="flex flex-wrap items-center gap-1.5">
            {group.map((i) => {
              const log = logs[setKey(item.id, i)]
              const done = !!log?.done
              const target = targetOf(i)
              const actual = actualOf(i)
              const changed = done && actual !== null && actual !== target
              const shown = changed ? actual : target
              const selected = editing?.setIndex === i
              return (
                <button
                  key={i}
                  type="button"
                  disabled={!editable}
                  aria-pressed={done}
                  aria-label={`${setSquareLabel(block.kind, i, groupSize)}: cilj ${target}${unit}${
                    done ? `, urađeno ${actual ?? target}${unit}` : ""
                  }`}
                  title={changed ? `Cilj ${target}${unit}` : undefined}
                  className={cn(
                    "relative flex size-11 shrink-0 touch-manipulation items-center justify-center rounded-lg border font-mono text-sm font-semibold tabular-nums transition-colors select-none [-webkit-touch-callout:none]",
                    done
                      ? "border-primary bg-primary text-primary-foreground"
                      : "border-border bg-background text-foreground hover:bg-muted",
                    changed &&
                      "ring-2 ring-amber-300/80 ring-offset-1 ring-offset-card",
                    selected && "outline-2 outline-offset-2 outline-ring",
                    !editable && "cursor-default opacity-80 disabled:opacity-80"
                  )}
                  onPointerDown={(e) => {
                    if (!editable || e.button !== 0) return
                    longPressed.current = false
                    cancelPress()
                    pressTimer.current = window.setTimeout(() => {
                      longPressed.current = true
                      openEditor(i)
                    }, LONG_PRESS_MS)
                  }}
                  onPointerUp={cancelPress}
                  onPointerLeave={cancelPress}
                  onPointerCancel={cancelPress}
                  onContextMenu={(e) => {
                    if (!editable) return
                    e.preventDefault()
                    cancelPress()
                    longPressed.current = true
                    openEditor(i)
                  }}
                  onClick={() => {
                    if (longPressed.current) {
                      longPressed.current = false
                      return
                    }
                    if (editMode) openEditor(i)
                    else toggle(i)
                  }}
                >
                  {shown}
                  {timed && <span className="text-[10px] font-normal">s</span>}
                </button>
              )
            })}
            {editable && g === groups.length - 1 && (
              <Button
                variant={editMode ? "secondary" : "ghost"}
                size="icon"
                className="size-11"
                aria-pressed={editMode}
                aria-label={editMode ? "Završi izmenu" : "Izmeni stvarni broj"}
                onClick={() => {
                  setEditMode((m) => !m)
                  setEditing(null)
                }}
              >
                <PencilSimpleIcon aria-hidden className="size-5" />
              </Button>
            )}
          </div>
        ))}
      </div>
      {editMode && !editing && (
        <p className="text-xs text-muted-foreground">
          Dodirni seriju da upišeš stvarni broj.
        </p>
      )}

      {editing && (
        <div
          className="flex flex-col gap-2 rounded-lg bg-muted/50 p-3"
          role="group"
          aria-labelledby={`${id}-izmena`}
        >
          <p id={`${id}-izmena`} className="text-sm">
            {setSquareLabel(block.kind, editing.setIndex, groupSize)} · cilj{" "}
            <span className="font-mono font-semibold">
              {targetOf(editing.setIndex)}
              {unit}
            </span>
          </p>
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="icon"
              className="size-11"
              aria-label={`Manje (−${step})`}
              onClick={() =>
                setEditing(
                  (e) => e && { ...e, value: Math.max(0, e.value - step) }
                )
              }
            >
              <MinusIcon aria-hidden className="size-5" />
            </Button>
            <label className="sr-only" htmlFor={`${id}-broj`}>
              Stvarni broj{timed ? " sekundi" : " ponavljanja"}
            </label>
            <input
              id={`${id}-broj`}
              inputMode="numeric"
              pattern="[0-9]*"
              className="h-11 w-20 rounded-md border bg-background text-center font-mono text-lg font-semibold tabular-nums"
              value={editing.value}
              onChange={(e) => {
                const n = Number(e.target.value.replace(/\D/g, ""))
                setEditing(
                  (ed) => ed && { ...ed, value: Math.min(maxValue, n) }
                )
              }}
              onKeyDown={(e) => {
                if (e.key === "Enter") saveEdit()
              }}
            />
            <Button
              variant="outline"
              size="icon"
              className="size-11"
              aria-label={`Više (+${step})`}
              onClick={() =>
                setEditing(
                  (e) =>
                    e && { ...e, value: Math.min(maxValue, e.value + step) }
                )
              }
            >
              <PlusIcon aria-hidden className="size-5" />
            </Button>
            {timed && <span className="text-sm text-muted-foreground">s</span>}
          </div>
          <div className="flex flex-wrap gap-2">
            <Button className="h-11 flex-1" onClick={saveEdit}>
              <CheckIcon aria-hidden /> Sačuvaj
            </Button>
            {logs[setKey(item.id, editing.setIndex)]?.done && (
              <Button
                variant="secondary"
                className="h-11 flex-1"
                onClick={undo}
              >
                Poništi čekiranje
              </Button>
            )}
            <Button
              variant="ghost"
              className="h-11"
              onClick={() => setEditing(null)}
            >
              Zatvori
            </Button>
          </div>
        </div>
      )}
    </div>
  )
}

/**
 * Penalty serija (D70-ui, PRD F5 duh): brojač kaznenih serija posle svake serije glavne vežbe.
 * `set_log` (stavka kaznene serije, `set_index` = serija glavne vežbe): `actual_reps` = broj
 * kaznenih serija, `done` = bar jedna. Ne ulazi u status dana; cilj je što manje.
 */
export function PenaltyControls({ itemId }: { itemId: string }) {
  const tracker = useDayTracker()
  const found = tracker?.item(itemId)
  if (!tracker || !found) return null
  const { item } = found
  const { logs, editable } = tracker
  const countOf = (i: number): number => {
    const l = logs[setKey(item.id, i)]
    return l?.done ? (l.actualReps ?? 0) : 0
  }
  const set = (i: number, n: number) => {
    const v = Math.max(0, Math.min(ACTUAL_REPS_MAX, n))
    tracker.record(
      item.id,
      i,
      v > 0 ? { done: true, actualReps: v } : { done: false, actualReps: null }
    )
  }
  const counts = Array.from({ length: item.count }, (_, i) => countOf(i))
  const total = counts.reduce((a, b) => a + b, 0)

  return (
    <div
      className="flex flex-col gap-1.5 px-2 pb-2"
      role="group"
      aria-label={`Kaznene serije: ${item.name}, ukupno ${total}`}
    >
      <p className="flex flex-wrap items-baseline justify-between gap-x-2 text-xs text-muted-foreground">
        <span>Kaznene serije posle serije · cilj: što manje</span>
        <span className="font-mono tabular-nums" data-testid="penalty-total">
          Ukupno {total}
        </span>
      </p>
      <ul className="grid grid-cols-2 gap-1.5">
        {counts.map((n, i) => (
          <li
            key={i}
            className={cn(
              "flex items-center justify-between gap-1 rounded-lg border px-1.5 py-0.5",
              n > 0 ? "border-amber-300/60 bg-amber-300/10" : "border-border"
            )}
          >
            <span className="pl-1 text-xs text-muted-foreground">{i + 1}.</span>
            <Button
              variant="ghost"
              size="icon"
              className="size-11"
              disabled={!editable || n === 0}
              aria-label={`Kaznene serije posle ${i + 1}. serije: manje`}
              onClick={() => set(i, n - 1)}
            >
              <MinusIcon aria-hidden className="size-5" />
            </Button>
            <span
              className="min-w-6 text-center font-mono text-base font-semibold tabular-nums"
              aria-label={`Posle ${i + 1}. serije: ${n} kaznenih serija`}
            >
              {n}
            </span>
            <Button
              variant="ghost"
              size="icon"
              className="size-11"
              disabled={!editable}
              aria-label={`Kaznene serije posle ${i + 1}. serije: više`}
              onClick={() => set(i, n + 1)}
            >
              <PlusIcon aria-hidden className="size-5" />
            </Button>
          </li>
        ))}
      </ul>
    </div>
  )
}

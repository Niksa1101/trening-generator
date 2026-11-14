"use client"

import {
  createContext,
  type ReactNode,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
} from "react"
import { toast } from "sonner"

import {
  afterSet,
  perRepReferenceIndex,
  restNote,
  restPlan,
  ROUND_BLOCK_KINDS,
} from "@/components/timer/rest"
import { useTimer } from "@/components/timer/timer-context"
import type { DayStatus } from "@/lib/db/schema/enums"
import { onOfflineEvent } from "@/lib/offline/events"
import { listOutbox } from "@/lib/offline/outbox"
import { recordSet } from "@/lib/offline/record"
import { autoDayStatus, setTarget } from "@/lib/plan/set-count"
import type { SetLogView } from "@/server/services/plan-mapper"
import { setDaySkippedAction } from "@/server/actions/sets"

import type { TrackerBlock, TrackerDay, TrackerItem } from "./tracker-data"

// Čekiranje serija za jedan dan (PRD F5.1–F5.3): optimističko stanje serija, status dana iz
// odgovora servera, automatska pauza posle serije (F6.1). Svaki upis ide kroz `recordSet`
// (outbox, M6), a RSC osvežavanje, nesinhronizovane stavke iz outboxa i kasne potvrde sync-a se
// spajaju po `clientUpdatedAt` (LWW, kao server).

type LogMap = Record<string, SetLogView>

export const setKey = (itemId: string, setIndex: number) =>
  `${itemId}:${setIndex}`

function logsOf(day: TrackerDay): LogMap {
  const out: LogMap = {}
  for (const b of day.blocks)
    for (const it of b.items)
      for (const l of it.logs) out[setKey(it.id, l.setIndex)] = l
  return out
}

/** Spaja serije: `incoming` pobeđuje kad nije starija od lokalne (noviji `clientUpdatedAt`). */
function mergeLogs(local: LogMap, server: LogMap): LogMap {
  const out: LogMap = { ...local }
  for (const [k, s] of Object.entries(server)) {
    const l = local[k]
    if (!l || l.clientUpdatedAt <= s.clientUpdatedAt) out[k] = s
  }
  return out
}

/** Status dana bez servera (D44): preskočen ostaje dok nema čekirane serije. */
function localStatus(prev: DayStatus, done: number, total: number): DayStatus {
  if (prev === "preskocen" && done === 0) return prev
  return autoDayStatus(done, total) ?? prev
}

export interface SetChange {
  done: boolean
  actualReps?: number | null
  actualDurationSec?: number | null
}

interface TrackerContextValue {
  day: TrackerDay
  editable: boolean
  logs: LogMap
  status: DayStatus
  doneSets: number
  totalSets: number
  busy: boolean
  item(id: string): { item: TrackerItem; block: TrackerBlock } | null
  block(id: string): TrackerBlock | null
  record(itemId: string, setIndex: number, change: SetChange): void
  setSkipped(skipped: boolean): Promise<void>
}

const TrackerContext = createContext<TrackerContextValue | null>(null)

export function useDayTracker(): TrackerContextValue | null {
  return useContext(TrackerContext)
}

/** Čekirane serije za status dana (penalty serije se ne broje, D70-ui). */
function countDone(day: TrackerDay, logs: LogMap): number {
  let n = 0
  for (const b of day.blocks)
    for (const it of b.items) {
      if (it.optional) continue
      for (let i = 0; i < it.count; i++) if (logs[setKey(it.id, i)]?.done) n++
    }
  return n
}

/** Urađena ponavljanja serije (stvarni broj ili cilj). */
function repsOf(
  item: TrackerItem,
  setIndex: number,
  logs: LogMap
): number | null {
  const log = logs[setKey(item.id, setIndex)]
  return log?.actualReps ?? setTarget(item, setIndex).reps
}

export function DayTracker({
  day,
  children,
}: {
  day: TrackerDay
  children: ReactNode
}) {
  const timer = useTimer()
  const [logs, setLogs] = useState<LogMap>(() => logsOf(day))
  const [status, setStatus] = useState<DayStatus>(day.status)
  const [pending, setPending] = useState(0)
  const [skipping, setSkipping] = useState(false)
  const [prevDay, setPrevDay] = useState(day)
  const logsRef = useRef(logs)
  const seq = useRef(0)

  // Novi podaci sa servera (revalidacija posle akcije, navigacija): spoji po LWW.
  if (day !== prevDay) {
    setPrevDay(day)
    setLogs((l) => mergeLogs(l, logsOf(day)))
    if (pending === 0 && !skipping) setStatus(day.status)
  }

  useEffect(() => {
    logsRef.current = logs
  }, [logs])

  const index = useMemo(() => {
    const items = new Map<string, { item: TrackerItem; block: TrackerBlock }>()
    const blocks = new Map<string, TrackerBlock>()
    for (const b of day.blocks) {
      blocks.set(b.id, b)
      for (const it of b.items) items.set(it.id, { item: it, block: b })
    }
    return { items, blocks }
  }, [day])

  const totalSets = useMemo(
    () =>
      day.blocks.reduce(
        (s, b) =>
          s + b.items.reduce((t, i) => t + (i.optional ? 0 : i.count), 0),
        0
      ),
    [day]
  )

  /** Pauza posle čekirane serije (F6.1); krug superseta/kompleksa tek kad su sve stavke gotove. */
  const maybeStartRest = useCallback(
    (
      block: TrackerBlock,
      item: TrackerItem,
      setIndex: number,
      next: LogMap
    ) => {
      if (!timer || timer.emomActive()) return
      // Kaznena serija bez tajmera; TH/BH: izdržaj između delova, pauza posle serije (D70-ui).
      const after = afterSet(block, item, setIndex)
      if (after.type === "none") return
      if (countDone(day, next) >= totalSets) return // dan je gotov
      if (after.type === "hold") {
        timer.startRest({
          dayId: day.id,
          title: block.title,
          plan: {
            mode: "countdown",
            sec: after.sec,
            maxSec: null,
            upTo: false,
          },
          variant: "hold",
          note: [after.title, after.next].filter(Boolean).join(" · "),
        })
        return
      }
      const required = block.items.filter((it) => !it.optional)
      if (ROUND_BLOCK_KINDS.has(block.kind) && required.length > 1) {
        const roundDone = required.every(
          (it) => setIndex >= it.count || next[setKey(it.id, setIndex)]?.done
        )
        if (!roundDone) return
      }
      const ref =
        block.restKind === "po_ponavljanju"
          ? (block.items[perRepReferenceIndex(block.items)] ?? item)
          : item
      const reps = setIndex < ref.count ? repsOf(ref, setIndex, next) : null
      const plan = restPlan(block, { setIndex, reps })
      if (plan)
        timer.startRest({
          dayId: day.id,
          title: block.title,
          plan,
          note: restNote(block.meta),
        })
    },
    [timer, day, totalSets]
  )

  const record = useCallback(
    (itemId: string, setIndex: number, change: SetChange) => {
      const found = index.items.get(itemId)
      if (!found || !day.editable) return
      const { item, block } = found
      const key = setKey(itemId, setIndex)
      const previous = logsRef.current[key]
      const target = setTarget(item, setIndex)
      const handle = recordSet(
        {
          planItemId: itemId,
          setIndex,
          actualReps:
            target.durationSec === null ? (change.actualReps ?? null) : null,
          actualDurationSec:
            target.durationSec !== null
              ? (change.actualDurationSec ?? null)
              : null,
          done: change.done,
        },
        target.reps
      )
      const next = { ...logsRef.current, [key]: handle.optimistic }
      logsRef.current = next
      setLogs((l) => ({ ...l, [key]: handle.optimistic }))
      if (change.done && !previous?.done)
        maybeStartRest(block, item, setIndex, next)

      const mine = ++seq.current
      setPending((p) => p + 1)
      void handle.result.then((out) => {
        setPending((p) => p - 1)
        if (out.state === "saved") {
          const saved = { ...out.data.log }
          setLogs((l) => {
            const cur = l[key]
            return !cur || cur.clientUpdatedAt <= saved.clientUpdatedAt
              ? { ...l, [key]: saved }
              : l
          })
          if (mine === seq.current) setStatus(out.data.day.status)
        } else if (out.state === "queued") {
          // U outboxu (bez mreže): status dana računa se lokalno dok sync ne potvrdi.
          if (mine === seq.current)
            setStatus((s) =>
              localStatus(s, countDone(day, logsRef.current), totalSets)
            )
        } else if (out.state === "error") {
          toast.error(out.error)
          setLogs((l) => {
            if (l[key]?.clientId !== handle.optimistic.clientId) return l
            const copy = { ...l }
            if (previous) copy[key] = previous
            else delete copy[key]
            return copy
          })
        }
      })
    },
    [index, day, totalSets, maybeStartRest]
  )

  // Nesinhronizovane izmene iz outboxa (preživljavaju reload dok čekaju mrežu).
  useEffect(() => {
    if (!day.editable) return
    let cancelled = false
    void listOutbox()
      .then((items) => {
        if (cancelled) return
        const pendingLogs: LogMap = {}
        for (const it of items) {
          if (it.type !== "set_log") continue
          const found = index.items.get(it.payload.planItemId)
          if (!found) continue
          pendingLogs[setKey(it.payload.planItemId, it.payload.setIndex)] = {
            setIndex: it.payload.setIndex,
            targetReps: setTarget(found.item, it.payload.setIndex).reps,
            actualReps: it.payload.actualReps,
            actualDurationSec: it.payload.actualDurationSec,
            done: it.payload.done,
            clientId: it.clientId,
            clientUpdatedAt: it.clientUpdatedAt,
          }
        }
        if (Object.keys(pendingLogs).length === 0) return
        const next = mergeLogs(logsRef.current, pendingLogs)
        logsRef.current = next
        setLogs(next)
        setStatus((s) => localStatus(s, countDone(day, next), totalSets))
      })
      .catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [day, index, totalSets])

  // Kasne potvrde (sync ili akcija posle isteka vremena) i odbijene stavke.
  useEffect(() => {
    return onOfflineEvent((ev) => {
      if (ev.kind === "set_log") {
        if (!index.items.has(ev.log.planItemId)) return
        const key = setKey(ev.log.planItemId, ev.log.setIndex)
        setLogs((l) => {
          const cur = l[key]
          if (cur && cur.clientUpdatedAt > ev.log.clientUpdatedAt) return l
          const next = { ...l, [key]: ev.log }
          logsRef.current = next
          return next
        })
        if (ev.day.id === day.id) setStatus(ev.day.status)
      } else if (ev.kind === "rejected" && ev.type === "set_log") {
        setLogs((l) => {
          const entry = Object.entries(l).find(
            ([, v]) => v.clientId === ev.clientId
          )
          if (!entry) return l
          const next = { ...l }
          delete next[entry[0]]
          logsRef.current = next
          return next
        })
      }
    })
  }, [index, day.id])

  const setSkipped = useCallback(
    async (skipped: boolean) => {
      setSkipping(true)
      try {
        const res = await setDaySkippedAction({ planDayId: day.id, skipped })
        if (res.ok) setStatus(res.data.status)
        else toast.error(res.error)
      } catch {
        toast.error("Nema veze sa serverom. Pokušaj ponovo.")
      } finally {
        setSkipping(false)
      }
    },
    [day.id]
  )

  // EMOM tajmer čekira krugove kroz ovaj dan (optimistički prikaz).
  useEffect(() => {
    if (!timer || !day.editable) return
    return timer.registerRecorder(day.id, (sets, done) => {
      for (const s of sets) {
        // Već čekirana serija (možda sa izmenjenim brojem) se ne prepisuje.
        if (logsRef.current[setKey(s.planItemId, s.setIndex)]?.done === done)
          continue
        record(s.planItemId, s.setIndex, { done })
      }
    })
  }, [timer, day.id, day.editable, record])

  const value = useMemo<TrackerContextValue>(
    () => ({
      day,
      editable: day.editable,
      logs,
      status,
      doneSets: countDone(day, logs),
      totalSets,
      busy: pending > 0 || skipping,
      item: (id) => index.items.get(id) ?? null,
      block: (id) => index.blocks.get(id) ?? null,
      record,
      setSkipped,
    }),
    [day, logs, status, totalSets, pending, skipping, index, record, setSkipped]
  )

  return (
    <TrackerContext.Provider value={value}>{children}</TrackerContext.Provider>
  )
}

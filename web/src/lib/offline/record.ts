import {
  upsertPainLogAction,
  type PainLogActionResult,
} from "@/server/actions/pain"
import { upsertSetLogAction } from "@/server/actions/sets"
import type { UpsertSetLogResult } from "@/server/services/sets"
import type { SetLogView } from "@/server/services/plan-mapper"
import type { Arm, ElbowSide, PainMoment } from "@/lib/db/schema/enums"
import type { ExerciseCode } from "@/lib/engine/types"

import { hasIndexedDb } from "./db"
import { emitOfflineEvent, type OfflineEvent } from "./events"
import { putOutboxItem, removeOutboxItems } from "./outbox"
import { newPainItem, newSetItem, type OutboxItem } from "./outbox-core"
import { currentOfflineUser, getSyncClient, kickSync } from "./sync-client"
import { patchTodaySnapshot, setLastSyncAt } from "./today-cache"

// Jedini ulaz UI-ja za upis izvršenja (PRD F5, F7.7, F12; TECH §7). Svaka izmena dobija
// `clientId` (UUID v4) i `clientUpdatedAt`; server radi LWW upsert po prirodnom ključu (D45).
// M6 (D59): izmena se prvo upiše u IndexedDB outbox, pa se šalje server akcijom. Bez mreže,
// posle 8 s bez odgovora ili na 5xx ishod je `queued`, a sync klijent je kasnije šalje kroz
// `/api/sync`. Potvrđena ili odbijena izmena se briše iz outboxa.

/** Ishod upisa: potvrđen na serveru, u redu za slanje ili greška za korisnika. */
export type RecordOutcome<T> =
  | { state: "saved"; data: T }
  | { state: "queued" }
  | { state: "error"; error: string }

export interface RecordHandle<O, T> {
  /** Stanje koje UI prikazuje odmah (optimistički). */
  optimistic: O
  /** Ishod sa servera ili `queued` (outbox). */
  result: Promise<RecordOutcome<T>>
}

const NETWORK_ERROR = "Nema veze sa serverom. Pokušaj ponovo."
/** Posle ovoliko ms bez odgovora izmena je `queued` (odgovor se i dalje primenjuje kad stigne). */
export const ACTION_TIMEOUT_MS = 8000

function newClientId(): string {
  return crypto.randomUUID()
}

/** Monotono vreme izmene: dva brza upisa iste serije nikad nemaju isto vreme (LWW). */
let lastStamp = 0
function stamp(): string {
  const now = Math.max(Date.now(), lastStamp + 1)
  lastStamp = now
  return new Date(now).toISOString()
}

function online(): boolean {
  return typeof navigator === "undefined" || navigator.onLine !== false
}

async function store(item: OutboxItem): Promise<boolean> {
  if (!hasIndexedDb()) return false
  try {
    await putOutboxItem(item)
    void getSyncClient().refreshCount()
    return true
  } catch {
    return false
  }
}

async function forget(clientId: string): Promise<void> {
  try {
    await removeOutboxItems([clientId])
  } catch {
    // ignoriši; sync je idempotentan po `clientId`
  }
}

type ActionCall<T> = () => Promise<
  { ok: true; data: T } | { ok: false; error: string }
>

const TIMEOUT = Symbol("timeout")

/** Outbox → server akcija. `saved(data)` daje događaj za kasnu potvrdu (posle `queued`). */
async function deliver<T>(
  item: OutboxItem,
  call: ActionCall<T>,
  saved: (data: T) => OfflineEvent,
  afterSave?: (data: T) => Promise<void>
): Promise<RecordOutcome<T>> {
  const stored = await store(item)
  if (stored && !online()) {
    kickSync()
    return { state: "queued" }
  }

  let timedOut = false
  const attempt = (async (): Promise<RecordOutcome<T>> => {
    let res: Awaited<ReturnType<ActionCall<T>>>
    try {
      res = await call()
      if (!res || typeof res !== "object") throw new Error("Prazan odgovor")
    } catch {
      // Mreža ili 500: stavka ostaje u outboxu, sync je šalje kasnije (backoff).
      if (stored) {
        kickSync(1000)
        return { state: "queued" }
      }
      return { state: "error", error: NETWORK_ERROR }
    }
    if (stored) await forget(item.clientId)
    if (res.ok) {
      void setLastSyncAt()
      getSyncClient().setLastSyncAt(new Date().toISOString())
      if (afterSave) await afterSave(res.data).catch(() => undefined)
      if (timedOut) emitOfflineEvent(saved(res.data))
      if (stored) kickSync()
      return { state: "saved", data: res.data }
    }
    if (timedOut)
      emitOfflineEvent({
        kind: "rejected",
        clientId: item.clientId,
        type: item.type,
        error: res.error,
      })
    void getSyncClient().refreshCount()
    return { state: "error", error: res.error }
  })()

  if (!stored) return attempt
  let timer: ReturnType<typeof setTimeout> | undefined
  const first = await Promise.race([
    attempt,
    new Promise<typeof TIMEOUT>((resolve) => {
      timer = setTimeout(() => resolve(TIMEOUT), ACTION_TIMEOUT_MS)
    }),
  ])
  clearTimeout(timer)
  if (first === TIMEOUT) {
    timedOut = true
    return { state: "queued" }
  }
  return first
}

// ---------------------------------------------------------------------------
// Serije (F5.1–F5.3)
// ---------------------------------------------------------------------------

export interface RecordSetInput {
  planItemId: string
  setIndex: number
  /** Stvarni broj ponavljanja; null/izostavljeno = ciljni (F5.1). */
  actualReps?: number | null
  /** Stvarno trajanje (vremenska stavka). */
  actualDurationSec?: number | null
  done: boolean
}

export interface OptimisticSetLog extends SetLogView {
  planItemId: string
}

/** Čekiranje / izmena / poništavanje serije. */
export function recordSet(
  input: RecordSetInput,
  targetReps: number | null = null
): RecordHandle<OptimisticSetLog, UpsertSetLogResult> {
  const clientId = newClientId()
  const clientUpdatedAt = stamp()
  const optimistic: OptimisticSetLog = {
    planItemId: input.planItemId,
    setIndex: input.setIndex,
    targetReps,
    actualReps: input.actualReps ?? null,
    actualDurationSec: input.actualDurationSec ?? null,
    done: input.done,
    clientId,
    clientUpdatedAt,
  }
  const payload = {
    planItemId: input.planItemId,
    setIndex: input.setIndex,
    actualReps: input.actualReps ?? null,
    actualDurationSec: input.actualDurationSec ?? null,
    done: input.done,
  }
  const item = newSetItem(
    { clientId, clientUpdatedAt, userId: currentOfflineUser() },
    payload
  )
  const result = deliver<UpsertSetLogResult>(
    item,
    () => upsertSetLogAction({ ...payload, clientId, clientUpdatedAt }),
    (data) => ({
      kind: "set_log",
      clientId,
      status: data.status,
      log: data.log,
      day: data.day,
    }),
    (data) => patchTodaySnapshot(data.log, data.day)
  )
  return { optimistic, result }
}

// ---------------------------------------------------------------------------
// Bol (F7.7)
// ---------------------------------------------------------------------------

export interface RecordPainInput {
  planDayId: string
  moment: PainMoment
  arm: Arm
  side: ElbowSide
  score: number
  exerciseCode?: ExerciseCode | null
  note?: string | null
}

export interface OptimisticPainLog extends RecordPainInput {
  clientId: string
  clientUpdatedAt: string
}

/** Unos bola (tokom / sutradan); vraća i otvorene predloge faza posle upisa. */
export function recordPain(
  input: RecordPainInput
): RecordHandle<OptimisticPainLog, PainLogActionResult> {
  const clientId = newClientId()
  const clientUpdatedAt = stamp()
  const optimistic: OptimisticPainLog = { ...input, clientId, clientUpdatedAt }
  const payload = {
    planDayId: input.planDayId,
    moment: input.moment,
    arm: input.arm,
    side: input.side,
    score: input.score,
    exerciseCode: input.exerciseCode ?? null,
    note: input.note ?? null,
  }
  const item = newPainItem(
    { clientId, clientUpdatedAt, userId: currentOfflineUser() },
    payload
  )
  const result = deliver<PainLogActionResult>(
    item,
    () => upsertPainLogAction({ ...payload, clientId, clientUpdatedAt }),
    (data) => ({
      kind: "pain_log",
      clientId,
      status: data.status,
      log: data.log,
    })
  )
  return { optimistic, result }
}

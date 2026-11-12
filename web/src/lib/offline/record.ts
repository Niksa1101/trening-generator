import {
  upsertPainLogAction,
  type PainLogActionResult,
} from "@/server/actions/pain"
import { upsertSetLogAction } from "@/server/actions/sets"
import type { UpsertSetLogResult } from "@/server/services/sets"
import type { SetLogView } from "@/server/services/plan-mapper"
import type { Arm, ElbowSide, PainMoment } from "@/lib/db/schema/enums"
import type { ExerciseCode } from "@/lib/engine/types"

// Jedini ulaz UI-ja za upis izvršenja (PRD F5, F7.7; TECH §7). Svaka izmena dobija `clientId`
// (UUID v4) i `clientUpdatedAt`; server radi LWW upsert po prirodnom ključu (D45).
// M4: odmah poziva server akciju. M6: ista funkcija upisuje u IndexedDB outbox i šalje kroz
// `/api/sync` (ishod tada može biti `queued`), bez izmene komponenti.

/** Ishod upisa: potvrđen na serveru, u redu za slanje (M6) ili greška za korisnika. */
export type RecordOutcome<T> =
  | { state: "saved"; data: T }
  | { state: "queued" }
  | { state: "error"; error: string }

export interface RecordHandle<O, T> {
  /** Stanje koje UI prikazuje odmah (optimistički). */
  optimistic: O
  /** Ishod sa servera (ili iz outboxa u M6). */
  result: Promise<RecordOutcome<T>>
}

const NETWORK_ERROR = "Nema veze sa serverom. Pokušaj ponovo."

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

async function settle<T>(
  call: () => Promise<{ ok: true; data: T } | { ok: false; error: string }>
): Promise<RecordOutcome<T>> {
  try {
    const res = await call()
    return res.ok
      ? { state: "saved", data: res.data }
      : { state: "error", error: res.error }
  } catch {
    // Mreža ili 500: M6 ovde stavlja izmenu u outbox i vraća `queued`.
    return { state: "error", error: NETWORK_ERROR }
  }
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
  const result = settle(() =>
    upsertSetLogAction({
      planItemId: input.planItemId,
      setIndex: input.setIndex,
      actualReps: input.actualReps ?? null,
      actualDurationSec: input.actualDurationSec ?? null,
      done: input.done,
      clientId,
      clientUpdatedAt,
    })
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
  const result = settle(() =>
    upsertPainLogAction({
      ...input,
      exerciseCode: input.exerciseCode ?? null,
      note: input.note ?? null,
      clientId,
      clientUpdatedAt,
    })
  )
  return { optimistic, result }
}

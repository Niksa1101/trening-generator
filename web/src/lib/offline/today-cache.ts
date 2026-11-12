import type { PlanDayView } from "@/server/services/plan-mapper"
import type { DayStatusView, SetLogRecord } from "@/server/services/sets"
import type { TodayData } from "@/server/services/today"

import { SW_CACHE_HEADER } from "./constants"
import { getDb } from "./db"

// Kopija poslednjeg `/api/today` odgovora u IndexedDB-u (PRD F12: današnji i sutrašnji dan
// offline). Uspešni upisi serija je ažuriraju, pa offline prikaz ne gubi već poslate serije.

export interface TodayPayload extends TodayData {
  version: number
  generatedAt: string
}

export interface TodaySnapshot {
  userId: string | null
  /** Kada je snimak poslednji put ažuriran (klijentski sat, ISO). */
  savedAt: string
  payload: TodayPayload
}

const SNAPSHOT_KEY = "today"
const LAST_SYNC_KEY = "lastSyncAt"
export const TODAY_PAYLOAD_VERSION = 1

function isPayload(v: unknown): v is TodayPayload {
  if (!v || typeof v !== "object") return false
  const p = v as Partial<TodayPayload>
  return (
    p.version === TODAY_PAYLOAD_VERSION &&
    typeof p.today === "string" &&
    typeof p.tomorrow === "string" &&
    !!p.days &&
    typeof p.days === "object"
  )
}

export async function saveTodaySnapshot(
  userId: string | null,
  payload: TodayPayload,
  now = new Date()
): Promise<TodaySnapshot> {
  const snapshot: TodaySnapshot = {
    userId,
    savedAt: now.toISOString(),
    payload,
  }
  const db = await getDb()
  await db.put("kv", { key: SNAPSHOT_KEY, value: snapshot })
  return snapshot
}

/** Poslednji snimak; za drugog korisnika (deljen uređaj) vraća null. */
export async function loadTodaySnapshot(
  userId: string | null = null
): Promise<TodaySnapshot | null> {
  try {
    const db = await getDb()
    const rec = await db.get("kv", SNAPSHOT_KEY)
    const snap = rec?.value as TodaySnapshot | undefined
    if (!snap || !isPayload(snap.payload)) return null
    if (userId && snap.userId && snap.userId !== userId) return null
    return snap
  } catch {
    return null
  }
}

function patchDay(
  day: PlanDayView | null,
  log: SetLogRecord,
  status: DayStatusView | null
): boolean {
  if (!day) return false
  let changed = false
  if (status && status.id === day.id && day.status !== status.status) {
    day.status = status.status
    changed = true
  }
  for (const b of day.blocks)
    for (const it of b.items) {
      if (it.id !== log.planItemId) continue
      const i = it.logs.findIndex((l) => l.setIndex === log.setIndex)
      const cur = i >= 0 ? it.logs[i] : null
      if (cur && cur.clientUpdatedAt > log.clientUpdatedAt) return changed
      const next = {
        setIndex: log.setIndex,
        targetReps: log.targetReps,
        actualReps: log.actualReps,
        actualDurationSec: log.actualDurationSec,
        done: log.done,
        clientId: log.clientId,
        clientUpdatedAt: log.clientUpdatedAt,
      }
      if (i >= 0) it.logs[i] = next
      else it.logs.push(next)
      return true
    }
  return changed
}

/** Primeni potvrđenu seriju (i status dana) na snimak, ako je dan u njemu. */
export async function patchTodaySnapshot(
  log: SetLogRecord,
  day: DayStatusView | null,
  now = new Date()
): Promise<void> {
  try {
    const db = await getDb()
    const tx = db.transaction("kv", "readwrite")
    const rec = await tx.store.get(SNAPSHOT_KEY)
    const snap = rec?.value as TodaySnapshot | undefined
    if (snap && isPayload(snap.payload)) {
      const a = patchDay(snap.payload.days.today, log, day)
      const b = patchDay(snap.payload.days.tomorrow, log, day)
      if (a || b) {
        snap.savedAt = now.toISOString()
        await tx.store.put({ key: SNAPSHOT_KEY, value: snap })
      }
    }
    await tx.done
  } catch {
    // Snimak je pomoćni; greška ne sme da obori upis.
  }
}

export async function clearTodaySnapshot(): Promise<void> {
  const db = await getDb()
  await db.delete("kv", SNAPSHOT_KEY)
}

export async function setLastSyncAt(now = new Date()): Promise<void> {
  try {
    const db = await getDb()
    await db.put("kv", { key: LAST_SYNC_KEY, value: now.toISOString() })
  } catch {
    // ignoriši
  }
}

export async function getLastSyncAt(): Promise<string | null> {
  try {
    const db = await getDb()
    const rec = await db.get("kv", LAST_SYNC_KEY)
    return typeof rec?.value === "string" ? rec.value : null
  } catch {
    return null
  }
}

export type TodayFetchResult =
  | { status: "fresh"; payload: TodayPayload }
  | { status: "cached"; payload: TodayPayload | null }
  | { status: "auth" }
  | { status: "offline" }

/**
 * `GET /api/today`: sveže sa servera (snimak se čuva), iz SW keša (server nije odgovorio),
 * 401 (sesija istekla) ili bez mreže.
 */
export async function fetchToday(
  userId: string | null,
  fetchImpl: typeof fetch = fetch
): Promise<TodayFetchResult> {
  let res: Response
  try {
    res = await fetchImpl("/api/today", {
      credentials: "same-origin",
      headers: { accept: "application/json" },
    })
  } catch {
    return { status: "offline" }
  }
  if (res.status === 401) return { status: "auth" }
  if (!res.ok) return { status: "offline" }
  let body: unknown
  try {
    body = await res.json()
  } catch {
    return { status: "offline" }
  }
  if (!isPayload(body)) return { status: "offline" }
  if (res.headers.get(SW_CACHE_HEADER))
    return { status: "cached", payload: body }
  try {
    await saveTodaySnapshot(userId, body)
    await setLastSyncAt()
  } catch {
    // IndexedDB nedostupan: prikaz i dalje radi online.
  }
  return { status: "fresh", payload: body }
}

/** Dan iz snimka za lokalni datum: današnji, ili sutrašnji ako je snimak od juče. */
export function pickDays(
  payload: TodayPayload,
  localToday: string
): { today: PlanDayView | null; tomorrow: PlanDayView | null; known: boolean } {
  if (payload.today === localToday)
    return {
      today: payload.days.today,
      tomorrow: payload.days.tomorrow,
      known: true,
    }
  if (payload.tomorrow === localToday)
    return { today: payload.days.tomorrow, tomorrow: null, known: true }
  return { today: null, tomorrow: null, known: false }
}

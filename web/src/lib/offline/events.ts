import type { PainLogView } from "@/server/services/pain"
import type { DayStatusView, SetLogRecord } from "@/server/services/sets"

// Događaji offline sloja: stanje sa servera za stavke koje su potvrđene kasnije (sync ili akcija
// posle isteka vremena), i odbijene stavke. `DayTracker` ih primenjuje (LWW), indikator ih
// prikazuje kao grešku.

export type OfflineEvent =
  | {
      kind: "set_log"
      clientId: string
      status: "prihvaceno" | "zastarelo"
      log: SetLogRecord
      day: DayStatusView
    }
  | {
      kind: "pain_log"
      clientId: string
      status: "prihvaceno" | "zastarelo"
      log: PainLogView
    }
  | {
      kind: "rejected"
      clientId: string
      type: "set_log" | "pain_log" | null
      error: string
    }

type Listener = (event: OfflineEvent) => void
const listeners = new Set<Listener>()

export function onOfflineEvent(listener: Listener): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function emitOfflineEvent(event: OfflineEvent): void {
  for (const l of listeners) {
    try {
      l(event)
    } catch (error) {
      console.error("offline događaj:", error)
    }
  }
}

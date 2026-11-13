import { errorSummary } from "@/lib/security/log"
import { syncItemSchema, type SyncItemType } from "@/lib/validation/sync"

import { resolveContext, type ServiceContext } from "./context"
import { refreshPhaseProposals } from "./elbow"
import { ServiceError } from "./errors"
import { type PainLogView, upsertPainLog } from "./pain"
import { type DayStatusView, type SetLogRecord, upsertSetLog } from "./sets"

// Offline outbox (TECH §5, §7; PRD F12): stavke se obrađuju redom, svaka u svojoj transakciji.
// Loša stavka (validacija, vlasništvo, zatvoren ciklus) je `odbijeno` i ne obara ostale.
// Neočekivana greška (npr. baza nedostupna) se baca dalje: ceo zahtev je 500, klijent šalje ponovo,
// a već upisane stavke su idempotentne po `client_id`.

export type SyncStatus = "prihvaceno" | "zastarelo" | "odbijeno"

export interface SyncItemResult {
  /** `client_id` stavke kako je poslat (i neispravan, da ga klijent nađe u outboxu); null ako ga nema. */
  clientId: string | null
  type: SyncItemType | null
  status: SyncStatus
  /** Razlog odbijanja (srpski). */
  error?: string
  /** Stanje na serveru posle upisa (i kod `zastarelo`: noviji unos). */
  setLog?: SetLogRecord
  day?: DayStatusView
  painLog?: PainLogView
}

export interface SyncResult {
  results: SyncItemResult[]
}

function envelopeHint(raw: unknown): {
  clientId: string | null
  type: SyncItemType | null
} {
  if (!raw || typeof raw !== "object") return { clientId: null, type: null }
  const r = raw as Record<string, unknown>
  const clientId =
    typeof r.clientId === "string" && r.clientId.length <= 64
      ? r.clientId
      : null
  const type = r.type === "set_log" || r.type === "pain_log" ? r.type : null
  return { clientId, type }
}

/** Obrada outbox stavki korisnika; posle bol unosa osvežava predloge faza (F7.8). */
export async function processSync(
  userId: string,
  items: readonly unknown[],
  context?: ServiceContext
): Promise<SyncResult> {
  const ctx = resolveContext(context)
  const results: SyncItemResult[] = []
  const painCycles = new Set<string>()
  for (const raw of items) {
    const hint = envelopeHint(raw)
    const parsed = syncItemSchema.safeParse(raw)
    if (!parsed.success) {
      const issue = parsed.error.issues[0]
      results.push({
        ...hint,
        status: "odbijeno",
        error: issue
          ? `${issue.path.map(String).join(".") || "stavka"}: ${issue.message}`
          : "Neispravna stavka",
      })
      continue
    }
    const item = parsed.data
    try {
      if (item.type === "set_log") {
        const r = await upsertSetLog(
          userId,
          {
            ...item.payload,
            clientId: item.clientId,
            clientUpdatedAt: item.clientUpdatedAt,
          },
          ctx
        )
        results.push({
          clientId: item.clientId,
          type: item.type,
          status: r.status,
          setLog: r.log,
          day: r.day,
        })
      } else {
        const r = await upsertPainLog(
          userId,
          {
            ...item.payload,
            clientId: item.clientId,
            clientUpdatedAt: item.clientUpdatedAt,
          },
          ctx
        )
        if (r.status === "prihvaceno") painCycles.add(r.log.cycleId)
        results.push({
          clientId: item.clientId,
          type: item.type,
          status: r.status,
          painLog: r.log,
        })
      }
    } catch (error) {
      if (!(error instanceof ServiceError)) throw error
      results.push({
        clientId: item.clientId,
        type: item.type,
        status: "odbijeno",
        error: error.message,
      })
    }
  }
  for (const cycleId of painCycles) {
    try {
      await refreshPhaseProposals(userId, cycleId, undefined, ctx)
    } catch (error) {
      // Predlog se računa i pri sledećem otvaranju /lakat; sync ne pada zbog njega.
      console.error(
        "osvežavanje predloga faze nije uspelo:",
        errorSummary(error)
      )
    }
  }
  return { results }
}

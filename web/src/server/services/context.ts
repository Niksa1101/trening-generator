import { db as defaultDb, type Db } from "@/lib/db"
import { todayIso } from "@/lib/format/date"
import type { RequestMeta } from "@/lib/security/request-meta"

// Zavisnosti servisa: baza (testovi daju `trening_test`), trenutak (determinizam u testovima) i
// IP/UA zahteva za audit. Akcije ih ne moraju zadati.

export interface ServiceContext {
  db?: Db
  now?: Date
  /** Dan u Europe/Belgrade (`YYYY-MM-DD`); podrazumevano iz `now`. */
  today?: string
  meta?: RequestMeta
}

export interface ResolvedContext {
  db: Db
  now: Date
  today: string
  meta: RequestMeta
}

export function resolveContext(ctx: ServiceContext = {}): ResolvedContext {
  const now = ctx.now ?? new Date()
  return {
    db: ctx.db ?? defaultDb,
    now,
    today: ctx.today ?? todayIso(now),
    meta: ctx.meta ?? { ip: null, userAgent: null },
  }
}

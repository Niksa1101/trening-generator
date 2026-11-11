import { z } from "zod"

import { painLogPayloadSchema } from "./pain"
import { clientTimestampSchema, setLogPayloadSchema, uuidSchema } from "./sets"

// Offline outbox (TECH §5, §7; PRD F12): `POST /api/sync` prima niz stavki. Omotač se validira
// celo (400 ako ne valja), a svaka stavka posebno (loša stavka je "odbijeno", ostale se upisuju).

/** Najviše stavki po zahtevu (klijent šalje u delovima). */
export const SYNC_MAX_ITEMS = 200
/** Najveće telo zahteva (bajtova): 200 stavki × ~2.5 KB (beleška ≤ 2000 znakova). */
export const SYNC_MAX_BODY_BYTES = 512 * 1024

export const SYNC_ITEM_TYPES = ["set_log", "pain_log"] as const
export type SyncItemType = (typeof SYNC_ITEM_TYPES)[number]

/** Omotač: `{ items: [...] }`; stavke su ovde još nepoznatog oblika. */
export const syncEnvelopeSchema = z.object({
  items: z
    .array(z.unknown())
    .max(SYNC_MAX_ITEMS, `Najviše ${SYNC_MAX_ITEMS} stavki po zahtevu`),
})

const base = {
  clientId: uuidSchema,
  clientUpdatedAt: clientTimestampSchema,
}

export const syncItemSchema = z.discriminatedUnion("type", [
  z.object({
    type: z.literal("set_log"),
    ...base,
    payload: setLogPayloadSchema,
  }),
  z.object({
    type: z.literal("pain_log"),
    ...base,
    payload: painLogPayloadSchema,
  }),
])
export type SyncItem = z.output<typeof syncItemSchema>
export type SyncItemInput = z.input<typeof syncItemSchema>

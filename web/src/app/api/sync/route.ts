import { requireApiUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import { readJsonBody } from "@/lib/security/body"
import { HttpError, httpErrorResponse } from "@/lib/security/http-error"
import { requestMeta } from "@/lib/security/request-meta"
import { assertSameOrigin } from "@/lib/security/same-origin"
import { SYNC_MAX_BODY_BYTES, syncEnvelopeSchema } from "@/lib/validation/sync"
import { processSync } from "@/server/services/sync"

// POST /api/sync (TECH §5, §7; PRD F12): offline outbox (`set_log`, `pain_log`).
// Zahtev: `{ items: [{ type, clientId, clientUpdatedAt, payload }] }` (najviše 200 stavki, 512 KB).
// Odgovor 200: `{ version: 1, results: [{ clientId, type, status, error?, setLog?, day?, painLog? }] }`,
// `status` = `prihvaceno` | `zastarelo` | `odbijeno` (klijent u sva tri slučaja briše stavku iz
// outboxa). 400/413/415 za loš omotač, 401/403/429 kao ostali handleri, 500 = pošalji ponovo.

const SYNC_PAYLOAD_VERSION = 1

export async function POST(request: Request): Promise<Response> {
  try {
    assertSameOrigin(request)
    const { user } = await requireApiUser(request)
    await enforceRateLimit("sync", user.id)
    const body = await readJsonBody(request, SYNC_MAX_BODY_BYTES)
    const envelope = syncEnvelopeSchema.safeParse(body)
    if (!envelope.success) {
      throw new HttpError(
        400,
        envelope.error.issues[0]?.message ?? "Neispravan zahtev"
      )
    }
    const { results } = await processSync(user.id, envelope.data.items, {
      meta: requestMeta(request.headers),
    })
    return Response.json(
      { version: SYNC_PAYLOAD_VERSION, results },
      { headers: { "Cache-Control": "no-store" } }
    )
  } catch (error) {
    return httpErrorResponse(error)
  }
}

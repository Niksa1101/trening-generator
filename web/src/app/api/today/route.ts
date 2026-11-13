import { requireApiUser } from "@/lib/auth/require-user"
import { enforceRateLimit } from "@/lib/ratelimit"
import { httpErrorResponse } from "@/lib/security/http-error"
import { assertNotCrossSite } from "@/lib/security/same-origin"
import { getToday } from "@/server/services/today"

// GET /api/today (TECH §5, DB §5.1): današnji i sutrašnji dan iz sačuvanog plana, za "Danas" i
// offline keš (M6). Ništa se ne računa. Odgovor je privatan i ne kešira se u HTTP kešu.
// GET bez `Origin`-a je normalan za isti origin; zabranjen je cross-site zahtev (`Sec-Fetch-Site`)
// ili `Origin` drugog sajta (`assertNotCrossSite`).

/** Verzija oblika odgovora (offline keš u SW-u odbacuje nepoznatu verziju). */
const TODAY_PAYLOAD_VERSION = 1

export async function GET(request: Request): Promise<Response> {
  try {
    assertNotCrossSite(request)
    const { user } = await requireApiUser(request)
    await enforceRateLimit("actions", user.id)
    const data = await getToday(user.id)
    return Response.json(
      {
        version: TODAY_PAYLOAD_VERSION,
        generatedAt: new Date().toISOString(),
        ...data,
      },
      { headers: { "Cache-Control": "private, no-store" } }
    )
  } catch (error) {
    return httpErrorResponse(error)
  }
}

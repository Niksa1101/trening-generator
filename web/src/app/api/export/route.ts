import { requireApiUser } from "@/lib/auth/require-user"
import { todayIso } from "@/lib/format/date"
import { enforceRateLimit } from "@/lib/ratelimit"
import { httpErrorResponse } from "@/lib/security/http-error"
import { requestMeta } from "@/lib/security/request-meta"
import { assertNotCrossSite } from "@/lib/security/same-origin"
import { exportUserData } from "@/server/services/export"

// GET /api/export (PRD F10, TECH §6.9): JSON svih podataka korisnika bez tajni, kao prilog.
// Limiter `export` (5 / h), audit `izvoz`.

export async function GET(request: Request): Promise<Response> {
  try {
    assertNotCrossSite(request)
    const { user } = await requireApiUser(request)
    await enforceRateLimit("export", user.id)
    const data = await exportUserData(user.id, {
      meta: requestMeta(request.headers),
    })
    const filename = `trening-izvoz-${todayIso()}.json`
    return new Response(JSON.stringify(data, null, 2), {
      headers: {
        "Content-Type": "application/json; charset=utf-8",
        "Content-Disposition": `attachment; filename="${filename}"`,
        "Cache-Control": "private, no-store",
        "X-Content-Type-Options": "nosniff",
      },
    })
  } catch (error) {
    return httpErrorResponse(error)
  }
}

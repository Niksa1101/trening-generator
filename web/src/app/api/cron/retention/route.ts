import { CRON_SECRET_MIN_LENGTH, isAuthorizedCron } from "@/lib/security/cron"
import { HttpError, httpErrorResponse } from "@/lib/security/http-error"
import { runRetention } from "@/server/services/retention"

// GET /api/cron/retention (DB §7): briše `audit_log` starije od 12 meseci i `login_lockout` bez
// neuspeha 30 dana. Zaštita: `Authorization: Bearer <CRON_SECRET>`; bez podešene tajne ruta je
// isključena (503).

export async function GET(request: Request): Promise<Response> {
  try {
    const secret = process.env.CRON_SECRET
    if (!secret || secret.length < CRON_SECRET_MIN_LENGTH) {
      throw new HttpError(503, "Cron nije podešen")
    }
    if (!isAuthorizedCron(request.headers.get("authorization"), secret)) {
      throw new HttpError(401, "Nije dozvoljeno")
    }
    const result = await runRetention()
    return Response.json(result, { headers: { "Cache-Control": "no-store" } })
  } catch (error) {
    return httpErrorResponse(error)
  }
}

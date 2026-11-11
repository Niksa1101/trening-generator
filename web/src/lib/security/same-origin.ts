import { HttpError } from "./http-error"

// CSRF za route handlere sa POST-om (TECH.md §6.6). Server akcije imaju Next proveru, Better Auth svoju.

function allowedOrigins(request: Request): Set<string> {
  const origins = new Set<string>()
  const configured = process.env.BETTER_AUTH_URL
  if (configured) origins.add(new URL(configured).origin)
  // Isti host kao zahtev (preview deploymenti, lokalni port), kao Next provera server akcija.
  const host =
    request.headers.get("x-forwarded-host")?.split(",")[0]?.trim() ??
    request.headers.get("host")
  if (host) {
    const proto =
      request.headers.get("x-forwarded-proto")?.split(",")[0]?.trim() ??
      new URL(request.url).protocol.replace(":", "")
    origins.add(`${proto}://${host}`)
  }
  return origins
}

/** Da li zahtev dolazi sa istog origin-a (`Origin` obavezan, `Sec-Fetch-Site` ako postoji). */
export function isSameOrigin(request: Request): boolean {
  const site = request.headers.get("sec-fetch-site")
  if (site && site !== "same-origin" && site !== "none") return false
  const origin = request.headers.get("origin")
  if (!origin || origin === "null") return false
  return allowedOrigins(request).has(origin)
}

/** Baca 403 `HttpError` ako zahtev nije sa istog origin-a. */
export function assertSameOrigin(request: Request): void {
  if (!isSameOrigin(request)) throw new HttpError(403, "Zabranjen zahtev")
}

/**
 * GET route handleri: zahtev bez `Origin`-a je normalan za isti origin; zabranjen je samo
 * cross-site zahtev (`Sec-Fetch-Site`) ili `Origin` drugog sajta.
 */
export function assertNotCrossSite(request: Request): void {
  if (request.headers.get("sec-fetch-site") === "cross-site") {
    throw new HttpError(403, "Zabranjen zahtev")
  }
  if (request.headers.get("origin")) assertSameOrigin(request)
}

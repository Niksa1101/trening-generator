import { getSessionCookie } from "better-auth/cookies"
import { NextResponse, type NextRequest } from "next/server"

import { buildCsp, generateNonce } from "@/lib/security/csp"

// Next 16 proxy (ranije middleware.ts), TECH.md §6.4–6.5:
// 1) optimistička provera session cookie-ja → /login (prava provera je requireUser()),
// 2) CSP nonce po zahtevu; Next ga čita iz request headera i dodaje na svoje skripte.

// `/offline`: fallback service worker-a (bez podataka korisnika, plan čita iz IndexedDB-a).
const PUBLIC_PATHS = new Set(["/login", "/login/2fa", "/offline"])

export function proxy(request: NextRequest) {
  const { pathname } = request.nextUrl

  if (!PUBLIC_PATHS.has(pathname)) {
    const token = getSessionCookie(request, { cookiePrefix: "tg" })
    if (!token) {
      const url = request.nextUrl.clone()
      url.pathname = "/login"
      url.search = ""
      return NextResponse.redirect(url)
    }
  }

  const nonce = generateNonce()
  const csp = buildCsp({ nonce, isDev: process.env.NODE_ENV === "development" })

  const requestHeaders = new Headers(request.headers)
  requestHeaders.set("x-nonce", nonce)
  requestHeaders.set("Content-Security-Policy", csp)

  const response = NextResponse.next({ request: { headers: requestHeaders } })
  response.headers.set("Content-Security-Policy", csp)
  return response
}

export const config = {
  matcher: [
    {
      // Sve osim API-ja, Next statičkih fajlova i fajlova sa ekstenzijom (ikone, manifest, sw.js).
      source: "/((?!api|_next/static|_next/image|.*\\.[a-zA-Z0-9]+$).*)",
      missing: [
        { type: "header", key: "next-router-prefetch" },
        { type: "header", key: "purpose", value: "prefetch" },
      ],
    },
  ],
}

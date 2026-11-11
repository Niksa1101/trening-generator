// Content-Security-Policy i ostali security headeri (TECH.md §6.5).
// CSP sa nonce-om pravi proxy po zahtevu; statični headeri idu kroz `next.config` `headers()`.

export interface CspOptions {
  nonce: string
  /** `next dev`: React/Next koriste `eval` za debug stack-ove, HMR ide preko WebSocket-a. */
  isDev?: boolean
}

/** CSP po TECH §6.5. U dev modu dodaje `'unsafe-eval'` (script-src) i `ws:` (connect-src). */
export function buildCsp({ nonce, isDev = false }: CspOptions): string {
  if (!/^[A-Za-z0-9+/=_-]+$/.test(nonce)) {
    throw new Error("Neispravan CSP nonce")
  }
  const directives: Record<string, string[]> = {
    "default-src": ["'self'"],
    "script-src": [
      "'self'",
      `'nonce-${nonce}'`,
      "'strict-dynamic'",
      ...(isDev ? ["'unsafe-eval'"] : []),
    ],
    "style-src": ["'self'", "'unsafe-inline'"],
    "img-src": ["'self'", "data:", "blob:"],
    "font-src": ["'self'"],
    "connect-src": ["'self'", ...(isDev ? ["ws:"] : [])],
    "worker-src": ["'self'"],
    "manifest-src": ["'self'"],
    "frame-ancestors": ["'none'"],
    "base-uri": ["'self'"],
    "form-action": ["'self'"],
    "object-src": ["'none'"],
  }
  return Object.entries(directives)
    .map(([name, values]) => `${name} ${values.join(" ")}`)
    .join("; ")
}

/** Nonce: 128 bita iz Web Crypto, base64 (radi i u proxy-ju i u Node-u). */
export function generateNonce(): string {
  const bytes = new Uint8Array(16)
  crypto.getRandomValues(bytes)
  let binary = ""
  for (const b of bytes) binary += String.fromCharCode(b)
  return btoa(binary)
}

export interface Header {
  key: string
  value: string
}

/** Statični headeri za sve rute. HSTS samo u produkciji (lokalno je http). */
export function staticSecurityHeaders(isProduction: boolean): Header[] {
  return [
    ...(isProduction
      ? [
          {
            key: "Strict-Transport-Security",
            value: "max-age=63072000; includeSubDomains; preload",
          },
        ]
      : []),
    { key: "X-Content-Type-Options", value: "nosniff" },
    { key: "X-Frame-Options", value: "DENY" },
    { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
    {
      key: "Permissions-Policy",
      value: "camera=(), microphone=(), geolocation=(), payment=()",
    },
    { key: "Cross-Origin-Opener-Policy", value: "same-origin" },
  ]
}

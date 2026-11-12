import { withSerwist } from "@serwist/turbopack"
import type { NextConfig } from "next"

import { staticSecurityHeaders } from "./src/lib/security/csp"

const nextConfig: NextConfig = {
  poweredByHeader: false,
  // TECH.md §6.5. CSP (sa nonce-om) postavlja src/proxy.ts po zahtevu.
  async headers() {
    return [
      {
        source: "/:path*",
        headers: staticSecurityHeaders(process.env.NODE_ENV === "production"),
      },
      {
        // Service worker (D58): uvek proveri novu verziju; sopstveni CSP (nema HTML-a ni nonce-a).
        source: "/serwist/:path*",
        headers: [
          {
            key: "Cache-Control",
            value: "no-cache, no-store, must-revalidate",
          },
          {
            key: "Content-Security-Policy",
            value:
              "default-src 'self'; script-src 'self'; connect-src 'self'; object-src 'none'",
          },
        ],
      },
    ]
  },
}

// `withSerwist` samo dodaje esbuild u `serverExternalPackages` (gradi SW u route handleru).
export default withSerwist(nextConfig)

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
    ]
  },
}

export default nextConfig

import { describe, expect, it } from "vitest"

import {
  buildCsp,
  generateNonce,
  staticSecurityHeaders,
} from "@/lib/security/csp"
import { getClientIp, getUserAgent } from "@/lib/security/request-meta"
import { isSameOrigin } from "@/lib/security/same-origin"

function directives(csp: string): Map<string, string[]> {
  return new Map(
    csp.split("; ").map((d) => {
      const [name, ...values] = d.split(" ")
      return [name!, values]
    })
  )
}

describe("buildCsp (TECH.md §6.5)", () => {
  it("produkcija: tačna politika iz TECH-a sa nonce-om", () => {
    const csp = buildCsp({ nonce: "abc123==" })
    const d = directives(csp)
    expect(d.get("default-src")).toEqual(["'self'"])
    expect(d.get("script-src")).toEqual([
      "'self'",
      "'nonce-abc123=='",
      "'strict-dynamic'",
    ])
    expect(d.get("style-src")).toEqual(["'self'", "'unsafe-inline'"])
    expect(d.get("img-src")).toEqual(["'self'", "data:", "blob:"])
    expect(d.get("connect-src")).toEqual(["'self'"])
    expect(d.get("worker-src")).toEqual(["'self'"])
    expect(d.get("manifest-src")).toEqual(["'self'"])
    expect(d.get("frame-ancestors")).toEqual(["'none'"])
    expect(d.get("base-uri")).toEqual(["'self'"])
    expect(d.get("form-action")).toEqual(["'self'"])
    expect(d.get("object-src")).toEqual(["'none'"])
    expect(csp).not.toContain("unsafe-eval")
  })

  it("dev: 'unsafe-eval' i ws: samo u dev modu", () => {
    const d = directives(buildCsp({ nonce: "n", isDev: true }))
    expect(d.get("script-src")).toContain("'unsafe-eval'")
    expect(d.get("connect-src")).toContain("ws:")
  })

  it("odbija nonce koji bi mogao da ubaci direktivu", () => {
    expect(() => buildCsp({ nonce: "x'; script-src *" })).toThrow()
  })

  it("nonce je nasumičan base64 od 16 bajtova", () => {
    const a = generateNonce()
    expect(a).toMatch(/^[A-Za-z0-9+/]{22}==$/)
    expect(generateNonce()).not.toBe(a)
  })

  it("statični headeri: HSTS samo u produkciji", () => {
    const prod = staticSecurityHeaders(true).map((h) => h.key)
    expect(prod).toEqual([
      "Strict-Transport-Security",
      "X-Content-Type-Options",
      "X-Frame-Options",
      "Referrer-Policy",
      "Permissions-Policy",
      "Cross-Origin-Opener-Policy",
    ])
    expect(staticSecurityHeaders(false).map((h) => h.key)).not.toContain(
      "Strict-Transport-Security"
    )
  })
})

describe("request-meta", () => {
  it("prvi IP iz x-forwarded-for, nevalidno → null", () => {
    expect(
      getClientIp(new Headers({ "x-forwarded-for": "198.51.100.2, 10.0.0.1" }))
    ).toBe("198.51.100.2")
    expect(getClientIp(new Headers({ "x-forwarded-for": "::1" }))).toBe("::1")
    expect(
      getClientIp(new Headers({ "x-forwarded-for": "nije-ip" }))
    ).toBeNull()
    expect(getClientIp(new Headers())).toBeNull()
  })

  it("UA skraćen na 512", () => {
    expect(
      getUserAgent(new Headers({ "user-agent": "x".repeat(600) }))
    ).toHaveLength(512)
  })
})

describe("isSameOrigin (TECH.md §6.6)", () => {
  const req = (headers: Record<string, string>) =>
    new Request("http://localhost:3000/api/sync", { method: "POST", headers })

  it("isti host prolazi", () => {
    expect(
      isSameOrigin(
        req({ host: "localhost:3000", origin: "http://localhost:3000" })
      )
    ).toBe(true)
  })

  it("drugi origin, bez Origin-a ili cross-site → odbijeno", () => {
    expect(
      isSameOrigin(
        req({ host: "localhost:3000", origin: "https://evil.example" })
      )
    ).toBe(false)
    expect(isSameOrigin(req({ host: "localhost:3000" }))).toBe(false)
    expect(
      isSameOrigin(
        req({
          host: "localhost:3000",
          origin: "http://localhost:3000",
          "sec-fetch-site": "cross-site",
        })
      )
    ).toBe(false)
  })
})

import { describe, expect, it } from "vitest"

import { isAuthorizedCron } from "@/lib/security/cron"

describe("cron Bearer zaštita", () => {
  const secret = "a".repeat(32)
  it("prihvata samo tačan Bearer token", () => {
    expect(isAuthorizedCron(`Bearer ${secret}`, secret)).toBe(true)
    expect(isAuthorizedCron(`Bearer ${secret}x`, secret)).toBe(false)
    expect(isAuthorizedCron(secret, secret)).toBe(false)
    expect(isAuthorizedCron(null, secret)).toBe(false)
  })
  it("bez tajne (ili prekratke) ništa nije dozvoljeno", () => {
    expect(isAuthorizedCron("Bearer ", undefined)).toBe(false)
    expect(isAuthorizedCron("Bearer kratko", "kratko")).toBe(false)
  })
})

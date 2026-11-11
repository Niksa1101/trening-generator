import { describe, expect, it } from "vitest"

import { base32Decode, hotp, totp } from "../helpers/totp"

describe("TOTP helper (RFC 4226/6238 vektori)", () => {
  const key = Buffer.from("12345678901234567890")

  it("HOTP RFC 4226 dodatak D", () => {
    expect([0, 1, 2, 9].map((c) => hotp(key, c))).toEqual([
      "755224",
      "287082",
      "359152",
      "520489",
    ])
  })

  it("TOTP RFC 6238 (SHA-1, 8 cifara)", () => {
    // base32("12345678901234567890")
    const secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
    expect(base32Decode(secret).equals(key)).toBe(true)
    expect(totp(secret, 59_000, 8)).toBe("94287082")
    expect(totp(secret, 1_111_111_109_000, 8)).toBe("07081804")
    expect(totp(secret, 59_000)).toBe("287082")
  })
})

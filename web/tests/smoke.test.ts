import { describe, expect, it } from "vitest"

import { isLocalDatabaseUrl } from "@/lib/db"

describe("smoke", () => {
  it("alias @/ radi i lokalni host bira node-postgres", () => {
    expect(isLocalDatabaseUrl("postgres://u:p@localhost:5433/trening")).toBe(
      true
    )
    expect(isLocalDatabaseUrl("postgres://u:p@127.0.0.1:5433/trening")).toBe(
      true
    )
    expect(
      isLocalDatabaseUrl("postgres://u:p@ep-x.eu-central-1.aws.neon.tech/db")
    ).toBe(false)
  })
})

import { afterAll, beforeAll, beforeEach, describe, expect, it } from "vitest"

import { auditLog, user } from "@/lib/db/schema"
import { auditOrThrow } from "@/lib/security/audit"
import { requestMeta } from "@/lib/security/request-meta"

import {
  connectTestDb,
  migrateTestDb,
  testDatabaseUrl,
  truncateAll,
  type TestDbHandle,
} from "../helpers/db"

describe.skipIf(!testDatabaseUrl)("audit_log (integracija)", () => {
  let handle: TestDbHandle

  beforeAll(async () => {
    handle = connectTestDb()
    await migrateTestDb(handle.db)
  })

  afterAll(async () => {
    await truncateAll(handle.db)
    await handle.close()
  })

  beforeEach(async () => {
    await truncateAll(handle.db)
  })

  it("upisuje događaj sa IP-om, skraćenim UA i metadata bez tajni", async () => {
    await handle.db.insert(user).values({
      id: "u1",
      name: "Test",
      email: "test@local.invalid",
      username: "test",
    })
    const headers = new Headers({
      "x-forwarded-for": "203.0.113.7, 10.0.0.1",
      "user-agent": "A".repeat(900),
    })

    await auditOrThrow(
      "login_neuspeh",
      {
        userId: "u1",
        usernameKey: "test",
        ...requestMeta(headers),
        metadata: {
          step: "lozinka",
          password: "tajna-lozinka",
          code: "123456",
          nested: { sessionToken: "x", status: 401 },
        },
      },
      handle.db
    )

    const rows = await handle.db.select().from(auditLog)
    expect(rows).toHaveLength(1)
    const row = rows[0]!
    expect(row.event).toBe("login_neuspeh")
    expect(row.userId).toBe("u1")
    expect(row.usernameKey).toBe("test")
    expect(row.ip).toBe("203.0.113.7")
    expect(row.userAgent).toHaveLength(512)
    expect(row.metadata).toEqual({ step: "lozinka", nested: { status: 401 } })
    expect(JSON.stringify(row.metadata)).not.toContain("tajna")
  })

  it("radi i bez korisnika i bez zaglavlja (nepostojeći nalog)", async () => {
    await auditOrThrow("login_zakljucan", { usernameKey: "nema-ga" }, handle.db)
    const [row] = await handle.db.select().from(auditLog)
    expect(row).toMatchObject({
      event: "login_zakljucan",
      userId: null,
      usernameKey: "nema-ga",
      ip: null,
      userAgent: null,
      metadata: {},
    })
  })
})

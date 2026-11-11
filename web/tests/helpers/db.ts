import { fileURLToPath } from "node:url"

import { config } from "dotenv"
import { sql } from "drizzle-orm"
import { drizzle, type NodePgDatabase } from "drizzle-orm/node-postgres"
import { migrate } from "drizzle-orm/node-postgres/migrator"
import { Pool } from "pg"

import { isLocalDatabaseUrl } from "@/lib/db"
import * as schema from "@/lib/db/schema"

// Test baza za integracione testove (docker compose: `trening_test`, env `DATABASE_URL_TEST`).
// Testovi u istoj bazi dele stanje: integracioni fajlovi se ne pokreću paralelno (vidi DECISIONS).

config({ path: [".env.local", ".env"], quiet: true })

const MIGRATIONS_FOLDER = fileURLToPath(
  new URL("../../drizzle", import.meta.url)
)

export type TestDb = NodePgDatabase<typeof schema>

export interface TestDbHandle {
  db: TestDb
  close: () => Promise<void>
}

/** URL test baze ili `undefined` (tada se integracioni testovi preskaču). */
export const testDatabaseUrl: string | undefined = process.env.DATABASE_URL_TEST

/** Konekcija na test bazu. Odbija ne-lokalni host da TRUNCATE nikad ne pogodi pravu bazu. */
export function connectTestDb(): TestDbHandle {
  const url = testDatabaseUrl
  if (!url) throw new Error("DATABASE_URL_TEST nije postavljen")
  if (!isLocalDatabaseUrl(url)) {
    throw new Error("DATABASE_URL_TEST mora biti lokalna baza (localhost)")
  }
  const pool = new Pool({ connectionString: url, max: 4 })
  const db = drizzle({ client: pool, schema, casing: "snake_case" })
  return { db, close: () => pool.end() }
}

/** Primeni migracije iz `drizzle/` (idempotentno). */
export async function migrateTestDb(db: TestDb): Promise<void> {
  await migrate(db, { migrationsFolder: MIGRATIONS_FOLDER })
}

/** Isprazni sve tabele u `public` šemi (TRUNCATE ... CASCADE), migracije ostaju. */
export async function truncateAll(db: TestDb): Promise<void> {
  const result = await db.execute<{ tablename: string }>(
    sql`SELECT tablename FROM pg_tables WHERE schemaname = 'public'`
  )
  const tables = result.rows.map((r) => `"public"."${r.tablename}"`)
  if (tables.length === 0) return
  await db.execute(
    sql.raw(`TRUNCATE TABLE ${tables.join(", ")} RESTART IDENTITY CASCADE`)
  )
}

/** Postgres greška iz Drizzle izuzetka (`DrizzleQueryError.cause`). */
export function pgError(
  error: unknown
): { code?: string; constraint?: string } | undefined {
  let current: unknown = error
  while (current && typeof current === "object") {
    if ("code" in current && typeof current.code === "string") {
      return current as { code?: string; constraint?: string }
    }
    current = "cause" in current ? current.cause : undefined
  }
  return undefined
}

/** Očekuj da promise padne na datom constraint-u; vraća Postgres kod greške. */
export async function expectConstraintViolation(
  promise: Promise<unknown>,
  constraint: string
): Promise<string | undefined> {
  try {
    await promise
  } catch (error) {
    const pg = pgError(error)
    if (pg?.constraint !== constraint) throw error
    return pg.code
  }
  throw new Error(`Očekivano kršenje ograničenja ${constraint}, upit je prošao`)
}

import { Pool as NeonPool } from "@neondatabase/serverless"
import type { ExtractTablesWithRelations } from "drizzle-orm"
import { drizzle as drizzleNeon } from "drizzle-orm/neon-serverless"
import { drizzle as drizzleNodePg } from "drizzle-orm/node-postgres"
import type {
  PgDatabase,
  PgQueryResultHKT,
  PgTransaction,
} from "drizzle-orm/pg-core"
import { Pool as PgPool } from "pg"

import * as schema from "./schema"

export type Schema = typeof schema

/** Zajednički tip za oba drivera; servisi primaju `Db` (i `Tx`, jer je `Tx` podtip). */
export type Db = PgDatabase<PgQueryResultHKT, Schema>
export type Tx = PgTransaction<
  PgQueryResultHKT,
  Schema,
  ExtractTablesWithRelations<Schema>
>

const LOCAL_HOSTS = new Set(["localhost", "127.0.0.1", "::1", "[::1]"])

/** Lokalni Postgres (docker compose) ide preko `pg`, sve ostalo (Neon) preko WebSocket Pool-a. */
export function isLocalDatabaseUrl(url: string): boolean {
  return LOCAL_HOSTS.has(new URL(url).hostname)
}

export interface DbHandle {
  db: Db
  close: () => Promise<void>
}

/** Pravi novu konekciju (npr. za testove nad `DATABASE_URL_TEST` ili skripte). */
export function createDb(url: string): DbHandle {
  if (isLocalDatabaseUrl(url)) {
    const pool = new PgPool({ connectionString: url })
    const db = drizzleNodePg({ client: pool, schema, casing: "snake_case" })
    return { db, close: () => pool.end() }
  }
  // neon-serverless Pool podržava interaktivne transakcije (DB.md §5.2), za razliku od neon-http.
  const pool = new NeonPool({ connectionString: url })
  const db = drizzleNeon({ client: pool, schema, casing: "snake_case" })
  return { db, close: () => pool.end() }
}

function requireDatabaseUrl(): string {
  const url = process.env.DATABASE_URL
  if (!url) throw new Error("DATABASE_URL nije postavljen")
  return url
}

// Jedan pool po procesu; u dev-u preživljava HMR.
const globalForDb = globalThis as unknown as { __trening_db?: DbHandle }

function getDefaultHandle(): DbHandle {
  globalForDb.__trening_db ??= createDb(requireDatabaseUrl())
  return globalForDb.__trening_db
}

/** Aplikaciona konekcija. Lenja: env se čita pri prvoj upotrebi, ne pri importu. */
export const db: Db = new Proxy({} as Db, {
  get(_target, prop) {
    const real = getDefaultHandle().db
    const value: unknown = Reflect.get(real, prop, real)
    return typeof value === "function" ? value.bind(real) : value
  },
})

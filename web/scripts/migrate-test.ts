// Primenjuje migracije iz drizzle/ na lokalnu test bazu (DATABASE_URL_TEST).
// Pokretanje: `pnpm db:migrate:test`
import { drizzle } from "drizzle-orm/node-postgres"
import { migrate } from "drizzle-orm/node-postgres/migrator"
import { Pool } from "pg"

import { isLocalDatabaseUrl } from "@/lib/db"

import { loadScriptEnv, requireEnv } from "./_env"

loadScriptEnv()

async function main(): Promise<void> {
  const url = requireEnv("DATABASE_URL_TEST")
  if (!isLocalDatabaseUrl(url)) {
    throw new Error("DATABASE_URL_TEST mora biti lokalna baza")
  }
  const pool = new Pool({ connectionString: url })
  try {
    await migrate(drizzle({ client: pool }), { migrationsFolder: "drizzle" })
    console.log("Migracije primenjene na test bazu.")
  } finally {
    await pool.end()
  }
}

main().catch((error: unknown) => {
  console.error(error instanceof Error ? error.message : String(error))
  process.exit(1)
})

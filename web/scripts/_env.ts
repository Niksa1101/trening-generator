import { config } from "dotenv"

// Zajedničko za skripte: lokalni env kao u Next-u (.env.local ima prednost).
// Skripte rade nad unpooled konekcijom (TECH.md §10), pa se ona koristi i kao DATABASE_URL.
export function loadScriptEnv(): void {
  config({ path: [".env.local", ".env"], quiet: true })
  if (process.env.DATABASE_URL_UNPOOLED) {
    process.env.DATABASE_URL = process.env.DATABASE_URL_UNPOOLED
  }
}

export function requireEnv(name: string): string {
  const value = process.env[name]
  if (!value) throw new Error(`${name} nije postavljen`)
  return value
}

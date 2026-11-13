import { config } from "dotenv"

// E2E okruženje (D63-m6): poseban produkcioni server (`next start`) na svom portu, nad posebnom
// bazom `trening_e2e` (ne `trening` ni `trening_test`), isti lokalni Redis (ključevi se brišu).
// Vrednosti se čitaju iz `.env.local`; lozinka i username se nikad ne ispisuju.

config({ path: [".env.local", ".env"], quiet: true })

const LOCAL_HOSTS = new Set(["localhost", "127.0.0.1", "::1", "[::1]"])

export const E2E_DB_NAME = "trening_e2e"
export const E2E_PORT = Number(process.env.E2E_PORT ?? 3100)
export const E2E_BASE_URL = `http://localhost:${E2E_PORT}`

function required(name: string): string {
  const value = process.env[name]
  if (!value) throw new Error(`${name} nije postavljen (.env.local)`)
  return value
}

/** URL e2e baze: `DATABASE_URL_E2E` ili isti server kao `DATABASE_URL_TEST`, baza `trening_e2e`. */
export function e2eDatabaseUrl(): string {
  const explicit = process.env.DATABASE_URL_E2E
  const url = new URL(explicit ?? required("DATABASE_URL_TEST"))
  if (!explicit) url.pathname = `/${E2E_DB_NAME}`
  if (!LOCAL_HOSTS.has(url.hostname)) {
    throw new Error("E2E baza mora biti lokalna (localhost)")
  }
  return url.toString()
}

/** Admin konekcija na isti server (baza `postgres`) za CREATE DATABASE. */
export function adminDatabaseUrl(): string {
  const url = new URL(e2eDatabaseUrl())
  url.pathname = "/postgres"
  return url.toString()
}

/** Env za `next start` u e2e režimu (ima prednost nad `.env.local`, Next ga ne prepisuje). */
export function e2eServerEnv(): Record<string, string> {
  const db = e2eDatabaseUrl()
  return {
    DATABASE_URL: db,
    DATABASE_URL_UNPOOLED: db,
    BETTER_AUTH_URL: E2E_BASE_URL,
    PORT: String(E2E_PORT),
  }
}

/** Seed nalog (lokalne test vrednosti). Ne ispisivati. */
export function seedCredentials(): { username: string; password: string } {
  return {
    username: required("SEED_USERNAME").trim().toLowerCase(),
    password: required("SEED_PASSWORD"),
  }
}

export function redisEnv(): { url: string; token: string } {
  return {
    url: required("UPSTASH_REDIS_REST_URL"),
    token: required("UPSTASH_REDIS_REST_TOKEN"),
  }
}

import { config } from "dotenv"
import { defineConfig } from "drizzle-kit"

// Lokalno: .env.local (kao Next); na CI/Vercelu env već postoji.
config({ path: [".env.local", ".env"], quiet: true })

const url = process.env.DATABASE_URL_UNPOOLED
if (!url) throw new Error("DATABASE_URL_UNPOOLED nije postavljen")

export default defineConfig({
  dialect: "postgresql",
  schema: "./src/lib/db/schema/*.ts",
  out: "./drizzle",
  casing: "snake_case",
  dbCredentials: { url },
  strict: true,
  verbose: true,
})

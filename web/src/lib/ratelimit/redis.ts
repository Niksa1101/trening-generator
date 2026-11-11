import { Redis } from "@upstash/redis"

// Lokalno: serverless-redis-http (docker compose, :8079); produkcija: Upstash.
// Limiteri (TECH.md §6.3) se dodaju u ovom folderu.

let client: Redis | undefined

/** Lenji singleton: env se čita pri prvoj upotrebi, ne pri importu (build bez env-a ne puca). */
export function getRedis(): Redis {
  if (!client) {
    const url = process.env.UPSTASH_REDIS_REST_URL
    const token = process.env.UPSTASH_REDIS_REST_TOKEN
    if (!url || !token) {
      throw new Error(
        "UPSTASH_REDIS_REST_URL / UPSTASH_REDIS_REST_TOKEN nisu postavljeni"
      )
    }
    client = new Redis({ url, token })
  }
  return client
}

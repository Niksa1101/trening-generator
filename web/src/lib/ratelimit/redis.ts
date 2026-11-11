import { Redis } from "@upstash/redis"

// Lokalno: serverless-redis-http (docker compose, :8079); produkcija: Upstash.
// Limiteri (TECH.md §6.3) su u ./index.ts.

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

function isLocalRedisUrl(url: string): boolean {
  const host = new URL(url).hostname
  return (
    host === "localhost" ||
    host === "127.0.0.1" ||
    host === "::1" ||
    host === "[::1]"
  )
}

const SHEBANG = /^#!lua[^\n]*\n/

let ratelimitClient: Redis | undefined

/**
 * Klijent za `@upstash/ratelimit`. Njegove Lua skripte počinju sa `#!lua flags=allow-key-locking`,
 * što razume samo Upstash; lokalni Redis (7/8) odbija skriptu. Lokalno se shebang uklanja u
 * `eval` (evalsha sa originalnim hešom vraća NOSCRIPT, pa limiter pada na `eval`). Vidi D28-ratelimit.
 */
export function getRatelimitRedis(): Redis {
  if (!ratelimitClient) {
    const redis = getRedis()
    const url = process.env.UPSTASH_REDIS_REST_URL ?? ""
    ratelimitClient = isLocalRedisUrl(url)
      ? new Proxy(redis, {
          get(target, prop, receiver) {
            if (prop === "eval") {
              return (script: string, keys: string[], args: unknown[]) =>
                target.eval(script.replace(SHEBANG, ""), keys, args)
            }
            const value: unknown = Reflect.get(target, prop, receiver)
            return typeof value === "function" ? value.bind(target) : value
          },
        })
      : redis
  }
  return ratelimitClient
}

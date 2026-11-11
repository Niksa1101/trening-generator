import type { SecondaryStorage } from "better-auth"

import { getRedis } from "@/lib/ratelimit/redis"

// Better Auth `secondaryStorage` nad Upstash Redisom (lokalno serverless-redis-http).
// Sesije, verifikacije i ugrađeni rate limit (TECH.md §6.1).

// Svi ključevi Better Auth-a idu pod prefiks, da se ne mešaju sa limiterima (§6.3).
const PREFIX = "ba:"

// INCR + EXPIRE samo pri kreiranju, atomično (zahtev `increment` iz Better Auth 1.7).
const INCREMENT_SCRIPT = `
local v = redis.call('INCR', KEYS[1])
if v == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
return v
`

/**
 * Upstash klijent automatski radi JSON.parse nad odgovorom. Better Auth čuva stringove,
 * pa se vrednost vraća u string (JSON.stringify je inverzan parse-u za sve što je bilo JSON).
 */
function asString(value: unknown): string | null {
  if (value === null || value === undefined) return null
  return typeof value === "string" ? value : JSON.stringify(value)
}

export const upstashSecondaryStorage: SecondaryStorage = {
  async get(key) {
    return asString(await getRedis().get(PREFIX + key))
  },
  async getAndDelete(key) {
    return asString(await getRedis().getdel(PREFIX + key))
  },
  async increment(key, ttl) {
    const ttlSec = Math.max(1, Math.ceil(ttl))
    const result = await getRedis().eval<[number], number>(
      INCREMENT_SCRIPT,
      [PREFIX + key],
      [ttlSec]
    )
    return Number(result)
  },
  async set(key, value, ttl) {
    if (ttl && ttl > 0) {
      await getRedis().set(PREFIX + key, value, { ex: Math.ceil(ttl) })
    } else {
      await getRedis().set(PREFIX + key, value)
    }
  },
  async delete(key) {
    await getRedis().del(PREFIX + key)
  },
}

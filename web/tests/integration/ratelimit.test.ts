import { randomUUID } from "node:crypto"

import { config } from "dotenv"
import { afterAll, describe, expect, it } from "vitest"

import {
  checkRateLimit,
  enforceRateLimit,
  RATE_LIMIT_PREFIX,
  RateLimitError,
} from "@/lib/ratelimit"
import { getRedis } from "@/lib/ratelimit/redis"

// Limiteri nad lokalnim Redisom (docker compose, serverless-redis-http). Preskače se bez env-a.
config({ path: [".env.local", ".env"], quiet: true })
const redisUrl = process.env.UPSTASH_REDIS_REST_URL
const isLocal = !!redisUrl && /\/\/(localhost|127\.0\.0\.1)[:/]/.test(redisUrl)

describe.skipIf(!isLocal)(
  "rate limit (Upstash sliding window, lokalni Redis)",
  () => {
    const key = `test-${randomUUID()}`

    afterAll(async () => {
      const redis = getRedis()
      const keys = await redis.keys(`${RATE_LIMIT_PREFIX}:*${key}*`)
      if (keys.length > 0) await redis.del(...keys)
    })

    it("login_user: 5 pokušaja prolazi, 6. → 429 sa Retry-After", async () => {
      for (let i = 0; i < 5; i++) {
        expect((await checkRateLimit("login_user", key)).success).toBe(true)
      }
      const blocked = await checkRateLimit("login_user", key)
      expect(blocked.success).toBe(false)
      expect(blocked.retryAfter).toBeGreaterThan(0)
      expect(blocked.retryAfter).toBeLessThanOrEqual(15 * 60)

      const error = await enforceRateLimit("login_user", key).catch(
        (e: unknown) => e
      )
      expect(error).toBeInstanceOf(RateLimitError)
      const res = (error as RateLimitError).toResponse()
      expect(res.status).toBe(429)
      expect(Number(res.headers.get("retry-after"))).toBeGreaterThan(0)
    })

    it("limiteri imaju odvojene prefikse", async () => {
      // Isti ključ u drugom limiteru nije potrošen.
      expect((await checkRateLimit("export", key)).success).toBe(true)
    })
  }
)

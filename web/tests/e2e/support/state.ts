import { Pool, type PoolClient } from "pg"

import { e2eDatabaseUrl, redisEnv } from "./env"

// Stanje e2e baze i Redisa: reset pre/posle testova i pomoćni upiti za provere.
// Radi samo nad lokalnom bazom `trening_e2e` (env.ts odbija ne-lokalni host).

let pool: Pool | null = null

export function e2ePool(): Pool {
  pool ??= new Pool({ connectionString: e2eDatabaseUrl(), max: 2 })
  return pool
}

export async function closeE2ePool(): Promise<void> {
  if (pool) await pool.end()
  pool = null
}

async function withClient<T>(fn: (c: PoolClient) => Promise<T>): Promise<T> {
  const client = await e2ePool().connect()
  try {
    return await fn(client)
  } finally {
    client.release()
  }
}

/** Upstash REST komanda (lokalno serverless-redis-http). */
async function redis<T>(command: (string | number)[]): Promise<T> {
  const { url, token } = redisEnv()
  const res = await fetch(url, {
    method: "POST",
    headers: {
      authorization: `Bearer ${token}`,
      "content-type": "application/json",
    },
    body: JSON.stringify(command),
  })
  if (!res.ok) throw new Error(`Redis ${command[0]}: HTTP ${res.status}`)
  const body = (await res.json()) as { result: T }
  return body.result
}

/** Briše ključeve po obrascu (SCAN + DEL); vraća broj obrisanih. */
export async function deleteRedisKeys(pattern: string): Promise<number> {
  let cursor = "0"
  let deleted = 0
  do {
    const [next, keys] = await redis<[string, string[]]>([
      "SCAN",
      cursor,
      "MATCH",
      pattern,
      "COUNT",
      500,
    ])
    cursor = String(next)
    if (keys.length > 0) deleted += await redis<number>(["DEL", ...keys])
  } while (cursor !== "0")
  return deleted
}

/**
 * Čisto seed stanje e2e baze: bez ciklusa, tolerisanog volumena, sesija, lockout-a i audita,
 * 2FA isključen, podrazumevana podešavanja; Redis `rl:*` (limiteri) i `ba:*` (Better Auth).
 */
export async function resetE2eState(): Promise<void> {
  await withClient(async (c) => {
    await c.query("BEGIN")
    try {
      await c.query("DELETE FROM cycle")
      await c.query("DELETE FROM tolerated_volume")
      await c.query("DELETE FROM two_factor")
      await c.query('UPDATE "user" SET two_factor_enabled = false')
      await c.query("DELETE FROM session")
      await c.query("DELETE FROM verification")
      await c.query("DELETE FROM login_lockout")
      await c.query("DELETE FROM audit_log")
      await c.query("DELETE FROM user_settings")
      await c.query(
        'INSERT INTO user_settings (user_id) SELECT id FROM "user"'
      )
      await c.query("COMMIT")
    } catch (error) {
      await c.query("ROLLBACK")
      throw error
    }
  })
  await deleteRedisKeys("rl:*")
  await deleteRedisKeys("ba:*")
}

/** Samo auth deo (za test koji kreće od prijave bez 2FA), ciklusi se zatvaraju (istorija ostaje). */
export async function resetAuthAndCloseCycles(): Promise<void> {
  await withClient(async (c) => {
    await c.query("DELETE FROM two_factor")
    await c.query('UPDATE "user" SET two_factor_enabled = false')
    await c.query("DELETE FROM session")
    await c.query("DELETE FROM login_lockout")
    // Kao `abandonCycle` (nema UI akciju, D57): aktivni ciklus → prekinut.
    await c.query(
      `UPDATE cycle SET status = 'prekinut', completed_at = now()
       WHERE status NOT IN ('zavrsen', 'prekinut')`
    )
  })
  await deleteRedisKeys("rl:*")
  await deleteRedisKeys("ba:*")
}

/** Danas u Europe/Belgrade (`YYYY-MM-DD`), isto kao server. */
export function todayBelgrade(now = new Date()): string {
  return new Intl.DateTimeFormat("en-CA", {
    timeZone: "Europe/Belgrade",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(now)
}

/**
 * Pomera aktivni ciklus unazad tako da je danas prvi upper trening dan sa serijama (prednost
 * ima pomak za umnožak 7, koji čuva dan u nedelji; inače najbliži upper dan). Svi datumi ciklusa se pomeraju zajedno (dva koraka, da parcijalni
 * unique `plan_day_current` ne vidi privremeni duplikat). Vraća pomak u danima.
 */
export async function shiftActiveCycleToToday(): Promise<number> {
  const today = todayBelgrade()
  return withClient(async (c) => {
    const { rows } = await c.query<{ cycle_id: string; days: number }>(
      `SELECT d.cycle_id, (d.date - $1::date) AS days
         FROM plan_day d
         JOIN cycle cy ON cy.id = d.cycle_id
        WHERE cy.status NOT IN ('zavrsen', 'prekinut')
          AND d.superseded_at IS NULL
          AND d.week_kind = 'trening'
          AND d.day_type = 'upper'
          AND d.date >= $1::date
          AND EXISTS (
            SELECT 1 FROM plan_block b JOIN plan_item i ON i.plan_block_id = b.id
             WHERE b.plan_day_id = d.id)
        ORDER BY ((d.date - $1::date) % 7 <> 0), d.date
        LIMIT 1`,
      [today]
    )
    const found = rows[0]
    if (!found) throw new Error("Nema trening dana za pomeranje")
    const n = Number(found.days)
    if (n === 0) return 0
    const big = 100000
    await c.query("BEGIN")
    try {
      for (const delta of [-big - n, big]) {
        await c.query(
          "UPDATE plan_day SET date = date + $2::int WHERE cycle_id = $1",
          [found.cycle_id, delta]
        )
      }
      await c.query(
        `UPDATE cycle SET start_date = start_date - $2::int,
                end_date = end_date - $2::int WHERE id = $1`,
        [found.cycle_id, n]
      )
      await c.query(
        "UPDATE plan_version SET from_date = from_date - $2::int WHERE cycle_id = $1",
        [found.cycle_id, n]
      )
      await c.query(
        "UPDATE test_result SET tested_on = tested_on - $2::int WHERE cycle_id = $1 AND tested_on IS NOT NULL",
        [found.cycle_id, n]
      )
      await c.query("COMMIT")
    } catch (error) {
      await c.query("ROLLBACK")
      throw error
    }
    return n
  })
}

/** Broj čekiranih serija (`set_log.done`) aktivnog korisnika. */
export async function doneSetCount(): Promise<number> {
  const { rows } = await e2ePool().query<{ n: number }>(
    "SELECT count(*)::int AS n FROM set_log WHERE done"
  )
  return rows[0]?.n ?? 0
}

export async function lockoutRow(
  usernameKey: string
): Promise<{ lockedUntil: Date | null; lockouts: number } | null> {
  const { rows } = await e2ePool().query<{
    locked_until: Date | null
    lockouts: number
  }>(
    "SELECT locked_until, lockouts FROM login_lockout WHERE username_key = $1",
    [usernameKey]
  )
  const r = rows[0]
  return r ? { lockedUntil: r.locked_until, lockouts: r.lockouts } : null
}

export async function twoFactorEnabled(username: string): Promise<boolean> {
  const { rows } = await e2ePool().query<{ e: boolean | null }>(
    'SELECT two_factor_enabled AS e FROM "user" WHERE username = $1',
    [username]
  )
  return rows[0]?.e === true
}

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
      await c.query('INSERT INTO user_settings (user_id) SELECT id FROM "user"')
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
    await shiftCycleBack(c, found.cycle_id, n)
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

/** Pomera sve datume aktivnog ciklusa za `n` dana unazad (dva koraka, kao gore). */
async function shiftCycleBack(
  c: PoolClient,
  cycleId: string,
  n: number
): Promise<void> {
  if (n === 0) return
  const big = 100000
  await c.query("BEGIN")
  try {
    for (const delta of [-big - n, big]) {
      await c.query(
        "UPDATE plan_day SET date = date + $2::int WHERE cycle_id = $1",
        [cycleId, delta]
      )
    }
    await c.query(
      `UPDATE cycle SET start_date = start_date - $2::int,
              end_date = end_date - $2::int WHERE id = $1`,
      [cycleId, n]
    )
    await c.query(
      "UPDATE plan_version SET from_date = from_date - $2::int WHERE cycle_id = $1",
      [cycleId, n]
    )
    await c.query(
      "UPDATE test_result SET tested_on = tested_on - $2::int WHERE cycle_id = $1 AND tested_on IS NOT NULL",
      [cycleId, n]
    )
    await c.query("COMMIT")
  } catch (error) {
    await c.query("ROLLBACK")
    throw error
  }
}

/**
 * Pomera aktivni ciklus tako da je danas trening dan šablona (`templateWeek`, `templateDay`).
 * Vraća datume (posle pomeranja) svih trening dana tog ciklusa po ključu "nedelja-dan".
 */
export async function shiftActiveCycleToTemplateDay(
  templateWeek: number,
  templateDay: number
): Promise<Record<string, string>> {
  const today = todayBelgrade()
  return withClient(async (c) => {
    const { rows } = await c.query<{ cycle_id: string; days: number }>(
      `SELECT d.cycle_id, (d.date - $1::date) AS days
         FROM plan_day d
         JOIN cycle cy ON cy.id = d.cycle_id
        WHERE cy.status NOT IN ('zavrsen', 'prekinut')
          AND d.superseded_at IS NULL
          AND d.week_kind = 'trening'
          AND d.template_week = $2 AND d.template_day = $3
        LIMIT 1`,
      [today, templateWeek, templateDay]
    )
    const found = rows[0]
    if (!found) throw new Error("Nema traženog dana šablona")
    await shiftCycleBack(c, found.cycle_id, Number(found.days))
    const days = await c.query<{ k: string; date: string }>(
      `SELECT d.template_week || '-' || d.template_day AS k, to_char(d.date, 'YYYY-MM-DD') AS date
         FROM plan_day d
        WHERE d.cycle_id = $1 AND d.superseded_at IS NULL
          AND d.week_kind = 'trening' AND d.template_day IS NOT NULL`,
      [found.cycle_id]
    )
    return Object.fromEntries(days.rows.map((r) => [r.k, r.date]))
  })
}

/**
 * Penalty blok na dan `date` (samo e2e baza): podrazumevani raspored ga uvek spušta na ravne
 * serije (slot 2, D69-engine), pa se blok sa `meta.deHeavy = "penalty"` menja pravim izlazom
 * engine-a za slot 1 (isti spec šablona, maxevi ciklusa).
 */
export async function injectPenaltyBlock(
  date: string,
  block: {
    kind: string
    label: string | null
    sets: number | null
    restKind: string
    restSec: number | null
    text: string | null
    meta: Record<string, unknown>
    items: {
      position: number
      exerciseCode: string
      baseCode: string | null
      baseValue: number | null
      pct: number | null
      plannedPct: number | null
      reps: number | null
      repsScheme: number[] | null
      note: string | null
    }[]
  }
): Promise<void> {
  await withClient(async (c) => {
    await c.query("BEGIN")
    try {
      const { rows } = await c.query<{ id: string; position: number }>(
        `SELECT b.id, b.position FROM plan_block b
           JOIN plan_day d ON d.id = b.plan_day_id
           JOIN cycle cy ON cy.id = d.cycle_id
          WHERE cy.status NOT IN ('zavrsen', 'prekinut') AND d.superseded_at IS NULL
            AND d.date = $1 AND b.meta->>'deHeavy' = 'penalty'`,
        [date]
      )
      const old = rows[0]
      if (!old) throw new Error("Nema spuštenog penalty bloka")
      await c.query(
        `UPDATE plan_block SET kind = $2, label = $3, sets = $4, rest_kind = $5,
                rest_sec = $6, text = $7, meta = $8::jsonb WHERE id = $1`,
        [
          old.id,
          block.kind,
          block.label,
          block.sets,
          block.restKind,
          block.restSec,
          block.text,
          JSON.stringify(block.meta),
        ]
      )
      await c.query("DELETE FROM plan_item WHERE plan_block_id = $1", [old.id])
      for (const it of block.items) {
        await c.query(
          `INSERT INTO plan_item (plan_block_id, position, exercise_code, base_code, base_value,
                  pct, planned_pct, reps, reps_scheme, note)
           VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10)`,
          [
            old.id,
            it.position,
            it.exerciseCode,
            it.baseCode,
            it.baseValue,
            it.pct,
            it.plannedPct,
            it.reps,
            it.repsScheme,
            it.note,
          ]
        )
      }
      await c.query("COMMIT")
    } catch (error) {
      await c.query("ROLLBACK")
      throw error
    }
  })
}

/** Efektivni maxevi aktivnog ciklusa (`test_result`, početni test). */
export async function activeCycleMaxes(): Promise<Record<string, number>> {
  const { rows } = await e2ePool().query<{ code: string; value: number }>(
    `SELECT t.test_code AS code, t.effective_value AS value FROM test_result t
       JOIN cycle cy ON cy.id = t.cycle_id
      WHERE cy.status NOT IN ('zavrsen', 'prekinut') AND t.kind = 'pocetni'`
  )
  return Object.fromEntries(rows.map((r) => [r.code, r.value]))
}

/** Penalty serije (`set_log` kaznene stavke): set_index → broj kaznenih serija. */
export async function penaltyLogs(): Promise<Record<number, number | null>> {
  const { rows } = await e2ePool().query<{ i: number; n: number | null }>(
    `SELECT l.set_index AS i, l.actual_reps AS n FROM set_log l
       JOIN plan_item it ON it.id = l.plan_item_id
       JOIN plan_block b ON b.id = it.plan_block_id
      WHERE b.kind = 'penalty' AND l.done
        AND (b.meta->'penalty'->>'position')::int = it.position`
  )
  return Object.fromEntries(rows.map((r) => [r.i, r.n]))
}

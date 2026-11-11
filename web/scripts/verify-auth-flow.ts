// Uživo provera M1 (TECH.md §11): login + obavezan 2FA + TOTP, pa brute-force lockout.
// Pretpostavlja: `pnpm dev` (ili `pnpm start`) na BETTER_AUTH_URL, seed nalog bez 2FA.
// Na kraju vraća čisto stanje: 2FA isključen, bez lockout reda, sesija i Redis ključeva
// (`ba:*`, `rl:*`). Audit redovi ostaju (istorija). Lozinka i TOTP tajna se nikad ne ispisuju.
// Pokretanje: `pnpm auth:verify-flow`
import { loadScriptEnv, requireEnv } from "./_env"

loadScriptEnv()

const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms))
// Better Auth ugrađeni limit: /sign-in/* i /two-factor/* najviše 3 zahteva u 10 s.
const BA_SPACING_MS = 4000

let failures = 0
function check(label: string, ok: boolean, detail = ""): void {
  if (!ok) failures++
  console.log(`${ok ? "OK  " : "FAIL"} ${label}${detail ? ` (${detail})` : ""}`)
}

async function main(): Promise<number> {
  const username = requireEnv("SEED_USERNAME").trim().toLowerCase()
  const password = requireEnv("SEED_PASSWORD")
  const baseUrl = requireEnv("BETTER_AUTH_URL")

  const { and, eq, gte, sql } = await import("drizzle-orm")
  const { db } = await import("@/lib/db")
  const { auditLog, loginLockout, session, twoFactor, user } =
    await import("@/lib/db/schema")
  const { getRedis } = await import("@/lib/ratelimit/redis")
  const { AuthHttpClient, loginWithTwoFactor } =
    await import("../tests/helpers/auth-flow")

  async function deleteRedisKeys(pattern: string): Promise<number> {
    const redis = getRedis()
    let cursor = "0"
    let deleted = 0
    do {
      const [next, keys] = await redis.scan(cursor, {
        match: pattern,
        count: 500,
      })
      cursor = String(next)
      if (keys.length > 0) deleted += await redis.del(...keys)
    } while (cursor !== "0")
    return deleted
  }

  async function cleanup(userId: string): Promise<void> {
    await db.transaction(async (tx) => {
      await tx.delete(twoFactor).where(eq(twoFactor.userId, userId))
      await tx
        .update(user)
        .set({ twoFactorEnabled: false })
        .where(eq(user.id, userId))
      await tx.delete(session).where(eq(session.userId, userId))
      await tx
        .delete(loginLockout)
        .where(eq(loginLockout.usernameKey, username))
    })
    await deleteRedisKeys("ba:*")
    await deleteRedisKeys("rl:*")
  }

  const [account] = await db
    .select({ id: user.id, enabled: user.twoFactorEnabled })
    .from(user)
    .where(eq(user.username, username))
  if (!account) {
    console.error("Seed nalog ne postoji (pnpm db:seed).")
    return 1
  }
  if (account.enabled) {
    console.error(
      "2FA je već uključen; prvo `pnpm auth:reset-2fa <username> --yes`."
    )
    return 1
  }
  await cleanup(account.id)
  const startedAt = new Date()

  try {
    // 1. Proxy: bez cookie-ja → /login, CSP sa nonce-om na stranici.
    const anon = new AuthHttpClient(baseUrl)
    const r1 = await anon.fetch("/danas")
    check(
      "bez sesije /danas → /login",
      r1.status === 307 &&
        (r1.headers.get("location") ?? "").endsWith("/login"),
      `HTTP ${r1.status}`
    )
    const login = await anon.fetch("/login")
    const csp = login.headers.get("content-security-policy") ?? ""
    const html = await login.text()
    const nonce = /'nonce-([^']+)'/.exec(csp)?.[1]
    check(
      "CSP sa nonce-om i strict-dynamic",
      !!nonce && csp.includes("'strict-dynamic'")
    )
    check(
      "Next skripte nose isti nonce",
      !!nonce && html.includes(`nonce="${nonce}"`)
    )
    check(
      "X-Frame-Options DENY",
      login.headers.get("x-frame-options") === "DENY"
    )
    check(
      "sign-in/email isključen",
      (
        await anon.auth("/sign-in/email", {
          email: `${username}@local.invalid`,
          password: "x",
        })
      ).status === 404
    )

    // 2. Lozinka bez 2FA → sesija, ali samo /podesavanja/2fa.
    const first = new AuthHttpClient(baseUrl)
    const s1 = await first.auth<{ twoFactorRedirect?: boolean }>(
      "/sign-in/username",
      { username, password }
    )
    check(
      "login lozinkom (2FA još nije uključen)",
      s1.status === 200 && !s1.data.twoFactorRedirect,
      `HTTP ${s1.status}`
    )
    const d1 = await first.fetch("/danas")
    check(
      "/danas bez 2FA → /podesavanja/2fa",
      (d1.headers.get("location") ?? "").endsWith("/podesavanja/2fa"),
      `HTTP ${d1.status}`
    )
    check(
      "/podesavanja/2fa dostupna",
      (await first.fetch("/podesavanja/2fa")).status === 200
    )
    await sleep(BA_SPACING_MS)

    // 3. Uključivanje 2FA (enable → TOTP iz tajne → potvrda).
    const enroll = await loginWithTwoFactor(first, {
      username,
      password,
    }).catch((e: unknown) => {
      check(
        "uključivanje 2FA",
        false,
        e instanceof Error ? e.message : String(e)
      )
      return null
    })
    if (!enroll) return 1
    check(
      "2FA uključen, 10 backup kodova",
      enroll.enabledNow && enroll.backupCodes?.length === 10
    )
    const [after] = await db
      .select({ enabled: user.twoFactorEnabled })
      .from(user)
      .where(eq(user.id, account.id))
    check("user.two_factor_enabled = true", after?.enabled === true)
    check(
      "/danas posle 2FA → 200",
      (await first.fetch("/danas")).status === 200
    )

    // 4. Odjava.
    const out = await first.auth("/sign-out")
    check("odjava", out.status === 200)
    const d2 = await first.fetch("/danas")
    check(
      "posle odjave /danas → /login",
      (d2.headers.get("location") ?? "").endsWith("/login")
    )
    await sleep(BA_SPACING_MS)

    // 5. Login + TOTP.
    const second = new AuthHttpClient(baseUrl)
    const s2 = await second.auth<{ twoFactorRedirect?: boolean }>(
      "/sign-in/username",
      { username, password }
    )
    check(
      "lozinka → twoFactorRedirect, bez sesije",
      s2.status === 200 &&
        s2.data.twoFactorRedirect === true &&
        !second.hasCookie("session_token")
    )
    check(
      "bez koda /danas → /login",
      ((await second.fetch("/danas")).headers.get("location") ?? "").endsWith(
        "/login"
      )
    )
    await sleep(BA_SPACING_MS)
    const { totp } = await import("../tests/helpers/totp")
    const bad = await second.auth("/two-factor/verify-totp", {
      code: "000000" === totp(enroll.totpSecret) ? "111111" : "000000",
    })
    check("pogrešan TOTP odbijen", bad.status === 401, `HTTP ${bad.status}`)
    const good = await second.auth("/two-factor/verify-totp", {
      code: totp(enroll.totpSecret),
    })
    check(
      "ispravan TOTP → sesija",
      good.status === 200 && second.hasCookie("session_token"),
      `HTTP ${good.status}`
    )
    const today = await second.fetch("/danas")
    check(
      "/danas → 200",
      today.status === 200 && (await today.text()).includes("Danas")
    )
    check(
      "/podesavanja → 200",
      (await second.fetch("/podesavanja")).status === 200
    )
    check(
      "/podesavanja/sesije → 200",
      (await second.fetch("/podesavanja/sesije")).status === 200
    )

    // 6. Brute-force: 5 pogrešnih lozinki → 6. pokušaj zaključan i sa tačnom lozinkom.
    // Limiteri (§6.3) bi presekli ranije (login_user 5/15 min); brišu se da se testira lockout.
    await db.delete(loginLockout).where(eq(loginLockout.usernameKey, username))
    await deleteRedisKeys("rl:*")
    const attacker = new AuthHttpClient(baseUrl)
    for (let i = 1; i <= 5; i++) {
      await sleep(BA_SPACING_MS)
      const r = await attacker.auth("/sign-in/username", {
        username,
        password: `pogresna-lozinka-${i}`,
      })
      check(
        `pogrešna lozinka #${i} → 401`,
        r.status === 401,
        `HTTP ${r.status}`
      )
    }
    await sleep(BA_SPACING_MS)
    const locked = await attacker.auth<{ message?: string }>(
      "/sign-in/username",
      { username, password }
    )
    check(
      "6. pokušaj (tačna lozinka) → 429 zaključano",
      locked.status === 429,
      `HTTP ${locked.status}, Retry-After ${locked.headers.get("retry-after")}`
    )
    check(
      "generička poruka",
      locked.data.message === "Previše pokušaja, pokušaj kasnije"
    )

    const [lock] = await db
      .select()
      .from(loginLockout)
      .where(eq(loginLockout.usernameKey, username))
    const minutes = lock?.lockedUntil
      ? Math.round((lock.lockedUntil.getTime() - Date.now()) / 60000)
      : 0
    check(
      "login_lockout: lockouts=1, failed_count=0, ~15 min",
      lock?.lockouts === 1 &&
        lock.failedCount === 0 &&
        minutes >= 14 &&
        minutes <= 15,
      `lockouts=${lock?.lockouts}, failed=${lock?.failedCount}, ~${minutes} min`
    )

    // Nepostojeći username: isti odgovor (401), brojač postoji.
    await sleep(BA_SPACING_MS)
    const ghost = await attacker.auth("/sign-in/username", {
      username: "nepostojeci_nalog",
      password: "nesto-dugacko-123",
    })
    check("nepostojeći username → 401", ghost.status === 401)
    const [ghostRow] = await db
      .select()
      .from(loginLockout)
      .where(eq(loginLockout.usernameKey, "nepostojeci_nalog"))
    check("nepostojeći username ima lockout red", ghostRow?.failedCount === 1)

    const events = await db
      .select({ event: auditLog.event, n: sql<number>`count(*)::int` })
      .from(auditLog)
      .where(and(gte(auditLog.createdAt, startedAt)))
      .groupBy(auditLog.event)
    const counts = Object.fromEntries(events.map((e) => [e.event, e.n]))
    console.log("audit_log (ovaj run):", JSON.stringify(counts))
    check("audit: login_uspeh ≥ 2", (counts.login_uspeh ?? 0) >= 2)
    check("audit: 2fa_ukljucen = 1", counts["2fa_ukljucen"] === 1)
    check("audit: 2fa_neuspeh ≥ 1", (counts["2fa_neuspeh"] ?? 0) >= 1)
    check("audit: login_neuspeh ≥ 6", (counts.login_neuspeh ?? 0) >= 6)
    check(
      "audit: login_zakljucan ≥ 2 (zaključavanje + odbijen pokušaj)",
      (counts.login_zakljucan ?? 0) >= 2
    )
    const [ipRow] = await db
      .select({ ip: auditLog.ip, ua: auditLog.userAgent })
      .from(auditLog)
      .where(gte(auditLog.createdAt, startedAt))
      .limit(1)
    console.log(
      `audit primer: ip=${ipRow?.ip ?? "null"}, ua=${ipRow?.ua ? "postoji" : "null"}`
    )

    await db
      .delete(loginLockout)
      .where(eq(loginLockout.usernameKey, "nepostojeci_nalog"))
  } finally {
    await cleanup(account.id)
    console.log(
      "Stanje vraćeno: 2FA isključen, lockout/sesije/Redis ključevi obrisani."
    )
  }

  console.log(
    failures === 0
      ? "\nSVE PROVERE PROŠLE"
      : `\n${failures} PROVERA NIJE PROŠLO`
  )
  return failures === 0 ? 0 : 1
}

main()
  .then((code) => process.exit(code))
  .catch((error: unknown) => {
    console.error(
      "verify-auth-flow nije uspeo:",
      error instanceof Error ? error.message : String(error)
    )
    process.exit(1)
  })

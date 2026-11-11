import { secretFromOtpauthUri, totp } from "./totp"

// Programski login nad pokrenutom aplikacijom (dev server ili `next start`), za e2e i provere.
// Koristi samo HTTP API Better Auth-a kao i UI, sa ručnim cookie jar-om.
//
//   const client = new AuthHttpClient("http://localhost:3000")
//   const { totpSecret } = await loginWithTwoFactor(client, { username, password, totpSecret })
//   await client.fetch("/danas")  // nosi session cookie
//
// Tajne (lozinka, TOTP tajna, cookie) se nikad ne ispisuju.

export class AuthHttpClient {
  readonly cookies = new Map<string, string>()

  constructor(
    readonly baseUrl: string,
    /** Simulirani IP (Next dev ga prosleđuje u x-forwarded-for samo ako ga nema). */
    readonly forwardedFor?: string
  ) {}

  cookieHeader(): string {
    return [...this.cookies].map(([k, v]) => `${k}=${v}`).join("; ")
  }

  hasCookie(suffix: string): boolean {
    return [...this.cookies.keys()].some((k) => k.endsWith(suffix))
  }

  private store(res: Response): void {
    for (const raw of res.headers.getSetCookie()) {
      const [pair, ...attrs] = raw.split(";")
      const eq = pair!.indexOf("=")
      const name = pair!.slice(0, eq).trim()
      const value = pair!.slice(eq + 1).trim()
      const expired =
        attrs.some((a) => /max-age=0\b/i.test(a.trim())) || value === ""
      if (expired) this.cookies.delete(name)
      else this.cookies.set(name, value)
    }
  }

  async fetch(path: string, init: RequestInit = {}): Promise<Response> {
    const headers = new Headers(init.headers)
    if (this.cookies.size > 0) headers.set("cookie", this.cookieHeader())
    // Better Auth i proxy proveravaju Origin za POST.
    headers.set("origin", this.baseUrl)
    if (this.forwardedFor) headers.set("x-forwarded-for", this.forwardedFor)
    const res = await fetch(new URL(path, this.baseUrl), {
      ...init,
      headers,
      redirect: "manual",
    })
    this.store(res)
    return res
  }

  /** POST na Better Auth endpoint (`/api/auth${path}`), vraća status i JSON. */
  async auth<T = Record<string, unknown>>(
    path: string,
    body: unknown = {}
  ): Promise<{ status: number; data: T; headers: Headers }> {
    const res = await this.fetch(`/api/auth${path}`, {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify(body),
    })
    const text = await res.text()
    let data = {} as T
    try {
      if (text) data = JSON.parse(text) as T
    } catch {
      // Ne-JSON odgovor (npr. "Not Found" za isključenu putanju).
    }
    return { status: res.status, data, headers: res.headers }
  }
}

export interface Credentials {
  username: string
  password: string
  /** Base32 TOTP tajna ako je 2FA već uključen. */
  totpSecret?: string
}

export interface LoginResult {
  /** Base32 tajna (nova ako je 2FA upravo uključen). */
  totpSecret: string
  backupCodes?: string[]
  enabledNow: boolean
}

/**
 * Pun tok: lozinka → (2FA podešavanje ako nije uključeno) → TOTP → sesija u `client`.
 * Kad nalog nema 2FA (seed), uključuje ga i vraća tajnu; posle provere vratiti stanje sa
 * `pnpm auth:reset-2fa <username> --yes`.
 */
export async function loginWithTwoFactor(
  client: AuthHttpClient,
  creds: Credentials
): Promise<LoginResult> {
  const signIn = await client.auth<{ twoFactorRedirect?: boolean }>(
    "/sign-in/username",
    {
      username: creds.username,
      password: creds.password,
    }
  )
  if (signIn.status !== 200) throw new Error(`sign-in: HTTP ${signIn.status}`)

  if (signIn.data.twoFactorRedirect) {
    if (!creds.totpSecret)
      throw new Error("2FA je uključen, a totpSecret nije dat")
    const verify = await client.auth("/two-factor/verify-totp", {
      code: totp(creds.totpSecret),
    })
    if (verify.status !== 200)
      throw new Error(`verify-totp: HTTP ${verify.status}`)
    return { totpSecret: creds.totpSecret, enabledNow: false }
  }

  // Nalog bez 2FA: sesija postoji, uključi 2FA (F1.2).
  const enable = await client.auth<{ totpURI: string; backupCodes: string[] }>(
    "/two-factor/enable",
    { password: creds.password }
  )
  if (enable.status !== 200)
    throw new Error(`two-factor/enable: HTTP ${enable.status}`)
  const totpSecret = secretFromOtpauthUri(enable.data.totpURI)
  const verify = await client.auth("/two-factor/verify-totp", {
    code: totp(totpSecret),
  })
  if (verify.status !== 200)
    throw new Error(`verify-totp (setup): HTTP ${verify.status}`)
  return { totpSecret, backupCodes: enable.data.backupCodes, enabledNow: true }
}

import { isIP } from "node:net"

// IP i user agent iz zaglavlja zahteva (audit, rate limit). Vercel postavlja `x-forwarded-for`.

export const USER_AGENT_MAX_LENGTH = 512

type HeaderSource = Headers | { get(name: string): string | null }

/** Prvi IP iz `x-forwarded-for` (pa `x-real-ip`); `null` ako nije ispravna IP adresa. */
export function getClientIp(
  headers: HeaderSource | null | undefined
): string | null {
  if (!headers) return null
  const forwarded = headers.get("x-forwarded-for")
  const candidate =
    forwarded?.split(",")[0]?.trim() || headers.get("x-real-ip")?.trim() || ""
  // IPv6 sa zonom (fe80::1%eth0) ili u uglastim zagradama nije validan `inet`.
  const cleaned = candidate.replace(/^\[|\]$/g, "").split("%")[0] ?? ""
  return isIP(cleaned) ? cleaned : null
}

/** User agent skraćen na 512 znakova (DB check `audit_log_user_agent_len`). */
export function getUserAgent(
  headers: HeaderSource | null | undefined
): string | null {
  const ua = headers?.get("user-agent")
  if (!ua) return null
  return ua.slice(0, USER_AGENT_MAX_LENGTH)
}

export interface RequestMeta {
  ip: string | null
  userAgent: string | null
}

export function requestMeta(
  headers: HeaderSource | null | undefined
): RequestMeta {
  return { ip: getClientIp(headers), userAgent: getUserAgent(headers) }
}

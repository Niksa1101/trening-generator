import { TZDate } from "@date-fns/tz"
import { format } from "date-fns"

// Kalendarski dani aplikacije (DB.md §1): `YYYY-MM-DD` u zoni Europe/Belgrade, nezavisno od servera.
// Aritmetika nad danima ide preko UTC ponoći (bez DST pomaka).

export const APP_TIMEZONE = "Europe/Belgrade"

const ISO_DATE = /^(\d{4})-(\d{2})-(\d{2})$/
const DAY_MS = 86_400_000

/** Da li je string postojeći datum `YYYY-MM-DD`. */
export function isIsoDate(value: string): boolean {
  const m = ISO_DATE.exec(value)
  if (!m) return false
  const [, y, mo, d] = m.map(Number)
  const t = new Date(Date.UTC(y, mo - 1, d))
  return (
    t.getUTCFullYear() === y &&
    t.getUTCMonth() === mo - 1 &&
    t.getUTCDate() === d
  )
}

function toUtcMs(iso: string): number {
  if (!isIsoDate(iso))
    throw new RangeError(`Datum mora biti YYYY-MM-DD: ${iso}`)
  const [y, m, d] = iso.split("-").map(Number)
  return Date.UTC(y, m - 1, d)
}

function fromUtcMs(ms: number): string {
  return new Date(ms).toISOString().slice(0, 10)
}

/** Današnji dan u zoni aplikacije (podrazumevano Europe/Belgrade). */
export function todayIso(
  now: Date = new Date(),
  timeZone = APP_TIMEZONE
): string {
  return format(new TZDate(now.getTime(), timeZone), "yyyy-MM-dd")
}

export function addDaysIso(iso: string, days: number): string {
  return fromUtcMs(toUtcMs(iso) + days * DAY_MS)
}

/** Broj dana od `a` do `b` (`b − a`). */
export function diffDaysIso(a: string, b: string): number {
  return Math.round((toUtcMs(b) - toUtcMs(a)) / DAY_MS)
}

/** 1 = ponedeljak … 7 = nedelja. */
export function isoWeekday(iso: string): number {
  const d = new Date(toUtcMs(iso)).getUTCDay()
  return d === 0 ? 7 : d
}

/** Sledeći ponedeljak posle `today` (podrazumevani početak ciklusa, PRD §3.1). */
export function nextMondayIso(today: string): string {
  return addDaysIso(today, 8 - isoWeekday(today))
}

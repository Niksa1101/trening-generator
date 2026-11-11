// Čista kalendarska aritmetika nad `YYYY-MM-DD` (bez `Date`, bez vremenske zone).
// Dan = broj dana od 1970-01-01 (proleptički gregorijanski kalendar, H. Hinnant "days_from_civil").

import { EngineError } from "./errors"
import { SCHEDULE_DAYS, type ScheduleDay } from "./types"

const ISO_RE = /^(\d{4})-(\d{2})-(\d{2})$/

function daysInMonth(y: number, m: number): number {
  if (m === 2) return (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0 ? 29 : 28
  return [4, 6, 9, 11].includes(m) ? 30 : 31
}

function daysFromCivil(y: number, m: number, d: number): number {
  const yy = m <= 2 ? y - 1 : y
  const era = Math.floor(yy / 400)
  const yoe = yy - era * 400
  const mp = (m + 9) % 12
  const doy = Math.floor((153 * mp + 2) / 5) + d - 1
  const doe = yoe * 365 + Math.floor(yoe / 4) - Math.floor(yoe / 100) + doy
  return era * 146097 + doe - 719468
}

function civilFromDays(z0: number): [number, number, number] {
  const z = z0 + 719468
  const era = Math.floor(z / 146097)
  const doe = z - era * 146097
  const yoe = Math.floor(
    (doe - Math.floor(doe / 1460) + Math.floor(doe / 36524) - Math.floor(doe / 146096)) / 365
  )
  const doy = doe - (365 * yoe + Math.floor(yoe / 4) - Math.floor(yoe / 100))
  const mp = Math.floor((5 * doy + 2) / 153)
  const d = doy - Math.floor((153 * mp + 2) / 5) + 1
  const m = mp < 10 ? mp + 3 : mp - 9
  return [yoe + era * 400 + (m <= 2 ? 1 : 0), m, d]
}

/** `YYYY-MM-DD` → broj dana od 1970-01-01. Neispravan datum → `EngineError("invalid_date")`. */
export function toDayNumber(iso: string): number {
  const m = ISO_RE.exec(iso)
  if (!m) throw new EngineError("invalid_date", `Datum mora biti YYYY-MM-DD: ${iso}`)
  const [y, mo, d] = [Number(m[1]), Number(m[2]), Number(m[3])]
  if (mo < 1 || mo > 12 || d < 1 || d > daysInMonth(y, mo)) {
    throw new EngineError("invalid_date", `Nepostojeći datum: ${iso}`)
  }
  return daysFromCivil(y, mo, d)
}

/** Broj dana → `YYYY-MM-DD`. */
export function fromDayNumber(n: number): string {
  const [y, m, d] = civilFromDays(n)
  const pad = (x: number, w: number) => String(x).padStart(w, "0")
  return `${pad(y, 4)}-${pad(m, 2)}-${pad(d, 2)}`
}

export function addDays(iso: string, days: number): string {
  return fromDayNumber(toDayNumber(iso) + days)
}

/** Razlika u danima `b − a`. */
export function diffDays(a: string, b: string): number {
  return toDayNumber(b) - toDayNumber(a)
}

/** Indeks dana u nedelji: pon = 0 … ned = 6 (1970-01-01 je četvrtak). */
export function weekdayIndex(iso: string): number {
  return (((toDayNumber(iso) + 3) % 7) + 7) % 7
}

export function weekdayOf(iso: string): ScheduleDay {
  return SCHEDULE_DAYS[weekdayIndex(iso)]
}

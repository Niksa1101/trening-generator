// Čista logika tajmera (TECH §8): stanje se računa iz zidnog sata (`startedAt`, pauze), ne iz
// brojača `setInterval`-a, pa je tačno i posle pozadine ili reload-a. Bez I/O i bez `Date.now()`:
// `now` se uvek prosleđuje (testovi, hook `useIntervalClock`).

interface ClockBase {
  /** Zidni sat (ms) kad je tajmer pokrenut. */
  startedAt: number
  /** Trenutak pauze ili null. */
  pausedAt: number | null
  /** Ukupno trajanje ranijih pauza (ms). */
  pausedMs: number
}

/** Odbrojavanje do kraja (pauza "300s", "Do 90s", "5s po pon."). */
export interface CountdownClock extends ClockBase {
  mode: "countdown"
  durationMs: number
}

/** Merenje proteklog vremena (pauza "min"). */
export interface StopwatchClock extends ClockBase {
  mode: "stopwatch"
}

/** Intervali (EMOM, beep test); `rounds = null` = bez kraja (beep test). */
export interface IntervalClock extends ClockBase {
  mode: "interval"
  intervalMs: number
  rounds: number | null
}

export type ClockConfig = CountdownClock | StopwatchClock | IntervalClock

export interface ClockState {
  /** Proteklo vreme bez pauza (ms). */
  elapsedMs: number
  /** Odbrojavanje: do kraja; interval: do kraja tekućeg intervala; štoperica: null. */
  remainingMs: number | null
  /** Odbrojavanje posle isteka (ms), inače 0. */
  overtimeMs: number
  /** Odbrojavanje isteklo ili svi intervali završeni. */
  expired: boolean
  /** Interval: tekući interval od 0 (posle kraja = broj intervala); ostalo 0. */
  round: number
  /** Interval: broj potpuno završenih intervala. */
  completedRounds: number
  paused: boolean
  /** Odložen start (priprema): ms do početka, inače 0. */
  startsInMs: number
}

/** Proteklo vreme (ms) bez pauza, nikad negativno. */
export function elapsedOf(c: ClockConfig, now: number): number {
  const at = c.pausedAt ?? now
  return Math.max(0, at - c.startedAt - c.pausedMs)
}

/** Stanje tajmera u trenutku `now`. */
export function clockState(c: ClockConfig, now: number): ClockState {
  const elapsedMs = elapsedOf(c, now)
  const paused = c.pausedAt !== null
  const startsInMs = paused ? 0 : Math.max(0, c.startedAt + c.pausedMs - now)
  switch (c.mode) {
    case "countdown": {
      const left = c.durationMs - elapsedMs
      return {
        elapsedMs,
        remainingMs: Math.max(0, left),
        overtimeMs: Math.max(0, -left),
        expired: left <= 0,
        round: 0,
        completedRounds: 0,
        paused,
        startsInMs,
      }
    }
    case "stopwatch":
      return {
        elapsedMs,
        remainingMs: null,
        overtimeMs: 0,
        expired: false,
        round: 0,
        completedRounds: 0,
        paused,
        startsInMs,
      }
    case "interval": {
      const raw = Math.floor(elapsedMs / c.intervalMs)
      const total = c.rounds
      const expired = total !== null && raw >= total
      const round = expired ? total : raw
      return {
        elapsedMs,
        remainingMs: expired ? 0 : c.intervalMs - (elapsedMs % c.intervalMs),
        overtimeMs: 0,
        expired,
        round,
        completedRounds: round,
        paused,
        startsInMs,
      }
    }
  }
}

/** Pauza / nastavak (vraća novu konfiguraciju). */
export function pauseClock<C extends ClockConfig>(c: C, now: number): C {
  return c.pausedAt === null ? { ...c, pausedAt: now } : c
}

export function resumeClock<C extends ClockConfig>(c: C, now: number): C {
  if (c.pausedAt === null) return c
  return { ...c, pausedAt: null, pausedMs: c.pausedMs + (now - c.pausedAt) }
}

/** Produžava odbrojavanje ("+15s"). */
export function extendClock(c: CountdownClock, ms: number): CountdownClock {
  return { ...c, durationMs: Math.max(0, c.durationMs + ms) }
}

// ---------------------------------------------------------------------------
// Signali (zvuk / vibracija)
// ---------------------------------------------------------------------------

export type CueTone = "tick" | "start" | "end"

export interface Cue {
  /** Stabilan ključ (isti signal se ne zakazuje dvaput). */
  key: string
  /** Zidni sat (ms). */
  at: number
  tone: CueTone
}

/** Zidni sat (ms) za trenutak `elapsed` proteklog vremena (važi dok tajmer nije pauziran). */
function wallAt(c: ClockConfig, elapsed: number): number {
  return c.startedAt + c.pausedMs + elapsed
}

/** Upozorenje 3-2-1 pre trenutka `edgeElapsed`. */
function countdownTicks(
  c: ClockConfig,
  prefix: string,
  edgeElapsed: number,
  minElapsed: number
): Cue[] {
  const out: Cue[] = []
  for (const s of [3, 2, 1]) {
    const e = edgeElapsed - s * 1000
    if (e >= minElapsed)
      out.push({ key: `${prefix}-t${s}`, at: wallAt(c, e), tone: "tick" })
  }
  return out
}

/**
 * Signali od `now` do `now + horizonMs` (F6.2: zvuk na početku intervala i 3-2-1; pauza: 3-2-1
 * i kraj). Pauziran tajmer i štoperica nemaju signale. Zvuk se zakazuje unapred (Web Audio), pa
 * svira tačno i kad pregledač uspori tajmere u pozadini.
 */
export function upcomingCues(
  c: ClockConfig,
  now: number,
  horizonMs: number
): Cue[] {
  if (c.pausedAt !== null || c.mode === "stopwatch") return []
  const elapsed = elapsedOf(c, now)
  const until = elapsed + horizonMs
  const inWindow = (cue: Cue) => cue.at >= now && cue.at <= now + horizonMs
  if (c.mode === "countdown") {
    if (elapsed >= c.durationMs) return []
    return [
      ...countdownTicks(c, "end", c.durationMs, 0),
      { key: "end", at: wallAt(c, c.durationMs), tone: "end" as const },
    ].filter(inWindow)
  }
  const out: Cue[] = []
  const first = Math.max(0, Math.floor(elapsed / c.intervalMs))
  const last = Math.floor(until / c.intervalMs) + 1
  for (let k = first; k <= last; k++) {
    if (c.rounds !== null && k > c.rounds) break
    const edge = k * c.intervalMs
    const final = c.rounds !== null && k === c.rounds
    // Prvi interval: 3-2-1 samo ako je start odložen (priprema pre EMOM-a / beep testa).
    out.push(
      ...countdownTicks(
        c,
        `r${k}`,
        edge,
        k === 0 ? Number.NEGATIVE_INFINITY : (k - 1) * c.intervalMs
      )
    )
    out.push({
      key: `r${k}`,
      at: wallAt(c, edge),
      tone: final ? "end" : "start",
    })
  }
  return out.filter(inWindow)
}

/** "1:05" (minuti:sekunde); odbrojavanje zaokružuje nagore, da "0:00" znači kraj. */
export function formatClock(ms: number, roundUp = false): string {
  const total = roundUp ? Math.ceil(ms / 1000) : Math.floor(ms / 1000)
  const s = Math.max(0, total)
  const m = Math.floor(s / 60)
  return `${m}:${String(s % 60).padStart(2, "0")}`
}

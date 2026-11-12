import { describe, expect, it } from "vitest"

import {
  clockState,
  type CountdownClock,
  extendClock,
  formatClock,
  type IntervalClock,
  pauseClock,
  resumeClock,
  upcomingCues,
} from "@/components/timer/clock"

const T0 = 1_700_000_000_000
const base = { startedAt: T0, pausedAt: null, pausedMs: 0 }

describe("clockState: odbrojavanje", () => {
  const c: CountdownClock = { ...base, mode: "countdown", durationMs: 90_000 }

  it("računa preostalo iz zidnog sata", () => {
    const s = clockState(c, T0 + 30_000)
    expect(s.remainingMs).toBe(60_000)
    expect(s.expired).toBe(false)
    expect(s.overtimeMs).toBe(0)
  })

  it("posle dugog boravka u pozadini odmah zna da je isteklo", () => {
    const s = clockState(c, T0 + 10 * 60_000)
    expect(s.expired).toBe(true)
    expect(s.remainingMs).toBe(0)
    expect(s.overtimeMs).toBe(10 * 60_000 - 90_000)
  })

  it("tačno na kraju je isteklo", () => {
    expect(clockState(c, T0 + 90_000).expired).toBe(true)
  })

  it("pauza zaustavlja vreme, nastavak oduzima trajanje pauze", () => {
    const paused = pauseClock(c, T0 + 20_000)
    expect(clockState(paused, T0 + 80_000).remainingMs).toBe(70_000)
    const resumed = resumeClock(paused, T0 + 80_000)
    expect(resumed.pausedMs).toBe(60_000)
    expect(clockState(resumed, T0 + 90_000).remainingMs).toBe(60_000)
  })

  it("+15s produžava odbrojavanje", () => {
    const longer = extendClock(c, 15_000)
    expect(clockState(longer, T0 + 90_000).remainingMs).toBe(15_000)
  })

  it("vreme pre starta (pomeren sat) nije negativno", () => {
    expect(clockState(c, T0 - 5_000).elapsedMs).toBe(0)
  })
})

describe("clockState: štoperica (pauza 'min')", () => {
  it("meri proteklo vreme bez kraja", () => {
    const s = clockState({ ...base, mode: "stopwatch" }, T0 + 75_000)
    expect(s.elapsedMs).toBe(75_000)
    expect(s.remainingMs).toBeNull()
    expect(s.expired).toBe(false)
  })
})

describe("clockState: intervali (EMOM, beep)", () => {
  const emom: IntervalClock = {
    ...base,
    mode: "interval",
    intervalMs: 40_000,
    rounds: 15,
  }

  it("krug i preostalo u krugu", () => {
    const s = clockState(emom, T0 + 100_000)
    expect(s.round).toBe(2)
    expect(s.completedRounds).toBe(2)
    expect(s.remainingMs).toBe(20_000)
    expect(s.expired).toBe(false)
  })

  it("posle svih krugova je završeno i krug ne prelazi broj krugova", () => {
    const s = clockState(emom, T0 + 40_000 * 15 + 5)
    expect(s.expired).toBe(true)
    expect(s.round).toBe(15)
    expect(s.completedRounds).toBe(15)
    expect(s.remainingMs).toBe(0)
  })

  it("bez broja krugova (beep test) nema kraja", () => {
    const beep: IntervalClock = { ...emom, intervalMs: 30_000, rounds: null }
    const s = clockState(beep, T0 + 30_000 * 40 + 1)
    expect(s.expired).toBe(false)
    expect(s.round).toBe(40)
  })
})

describe("upcomingCues", () => {
  it("odbrojavanje: 3-2-1 i kraj u prozoru", () => {
    const c: CountdownClock = { ...base, mode: "countdown", durationMs: 10_000 }
    const cues = upcomingCues(c, T0, 60_000)
    expect(cues.map((q) => [q.key, q.at - T0, q.tone])).toEqual([
      ["end-t3", 7_000, "tick"],
      ["end-t2", 8_000, "tick"],
      ["end-t1", 9_000, "tick"],
      ["end", 10_000, "end"],
    ])
    // Već prošli signali se ne vraćaju.
    expect(upcomingCues(c, T0 + 8_500, 60_000).map((q) => q.key)).toEqual([
      "end-t1",
      "end",
    ])
  })

  it("interval: početak svakog intervala, 3-2-1 i završni signal", () => {
    const c: IntervalClock = {
      ...base,
      mode: "interval",
      intervalMs: 10_000,
      rounds: 2,
    }
    const cues = upcomingCues(c, T0, 60_000)
    expect(cues.map((q) => q.key)).toEqual([
      "r0",
      "r1-t3",
      "r1-t2",
      "r1-t1",
      "r1",
      "r2-t3",
      "r2-t2",
      "r2-t1",
      "r2",
    ])
    expect(cues.find((q) => q.key === "r1")?.tone).toBe("start")
    expect(cues.find((q) => q.key === "r2")?.tone).toBe("end")
  })

  it("horizont ograničava broj signala (beep test bez kraja)", () => {
    const c: IntervalClock = {
      ...base,
      mode: "interval",
      intervalMs: 30_000,
      rounds: null,
    }
    const cues = upcomingCues(c, T0 + 1_000, 40_000)
    expect(cues.every((q) => q.at <= T0 + 41_000 && q.at >= T0 + 1_000)).toBe(
      true
    )
    expect(cues.map((q) => q.key)).toEqual(["r1-t3", "r1-t2", "r1-t1", "r1"])
  })

  it("pauziran tajmer i štoperica nemaju signale", () => {
    const c: CountdownClock = {
      ...base,
      mode: "countdown",
      durationMs: 10_000,
      pausedAt: T0 + 1_000,
    }
    expect(upcomingCues(c, T0 + 2_000, 60_000)).toEqual([])
    expect(upcomingCues({ ...base, mode: "stopwatch" }, T0, 60_000)).toEqual([])
  })
})

describe("formatClock", () => {
  it("minuti:sekunde, odbrojavanje nagore", () => {
    expect(formatClock(65_000)).toBe("1:05")
    expect(formatClock(59_001, true)).toBe("1:00")
    expect(formatClock(0, true)).toBe("0:00")
    expect(formatClock(-3_000)).toBe("0:00")
  })
})

describe("odložen start (priprema)", () => {
  it("pre starta: startsInMs, prvi interval nije počeo, 3-2-1 pre početka", () => {
    const c: IntervalClock = {
      ...base,
      mode: "interval",
      intervalMs: 60_000,
      rounds: null,
    }
    const s = clockState(c, T0 - 5_000)
    expect(s.startsInMs).toBe(5_000)
    expect(s.elapsedMs).toBe(0)
    expect(s.round).toBe(0)
    const keys = upcomingCues(c, T0 - 5_000, 10_000).map((q) => q.key)
    expect(keys).toEqual(["r0-t3", "r0-t2", "r0-t1", "r0"])
    expect(clockState(c, T0 + 1).startsInMs).toBe(0)
  })
})

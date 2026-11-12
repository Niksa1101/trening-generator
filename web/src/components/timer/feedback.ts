"use client"

import { useEffect } from "react"

import type { Cue, CueTone } from "./clock"

// Zvuk, vibracija i budan ekran za tajmere (TECH §8, PRD F6.4). Zvuk je Web Audio oscilator
// (bez audio fajlova, bez CSP izuzetaka), zakazan unapred na satu AudioContext-a, pa svira na
// vreme i kad pregledač uspori JS tajmere u pozadini.

type AudioCtor = typeof AudioContext

let ctx: AudioContext | null = null

function audioCtor(): AudioCtor | null {
  if (typeof window === "undefined") return null
  const w = window as unknown as {
    AudioContext?: AudioCtor
    webkitAudioContext?: AudioCtor
  }
  return w.AudioContext ?? w.webkitAudioContext ?? null
}

/** Pravi/budi AudioContext; zove se iz korisničke akcije (pregledač inače ne pušta zvuk). */
export function unlockAudio(): void {
  const Ctor = audioCtor()
  if (!Ctor) return
  try {
    ctx ??= new Ctor()
    if (ctx.state === "suspended") void ctx.resume()
  } catch {
    ctx = null
  }
}

function runningContext(): AudioContext | null {
  return ctx && ctx.state === "running" ? ctx : null
}

const TONES: Record<CueTone, { freq: number; dur: number; gain: number }[]> = {
  tick: [{ freq: 880, dur: 0.12, gain: 0.25 }],
  start: [{ freq: 1320, dur: 0.3, gain: 0.35 }],
  end: [
    { freq: 660, dur: 0.22, gain: 0.35 },
    { freq: 990, dur: 0.45, gain: 0.35 },
  ],
}

function playAt(
  ac: AudioContext,
  when: number,
  tone: CueTone
): OscillatorNode[] {
  const out: OscillatorNode[] = []
  let t = Math.max(when, ac.currentTime)
  for (const part of TONES[tone]) {
    const osc = ac.createOscillator()
    const g = ac.createGain()
    osc.type = "sine"
    osc.frequency.value = part.freq
    g.gain.setValueAtTime(0.0001, t)
    g.gain.exponentialRampToValueAtTime(part.gain, t + 0.01)
    g.gain.exponentialRampToValueAtTime(0.0001, t + part.dur)
    osc.connect(g).connect(ac.destination)
    osc.start(t)
    osc.stop(t + part.dur + 0.02)
    out.push(osc)
    t += part.dur + 0.04
  }
  return out
}

/** Jedan beep odmah (npr. proba zvuka). */
export function playTone(tone: CueTone): void {
  unlockAudio()
  const ac = runningContext()
  if (ac) playAt(ac, ac.currentTime, tone)
}

/**
 * Zakazuje signale tajmera: nove dodaje, promenjene (npr. +15s) i nestale (preskoči, pauza)
 * otkazuje. `sync` se zove na svakom otkucaju sa signalima iz `upcomingCues`.
 */
export class CueScheduler {
  private scheduled = new Map<string, { at: number; nodes: OscillatorNode[] }>()

  sync(cues: readonly Cue[], enabled: boolean, now = Date.now()): void {
    const ac = enabled ? runningContext() : null
    const wanted = new Map(cues.map((c) => [c.key, c]))
    for (const [key, s] of this.scheduled) {
      const cue = wanted.get(key)
      if (s.at <= now) {
        // Već odsvirano (ili svira): samo zaboravi kad i signal nestane iz prozora.
        if (!cue) this.scheduled.delete(key)
        continue
      }
      if (!ac || !cue || Math.abs(cue.at - s.at) > 40) {
        for (const n of s.nodes) {
          try {
            n.stop()
          } catch {
            // već zaustavljen
          }
        }
        this.scheduled.delete(key)
      }
    }
    if (!ac) return
    for (const cue of cues) {
      if (this.scheduled.has(cue.key) || cue.at < now - 50) continue
      const when = ac.currentTime + (cue.at - now) / 1000
      this.scheduled.set(cue.key, {
        at: cue.at,
        nodes: playAt(ac, when, cue.tone),
      })
    }
  }

  clear(): void {
    this.sync([], false)
    this.scheduled.clear()
  }
}

const VIBRATION: Record<CueTone, number | number[]> = {
  tick: 60,
  start: 200,
  end: [200, 100, 200],
}

export function vibrate(tone: CueTone): void {
  if (typeof navigator === "undefined" || !("vibrate" in navigator)) return
  try {
    navigator.vibrate(VIBRATION[tone])
  } catch {
    // nije podržano (npr. iOS)
  }
}

/** Screen Wake Lock dok je `active` (ponovo se traži kad se stranica vrati u prvi plan). */
export function useWakeLock(active: boolean): void {
  useEffect(() => {
    if (!active || typeof navigator === "undefined") return
    const nav = navigator as Navigator & {
      wakeLock?: { request(type: "screen"): Promise<WakeLockSentinel> }
    }
    if (!nav.wakeLock) return
    let sentinel: WakeLockSentinel | null = null
    let cancelled = false
    const request = () => {
      if (document.visibilityState !== "visible") return
      nav.wakeLock
        ?.request("screen")
        .then((s) => {
          if (cancelled) void s.release()
          else sentinel = s
        })
        .catch(() => {
          // odbijeno (štednja baterije, nepodržano)
        })
    }
    request()
    document.addEventListener("visibilitychange", request)
    return () => {
      cancelled = true
      document.removeEventListener("visibilitychange", request)
      void sentinel?.release().catch(() => {})
    }
  }, [active])
}

// Zajednički ulazi za testove rasporeda i generisanja ciklusa.

import type { CycleInput, Goal, Schedule, TestCode, TestInput } from "@/lib/engine"

import { BEAST_MAXES } from "./beast-golden"
import { LETNJI_MAXES } from "./letnji"
import { ZIMSKI_MAXES } from "./zimski-golden"

/** DB `user_settings.schedule` default (Sistem 13.7): pon/čet/sub upper, uto/pet noge. */
export const DEFAULT_SCHEDULE: Schedule = {
  pon: "upper",
  uto: "noge",
  sre: "odmor",
  cet: "upper",
  pet: "noge",
  sub: "upper",
  ned: "odmor",
}

/** Normalan režim, 4 upper (pon, sre, pet, ned) i 2 noge. */
export const FOUR_UPPER: Schedule = {
  pon: "upper",
  uto: "noge",
  sre: "upper",
  cet: "odmor",
  pet: "upper",
  sub: "noge",
  ned: "upper",
}

export const TWO_UPPER_ONE_LEG: Schedule = {
  pon: "upper",
  uto: "odmor",
  sre: "noge",
  cet: "odmor",
  pet: "upper",
  sub: "odmor",
  ned: "odmor",
}

export function testsFrom(maxes: Partial<Record<TestCode, number>>): TestInput[] {
  return (Object.entries(maxes) as [TestCode, number][]).map(([code, value]) => ({
    code,
    value,
  }))
}

export const MAXES_BY_GOAL: Record<Goal, Partial<Record<TestCode, number>>> = {
  izgled: LETNJI_MAXES,
  izdrzljivost: BEAST_MAXES,
  max: ZIMSKI_MAXES,
}

/** Dodatni skupovi maxeva za property testove (slabiji, jaki, bez AZ, sa malim brojevima). */
export const EXTRA_MAXES: Partial<Record<TestCode, number>>[] = [
  { AZ: 0, Z: 8, A: 15, P: 10, S: 20, B: 12 },
  { AZ: 15, Z: 60, A: 70, P: 80, S: 120, B: 40, BUR: 30, N: 50, Zs: 66, Ps: 90 },
  { AZ: 5, Z: 23, A: 31, P: 27, S: 41, B: 17, BUR: 9 },
]

export function cycleInput(over: Partial<CycleInput> & { goal: Goal }): CycleInput {
  return {
    elbowMode: false,
    startDate: "2026-11-16",
    schedule: DEFAULT_SCHEDULE,
    tests: testsFrom(MAXES_BY_GOAL[over.goal]),
    cycleOrdinal: 1,
    ...over,
  }
}

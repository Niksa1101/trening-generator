// Zajedničke pripreme za integracione testove izvršenja i lakat režima: korisnici, zaključan
// Letnji ciklus i zaključan lakat ciklus (servisi rade nad `trening_test`).
import {
  DEFAULT_SCHEDULE,
  type Schedule,
  user,
  userSettings,
} from "@/lib/db/schema"
import type { TestCode } from "@/lib/engine"
import type { ServiceContext } from "@/server/services"
import { createCycle, lockMaxes, saveTestResult } from "@/server/services"

import { LETNJI_MAXES } from "../engine/fixtures/letnji"
import type { TestDb } from "./db"

export const USER = "u-exec"
export const OTHER = "u-exec-other"
/** Ponedeljak, prvi dan test nedelje. */
export const START = "2026-11-16"
export const BEFORE = "2026-11-11"
/** Prvi trening dan (ponedeljak posle test nedelje). */
export const FIRST_TRAINING = "2026-11-23"

/** Lakat raspored: bez dva upper dana zaredom (pon, sre, pet upper; uto, sub noge). */
export const ELBOW_SCHEDULE: Schedule = {
  pon: "upper",
  uto: "noge",
  sre: "upper",
  cet: "odmor",
  pet: "upper",
  sub: "noge",
  ned: "odmor",
}

/** Kontekst servisa za dati dan (podne UTC), deterministički `now`. */
export function dayCtx(db: TestDb, today: string): ServiceContext {
  return { db, today, now: new Date(`${today}T12:00:00.000Z`) }
}

export async function seedUsers(db: TestDb): Promise<void> {
  await db.insert(user).values([
    { id: USER, name: "Exec", email: "exec@local.invalid", username: "exec" },
    {
      id: OTHER,
      name: "Drugi",
      email: "exec-drugi@local.invalid",
      username: "exec-drugi",
    },
  ])
  await db.insert(userSettings).values([{ userId: USER }, { userId: OTHER }])
}

/** Letnji ciklus sa maxevima iz golden fixture-a, zaključan pre prvog treninga. */
export async function lockedLetnji(db: TestDb, userId = USER): Promise<string> {
  const { cycleId } = await createCycle(
    userId,
    {
      goal: "izgled",
      elbowMode: false,
      schedule: DEFAULT_SCHEDULE,
      startDate: START,
    },
    dayCtx(db, BEFORE)
  )
  for (const [code, value] of Object.entries(LETNJI_MAXES) as [
    TestCode,
    number,
  ][]) {
    await saveTestResult(
      userId,
      cycleId,
      { code, rawValue: value },
      dayCtx(db, START)
    )
  }
  await lockMaxes(userId, cycleId, dayCtx(db, "2026-11-22"))
  return cycleId
}

/** Lakat ciklus (Letnji šablon, L0/P0), zaključan u test nedelji. */
export async function lockedElbow(db: TestDb, userId = USER): Promise<string> {
  const { cycleId } = await createCycle(
    userId,
    {
      goal: "izgled",
      elbowMode: true,
      schedule: ELBOW_SCHEDULE,
      startDate: START,
    },
    dayCtx(db, BEFORE)
  )
  for (const [code, value] of [
    ["Z", 20],
    ["A", 30],
    ["S", 40],
    ["B", 15],
  ] as const) {
    await saveTestResult(
      userId,
      cycleId,
      { code, rawValue: value },
      dayCtx(db, START)
    )
  }
  await lockMaxes(userId, cycleId, dayCtx(db, START))
  return cycleId
}

/** Uzastopni trenuci izmene sa uređaja (LWW). */
export function at(minute: number): Date {
  return new Date(Date.UTC(2026, 10, 20, 8, minute, 0))
}

let seq = 0
/** Deterministički UUID v4 oblika (za `client_id`). */
export function clientId(): string {
  seq += 1
  return `00000000-0000-4000-8000-${seq.toString(16).padStart(12, "0")}`
}

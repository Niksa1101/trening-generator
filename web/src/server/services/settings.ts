import { and, asc, eq } from "drizzle-orm"

import { toleratedVolume, userSettings } from "@/lib/db/schema"
import { DEFAULT_SCHEDULE, type Schedule } from "@/lib/db/schema/enums"
import { isExerciseCode } from "@/lib/engine/exercises"
import type { ExerciseCode } from "@/lib/engine/types"
import { scheduleSchema } from "@/lib/validation/schedule"

import { resolveContext, type ServiceContext } from "./context"
import { ServiceError } from "./errors"

// Podešavanja (PRD F11, DB §3.3): raspored za sledeći ciklus (aktivni ima snapshot), rehab/prehab,
// zvuk i vibracija; tolerisani volumen (F7.4) se primenjuje na sledeći ciklus i na sledeće
// preračunavanje lakat ciklusa (`confirmPhase`).

export interface SettingsView {
  schedule: Schedule
  rehabEnabled: boolean
  rehabText: string
  prehabEnabled: boolean
  prehabText: string
  soundEnabled: boolean
  vibrationEnabled: boolean
  timezone: string
  /** ISO trenutak poslednje izmene. */
  updatedAt: string
}

export interface UpdateSettingsInput {
  schedule?: Schedule
  rehabEnabled?: boolean
  rehabText?: string
  prehabEnabled?: boolean
  prehabText?: string
  soundEnabled?: boolean
  vibrationEnabled?: boolean
}

type SettingsRow = typeof userSettings.$inferSelect

function settingsView(r: SettingsRow): SettingsView {
  return {
    schedule: r.schedule ?? DEFAULT_SCHEDULE,
    rehabEnabled: r.rehabEnabled,
    rehabText: r.rehabText,
    prehabEnabled: r.prehabEnabled,
    prehabText: r.prehabText,
    soundEnabled: r.soundEnabled,
    vibrationEnabled: r.vibrationEnabled,
    timezone: r.timezone,
    updatedAt: r.updatedAt.toISOString(),
  }
}

/** Podešavanja korisnika; red sa podrazumevanim vrednostima se pravi ako ne postoji (seed ga pravi). */
export async function getSettings(
  userId: string,
  context?: ServiceContext
): Promise<SettingsView> {
  const { db } = resolveContext(context)
  const read = async () =>
    (
      await db
        .select()
        .from(userSettings)
        .where(eq(userSettings.userId, userId))
        .limit(1)
    )[0]
  // Čitanje bez upisa (layout ga zove pri svakom renderu); red se pravi lenjo samo ako fali.
  const existing = await read()
  if (existing) return settingsView(existing)
  const [created] = await db
    .insert(userSettings)
    .values({ userId })
    .onConflictDoNothing()
    .returning()
  // Trka sa paralelnim zahtevom: red je upravo napravio drugi zahtev.
  return settingsView(created ?? (await read())!)
}

export async function updateSettings(
  userId: string,
  patch: UpdateSettingsInput,
  context?: ServiceContext
): Promise<SettingsView> {
  const ctx = resolveContext(context)
  if (patch.schedule) {
    const parsed = scheduleSchema.safeParse(patch.schedule)
    if (!parsed.success) {
      throw new ServiceError(
        "invalid",
        parsed.error.issues.map((i) => i.message).join(" ")
      )
    }
  }
  const set: Partial<typeof userSettings.$inferInsert> = {
    updatedAt: ctx.now,
  }
  for (const key of [
    "schedule",
    "rehabEnabled",
    "rehabText",
    "prehabEnabled",
    "prehabText",
    "soundEnabled",
    "vibrationEnabled",
  ] as const) {
    if (patch[key] !== undefined) Object.assign(set, { [key]: patch[key] })
  }
  const [row] = await ctx.db
    .insert(userSettings)
    .values({ userId, ...set })
    .onConflictDoUpdate({ target: userSettings.userId, set })
    .returning()
  return settingsView(row)
}

// ---------------------------------------------------------------------------
// Tolerisani volumen (F7.4)
// ---------------------------------------------------------------------------

export interface ToleratedView {
  exercise: ExerciseCode
  repsPerSet: number | null
  totalPerSession: number | null
  note: string | null
  updatedAt: string
}

export interface UpsertToleratedInput {
  exercise: string
  repsPerSet?: number | null
  totalPerSession?: number | null
  note?: string | null
}

/** Tolerisani volumen korisnika, po kodu vežbe (stabilan redosled za `inputs_hash`). */
export async function listTolerated(
  userId: string,
  context?: ServiceContext
): Promise<ToleratedView[]> {
  const { db } = resolveContext(context)
  const rows = await db
    .select()
    .from(toleratedVolume)
    .where(eq(toleratedVolume.userId, userId))
    .orderBy(asc(toleratedVolume.exerciseCode))
  return rows
    .filter((r) => isExerciseCode(r.exerciseCode))
    .map((r) => ({
      exercise: r.exerciseCode as ExerciseCode,
      repsPerSet: r.repsPerSet,
      totalPerSession: r.totalPerSession,
      note: r.note,
      updatedAt: r.updatedAt.toISOString(),
    }))
    .sort((a, b) => a.exercise.localeCompare(b.exercise))
}

/** Upis ili izmena (vežba iz kataloga, bar jedno polje: isto kao check u bazi). */
export async function upsertTolerated(
  userId: string,
  input: UpsertToleratedInput,
  context?: ServiceContext
): Promise<ToleratedView> {
  const ctx = resolveContext(context)
  if (!isExerciseCode(input.exercise))
    throw new ServiceError("invalid", "Nepoznata vežba")
  const repsPerSet = input.repsPerSet ?? null
  const totalPerSession = input.totalPerSession ?? null
  if (repsPerSet === null && totalPerSession === null) {
    throw new ServiceError(
      "invalid",
      "Unesi ponavljanja po seriji ili ukupno po treningu"
    )
  }
  const values = {
    repsPerSet,
    totalPerSession,
    note: input.note ?? null,
    updatedAt: ctx.now,
  }
  const [row] = await ctx.db
    .insert(toleratedVolume)
    .values({ userId, exerciseCode: input.exercise, ...values })
    .onConflictDoUpdate({
      target: [toleratedVolume.userId, toleratedVolume.exerciseCode],
      set: values,
    })
    .returning()
  return {
    exercise: row.exerciseCode as ExerciseCode,
    repsPerSet: row.repsPerSet,
    totalPerSession: row.totalPerSession,
    note: row.note,
    updatedAt: row.updatedAt.toISOString(),
  }
}

export async function deleteTolerated(
  userId: string,
  exercise: string,
  context?: ServiceContext
): Promise<void> {
  const { db } = resolveContext(context)
  const rows = await db
    .delete(toleratedVolume)
    .where(
      and(
        eq(toleratedVolume.userId, userId),
        eq(toleratedVolume.exerciseCode, exercise)
      )
    )
    .returning({ id: toleratedVolume.id })
  if (!rows.length)
    throw new ServiceError("not_found", "Vežba nema tolerisani volumen")
}

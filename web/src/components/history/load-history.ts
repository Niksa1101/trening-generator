import { notFound } from "next/navigation"

import { historyCycleSchema } from "@/lib/validation/history"
import { ServiceError } from "@/server/services"

/** `cycleId` iz URL-a: neispravan UUID ili tuđ/nepostojeći ciklus → 404 (ne otkriva postojanje). */
export function parseCycleId(raw: string): string {
  const parsed = historyCycleSchema.safeParse({ cycleId: raw })
  if (!parsed.success) notFound()
  return parsed.data.cycleId
}

/** Poziv servisa koji za nepostojeći ili tuđ ciklus baca `not_found` → 404 stranica. */
export async function orNotFound<T>(load: () => Promise<T>): Promise<T> {
  try {
    return await load()
  } catch (error) {
    if (error instanceof ServiceError && error.code === "not_found") notFound()
    throw error
  }
}

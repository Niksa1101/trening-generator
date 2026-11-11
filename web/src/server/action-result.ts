import type { z } from "zod"

import { RATE_LIMIT_MESSAGE, RateLimitError } from "@/lib/ratelimit"

import { ServiceError } from "./services/errors"

// Zajednički oblik rezultata server akcija plana (TECH §5). Greške servisa i limitera postaju
// `{ ok: false, error }` sa porukom za korisnika; neočekivane greške se bacaju dalje (Next 500).

export type ActionResult<T = undefined> =
  | ({ ok: true } & (T extends undefined ? object : { data: T }))
  | { ok: false; error: string; fieldErrors?: Record<string, string[]> }

export function ok(): { ok: true }
export function ok<T>(data: T): { ok: true; data: T }
export function ok<T>(data?: T) {
  return data === undefined
    ? { ok: true as const }
    : { ok: true as const, data }
}

/** Zod greška → prva poruka + greške po polju (za formu). */
export function invalidInput(error: z.ZodError): {
  ok: false
  error: string
  fieldErrors: Record<string, string[]>
} {
  const fieldErrors: Record<string, string[]> = {}
  for (const issue of error.issues) {
    const key = issue.path.map(String).join(".") || "_"
    ;(fieldErrors[key] ??= []).push(issue.message)
  }
  return {
    ok: false,
    error: error.issues[0]?.message ?? "Proveri unete podatke",
    fieldErrors,
  }
}

export function actionFailure(error: unknown): { ok: false; error: string } {
  if (error instanceof ServiceError) return { ok: false, error: error.message }
  if (error instanceof RateLimitError)
    return { ok: false, error: RATE_LIMIT_MESSAGE }
  throw error
}

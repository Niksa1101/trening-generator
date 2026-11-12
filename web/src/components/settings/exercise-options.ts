import { EXERCISES } from "@/lib/engine/exercises"
import type { ExerciseCode } from "@/lib/engine/types"

import type { ExerciseOption } from "./tolerated-form"

/**
 * Vežbe za tolerisani volumen (F7.4): vuča i potisak u ponavljanjima, bez pred-vežbi propadanja
 * (isti skup kao u čarobnjaku). Poziva se na serveru (katalog ne ide u klijentski bundle).
 */
export function toleratedExerciseOptions(): ExerciseOption[] {
  return (Object.keys(EXERCISES) as ExerciseCode[])
    .filter((c) => {
      const e = EXERCISES[c]
      return (
        (e.pattern === "vuca" || e.pattern === "potisak") &&
        e.unit === "reps" &&
        e.family !== "p_prevezba"
      )
    })
    .map((c) => ({ code: c, name: EXERCISES[c].name }))
}

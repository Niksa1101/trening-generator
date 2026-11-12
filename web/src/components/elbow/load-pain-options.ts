import type { PainMoment } from "@/lib/db/schema/enums"
import { addDaysIso } from "@/lib/format/date"
import { exerciseName } from "@/lib/format/notation"
import {
  getDay,
  getPainReminders,
  listPainLogs,
  PAIN_REMINDER_DAYS,
  type PainLogView,
} from "@/server/services"

import type { PainTrainingOption } from "./pain-log-form"

/**
 * Treninzi za formu bola (F7.7): dani aktivnog lakat ciklusa od danas do `PAIN_REMINDER_DAYS`
 * unazad koji nisu odmor (isti prozor kao podsetnik na "Danas"), sa vežbama dana i postojećim
 * unosima. Neodrađen dan je dozvoljen (server prima `tokom` od dana treninga).
 */
export async function loadPainOptions(
  userId: string,
  cycleId: string,
  today: string
): Promise<{ options: PainTrainingOption[]; logs: PainLogView[] }> {
  const reminders = await getPainReminders(userId)
  const dates = Array.from({ length: PAIN_REMINDER_DAYS + 1 }, (_, i) =>
    addDaysIso(today, i - PAIN_REMINDER_DAYS)
  )
  const days = await Promise.all(
    dates.map((d) => getDay(userId, d, { cycleId }))
  )
  const options: PainTrainingOption[] = []
  for (const day of days) {
    if (!day || day.dayType === "odmor") continue
    const codes: string[] = []
    for (const b of day.blocks) {
      if (
        b.kind === "tekst" ||
        b.kind === "test" ||
        b.kind === "abs" ||
        b.kind === "hiit"
      )
        continue
      for (const i of b.items)
        if (!codes.includes(i.exerciseCode)) codes.push(i.exerciseCode)
    }
    const moments: PainMoment[] =
      day.date < today ? ["tokom", "sutradan"] : ["tokom"]
    options.push({
      planDayId: day.id,
      date: day.date,
      title: day.title,
      exercises: codes.map((code) => ({ code, name: exerciseName(code) })),
      moments,
      missing: reminders.find((r) => r.planDayId === day.id)?.missing ?? [],
    })
  }
  const logs = options.length ? await listPainLogs(userId, cycleId) : []
  return { options, logs }
}

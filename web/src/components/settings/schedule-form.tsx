"use client"

import { useRouter } from "next/navigation"
import { useMemo, useState } from "react"
import { toast } from "sonner"

import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import {
  SCHEDULE_DAYS,
  SCHEDULE_SLOTS,
  type Schedule,
  type ScheduleDay,
  type ScheduleSlot,
} from "@/lib/db/schema/enums"
import { SCHEDULE_DAY_LABEL, SCHEDULE_SLOT_LABEL } from "@/lib/format/labels"
import { cn } from "@/lib/utils"
import {
  consecutiveUpperPairs,
  scheduleSchema,
} from "@/lib/validation/schedule"
import { updateSettingsAction } from "@/server/actions/settings"

function DayRow({
  day,
  value,
  onChange,
}: {
  day: ScheduleDay
  value: ScheduleSlot
  onChange: (slot: ScheduleSlot) => void
}) {
  return (
    <fieldset className="flex flex-col gap-1.5 sm:flex-row sm:items-center sm:justify-between">
      <legend className="float-left text-sm font-medium sm:w-28">
        {SCHEDULE_DAY_LABEL[day]}
      </legend>
      <div className="clear-left grid grid-cols-3 gap-1 rounded-lg bg-muted p-1 sm:w-72">
        {SCHEDULE_SLOTS.map((slot) => (
          <label
            key={slot}
            className={cn(
              "flex min-h-11 cursor-pointer items-center justify-center rounded-md text-sm transition-colors has-focus-visible:ring-3 has-focus-visible:ring-ring/50",
              value === slot
                ? "bg-background font-semibold text-foreground shadow-xs"
                : "text-muted-foreground hover:text-foreground"
            )}
          >
            <input
              type="radio"
              name={`podesavanja-raspored-${day}`}
              value={slot}
              checked={value === slot}
              onChange={() => onChange(slot)}
              className="sr-only"
            />
            {SCHEDULE_SLOT_LABEL[slot]}
          </label>
        ))}
      </div>
    </fieldset>
  )
}

/** Nedeljni raspored (F11): važi za sledeći ciklus, provera istom Zod šemom kao server. */
export function ScheduleForm({ initial }: { initial: Schedule }) {
  const router = useRouter()
  const [saved, setSaved] = useState<Schedule>(initial)
  const [schedule, setSchedule] = useState<Schedule>(initial)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const issues = useMemo(() => {
    const parsed = scheduleSchema.safeParse(schedule)
    return parsed.success ? [] : parsed.error.issues.map((i) => i.message)
  }, [schedule])
  const pairs = consecutiveUpperPairs(schedule)
  const dirty = SCHEDULE_DAYS.some((d) => schedule[d] !== saved[d])

  async function save() {
    setError(null)
    setPending(true)
    const res = await updateSettingsAction({ schedule })
    setPending(false)
    if (!res.ok) {
      setError(res.error)
      return
    }
    setSaved(res.data.schedule)
    toast.success("Raspored je sačuvan za sledeći ciklus.")
    router.refresh()
  }

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-3">
        {SCHEDULE_DAYS.map((d) => (
          <DayRow
            key={d}
            day={d}
            value={schedule[d]}
            onChange={(slot) => setSchedule((s) => ({ ...s, [d]: slot }))}
          />
        ))}
      </div>
      {issues.length > 0 && (
        <Alert variant="destructive">
          <AlertDescription>
            <ul>
              {issues.map((m) => (
                <li key={m}>{m}</li>
              ))}
            </ul>
          </AlertDescription>
        </Alert>
      )}
      {issues.length === 0 && pairs.length > 0 && (
        <p className="rounded-lg bg-amber-400/10 px-3 py-2 text-sm text-amber-100">
          Za lakat ciklus ovaj raspored ne prolazi: gornji dani ne smeju biti
          zaredom (
          {pairs
            .map(
              ([a, b]) => `${SCHEDULE_DAY_LABEL[a]} → ${SCHEDULE_DAY_LABEL[b]}`
            )
            .join(", ")}
          ). Čarobnjak će tražiti izmenu.
        </p>
      )}
      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}
      <div className="flex flex-col gap-2 sm:flex-row">
        <Button
          className="h-11"
          onClick={save}
          disabled={pending || !dirty || issues.length > 0}
        >
          {pending ? "Čuvam…" : "Sačuvaj raspored"}
        </Button>
        {dirty && (
          <Button
            variant="ghost"
            className="h-11"
            onClick={() => setSchedule(saved)}
          >
            Poništi izmene
          </Button>
        )}
      </div>
    </div>
  )
}

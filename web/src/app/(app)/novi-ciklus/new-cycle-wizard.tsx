"use client"

import {
  ArrowLeftIcon,
  ArrowRightIcon,
  PlusIcon,
  TrashIcon,
} from "@phosphor-icons/react"
import { useRouter } from "next/navigation"
import { type ReactNode, useId, useMemo, useState } from "react"
import { toast } from "sonner"

import { MedicalNote } from "@/components/elbow/medical-note"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Progress } from "@/components/ui/progress"
import {
  SCHEDULE_DAYS,
  SCHEDULE_SLOTS,
  type Schedule,
  type ScheduleDay,
  type ScheduleSlot,
} from "@/lib/db/schema/enums"
import type { ElbowPhases, ToleratedVolume } from "@/lib/engine/elbow-policy"
import type { ExerciseCode, Goal } from "@/lib/engine/types"
import { addDaysIso, formatIsoDate } from "@/lib/format/date"
import {
  GOAL_LABEL,
  SCHEDULE_DAY_LABEL,
  SCHEDULE_SLOT_LABEL,
} from "@/lib/format/labels"
import { cn } from "@/lib/utils"
import { TOLERATED_MAX_ITEMS } from "@/lib/validation/cycle"
import { scheduleSchemaFor } from "@/lib/validation/schedule"
import { createCycleAction } from "@/server/actions/cycle"

export interface ExerciseOption {
  code: ExerciseCode
  name: string
}

interface Props {
  today: string
  defaultStartDate: string
  defaultSchedule: Schedule
  savedTolerated: ToleratedVolume[]
  elbowStart: { phases: ElbowPhases; continued: boolean }
  exerciseOptions: ExerciseOption[]
}

/** PRD §3: cilj → šablon. Kratak opis po Sistemu 8. */
const GOALS: { goal: Goal; template: string; weeks: number; text: string }[] = [
  {
    goal: "max",
    template: "Zimski",
    weeks: 6,
    text: "Više ponavljanja u jednoj seriji: tempo serije, top serije od maxa sa zastajanjem, myo setovi i JR/ladder zadržaji. Ned. 6–7 su faza MAXXING iz originalnih podataka: top serije do 105% Zs, penalty serije, izdržaji TH/BH, piramide 1-N-N-1 i kružni EMOM sa opadajućim brojem ponavljanja.",
  },
  {
    goal: "izdrzljivost",
    template: "Beast",
    weeks: 7,
    text: "Radni kapacitet: talasi, lestvice do 3,5–4 × MAX, EMOM sa burpijem i kružni trening nogu sa minimalnom pauzom.",
  },
  {
    goal: "izgled",
    template: "Letnji",
    weeks: 6,
    text: "Sagorevanje i definicija: superseti, kompleksi, piramide i EMOM, ABS posle gornjih dana i HIIT posle nogu.",
  },
]

/** Predlog vežbi za tolerisani volumen (PRD F7.4: zgib, australijski, sklek piramida). */
const SUGGESTED: ExerciseCode[] = ["zgib", "australijski_zgib", "sklek"]

interface ToleratedRow {
  key: number
  exercise: ExerciseCode
  repsPerSet: string
  totalPerSession: string
}

type StepId = "cilj" | "lakat" | "tolerisano" | "raspored" | "datum"

const STEP_TITLE: Record<StepId, string> = {
  cilj: "Cilj",
  lakat: "Povreda laktova",
  tolerisano: "Tolerisani volumen",
  raspored: "Raspored",
  datum: "Datum početka",
}

function toInt(v: string): number | null {
  if (v.trim() === "") return null
  const n = Number(v)
  return Number.isInteger(n) ? n : NaN
}

/** Kartica izbora sa nativnim radio dugmetom (pristupačno, dodirna meta ≥ 44px). */
function ChoiceCard({
  name,
  value,
  checked,
  onChange,
  title,
  children,
}: {
  name: string
  value: string
  checked: boolean
  onChange: () => void
  title: ReactNode
  children?: ReactNode
}) {
  return (
    <label
      className={cn(
        "flex min-h-14 cursor-pointer gap-3 rounded-xl border bg-card px-4 py-3 transition-colors has-focus-visible:ring-3 has-focus-visible:ring-ring/50",
        checked ? "border-primary bg-primary/10" : "hover:bg-muted/50"
      )}
    >
      <input
        type="radio"
        name={name}
        value={value}
        checked={checked}
        onChange={onChange}
        className="mt-1 size-4 shrink-0 accent-[var(--primary)]"
      />
      <span className="flex flex-col gap-1">
        <span className="font-medium">{title}</span>
        {children && (
          <span className="text-sm text-muted-foreground">{children}</span>
        )}
      </span>
    </label>
  )
}

/** Jedan dan rasporeda: segmentni izbor Gornji / Noge / Odmor. */
function ScheduleRow({
  day,
  value,
  onChange,
  invalid,
}: {
  day: ScheduleDay
  value: ScheduleSlot
  onChange: (slot: ScheduleSlot) => void
  invalid: boolean
}) {
  return (
    <fieldset className="flex flex-col gap-1.5 sm:flex-row sm:items-center sm:justify-between">
      <legend className="float-left text-sm font-medium sm:w-28">
        {SCHEDULE_DAY_LABEL[day]}
      </legend>
      <div
        className={cn(
          "clear-left grid grid-cols-3 gap-1 rounded-lg bg-muted p-1 sm:w-72",
          invalid && "ring-2 ring-destructive/60"
        )}
      >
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
              name={`raspored-${day}`}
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

export function NewCycleWizard({
  today,
  defaultStartDate,
  defaultSchedule,
  savedTolerated,
  elbowStart,
  exerciseOptions,
}: Props) {
  const router = useRouter()
  const ids = useId()
  const [goal, setGoal] = useState<Goal>("izgled")
  const [elbowMode, setElbowMode] = useState(false)
  const [schedule, setSchedule] = useState<Schedule>(defaultSchedule)
  const [startDate, setStartDate] = useState(defaultStartDate)
  const [rows, setRows] = useState<ToleratedRow[]>(() => {
    const base: ToleratedRow[] = savedTolerated.map((t, i) => ({
      key: i,
      exercise: t.exercise,
      repsPerSet: t.repsPerSet?.toString() ?? "",
      totalPerSession: t.totalPerSession?.toString() ?? "",
    }))
    for (const code of SUGGESTED) {
      if (!base.some((r) => r.exercise === code)) {
        base.push({
          key: base.length,
          exercise: code,
          repsPerSet: "",
          totalPerSession: "",
        })
      }
    }
    return base
  })
  const [nextKey, setNextKey] = useState(100)
  const [stepIndex, setStepIndex] = useState(0)
  const [error, setError] = useState<string | null>(null)
  const [pending, setPending] = useState(false)

  const steps: StepId[] = elbowMode
    ? ["cilj", "lakat", "tolerisano", "raspored", "datum"]
    : ["cilj", "lakat", "raspored", "datum"]
  const step = steps[Math.min(stepIndex, steps.length - 1)]

  const scheduleIssues = useMemo(() => {
    const parsed = scheduleSchemaFor(elbowMode).safeParse(schedule)
    return parsed.success ? [] : parsed.error.issues
  }, [schedule, elbowMode])
  const invalidDays = new Set(scheduleIssues.flatMap((i) => i.path.map(String)))

  const toleratedIssues = rows.flatMap((r) => {
    const name =
      exerciseOptions.find((o) => o.code === r.exercise)?.name ?? r.exercise
    const a = toInt(r.repsPerSet)
    const b = toInt(r.totalPerSession)
    const out: string[] = []
    if (Number.isNaN(a) || (a !== null && (a < 1 || a > 200)))
      out.push(`${name}: ponavljanja po seriji 1–200`)
    if (Number.isNaN(b) || (b !== null && (b < 1 || b > 2000)))
      out.push(`${name}: ukupno po treningu 1–2000`)
    return out
  })
  const duplicate =
    new Set(rows.map((r) => r.exercise)).size !== rows.length
      ? ["Svaka vežba može da se navede samo jednom"]
      : []

  const dateIssue = !/^\d{4}-\d{2}-\d{2}$/.test(startDate)
    ? "Izaberi datum"
    : startDate < today
      ? "Datum početka ne može biti u prošlosti"
      : null

  const stepValid: Record<StepId, boolean> = {
    cilj: true,
    lakat: true,
    tolerisano: toleratedIssues.length === 0 && duplicate.length === 0,
    raspored: scheduleIssues.length === 0,
    datum: dateIssue === null,
  }

  function go(delta: number) {
    setError(null)
    setStepIndex((i) => Math.max(0, Math.min(steps.length - 1, i + delta)))
  }

  async function submit() {
    setError(null)
    setPending(true)
    const tolerated = elbowMode
      ? rows
          .map((r) => ({
            exercise: r.exercise,
            repsPerSet: toInt(r.repsPerSet),
            totalPerSession: toInt(r.totalPerSession),
          }))
          .filter((t) => t.repsPerSet !== null || t.totalPerSession !== null)
      : undefined
    const res = await createCycleAction({
      goal,
      elbowMode,
      ...(tolerated ? { tolerated } : {}),
      schedule,
      startDate,
    })
    if (!res.ok) {
      setPending(false)
      setError(res.error)
      return
    }
    toast.success("Ciklus je napravljen. Sledi test nedelja.")
    router.push("/test-nedelja")
  }

  const goalInfo = GOALS.find((g) => g.goal === goal)!
  const last = stepIndex === steps.length - 1

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-col gap-2">
        <p className="text-sm text-muted-foreground" aria-live="polite">
          Korak {stepIndex + 1} od {steps.length}: {STEP_TITLE[step]}
        </p>
        <Progress
          value={((stepIndex + 1) / steps.length) * 100}
          aria-label="Napredak čarobnjaka"
        />
      </div>

      {step === "cilj" && (
        <fieldset className="flex flex-col gap-3">
          <legend className="mb-2 font-heading text-lg font-semibold">
            Šta ti je cilj ovog ciklusa?
          </legend>
          {GOALS.map((g) => (
            <ChoiceCard
              key={g.goal}
              name="cilj"
              value={g.goal}
              checked={goal === g.goal}
              onChange={() => setGoal(g.goal)}
              title={
                <>
                  {GOAL_LABEL[g.goal]}{" "}
                  <span className="font-normal text-muted-foreground">
                    · {g.template}, {g.weeks} trening nedelja
                  </span>
                </>
              }
            >
              {g.text}
            </ChoiceCard>
          ))}
          <p className="text-sm text-muted-foreground">
            Ciklus: test nedelja → trening → deload 2 nedelje → retest.
          </p>
        </fieldset>
      )}

      {step === "lakat" && (
        <div className="flex flex-col gap-4">
          <fieldset className="flex flex-col gap-3">
            <legend className="mb-2 font-heading text-lg font-semibold">
              Da li imaš povredu laktova?
            </legend>
            <ChoiceCard
              name="lakat"
              value="ne"
              checked={!elbowMode}
              onChange={() => setElbowMode(false)}
              title="Ne"
            >
              Normalan plan.
            </ChoiceCard>
            <ChoiceCard
              name="lakat"
              value="da"
              checked={elbowMode}
              onChange={() => setElbowMode(true)}
              title="Da, uključi režim „Povreda laktova”"
            >
              Plan se prilagođava fazama L0–L4 (vuča) i P0–P4 (propadanje). Bira
              se samo sada i ne menja se do kraja ciklusa.
            </ChoiceCard>
          </fieldset>
          {elbowMode && (
            <>
              <MedicalNote />
              <section
                aria-labelledby={`${ids}-faze`}
                className="flex flex-col gap-2 rounded-xl bg-card px-4 py-3 ring-1 ring-foreground/10"
              >
                <h2 id={`${ids}-faze`} className="font-medium">
                  Početne faze: {elbowStart.phases.elbow} i{" "}
                  {elbowStart.phases.dips}
                </h2>
                <p className="text-sm text-muted-foreground">
                  {elbowStart.continued
                    ? "Nastavlja se od poslednje potvrđene faze prethodnog lakat ciklusa."
                    : "Prvi lakat ciklus kreće od L0 i P0: vuča najviše 60% i bez AZ, MAX, top serija, myo i chin-upa, EMOM interval najmanje 60s, bez propadanja (pred-vežbe)."}
                </p>
                <p className="text-sm text-muted-foreground">
                  Test nedelja: vuča se testira sa 2 ponavljanja u rezervi
                  (aplikacija dodaje 2), a AZ, propadanje i beep Z/P se ne
                  testiraju.
                </p>
              </section>
            </>
          )}
        </div>
      )}

      {step === "tolerisano" && (
        <div className="flex flex-col gap-4">
          <div>
            <h2 className="font-heading text-lg font-semibold">
              Šta sada radiš bez bola?
            </h2>
            <p className="text-sm text-muted-foreground">
              Plan nikad ne ide ispod ovoga, a nedeljni rast je najviše +15%.
              Upiši ponavljanja po seriji i/ili ukupno po treningu. Prazne
              redove preskačemo.
            </p>
          </div>
          <ul className="flex flex-col gap-3">
            {rows.map((r) => (
              <li
                key={r.key}
                className="flex flex-col gap-3 rounded-xl bg-card px-4 py-3 ring-1 ring-foreground/10"
              >
                <div className="flex items-end gap-2">
                  <div className="flex flex-1 flex-col gap-1.5">
                    <Label htmlFor={`${ids}-ex-${r.key}`}>Vežba</Label>
                    <select
                      id={`${ids}-ex-${r.key}`}
                      value={r.exercise}
                      onChange={(e) =>
                        setRows((rs) =>
                          rs.map((x) =>
                            x.key === r.key
                              ? {
                                  ...x,
                                  exercise: e.target.value as ExerciseCode,
                                }
                              : x
                          )
                        )
                      }
                      className="h-11 w-full rounded-md border border-input bg-input/30 px-3 text-sm outline-none focus-visible:ring-3 focus-visible:ring-ring/50"
                    >
                      {exerciseOptions.map((o) => (
                        <option key={o.code} value={o.code}>
                          {o.name}
                        </option>
                      ))}
                    </select>
                  </div>
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon-lg"
                    className="size-11"
                    aria-label="Ukloni vežbu"
                    onClick={() =>
                      setRows((rs) => rs.filter((x) => x.key !== r.key))
                    }
                  >
                    <TrashIcon />
                  </Button>
                </div>
                <div className="grid grid-cols-2 gap-3">
                  <div className="flex flex-col gap-1.5">
                    <Label htmlFor={`${ids}-rps-${r.key}`}>Po seriji</Label>
                    <Input
                      id={`${ids}-rps-${r.key}`}
                      inputMode="numeric"
                      pattern="[0-9]*"
                      placeholder="npr. 5"
                      className="h-11"
                      value={r.repsPerSet}
                      onChange={(e) =>
                        setRows((rs) =>
                          rs.map((x) =>
                            x.key === r.key
                              ? { ...x, repsPerSet: e.target.value }
                              : x
                          )
                        )
                      }
                    />
                  </div>
                  <div className="flex flex-col gap-1.5">
                    <Label htmlFor={`${ids}-tot-${r.key}`}>Ukupno</Label>
                    <Input
                      id={`${ids}-tot-${r.key}`}
                      inputMode="numeric"
                      pattern="[0-9]*"
                      placeholder="npr. 170"
                      className="h-11"
                      value={r.totalPerSession}
                      onChange={(e) =>
                        setRows((rs) =>
                          rs.map((x) =>
                            x.key === r.key
                              ? { ...x, totalPerSession: e.target.value }
                              : x
                          )
                        )
                      }
                    />
                  </div>
                </div>
              </li>
            ))}
          </ul>
          {rows.length < TOLERATED_MAX_ITEMS && (
            <Button
              type="button"
              variant="outline"
              className="h-11"
              onClick={() => {
                const free =
                  exerciseOptions.find(
                    (o) => !rows.some((r) => r.exercise === o.code)
                  ) ?? exerciseOptions[0]
                setRows((rs) => [
                  ...rs,
                  {
                    key: nextKey,
                    exercise: free.code,
                    repsPerSet: "",
                    totalPerSession: "",
                  },
                ])
                setNextKey((k) => k + 1)
              }}
            >
              <PlusIcon /> Dodaj vežbu
            </Button>
          )}
          {[...toleratedIssues, ...duplicate].length > 0 && (
            <Alert variant="destructive">
              <AlertDescription>
                <ul>
                  {[...toleratedIssues, ...duplicate].map((m) => (
                    <li key={m}>{m}</li>
                  ))}
                </ul>
              </AlertDescription>
            </Alert>
          )}
        </div>
      )}

      {step === "raspored" && (
        <div className="flex flex-col gap-4">
          <div>
            <h2 className="font-heading text-lg font-semibold">
              Nedeljni raspored
            </h2>
            <p className="text-sm text-muted-foreground">
              2–4 dana za gornji deo i 1–2 dana nogu.
              {elbowMode &&
                " U lakat režimu dva gornja dana ne smeju biti zaredom."}{" "}
              Raspored se pamti uz ciklus.
            </p>
          </div>
          <div className="flex flex-col gap-3">
            {SCHEDULE_DAYS.map((d) => (
              <ScheduleRow
                key={d}
                day={d}
                value={schedule[d]}
                invalid={invalidDays.has(d)}
                onChange={(slot) => setSchedule((s) => ({ ...s, [d]: slot }))}
              />
            ))}
          </div>
          <Button
            type="button"
            variant="ghost"
            className="h-11 self-start"
            onClick={() => setSchedule(defaultSchedule)}
          >
            Vrati sačuvani raspored
          </Button>
          {scheduleIssues.length > 0 && (
            <Alert variant="destructive">
              <AlertDescription>
                <ul>
                  {scheduleIssues.map((i) => (
                    <li key={i.message}>{i.message}</li>
                  ))}
                </ul>
              </AlertDescription>
            </Alert>
          )}
        </div>
      )}

      {step === "datum" && (
        <div className="flex flex-col gap-4">
          <div className="flex flex-col gap-1.5">
            <Label
              htmlFor={`${ids}-datum`}
              className="font-heading text-lg font-semibold"
            >
              Prvi dan test nedelje
            </Label>
            <Input
              id={`${ids}-datum`}
              type="date"
              min={today}
              value={startDate}
              onChange={(e) => setStartDate(e.target.value)}
              className="h-11 w-full sm:w-60"
              aria-invalid={!!dateIssue}
              aria-describedby={`${ids}-datum-opis`}
            />
            <p
              id={`${ids}-datum-opis`}
              className="text-sm text-muted-foreground"
            >
              {dateIssue ??
                `Test nedelja: ${formatIsoDate(startDate, "medium")} – ${formatIsoDate(addDaysIso(startDate, 6), "medium")}. Podrazumevano sledeći ponedeljak.`}
            </p>
          </div>
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1.5 rounded-xl bg-card px-4 py-3 text-sm ring-1 ring-foreground/10">
            <dt className="text-muted-foreground">Cilj</dt>
            <dd>
              {GOAL_LABEL[goal]} ({goalInfo.template})
            </dd>
            <dt className="text-muted-foreground">Laktovi</dt>
            <dd>
              {elbowMode
                ? `lakat režim, od ${elbowStart.phases.elbow}/${elbowStart.phases.dips}`
                : "normalan plan"}
            </dd>
            <dt className="text-muted-foreground">Raspored</dt>
            <dd>
              {SCHEDULE_DAYS.map(
                (d) =>
                  `${SCHEDULE_DAY_LABEL[d].slice(0, 3)} ${SCHEDULE_SLOT_LABEL[schedule[d]].toLowerCase()}`
              ).join(", ")}
            </dd>
          </dl>
        </div>
      )}

      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}

      <div className="flex gap-3">
        {stepIndex > 0 && (
          <Button
            type="button"
            variant="outline"
            className="h-11 flex-1"
            onClick={() => go(-1)}
            disabled={pending}
          >
            <ArrowLeftIcon /> Nazad
          </Button>
        )}
        {last ? (
          <Button
            type="button"
            className="h-11 flex-1"
            onClick={submit}
            disabled={pending || !Object.values(stepValid).every(Boolean)}
          >
            {pending ? "Pravim ciklus…" : "Napravi ciklus"}
          </Button>
        ) : (
          <Button
            type="button"
            className="h-11 flex-1"
            onClick={() => go(1)}
            disabled={!stepValid[step]}
          >
            Dalje <ArrowRightIcon />
          </Button>
        )}
      </div>
    </div>
  )
}

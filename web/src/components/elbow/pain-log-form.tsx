"use client"

import { MinusIcon, PlusIcon } from "@phosphor-icons/react"
import { useRouter } from "next/navigation"
import { useId, useMemo, useState } from "react"
import { toast } from "sonner"

import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Label } from "@/components/ui/label"
import type { PainMoment } from "@/lib/db/schema/enums"
import type { ExerciseCode } from "@/lib/engine/types"
import { formatIsoDate } from "@/lib/format/date"
import {
  ARM_LABEL,
  cellKey,
  clampPainScore,
  ELBOW_SIDE_LABEL,
  PAIN_CELLS,
  PAIN_MOMENT_LABEL,
  type PainCellKey,
  painFormInitial,
  painFormToPayloads,
  type PainScores,
  painSeverity,
  worstPainCell,
} from "@/lib/format/elbow"
import { recordPain } from "@/lib/offline/record"
import { cn } from "@/lib/utils"

import { MedicalNote } from "./medical-note"

// Forma bola (PRD F7.7): posle treninga / sutradan ujutru, 0–10 po laktu i strani, opciono vežba
// i beleška. Odluka faze se donosi po gorem laktu (Sistem 13.4).

export interface PainTrainingOption {
  planDayId: string
  date: string
  title: string
  /** Vežbe tog dana (opcioni izbor uz unos). */
  exercises: { code: string; name: string }[]
  /** Momenti koji su već dostupni (sutradan tek od dana posle treninga). */
  moments: PainMoment[]
  /** Momenti bez unosa (podsetnik). */
  missing: PainMoment[]
}

export interface PainLogEntryLike {
  planDayId: string
  moment: PainMoment
  arm: "levi" | "desni"
  side: "spolja" | "unutra"
  score: number
  exerciseCode: string | null
  note: string | null
}

const SEVERITY_CLASS = {
  nizak: "text-green-300",
  srednji: "text-amber-300",
  visok: "text-red-300",
} as const

function ScoreRow({
  id,
  label,
  value,
  onChange,
}: {
  id: string
  label: string
  value: number
  onChange: (v: number) => void
}) {
  const sev = painSeverity(value)
  return (
    <div className="flex flex-col gap-1.5">
      <div className="flex items-baseline justify-between gap-2">
        <Label htmlFor={id} className="text-sm">
          {label}
        </Label>
        <span
          className={cn(
            "font-mono text-lg font-semibold tabular-nums",
            SEVERITY_CLASS[sev]
          )}
          aria-hidden
        >
          {value}/10
        </span>
      </div>
      <div className="flex items-center gap-2">
        <Button
          type="button"
          variant="outline"
          className="size-11 shrink-0"
          aria-label={`${label}: manje`}
          disabled={value <= 0}
          onClick={() => onChange(clampPainScore(value - 1))}
        >
          <MinusIcon />
        </Button>
        <input
          id={id}
          type="range"
          min={0}
          max={10}
          step={1}
          value={value}
          aria-valuetext={`${value} od 10`}
          onChange={(e) => onChange(clampPainScore(Number(e.target.value)))}
          className="h-11 min-w-0 flex-1 cursor-pointer accent-[var(--primary)]"
        />
        <Button
          type="button"
          variant="outline"
          className="size-11 shrink-0"
          aria-label={`${label}: više`}
          disabled={value >= 10}
          onClick={() => onChange(clampPainScore(value + 1))}
        >
          <PlusIcon />
        </Button>
      </div>
    </div>
  )
}

function PainEntryFields({
  option,
  moment,
  logs,
}: {
  option: PainTrainingOption
  moment: PainMoment
  logs: readonly PainLogEntryLike[]
}) {
  const router = useRouter()
  const ids = useId()
  const initial = useMemo(
    () => painFormInitial(logs, option.planDayId, moment),
    [logs, option.planDayId, moment]
  )
  const [scores, setScores] = useState<PainScores>(initial.scores)
  const [exerciseCode, setExerciseCode] = useState<string>(
    initial.exerciseCode ?? ""
  )
  const [note, setNote] = useState(initial.note)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const worst = worstPainCell(scores)

  async function save() {
    setError(null)
    setPending(true)
    const payloads = painFormToPayloads({
      planDayId: option.planDayId,
      moment,
      scores,
      exerciseCode: exerciseCode || null,
      note,
    })
    let proposals = 0
    let queued = false
    for (const p of payloads) {
      const out = await recordPain({
        ...p,
        exerciseCode: p.exerciseCode as ExerciseCode | null,
      }).result
      if (out.state === "error") {
        setPending(false)
        setError(out.error)
        return
      }
      if (out.state === "saved") proposals = out.data.proposals.length
      else queued = true
    }
    setPending(false)
    if (queued) {
      // Bez mreže (F12): unosi su u outboxu i šalju se kad se veza vrati.
      toast.success(
        "Bol je sačuvan na uređaju i biće poslat kad se veza vrati."
      )
      return
    }
    toast.success(
      proposals > 0
        ? "Bol je sačuvan. Postoji predlog faze na stranici Lakat."
        : "Bol je sačuvan."
    )
    router.refresh()
  }

  return (
    <div className="flex flex-col gap-4">
      {initial.existing && (
        <p className="text-sm text-muted-foreground">
          Za ovaj trening već postoji unos (
          {PAIN_MOMENT_LABEL[moment].toLowerCase()}
          ). Čuvanje ga menja.
        </p>
      )}
      <fieldset className="flex flex-col gap-4">
        <legend className="mb-2 text-sm font-medium">
          Bol 0–10 (0 = nimalo, 10 = najjači)
        </legend>
        {PAIN_CELLS.map(({ arm, side }) => {
          const key: PainCellKey = cellKey(arm, side)
          return (
            <ScoreRow
              key={key}
              id={`${ids}-${key}`}
              label={`${ARM_LABEL[arm]} lakat, ${ELBOW_SIDE_LABEL[side]}`}
              value={scores[key]}
              onChange={(v) => setScores((s) => ({ ...s, [key]: v }))}
            />
          )
        })}
      </fieldset>

      <p
        className="rounded-lg bg-muted/50 px-3 py-2 text-sm"
        aria-live="polite"
      >
        Odluka se donosi po gorem laktu:{" "}
        <span
          className={cn(
            "font-semibold",
            SEVERITY_CLASS[painSeverity(worst.score)]
          )}
        >
          {worst.score === 0
            ? "bez bola (0/10)"
            : `${ARM_LABEL[worst.arm].toLowerCase()}, ${ELBOW_SIDE_LABEL[worst.side]} ${worst.score}/10`}
        </span>
        {worst.score > 5 && " · preko 5/10 plan ide fazu nazad."}
      </p>

      {option.exercises.length > 0 && (
        <div className="flex flex-col gap-1.5">
          <Label htmlFor={`${ids}-vezba`}>Vežba koja je bolela (opciono)</Label>
          <select
            id={`${ids}-vezba`}
            value={exerciseCode}
            onChange={(e) => setExerciseCode(e.target.value)}
            className="h-11 rounded-lg border border-input bg-background px-3 text-sm focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none"
          >
            <option value="">Bez vežbe</option>
            {option.exercises.map((e) => (
              <option key={e.code} value={e.code}>
                {e.name}
              </option>
            ))}
          </select>
        </div>
      )}

      <div className="flex flex-col gap-1.5">
        <Label htmlFor={`${ids}-beleska`}>Beleška (opciono)</Label>
        <textarea
          id={`${ids}-beleska`}
          value={note}
          maxLength={2000}
          rows={3}
          onChange={(e) => setNote(e.target.value)}
          className="min-h-11 rounded-lg border border-input bg-background px-3 py-2 text-sm focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none"
          placeholder="npr. bolelo pri spuštanju"
        />
      </div>

      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}
      <Button className="h-11" onClick={save} disabled={pending}>
        {pending ? "Čuvam…" : "Sačuvaj bol"}
      </Button>
    </div>
  )
}

/**
 * Bol log (F7.7) sa izborom treninga i momenta. `initialDayId` / `initialMoment` dolaze sa banera
 * na "Danas" (`/lakat?dan=…&moment=…`).
 */
export function PainLogForm({
  options,
  logs,
  initialDayId,
  initialMoment,
}: {
  options: PainTrainingOption[]
  logs: PainLogEntryLike[]
  initialDayId?: string
  initialMoment?: PainMoment
}) {
  const ids = useId()
  const first =
    options.find((o) => o.planDayId === initialDayId) ??
    options.find((o) => o.missing.length > 0) ??
    options[options.length - 1]
  const [dayId, setDayId] = useState(first?.planDayId ?? "")
  const option = options.find((o) => o.planDayId === dayId) ?? first
  const pickMoment = (o: PainTrainingOption | undefined): PainMoment => {
    if (!o) return "tokom"
    if (
      initialMoment &&
      o.planDayId === initialDayId &&
      o.moments.includes(initialMoment)
    )
      return initialMoment
    return (
      o.missing.find((m) => o.moments.includes(m)) ??
      o.moments[o.moments.length - 1]
    )
  }
  const [moment, setMoment] = useState<PainMoment>(pickMoment(first))

  if (!option) {
    return (
      <div className="flex flex-col gap-3">
        <MedicalNote />
        <p className="rounded-xl border border-dashed px-4 py-5 text-sm text-muted-foreground">
          Nema treninga u poslednja 3 dana za unos bola.
        </p>
      </div>
    )
  }
  const activeMoment = option.moments.includes(moment)
    ? moment
    : option.moments[0]

  return (
    <div className="flex flex-col gap-4">
      <MedicalNote />
      <fieldset className="flex flex-col gap-2">
        <legend className="mb-1 text-sm font-medium">Trening</legend>
        {options.map((o) => (
          <label
            key={o.planDayId}
            className={cn(
              "flex min-h-11 cursor-pointer items-center gap-3 rounded-lg border px-3 py-2 text-sm has-focus-visible:ring-3 has-focus-visible:ring-ring/50",
              o.planDayId === option.planDayId
                ? "border-primary bg-primary/10"
                : "hover:bg-muted/50"
            )}
          >
            <input
              type="radio"
              name={`${ids}-trening`}
              value={o.planDayId}
              checked={o.planDayId === option.planDayId}
              onChange={() => {
                setDayId(o.planDayId)
                setMoment(pickMoment(o))
              }}
              className="size-4 shrink-0 accent-[var(--primary)]"
            />
            <span className="flex min-w-0 flex-col">
              <span className="font-medium">{o.title}</span>
              <span className="text-xs text-muted-foreground">
                {formatIsoDate(o.date, "medium")}
                {o.missing.length > 0 &&
                  ` · nedostaje: ${o.missing.map((m) => PAIN_MOMENT_LABEL[m].toLowerCase()).join(", ")}`}
              </span>
            </span>
          </label>
        ))}
      </fieldset>

      <fieldset className="flex flex-col gap-2">
        <legend className="mb-1 text-sm font-medium">Kada</legend>
        <div className="grid grid-cols-2 gap-1 rounded-lg bg-muted p-1">
          {(["tokom", "sutradan"] as const).map((m) => {
            const available = option.moments.includes(m)
            return (
              <label
                key={m}
                className={cn(
                  "flex min-h-11 items-center justify-center rounded-md px-2 text-center text-sm transition-colors has-focus-visible:ring-3 has-focus-visible:ring-ring/50",
                  activeMoment === m
                    ? "bg-background font-semibold text-foreground shadow-xs"
                    : "text-muted-foreground",
                  available
                    ? "cursor-pointer hover:text-foreground"
                    : "cursor-not-allowed opacity-50"
                )}
              >
                <input
                  type="radio"
                  name={`${ids}-moment`}
                  value={m}
                  checked={activeMoment === m}
                  disabled={!available}
                  onChange={() => setMoment(m)}
                  className="sr-only"
                />
                {PAIN_MOMENT_LABEL[m]}
              </label>
            )
          })}
        </div>
        {!option.moments.includes("sutradan") && (
          <p className="text-xs text-muted-foreground">
            Unos za sutradan je moguć od jutra posle treninga.
          </p>
        )}
      </fieldset>

      <PainEntryFields
        key={`${option.planDayId}-${activeMoment}`}
        option={option}
        moment={activeMoment}
        logs={logs}
      />
    </div>
  )
}

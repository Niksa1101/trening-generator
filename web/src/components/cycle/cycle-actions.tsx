"use client"

import { useRouter } from "next/navigation"
import { useId, useState } from "react"
import { toast } from "sonner"

import { MedicalNote } from "@/components/elbow/medical-note"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { GOALS, type Goal } from "@/lib/engine/types"
import { GOAL_LABEL, TEMPLATE_LABEL } from "@/lib/format/labels"
import { cn } from "@/lib/utils"
import {
  completeRetestAction,
  lockMaxesAction,
  setNextGoalAction,
} from "@/server/actions/cycle"

import { ConfirmDialog } from "./confirm-dialog"

const TEMPLATE_OF: Record<Goal, keyof typeof TEMPLATE_LABEL> = {
  max: "zimski",
  izdrzljivost: "beast",
  izgled: "letnji",
}

function Segmented<T extends string>({
  name,
  legend,
  options,
  value,
  onChange,
}: {
  name: string
  legend: string
  options: { value: T; label: string }[]
  value: T
  onChange: (v: T) => void
}) {
  return (
    <fieldset className="flex flex-col gap-2">
      <legend className="mb-1 text-sm font-medium">{legend}</legend>
      <div className="grid gap-2 sm:grid-cols-3">
        {options.map((o) => (
          <label
            key={o.value}
            className={cn(
              "flex min-h-11 cursor-pointer items-center gap-2 rounded-lg border px-3 text-sm has-focus-visible:ring-3 has-focus-visible:ring-ring/50",
              value === o.value
                ? "border-primary bg-primary/10 font-medium"
                : "hover:bg-muted/50"
            )}
          >
            <input
              type="radio"
              name={name}
              value={o.value}
              checked={value === o.value}
              onChange={() => onChange(o.value)}
              className="size-4 accent-[var(--primary)]"
            />
            {o.label}
          </label>
        ))}
      </div>
    </fieldset>
  )
}

const goalOptions = GOALS.map((g) => ({
  value: g,
  label: `${GOAL_LABEL[g]} (${TEMPLATE_LABEL[TEMPLATE_OF[g]]})`,
}))

/** "Zaključaj maxeve" (F2.7): generiše plan i vodi na Danas. */
export function LockMaxesButton({
  cycleId,
  disabled,
}: {
  cycleId: string
  disabled?: boolean
}) {
  const router = useRouter()
  const [error, setError] = useState<string | null>(null)
  return (
    <div className="flex flex-col gap-3">
      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}
      <ConfirmDialog
        triggerLabel="Zaključaj maxeve"
        title="Zaključati maxeve?"
        description="Iz ovih maxeva se generiše ceo ciklus (trening, deload i retest). Posle toga se rezultati test nedelje ne mogu menjati."
        confirmLabel="Zaključaj i generiši"
        pendingLabel="Generišem plan…"
        disabled={disabled}
        onConfirm={async () => {
          setError(null)
          const res = await lockMaxesAction({ cycleId })
          if (!res.ok) {
            setError(res.error)
            return true
          }
          toast.success("Maxevi su zaključani, plan je spreman.")
          router.push("/danas")
          return true
        }}
      />
    </div>
  )
}

/** Sledeći cilj na kraju deloada (F3.3); retest dani se prilagođavaju (burpi za izdržljivost). */
export function NextGoalForm({
  cycleId,
  current,
}: {
  cycleId: string
  current: Goal
}) {
  const router = useRouter()
  const id = useId()
  const [goal, setGoal] = useState<Goal>(current)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function save() {
    setError(null)
    setPending(true)
    const res = await setNextGoalAction({ cycleId, nextGoal: goal })
    setPending(false)
    if (!res.ok) {
      setError(res.error)
      return
    }
    toast.success(`Sledeći cilj: ${GOAL_LABEL[goal]}`)
    router.refresh()
  }

  return (
    <div className="flex flex-col gap-3">
      <Segmented
        name={`${id}-cilj`}
        legend="Sledeći cilj"
        options={goalOptions}
        value={goal}
        onChange={setGoal}
      />
      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}
      <Button
        className="h-11"
        variant="outline"
        onClick={save}
        disabled={pending || goal === current}
      >
        {pending ? "Čuvam…" : "Sačuvaj sledeći cilj"}
      </Button>
    </div>
  )
}

/** "Zaključaj nove maxeve" (posle retesta): završava ciklus i pravi sledeći bez test nedelje. */
export function CompleteRetestForm({
  cycleId,
  defaultGoal,
  defaultElbowMode,
  disabled,
}: {
  cycleId: string
  defaultGoal: Goal
  defaultElbowMode: boolean
  disabled?: boolean
}) {
  const router = useRouter()
  const id = useId()
  const [goal, setGoal] = useState<Goal>(defaultGoal)
  const [elbow, setElbow] = useState<"da" | "ne">(
    defaultElbowMode ? "da" : "ne"
  )
  const [error, setError] = useState<string | null>(null)

  return (
    <div className="flex flex-col gap-4">
      <Segmented
        name={`${id}-cilj`}
        legend="Cilj sledećeg ciklusa"
        options={goalOptions}
        value={goal}
        onChange={setGoal}
      />
      <Segmented
        name={`${id}-lakat`}
        legend="Povreda laktova u sledećem ciklusu"
        options={[
          { value: "ne", label: "Ne" },
          { value: "da", label: "Da (nastavlja od poslednje faze)" },
        ]}
        value={elbow}
        onChange={setElbow}
      />
      {elbow === "da" && <MedicalNote />}
      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}
      <ConfirmDialog
        triggerLabel="Zaključaj nove maxeve"
        title="Završiti ciklus?"
        description={`Ciklus se završava, a sledeći (${GOAL_LABEL[goal]}${elbow === "da" ? ", lakat režim" : ""}) kreće od retest maxeva, bez nove test nedelje.`}
        confirmLabel="Zaključaj i napravi sledeći"
        pendingLabel="Generišem plan…"
        disabled={disabled}
        onConfirm={async () => {
          setError(null)
          const res = await completeRetestAction({
            cycleId,
            nextGoal: goal,
            elbowMode: elbow === "da",
          })
          if (!res.ok) {
            setError(res.error)
            return true
          }
          toast.success("Novi ciklus je spreman.")
          router.push("/danas")
          router.refresh()
          return true
        }}
      />
    </div>
  )
}

"use client"

import { PencilSimpleIcon, PlusIcon, TrashIcon } from "@phosphor-icons/react"
import { useRouter } from "next/navigation"
import { useId, useState } from "react"
import { toast } from "sonner"

import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogTrigger,
} from "@/components/ui/alert-dialog"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { parseOptionalInt, toleratedSummary } from "@/lib/format/settings"
import {
  deleteToleratedAction,
  upsertToleratedAction,
} from "@/server/actions/settings"

export interface ToleratedItem {
  exercise: string
  repsPerSet: number | null
  totalPerSession: number | null
  note: string | null
}

export interface ExerciseOption {
  code: string
  name: string
}

function Editor({
  options,
  initial,
  lockedExercise,
  onDone,
}: {
  options: ExerciseOption[]
  initial: ToleratedItem
  /** Izmena postojeće vežbe: vežba se ne menja. */
  lockedExercise: boolean
  onDone: () => void
}) {
  const router = useRouter()
  const ids = useId()
  const [exercise, setExercise] = useState(initial.exercise)
  const [reps, setReps] = useState(initial.repsPerSet?.toString() ?? "")
  const [total, setTotal] = useState(initial.totalPerSession?.toString() ?? "")
  const [note, setNote] = useState(initial.note ?? "")
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function save() {
    setError(null)
    const repsPerSet = parseOptionalInt(reps)
    const totalPerSession = parseOptionalInt(total)
    if (Number.isNaN(repsPerSet) || Number.isNaN(totalPerSession)) {
      setError("Unesi cele brojeve.")
      return
    }
    if (repsPerSet === null && totalPerSession === null) {
      setError("Unesi ponavljanja po seriji ili ukupno po treningu.")
      return
    }
    setPending(true)
    const res = await upsertToleratedAction({
      exercise,
      repsPerSet,
      totalPerSession,
      note: note.trim() || null,
    })
    setPending(false)
    if (!res.ok) {
      setError(res.error)
      return
    }
    toast.success("Tolerisani volumen je sačuvan.")
    onDone()
    router.refresh()
  }

  const name = options.find((o) => o.code === exercise)?.name ?? exercise

  return (
    <div className="flex flex-col gap-3 rounded-lg border border-primary/40 p-3">
      {lockedExercise ? (
        <p className="font-medium">{name}</p>
      ) : (
        <div className="flex flex-col gap-1.5">
          <Label htmlFor={`${ids}-vezba`}>Vežba</Label>
          <select
            id={`${ids}-vezba`}
            value={exercise}
            onChange={(e) => setExercise(e.target.value)}
            className="h-11 rounded-lg border border-input bg-background px-3 text-sm focus-visible:ring-3 focus-visible:ring-ring/50 focus-visible:outline-none"
          >
            {options.map((o) => (
              <option key={o.code} value={o.code}>
                {o.name}
              </option>
            ))}
          </select>
        </div>
      )}
      <div className="grid grid-cols-2 gap-3">
        <div className="flex flex-col gap-1.5">
          <Label htmlFor={`${ids}-reps`}>Po seriji</Label>
          <Input
            id={`${ids}-reps`}
            inputMode="numeric"
            pattern="[0-9]*"
            placeholder="npr. 5"
            className="h-11"
            value={reps}
            onChange={(e) => setReps(e.target.value)}
          />
        </div>
        <div className="flex flex-col gap-1.5">
          <Label htmlFor={`${ids}-total`}>Ukupno po treningu</Label>
          <Input
            id={`${ids}-total`}
            inputMode="numeric"
            pattern="[0-9]*"
            placeholder="npr. 170"
            className="h-11"
            value={total}
            onChange={(e) => setTotal(e.target.value)}
          />
        </div>
      </div>
      <div className="flex flex-col gap-1.5">
        <Label htmlFor={`${ids}-note`}>Beleška (opciono)</Label>
        <Input
          id={`${ids}-note`}
          className="h-11"
          maxLength={2000}
          value={note}
          onChange={(e) => setNote(e.target.value)}
        />
      </div>
      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}
      <div className="grid grid-cols-2 gap-2">
        <Button className="h-11" onClick={save} disabled={pending}>
          {pending ? "Čuvam…" : "Sačuvaj"}
        </Button>
        <Button
          variant="ghost"
          className="h-11"
          onClick={onDone}
          disabled={pending}
        >
          Otkaži
        </Button>
      </div>
    </div>
  )
}

/** Tolerisani volumen (F7.4, F11): lista, izmena, brisanje i dodavanje vežbe iz kataloga. */
export function ToleratedForm({
  items,
  options,
}: {
  items: ToleratedItem[]
  options: ExerciseOption[]
}) {
  const router = useRouter()
  const [editing, setEditing] = useState<string | null>(null)
  const free = options.filter((o) => !items.some((i) => i.exercise === o.code))
  const nameOf = (code: string) =>
    options.find((o) => o.code === code)?.name ?? code

  return (
    <div className="flex flex-col gap-3">
      {items.length === 0 && editing !== "novo" && (
        <p className="rounded-lg border border-dashed px-4 py-4 text-sm text-muted-foreground">
          Nema sačuvanog tolerisanog volumena.
        </p>
      )}
      <ul className="flex flex-col gap-2">
        {items.map((t) =>
          editing === t.exercise ? (
            <li key={t.exercise}>
              <Editor
                options={options}
                initial={t}
                lockedExercise
                onDone={() => setEditing(null)}
              />
            </li>
          ) : (
            <li
              key={t.exercise}
              className="flex items-center gap-2 rounded-lg border px-3 py-2"
            >
              <span className="flex min-w-0 flex-1 flex-col">
                <span className="font-medium">{nameOf(t.exercise)}</span>
                <span className="text-sm text-muted-foreground">
                  {toleratedSummary(t)}
                </span>
                {t.note && (
                  <span className="text-xs text-muted-foreground">
                    {t.note}
                  </span>
                )}
              </span>
              <Button
                variant="ghost"
                className="size-11"
                aria-label={`Izmeni: ${nameOf(t.exercise)}`}
                onClick={() => setEditing(t.exercise)}
              >
                <PencilSimpleIcon />
              </Button>
              <DeleteTolerated
                name={nameOf(t.exercise)}
                onDelete={async () => {
                  const res = await deleteToleratedAction({
                    exercise: t.exercise,
                  })
                  if (!res.ok) {
                    toast.error(res.error)
                    return true
                  }
                  toast.success("Obrisano.")
                  router.refresh()
                  return true
                }}
              />
            </li>
          )
        )}
      </ul>
      {editing === "novo" ? (
        <Editor
          options={free.length ? free : options}
          initial={{
            exercise: (free[0] ?? options[0]).code,
            repsPerSet: null,
            totalPerSession: null,
            note: null,
          }}
          lockedExercise={false}
          onDone={() => setEditing(null)}
        />
      ) : (
        free.length > 0 && (
          <Button
            variant="outline"
            className="h-11 sm:w-fit"
            onClick={() => setEditing("novo")}
          >
            <PlusIcon /> Dodaj vežbu
          </Button>
        )
      )}
    </div>
  )
}

function DeleteTolerated({
  name,
  onDelete,
}: {
  name: string
  onDelete: () => Promise<boolean>
}) {
  const [open, setOpen] = useState(false)
  const [pending, setPending] = useState(false)
  return (
    <AlertDialog open={open} onOpenChange={(o) => !pending && setOpen(o)}>
      <AlertDialogTrigger
        render={
          <Button
            variant="ghost"
            className="size-11"
            aria-label={`Obriši: ${name}`}
          />
        }
      >
        <TrashIcon />
      </AlertDialogTrigger>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Obrisati: {name}?</AlertDialogTitle>
          <AlertDialogDescription>
            Generator više neće čuvati donju granicu za ovu vežbu (u sledećem
            ciklusu i pri sledećem preračunavanju lakat plana).
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel className="h-11" disabled={pending}>
            Otkaži
          </AlertDialogCancel>
          <AlertDialogAction
            className="h-11"
            disabled={pending}
            onClick={async () => {
              setPending(true)
              const done = await onDelete()
              setPending(false)
              if (done) setOpen(false)
            }}
          >
            {pending ? "Brišem…" : "Obriši"}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}

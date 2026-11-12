"use client"

import { CheckCircleIcon } from "@phosphor-icons/react"
import { useRouter } from "next/navigation"
import { useId, useState } from "react"
import { toast } from "sonner"

import { BeepTest } from "@/components/timer/beep-test"
import { BEEP_INTERVAL_SEC, isBeepCode } from "@/components/timer/rest"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { BAND_MAX, MAX_VALUE } from "@/lib/validation/cycle"
import {
  deleteTestResultAction,
  saveTestResultAction,
} from "@/server/actions/tests"

import type { TestItemData, TestResultData } from "./load-test-week"

interface Props {
  cycleId: string
  test: TestItemData
  result: TestResultData | undefined
  editable: boolean
  /** Server traži ponovni test sa gumom (F2.4). */
  needsBand: { value: number; min: number } | null
}

/** Unos rezultata jednog testa (F2.2–F2.4): broj, oznaka gume, izmena dok nije zaključano. */
export function TestEntry({
  cycleId,
  test,
  result,
  editable,
  needsBand,
}: Props) {
  const router = useRouter()
  const id = useId()
  const [value, setValue] = useState(result?.rawValue?.toString() ?? "")
  const [band, setBand] = useState(result?.band ?? "")
  const [bandOpen, setBandOpen] = useState(!!result?.band)
  const [error, setError] = useState<string | null>(null)
  const [pending, setPending] = useState(false)
  const showBand = bandOpen || !!needsBand
  const beepInterval =
    test.beepIntervalSec ??
    (isBeepCode(test.code) ? BEEP_INTERVAL_SEC[test.code] : null)

  async function save(override?: string) {
    setError(null)
    const raw = override ?? value
    const n = Number(raw)
    if (raw.trim() === "" || !Number.isInteger(n) || n < 0 || n > MAX_VALUE) {
      setError(`Unesi ceo broj 0–${MAX_VALUE}`)
      return
    }
    setPending(true)
    const res = await saveTestResultAction({
      cycleId,
      code: test.code,
      rawValue: n,
      band: showBand && band.trim() ? band.trim() : null,
    })
    setPending(false)
    if (!res.ok) {
      setError(res.error)
      return
    }
    const retest = res.data.bandRetest.find((b) => b.code === test.code)
    if (retest) {
      toast.warning(
        `${test.name}: ispod minimuma (${retest.min}). Ponovi test sa gumom i upiši oznaku gume.`
      )
      setBandOpen(true)
    } else {
      toast.success(`${test.name}: sačuvano`)
    }
    router.refresh()
  }

  async function remove() {
    setError(null)
    setPending(true)
    const res = await deleteTestResultAction({ cycleId, code: test.code })
    setPending(false)
    if (!res.ok) {
      setError(res.error)
      return
    }
    setValue("")
    setBand("")
    toast.success(`${test.name}: rezultat obrisan`)
    router.refresh()
  }

  const saved = result && result.rawValue !== null
  const corrected =
    saved && result.rawValue !== result.effectiveValue
      ? `računa se ${result.effectiveValue}`
      : null

  return (
    <section
      aria-labelledby={`${id}-naziv`}
      className="flex flex-col gap-3 rounded-xl bg-card px-4 py-3 ring-1 ring-foreground/10"
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 id={`${id}-naziv`} className="font-heading text-base font-semibold">
          {test.name}{" "}
          <span className="font-mono text-sm font-normal text-muted-foreground">
            {test.code}
          </span>
        </h3>
        {saved ? (
          <Badge
            variant="outline"
            className="gap-1 border-primary/50 text-green-200"
          >
            <CheckCircleIcon aria-hidden weight="fill" />
            {result.rawValue}
            {result.band ? ` · guma: ${result.band}` : ""}
          </Badge>
        ) : (
          <Badge variant="outline" className="text-muted-foreground">
            nije uneto
          </Badge>
        )}
      </div>
      <p className="text-sm text-muted-foreground">{test.instructions}</p>
      {test.protocol === "beep" && editable && beepInterval !== null && (
        <BeepTest
          storageKey={`${cycleId}.${test.code}`}
          intervalSec={beepInterval}
          disabled={pending}
          onResult={(level) => {
            // F2.3: poslednji završeni nivo se upisuje sam; ručna korekcija ostaje.
            setValue(String(level))
            void save(String(level))
          }}
        />
      )}
      {test.previous !== null && (
        <p className="text-sm">
          Prethodni max:{" "}
          <span className="font-mono font-semibold">{test.previous}</span>
        </p>
      )}
      {needsBand && (
        <p
          role="alert"
          className="rounded-md bg-amber-400/10 px-3 py-2 text-sm text-amber-100"
        >
          Rezultat {needsBand.value} je ispod minimuma {needsBand.min}. Ponovi
          test sa gumom, upiši novi rezultat i oznaku gume (ista guma ide kroz
          ceo ciklus).
        </p>
      )}

      {editable ? (
        <div className="flex flex-col gap-3">
          <div className="flex items-end gap-2">
            <div className="flex flex-1 flex-col gap-1.5">
              <Label htmlFor={`${id}-vrednost`}>
                {test.protocol === "beep"
                  ? "Poslednji završeni nivo"
                  : test.perLeg
                    ? "Rezultat (slabija noga)"
                    : test.rir !== null
                      ? `Uradio si (aplikacija dodaje ${test.rir})`
                      : "Rezultat"}
              </Label>
              <Input
                id={`${id}-vrednost`}
                inputMode="numeric"
                pattern="[0-9]*"
                className="h-11 font-mono text-base"
                value={value}
                onChange={(e) => setValue(e.target.value)}
                aria-invalid={!!error}
                aria-describedby={error ? `${id}-greska` : undefined}
                onKeyDown={(e) => {
                  if (e.key === "Enter") void save()
                }}
              />
            </div>
            <Button
              className="h-11 min-w-24"
              onClick={() => save()}
              disabled={pending}
            >
              {pending ? "Čuvam…" : saved ? "Izmeni" : "Sačuvaj"}
            </Button>
          </div>
          {corrected && (
            <p className="text-sm text-muted-foreground">
              Upisano {result!.rawValue}, {corrected}.
            </p>
          )}
          {showBand ? (
            <div className="flex flex-col gap-1.5">
              <Label htmlFor={`${id}-guma`}>Oznaka gume</Label>
              <Input
                id={`${id}-guma`}
                className="h-11"
                maxLength={BAND_MAX}
                placeholder="npr. crvena"
                value={band}
                onChange={(e) => setBand(e.target.value)}
              />
            </div>
          ) : (
            <Button
              variant="ghost"
              className="h-11 self-start"
              onClick={() => setBandOpen(true)}
            >
              Radio sam sa gumom
            </Button>
          )}
          {saved && (
            <Button
              variant="ghost"
              className="h-11 self-start text-muted-foreground"
              onClick={remove}
              disabled={pending}
            >
              Obriši rezultat
            </Button>
          )}
          {error && (
            <p
              id={`${id}-greska`}
              role="alert"
              className="text-sm text-destructive"
            >
              {error}
            </p>
          )}
        </div>
      ) : (
        corrected && (
          <p className="text-sm text-muted-foreground">
            Upisano {result!.rawValue}, {corrected}.
          </p>
        )
      )}
    </section>
  )
}

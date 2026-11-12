"use client"

import { useRouter } from "next/navigation"
import { useId, useState } from "react"
import { toast } from "sonner"

import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { FIXED_TEXT_MAX } from "@/lib/validation/settings"
import { updateSettingsAction } from "@/server/actions/settings"

import { ToggleRow } from "./toggle-row"

interface FixedItems {
  rehabEnabled: boolean
  rehabText: string
  prehabEnabled: boolean
  prehabText: string
}

/** Rehab / prehab (F9, F3.5): uključeno i tekst; važi za sledeći ciklus (snapshot u ciklusu). */
export function FixedItemsForm({ initial }: { initial: FixedItems }) {
  const router = useRouter()
  const ids = useId()
  const [saved, setSaved] = useState(initial)
  const [v, setV] = useState(initial)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const dirty = (Object.keys(v) as (keyof FixedItems)[]).some(
    (k) => v[k] !== saved[k]
  )
  const invalid = !v.rehabText.trim() || !v.prehabText.trim()

  async function save() {
    setError(null)
    setPending(true)
    const res = await updateSettingsAction({
      rehabEnabled: v.rehabEnabled,
      rehabText: v.rehabText,
      prehabEnabled: v.prehabEnabled,
      prehabText: v.prehabText,
    })
    setPending(false)
    if (!res.ok) {
      setError(res.error)
      return
    }
    const next = {
      rehabEnabled: res.data.rehabEnabled,
      rehabText: res.data.rehabText,
      prehabEnabled: res.data.prehabEnabled,
      prehabText: res.data.prehabText,
    }
    setSaved(next)
    setV(next)
    toast.success("Rehab i prehab su sačuvani.")
    router.refresh()
  }

  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-2">
        <ToggleRow
          label="Rehab podlaktice"
          description="Uveče, posle 1. i 2. dana za gornji deo"
          checked={v.rehabEnabled}
          onChange={(c) => setV((s) => ({ ...s, rehabEnabled: c }))}
        />
        <Label htmlFor={`${ids}-rehab`} className="sr-only">
          Tekst rehab stavke
        </Label>
        <Input
          id={`${ids}-rehab`}
          className="h-11"
          maxLength={FIXED_TEXT_MAX}
          value={v.rehabText}
          disabled={!v.rehabEnabled}
          onChange={(e) => setV((s) => ({ ...s, rehabText: e.target.value }))}
        />
      </div>
      <div className="flex flex-col gap-2">
        <ToggleRow
          label="Prehab ramena"
          description="Na kraju dana za noge"
          checked={v.prehabEnabled}
          onChange={(c) => setV((s) => ({ ...s, prehabEnabled: c }))}
        />
        <Label htmlFor={`${ids}-prehab`} className="sr-only">
          Tekst prehab stavke
        </Label>
        <Input
          id={`${ids}-prehab`}
          className="h-11"
          maxLength={FIXED_TEXT_MAX}
          value={v.prehabText}
          disabled={!v.prehabEnabled}
          onChange={(e) => setV((s) => ({ ...s, prehabText: e.target.value }))}
        />
      </div>
      {invalid && (
        <p className="text-sm text-destructive">Tekst ne može biti prazan.</p>
      )}
      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}
      <Button
        className="h-11 sm:w-fit"
        onClick={save}
        disabled={pending || !dirty || invalid}
      >
        {pending ? "Čuvam…" : "Sačuvaj rehab i prehab"}
      </Button>
    </div>
  )
}

/** Zvuk i vibracija tajmera (F11): čuva se odmah pri promeni. */
export function FeedbackForm({
  initial,
}: {
  initial: { soundEnabled: boolean; vibrationEnabled: boolean }
}) {
  const router = useRouter()
  const [v, setV] = useState(initial)
  const [pending, setPending] = useState(false)

  async function set(key: "soundEnabled" | "vibrationEnabled", value: boolean) {
    const prev = v
    setV((s) => ({ ...s, [key]: value }))
    setPending(true)
    const res = await updateSettingsAction({ [key]: value })
    setPending(false)
    if (!res.ok) {
      setV(prev)
      toast.error(res.error)
      return
    }
    router.refresh()
  }

  return (
    <div className="flex flex-col gap-2">
      <ToggleRow
        label="Zvuk"
        description="Signal na kraju pauze i EMOM intervala"
        checked={v.soundEnabled}
        disabled={pending}
        onChange={(c) => set("soundEnabled", c)}
      />
      <ToggleRow
        label="Vibracija"
        description="Ako je telefon podržava"
        checked={v.vibrationEnabled}
        disabled={pending}
        onChange={(c) => set("vibrationEnabled", c)}
      />
    </div>
  )
}

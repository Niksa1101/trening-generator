"use client"

import { useRouter } from "next/navigation"
import { useState } from "react"
import { toast } from "sonner"

import { ConfirmDialog } from "@/components/cycle/confirm-dialog"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { formatIsoDate } from "@/lib/format/date"
import { confirmPhaseAction, dismissPhaseAction } from "@/server/actions/elbow"

/** Potvrdi (sa AlertDialog-om) / Odbaci predlog faze (F7.9). */
export function PhaseProposalActions({
  decisionId,
  change,
  recomputeFrom,
}: {
  decisionId: string
  /** "L1 → L2" */
  change: string
  /** Prvi nezapočeti dan (od njega se preračunava), null = nema budućih dana. */
  recomputeFrom: string | null
}) {
  const router = useRouter()
  const [error, setError] = useState<string | null>(null)
  const [dismissing, setDismissing] = useState(false)

  async function dismiss() {
    setError(null)
    setDismissing(true)
    const res = await dismissPhaseAction({ decisionId })
    setDismissing(false)
    if (!res.ok) {
      setError(res.error)
      return
    }
    toast.success("Predlog je odbačen, plan ostaje isti.")
    router.refresh()
  }

  return (
    <div className="flex flex-col gap-3">
      {error && (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      )}
      <div className="grid gap-2 sm:grid-cols-2">
        <ConfirmDialog
          triggerLabel="Potvrdi"
          title={`Potvrditi ${change}?`}
          description={
            recomputeFrom
              ? `Plan se preračunava od ${formatIsoDate(recomputeFrom, "long")} (prvi nezapočeti dan). Prošli dani i čekirane serije ostaju, a stara verzija budućih dana ostaje u istoriji.`
              : "Nema budućih nezapočetih dana, pa plan ne može da se preračuna."
          }
          confirmLabel="Potvrdi i preračunaj"
          pendingLabel="Preračunavam plan…"
          disabled={!recomputeFrom || dismissing}
          onConfirm={async () => {
            setError(null)
            const res = await confirmPhaseAction({ decisionId })
            if (!res.ok) {
              setError(res.error)
              return true
            }
            toast.success(
              `Faza potvrđena, plan je preračunat od ${formatIsoDate(res.data.effectiveFrom, "medium")}.`
            )
            router.refresh()
            return true
          }}
        />
        <Button
          variant="outline"
          className="h-11 w-full"
          onClick={dismiss}
          disabled={dismissing}
        >
          {dismissing ? "Odbacujem…" : "Odbaci"}
        </Button>
      </div>
    </div>
  )
}

"use client"

import { SignOutIcon } from "@phosphor-icons/react"
import { useRouter } from "next/navigation"
import { useState, useTransition } from "react"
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
} from "@/components/ui/alert-dialog"
import { Button } from "@/components/ui/button"
import { authClient } from "@/lib/auth/client"
import { clearLocalData } from "@/lib/offline/clear"
import { getSyncClient } from "@/lib/offline/sync-client"

/** "N nesinhronizovanih unosa biće izgubljeno", sa padežom i rodom za 1 i 2–4. */
export function lostEntriesText(n: number): string {
  const mod10 = n % 10
  const mod100 = n % 100
  if (mod10 === 1 && mod100 !== 11)
    return `${n} nesinhronizovan unos biće izgubljen`
  if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14))
    return `${n} nesinhronizovana unosa biće izgubljena`
  return `${n} nesinhronizovanih unosa biće izgubljeno`
}

/**
 * Odjava (PRD F12, TECH §7, D61): prvo pokušaj sync outboxa; ako ostanu nesinhronizovani unosi,
 * AlertDialog upozorava da će biti izgubljeni. Posle odjave se brišu SW keševi i IndexedDB.
 */
export function SignOutButton() {
  const router = useRouter()
  const [pending, startTransition] = useTransition()
  const [unsynced, setUnsynced] = useState(0)

  function finish() {
    startTransition(async () => {
      let serverOk = true
      try {
        const res = await authClient.signOut()
        if (res.error) serverOk = false
      } catch {
        serverOk = false
      }
      // Lokalni podaci se brišu i kad server nije dostupan (deljen uređaj).
      await clearLocalData()
      setUnsynced(0)
      if (!serverOk)
        toast.error(
          "Odjava sa servera nije uspela (nema mreže). Lokalni podaci su obrisani."
        )
      router.replace("/login")
      router.refresh()
    })
  }

  function signOut() {
    startTransition(async () => {
      const client = getSyncClient()
      let left = await client.refreshCount()
      if (left > 0) {
        await client.sync({ manual: true })
        left = await client.refreshCount()
      }
      if (left > 0) setUnsynced(left)
      else finish()
    })
  }

  return (
    <>
      <Button
        type="button"
        variant="ghost"
        className="h-11 gap-2"
        onClick={signOut}
        disabled={pending}
      >
        <SignOutIcon className="size-5" />
        Odjava
      </Button>
      <AlertDialog
        open={unsynced > 0}
        onOpenChange={(open) => {
          if (!open && !pending) setUnsynced(0)
        }}
      >
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Nesinhronizovani unosi</AlertDialogTitle>
            <AlertDialogDescription>
              {lostEntriesText(unsynced)} ako se sada odjaviš (server nije
              dostupan). Sačekaj vezu i dodirni &quot;Nije sinhronizovano&quot;
              da ih pošalješ.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel className="h-11" disabled={pending}>
              Otkaži
            </AlertDialogCancel>
            <AlertDialogAction
              className="h-11"
              variant="destructive"
              onClick={finish}
              disabled={pending}
            >
              Odjavi se i obriši
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  )
}

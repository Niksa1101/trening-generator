"use client"

import { SignOutIcon } from "@phosphor-icons/react"
import { useRouter } from "next/navigation"
import { useTransition } from "react"

import { Button } from "@/components/ui/button"
import { authClient } from "@/lib/auth/client"

export function SignOutButton() {
  const router = useRouter()
  const [pending, startTransition] = useTransition()

  function signOut() {
    startTransition(async () => {
      await authClient.signOut()
      // TODO(M6): brisanje lokalnog keša (IndexedDB, SW) pri odjavi (PRD F12).
      router.replace("/login")
      router.refresh()
    })
  }

  return (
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
  )
}

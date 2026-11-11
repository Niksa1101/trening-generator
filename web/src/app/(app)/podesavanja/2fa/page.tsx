import type { Metadata } from "next"
import Link from "next/link"

import { buttonVariants } from "@/components/ui/button"
import { requireUser } from "@/lib/auth/require-user"
import { cn } from "@/lib/utils"

import { TwoFactorSetup } from "./two-factor-setup"

export const metadata: Metadata = {
  title: "Dvofaktorska prijava · Trening generator",
}

// Jedina stranica dostupna dok 2FA nije uključen (F1.2).
export default async function TwoFactorSetupPage() {
  const { user } = await requireUser({ allowPendingTwoFactor: true })

  return (
    <section className="flex flex-col gap-4">
      <h1 className="font-heading text-2xl font-semibold">
        Dvofaktorska prijava
      </h1>
      {user.twoFactorEnabled ? (
        <>
          <p className="text-muted-foreground">
            Dvofaktorska prijava je uključena. Nove backup kodove praviš u
            podešavanjima.
          </p>
          <Link
            href="/podesavanja"
            className={cn(
              buttonVariants({ variant: "outline" }),
              "h-11 self-start"
            )}
          >
            Podešavanja
          </Link>
        </>
      ) : (
        <TwoFactorSetup />
      )}
    </section>
  )
}

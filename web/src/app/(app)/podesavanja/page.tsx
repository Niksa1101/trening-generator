import { CaretRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"

import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { requireUser } from "@/lib/auth/require-user"

import { BackupCodesForm } from "./backup-codes-form"
import { ChangePasswordForm } from "./change-password-form"

export const metadata: Metadata = { title: "Podešavanja · Trening generator" }

// F11 (za sada samo "Nalog i bezbednost", F1.5).
export default async function PodesavanjaPage() {
  const { user } = await requireUser()

  return (
    <div className="flex flex-col gap-6">
      <h1 className="font-heading text-2xl font-semibold">Podešavanja</h1>

      <section className="flex flex-col gap-4" aria-labelledby="nalog">
        <div>
          <h2 id="nalog" className="font-heading text-lg font-semibold">
            Nalog i bezbednost
          </h2>
          <p className="text-sm text-muted-foreground">
            Prijavljen kao {user.displayUsername ?? user.username}
          </p>
        </div>

        <Card>
          <CardHeader>
            <CardTitle>Promena lozinke</CardTitle>
            <CardDescription>
              Traži staru lozinku i kod iz aplikacije. Ostale sesije se
              odjavljuju.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <ChangePasswordForm />
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Backup kodovi</CardTitle>
            <CardDescription>
              Nova grupa od 10 kodova poništava sve stare.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <BackupCodesForm />
          </CardContent>
        </Card>

        <Link
          href="/podesavanja/sesije"
          className="flex min-h-14 items-center justify-between rounded-xl border bg-card px-4 text-sm font-medium hover:bg-muted"
        >
          Aktivne sesije
          <CaretRightIcon className="size-5 text-muted-foreground" />
        </Link>
      </section>
    </div>
  )
}

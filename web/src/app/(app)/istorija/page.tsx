import type { Metadata } from "next"

import { requireUser } from "@/lib/auth/require-user"

export const metadata: Metadata = { title: "Istorija · Trening generator" }

// Privremeno (M1): sadržaj dolazi u M3/M6.
export default async function IstorijaPage() {
  await requireUser()
  return (
    <section className="flex flex-col gap-2">
      <h1 className="font-heading text-2xl font-semibold">Istorija</h1>
      <p className="text-muted-foreground">Istorija ciklusa — uskoro.</p>
    </section>
  )
}

import type { Metadata } from "next"

import { requireUser } from "@/lib/auth/require-user"

export const metadata: Metadata = { title: "Plan · Trening generator" }

// Privremeno (M1): sadržaj dolazi u M3.
export default async function PlanPage() {
  await requireUser()
  return (
    <section className="flex flex-col gap-2">
      <h1 className="font-heading text-2xl font-semibold">Plan</h1>
      <p className="text-muted-foreground">Plan ciklusa — uskoro.</p>
    </section>
  )
}

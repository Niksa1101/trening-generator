import type { Metadata } from "next"
import Link from "next/link"

import { buttonVariants } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { requireUser } from "@/lib/auth/require-user"
import { EXERCISES } from "@/lib/engine/exercises"
import type { ExerciseCode } from "@/lib/engine/types"
import { GOAL_LABEL } from "@/lib/format/notation"
import { getWizardDefaults } from "@/server/services"

import { NewCycleWizard, type ExerciseOption } from "./new-cycle-wizard"

export const metadata: Metadata = { title: "Novi ciklus · Trening generator" }

/** Vežbe za tolerisani volumen (F7.4): vuča i sklek varijante koje se broje u ponavljanjima. */
function toleratedOptions(): ExerciseOption[] {
  return (Object.keys(EXERCISES) as ExerciseCode[])
    .filter((c) => {
      const e = EXERCISES[c]
      return (
        (e.pattern === "vuca" || e.pattern === "potisak") &&
        e.unit === "reps" &&
        e.family !== "p_prevezba"
      )
    })
    .map((c) => ({ code: c, name: EXERCISES[c].name }))
}

// Čarobnjak (PRD §5): cilj → lakat → tolerisano → raspored → datum → `testiranje`.
export default async function NoviCiklusPage() {
  const { user } = await requireUser()
  const defaults = await getWizardDefaults(user.id)

  if (defaults.activeCycle) {
    const testing = defaults.activeCycle.status === "testiranje"
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-heading text-2xl font-semibold">Novi ciklus</h1>
        <Card>
          <CardHeader>
            <CardTitle>Već imaš aktivan ciklus</CardTitle>
            <CardDescription>
              {GOAL_LABEL[defaults.activeCycle.goal]}
              {defaults.activeCycle.elbowMode ? " · lakat režim" : ""}. Novi
              ciklus se pravi posle retesta ili kad prekineš ovaj.
            </CardDescription>
          </CardHeader>
          <CardContent className="flex flex-col gap-2 sm:flex-row">
            <Link
              href={testing ? "/test-nedelja" : "/danas"}
              className={buttonVariants({ className: "h-11 w-full sm:w-auto" })}
            >
              {testing ? "Na test nedelju" : "Na Danas"}
            </Link>
            <Link
              href="/plan"
              className={buttonVariants({
                variant: "outline",
                className: "h-11 w-full sm:w-auto",
              })}
            >
              Pregled plana
            </Link>
          </CardContent>
        </Card>
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-4">
      <h1 className="font-heading text-2xl font-semibold">Novi ciklus</h1>
      <NewCycleWizard
        today={defaults.today}
        defaultStartDate={defaults.startDate}
        defaultSchedule={defaults.schedule}
        savedTolerated={defaults.tolerated}
        elbowStart={defaults.elbowStart}
        exerciseOptions={toleratedOptions()}
      />
    </div>
  )
}

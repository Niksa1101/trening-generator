import type { Metadata } from "next"
import Link from "next/link"

import {
  CompleteRetestForm,
  LockMaxesButton,
} from "@/components/cycle/cycle-actions"
import { NoCycleCard } from "@/components/cycle/no-cycle-card"
import { loadTestWeek } from "@/components/tests/load-test-week"
import { TestWeekPanel } from "@/components/tests/test-week-panel"
import { buttonVariants } from "@/components/ui/button"
import { requireUser } from "@/lib/auth/require-user"
import { formatIsoDate, todayIso } from "@/lib/format/date"
import {
  GOAL_LABEL,
  maxInfoTable,
  maxSourceText,
  testName,
} from "@/lib/format/notation"
import { getCycleMaxes } from "@/server/services"

export const metadata: Metadata = { title: "Test nedelja · Trening generator" }

// Vođena test nedelja (PRD F2) i retest (Sistem 9.5): unos rezultata dok nije zaključano.
export default async function TestNedeljaPage() {
  const { user } = await requireUser()
  const data = await loadTestWeek(user.id)
  if (!data) {
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-heading text-2xl font-semibold">Test nedelja</h1>
        <NoCycleCard />
      </div>
    )
  }
  const today = todayIso()
  const { cycle } = data

  // Posle zaključavanja (trening/deload): samo pregled maxeva ciklusa.
  if (
    !data.editable &&
    cycle.status !== "testiranje" &&
    cycle.status !== "retest"
  ) {
    const maxes = await getCycleMaxes(user.id, cycle.id)
    const table = maxInfoTable(maxes)
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-heading text-2xl font-semibold">Maxevi ciklusa</h1>
        <p className="text-sm text-muted-foreground">
          Maxevi su zaključani
          {cycle.maxesLockedAt
            ? ` (${formatIsoDate(todayIso(new Date(cycle.maxesLockedAt)), "medium")})`
            : ""}
          . Novi maxevi se upisuju u retest nedelji.
        </p>
        <ul className="flex flex-col rounded-xl bg-card px-4 py-2 ring-1 ring-foreground/10">
          {maxes.map((m) => (
            <li
              key={m.code}
              className="flex items-baseline justify-between gap-3 border-b border-border/50 py-2 text-sm last:border-0"
            >
              <span>
                {testName(m.code)}{" "}
                <span className="font-mono text-muted-foreground">
                  {m.code}
                </span>
                {m.band && (
                  <span className="text-muted-foreground">
                    {" "}
                    · guma: {m.band}
                  </span>
                )}
              </span>
              <span className="flex items-baseline gap-2">
                <span className="text-xs text-muted-foreground">
                  {maxSourceText(m.code, table[m.code]!)}
                </span>
                <span className="font-mono text-base font-semibold">
                  {m.value}
                </span>
              </span>
            </li>
          ))}
        </ul>
        <Link href="/plan" className={buttonVariants({ className: "h-11" })}>
          Pregled plana
        </Link>
      </div>
    )
  }

  const retest = data.kind === "retest"
  const blocked =
    data.preview.missing.length > 0 || data.preview.bandRetest.length > 0
  return (
    <div className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <h1 className="font-heading text-2xl font-semibold">
          {retest ? "Retest" : "Test nedelja"}
        </h1>
        <p className="text-sm text-muted-foreground">
          {GOAL_LABEL[cycle.goal]}
          {cycle.elbowMode
            ? " · lakat varijanta: vuča sa 2 u rezervi, testovi samo na gornjim danima"
            : ""}
          . Unesi rezultat posle svakog testa; možeš ga menjati do
          zaključavanja.
        </p>
      </div>
      <TestWeekPanel
        data={data}
        today={today}
        actions={
          data.editable && (
            <section className="flex flex-col gap-3" aria-label="Zaključavanje">
              {blocked && (
                <p className="text-sm text-muted-foreground">
                  Zaključavanje traži sve obavezne rezultate i gumu gde je
                  rezultat ispod minimuma.
                </p>
              )}
              {retest ? (
                <CompleteRetestForm
                  cycleId={cycle.id}
                  defaultGoal={cycle.nextGoal ?? cycle.goal}
                  defaultElbowMode={cycle.elbowMode}
                  disabled={data.preview.bandRetest.length > 0}
                />
              ) : (
                <LockMaxesButton cycleId={cycle.id} disabled={blocked} />
              )}
            </section>
          )
        }
      />
    </div>
  )
}

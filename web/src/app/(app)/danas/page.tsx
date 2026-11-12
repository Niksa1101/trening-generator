import {
  ArrowRightIcon,
  BedIcon,
  ClipboardTextIcon,
} from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"

import {
  CompleteRetestForm,
  NextGoalForm,
} from "@/components/cycle/cycle-actions"
import { NoCycleCard } from "@/components/cycle/no-cycle-card"
import { TodayShell } from "@/components/offline/today-shell"
import { ElbowBanners } from "@/components/elbow/elbow-banners"
import { TrackedDayView } from "@/components/plan"
import { loadTestWeek } from "@/components/tests/load-test-week"
import { TestWeekPanel } from "@/components/tests/test-week-panel"
import { buttonVariants } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { requireUser } from "@/lib/auth/require-user"
import { formatIsoDate } from "@/lib/format/date"
import { GOAL_LABEL, maxInfoTable } from "@/lib/format/notation"
import {
  getCycleMaxes,
  getToday,
  type NextTraining,
  type TodayData,
} from "@/server/services"

export const metadata: Metadata = { title: "Danas · Trening generator" }

function NextTrainingLink({ next }: { next: NextTraining | null }) {
  if (!next) return null
  return (
    <Link
      href={`/plan/dan/${next.date}`}
      className="flex min-h-14 items-center justify-between gap-3 rounded-xl border bg-card px-4 py-3 hover:bg-muted"
    >
      <span className="flex flex-col">
        <span className="text-xs text-muted-foreground">
          Sledeći trening · {formatIsoDate(next.date, "medium")}
        </span>
        <span className="font-medium">{next.title}</span>
      </span>
      <ArrowRightIcon aria-hidden className="size-5 text-muted-foreground" />
    </Link>
  )
}

// "Danas" (PRD F4.1): samo čitanje sačuvanog plana (`getToday`), bez računanja.
// `TodayShell` (F12) čuva offline kopiju i bez mreže prikazuje poslednji keširani dan.
export default async function DanasPage() {
  const { user } = await requireUser()
  const data = await getToday(user.id)
  return (
    <TodayShell today={data.today} renderedAt={new Date().toISOString()}>
      <DanasContent userId={user.id} data={data} />
    </TodayShell>
  )
}

async function DanasContent({
  userId,
  data,
}: {
  userId: string
  data: TodayData
}) {
  const user = { id: userId }
  const { cycle } = data

  const heading = (
    <>
      <div className="flex flex-col gap-0.5">
        <h1 className="font-heading text-2xl font-semibold">Danas</h1>
        <p className="text-sm text-muted-foreground">
          {formatIsoDate(data.today, "long")}
        </p>
      </div>
      {/* Lakat režim (F7.7–F7.8): podsetnik za bol i otvoren predlog faze. */}
      {cycle?.elbowMode && <ElbowBanners userId={user.id} today={data.today} />}
    </>
  )

  if (!cycle) {
    return (
      <div className="flex flex-col gap-4">
        {heading}
        <NoCycleCard />
      </div>
    )
  }

  const today = data.days.today
  const tomorrow = data.days.tomorrow
  const maxes = maxInfoTable(await getCycleMaxes(user.id, cycle.id))

  // Retest (Sistem 9.5): unos rezultata i "Zaključaj nove maxeve" (F3.3).
  if (cycle.status === "retest") {
    const retest = await loadTestWeek(user.id)
    return (
      <div className="flex flex-col gap-4">
        {heading}
        <Card size="sm">
          <CardHeader>
            <CardTitle>Retest nedelja</CardTitle>
            <CardDescription>
              Unesi rezultate retesta. Kad završiš, zaključaj nove maxeve i
              izaberi cilj sledećeg ciklusa (bez nove test nedelje).
            </CardDescription>
          </CardHeader>
        </Card>
        {retest && (
          <TestWeekPanel
            data={retest}
            today={data.today}
            actions={
              retest.editable && (
                <CompleteRetestForm
                  cycleId={cycle.id}
                  defaultGoal={cycle.nextGoal ?? cycle.goal}
                  defaultElbowMode={cycle.elbowMode}
                  disabled={retest.preview.bandRetest.length > 0}
                />
              )
            }
          />
        )}
      </div>
    )
  }

  const testing = cycle.status === "testiranje"
  const beforeStart = data.today < cycle.startDate

  return (
    <div className="flex flex-col gap-5">
      {heading}

      {testing && (
        <Card size="sm">
          <CardHeader>
            <CardTitle>Test nedelja</CardTitle>
            <CardDescription>
              {beforeStart
                ? `Počinje ${formatIsoDate(cycle.startDate, "medium")}. `
                : ""}
              Unesi rezultate testova, pa zaključaj maxeve da se generiše plan.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <Link
              href="/test-nedelja"
              className={buttonVariants({ className: "h-11 w-full sm:w-auto" })}
            >
              <ClipboardTextIcon aria-hidden /> Otvori test nedelju
            </Link>
          </CardContent>
        </Card>
      )}

      {cycle.status === "deload" && (
        <Card size="sm">
          <CardHeader>
            <CardTitle>Kraj ciklusa se bliži</CardTitle>
            <CardDescription>
              Posle deloada ide retest. Izaberi cilj sledećeg ciklusa
              (podrazumevano isti: {GOAL_LABEL[cycle.goal]}). Burpi test se
              dodaje samo za izdržljivost.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <NextGoalForm
              cycleId={cycle.id}
              current={cycle.nextGoal ?? cycle.goal}
            />
          </CardContent>
        </Card>
      )}

      {today && today.dayType !== "odmor" ? (
        <TrackedDayView day={today} maxes={maxes} editable />
      ) : today ? (
        <section className="flex flex-col gap-3" aria-labelledby="odmor">
          <div className="flex items-center gap-3 rounded-xl bg-card px-4 py-5 ring-1 ring-foreground/10">
            <BedIcon aria-hidden className="size-8 text-muted-foreground" />
            <div>
              <h2 id="odmor" className="font-heading text-xl font-semibold">
                Odmor
              </h2>
              <p className="text-sm text-muted-foreground">
                {today.blocks.find((b) => b.kind === "tekst")?.text ??
                  "Danas nema treninga."}
              </p>
            </div>
          </div>
          <NextTrainingLink next={data.nextTraining} />
        </section>
      ) : (
        !testing && (
          <section className="flex flex-col gap-3">
            <p className="rounded-xl border border-dashed px-4 py-5 text-muted-foreground">
              {beforeStart
                ? `Ciklus počinje ${formatIsoDate(cycle.startDate, "medium")}.`
                : "Za danas nema dana u planu."}
            </p>
            <NextTrainingLink next={data.nextTraining} />
          </section>
        )
      )}

      {testing && !today && <NextTrainingLink next={data.nextTraining} />}

      {tomorrow &&
        tomorrow.dayType !== "odmor" &&
        today?.dayType !== "odmor" && (
          <Link
            href={`/plan/dan/${tomorrow.date}`}
            className="flex min-h-11 items-center justify-between gap-3 text-sm text-muted-foreground hover:text-foreground"
          >
            <span>
              Sutra: <span className="text-foreground">{tomorrow.title}</span>
            </span>
            <ArrowRightIcon aria-hidden className="size-4" />
          </Link>
        )}
    </div>
  )
}

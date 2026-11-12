import { ArrowRightIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"

import {
  CurrentPhases,
  DecisionHistory,
  ProjectionList,
  ProposalCard,
} from "@/components/elbow/elbow-state"
import { loadPainOptions } from "@/components/elbow/load-pain-options"
import { MedicalNote } from "@/components/elbow/medical-note"
import { PainLogForm } from "@/components/elbow/pain-log-form"
import { buttonVariants } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { requireUser } from "@/lib/auth/require-user"
import { PAIN_MOMENTS, type PainMoment } from "@/lib/db/schema/enums"
import { GOAL_LABEL, TEMPLATE_LABEL } from "@/lib/format/labels"
import {
  getActiveCycleSummary,
  getElbowState,
  listPainLogs,
  recomputeFromDate,
  resolveContext,
} from "@/server/services"

export const metadata: Metadata = { title: "Lakat · Trening generator" }

function one(v: string | string[] | undefined): string | undefined {
  return Array.isArray(v) ? v[0] : v
}

function Section({
  id,
  title,
  description,
  children,
}: {
  id: string
  title: string
  description?: string
  children: React.ReactNode
}) {
  return (
    <section
      className="flex scroll-mt-20 flex-col gap-3"
      aria-labelledby={`${id}-naslov`}
      id={id}
    >
      <div>
        <h2 id={`${id}-naslov`} className="font-heading text-lg font-semibold">
          {title}
        </h2>
        {description && (
          <p className="text-sm text-muted-foreground">{description}</p>
        )}
      </div>
      {children}
    </section>
  )
}

// Lakat režim (PRD F7): medicinska napomena, faze, predlozi, bol log, projekcija i istorija.
export default async function LakatPage(props: {
  searchParams: Promise<Record<string, string | string[] | undefined>>
}) {
  const { user } = await requireUser()
  const params = await props.searchParams
  const state = await getElbowState(user.id)

  if (!state) {
    const active = await getActiveCycleSummary(user.id)
    return (
      <div className="flex flex-col gap-4">
        <h1 className="font-heading text-2xl font-semibold">Lakat</h1>
        <MedicalNote />
        <Card>
          <CardHeader>
            <CardTitle>Lakat režim nije uključen</CardTitle>
            <CardDescription>
              {active
                ? `Aktivan ciklus (${GOAL_LABEL[active.goal]}, ${TEMPLATE_LABEL[active.template]}) je bez lakat režima. `
                : "Nemaš aktivan ciklus. "}
              Režim &quot;Povreda laktova&quot; se bira u čarobnjaku pri
              pravljenju ciklusa i ne menja se do kraja ciklusa. Tada plan kreće
              od faza L0 i P0 (ili od poslednje potvrđene faze prethodnog lakat
              ciklusa), a ovde se beleži bol i potvrđuju predlozi faza.
            </CardDescription>
          </CardHeader>
          {!active && (
            <CardContent>
              <Link
                href="/novi-ciklus"
                className={buttonVariants({
                  className: "h-11 w-full sm:w-auto",
                })}
              >
                Novi ciklus <ArrowRightIcon aria-hidden />
              </Link>
            </CardContent>
          )}
        </Card>
      </div>
    )
  }

  const ctx = resolveContext()
  const closed =
    state.cycle.status === "zavrsen" || state.cycle.status === "prekinut"
  const logs = await listPainLogs(user.id, state.cycle.id)
  const recomputeFrom =
    state.proposals.length && state.cycle.maxesLockedAt
      ? await recomputeFromDate(ctx.db, state.cycle.id, ctx.today)
      : null
  const pain = closed
    ? { options: [], logs: [] }
    : await loadPainOptions(user.id, state.cycle.id, ctx.today)
  const momentParam = one(params.moment)
  const initialMoment = PAIN_MOMENTS.includes(momentParam as PainMoment)
    ? (momentParam as PainMoment)
    : undefined

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-col gap-1">
        <h1 className="font-heading text-2xl font-semibold">Lakat</h1>
        <p className="text-sm text-muted-foreground">
          {GOAL_LABEL[state.cycle.goal]} ·{" "}
          {TEMPLATE_LABEL[state.cycle.template]} · lakat režim
        </p>
      </div>
      <MedicalNote />

      <Section
        id="faze"
        title="Trenutne faze"
        description="Svaka faza traje bar 2 trening nedelje. Prelaz predlaže bol log, a potvrđuješ ti."
      >
        <CurrentPhases state={state} />
      </Section>

      {state.proposals.length > 0 && (
        <Section
          id="predlozi"
          title="Predlog faze"
          description="L i P faze se predlažu nezavisno, po najgorem treningu u prozoru (gori lakat)."
        >
          {state.proposals.map((d) => (
            <ProposalCard
              key={d.id}
              decision={d}
              logs={logs}
              recomputeFrom={recomputeFrom}
            />
          ))}
        </Section>
      )}

      {!closed && (
        <Section
          id="bol-log"
          title="Bol log"
          description="Upiši bol posle treninga i sutradan ujutru, posebno za oba lakta i obe strane."
        >
          <PainLogForm
            options={pain.options}
            logs={pain.logs}
            initialDayId={one(params.dan)}
            initialMoment={initialMoment}
          />
        </Section>
      )}

      <Section
        id="projekcija"
        title="Projekcija po nedeljama"
        description="Bez potvrđenih promena plan ide 2 trening nedelje po fazi. Lakat deload je najviše L1; deload i retest ne pomeraju fazu."
      >
        <ProjectionList rows={state.projection} today={ctx.today} />
      </Section>

      <Section id="istorija-odluka" title="Istorija odluka">
        <DecisionHistory decisions={state.history} />
        <Link
          href={`/istorija/${state.cycle.id}#verzije`}
          className="flex min-h-11 w-fit items-center gap-1 text-sm text-muted-foreground hover:text-foreground"
        >
          Verzije plana <ArrowRightIcon aria-hidden className="size-4" />
        </Link>
      </Section>
    </div>
  )
}

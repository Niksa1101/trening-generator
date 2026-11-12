import { Badge } from "@/components/ui/badge"
import { WeekKindBadge } from "@/components/plan"
import type { DipsPhase, ElbowPhase } from "@/lib/engine/types"
import {
  addDaysIso,
  formatIsoDate,
  formatIsoRange,
  todayIso,
} from "@/lib/format/date"
import {
  ARM_LABEL,
  ELBOW_SIDE_LABEL,
  PAIN_MOMENT_LABEL,
  PHASE_DECISION_LABEL,
  PHASE_KIND_LABEL,
  phaseChangeText,
} from "@/lib/format/elbow"
import { dipsPhaseInfo, elbowPhaseInfo } from "@/lib/format/elbow-phases"
import { exerciseName } from "@/lib/format/notation"
import { cn } from "@/lib/utils"
import type {
  ElbowState,
  PainLogView,
  PhaseDecisionView,
} from "@/server/services"

import { PhaseProposalActions } from "./phase-proposal-actions"

// Prikaz stanja lakat režima na /lakat (PRD F7): faze, projekcija, predlozi i istorija odluka.
// Serverske komponente; jedino dugmad predloga su klijentska.

function PhaseCard({
  kindLabel,
  info,
  confirmed,
  weekInPhase,
}: {
  kindLabel: string
  info: { phase: string; title: string; lines: string[] }
  confirmed: string
  weekInPhase: number
}) {
  return (
    <section
      className="flex flex-col gap-3 rounded-xl bg-card px-4 py-4 ring-1 ring-foreground/10"
      aria-label={`${kindLabel}: ${info.phase}`}
    >
      <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
        <span className="font-heading text-3xl font-semibold text-amber-200">
          {info.phase}
        </span>
        <span className="font-medium">{info.title}</span>
      </div>
      <p className="text-xs text-muted-foreground">
        {kindLabel} · {weekInPhase + 1}. nedelja u fazi
        {confirmed !== info.phase && ` · poslednja potvrđena: ${confirmed}`}
      </p>
      <ul className="flex list-disc flex-col gap-1 pl-5 text-sm">
        {info.lines.map((l) => (
          <li key={l}>{l}</li>
        ))}
      </ul>
    </section>
  )
}

/** Trenutne L i P faze (projekcija na danas) i šta znače (Sistem 13.2 / 13.6). */
export function CurrentPhases({ state }: { state: ElbowState }) {
  const l = state.projected.elbow
  const p = state.projected.dips
  return (
    <div className="grid gap-3 sm:grid-cols-2">
      <PhaseCard
        kindLabel="Lakat"
        info={elbowPhaseInfo(l.phase, l.weekInPhase)}
        confirmed={state.current.elbow}
        weekInPhase={l.weekInPhase}
      />
      <PhaseCard
        kindLabel="Propadanje"
        info={dipsPhaseInfo(p.phase, p.weekInPhase)}
        confirmed={state.current.dips}
        weekInPhase={p.weekInPhase}
      />
    </div>
  )
}

/** Projekcija faza po nedeljama ciklusa (2 trening nedelje po fazi; lakat deload = najviše L1). */
export function ProjectionList({
  rows,
  today,
}: {
  rows: ElbowState["projection"]
  today: string
}) {
  return (
    <ol className="flex flex-col gap-1.5">
      {rows.map((r, i) => {
        const end = addDaysIso(r.weekStart, 6)
        const current = today >= r.weekStart && today <= end
        return (
          <li
            key={r.weekStart}
            className={cn(
              "flex min-h-11 flex-wrap items-center gap-x-3 gap-y-1 rounded-lg border px-3 py-2 text-sm",
              current && "border-primary/60 bg-primary/5"
            )}
            aria-current={current ? "date" : undefined}
          >
            <span className="w-20 font-medium">Nedelja {i + 1}</span>
            <span className="text-muted-foreground">
              {formatIsoRange(r.weekStart, end)}
            </span>
            <WeekKindBadge
              kind={r.weekKind as Parameters<typeof WeekKindBadge>[0]["kind"]}
            />
            <span className="ml-auto flex gap-1.5">
              <PhaseBadge phase={r.elbow} />
              <PhaseBadge phase={r.dips} />
            </span>
          </li>
        )
      })}
    </ol>
  )
}

function PhaseBadge({ phase }: { phase: ElbowPhase | DipsPhase }) {
  return (
    <Badge
      variant="outline"
      className="border-amber-400/40 font-mono text-amber-200"
    >
      {phase}
    </Badge>
  )
}

/** Dokazi predloga (F7.8): unosi bola grupisani po treningu i momentu. */
function Evidence({
  decision,
  logs,
}: {
  decision: PhaseDecisionView
  logs: readonly PainLogView[]
}) {
  const ids = new Set(decision.evidence.painLogIds ?? [])
  const mine = logs.filter((l) => ids.has(l.id))
  const groups = new Map<string, PainLogView[]>()
  for (const l of mine) {
    const key = `${l.date}|${l.moment}`
    groups.set(key, [...(groups.get(key) ?? []), l])
  }
  const worstDate = decision.evidence.worst?.date
  if (!groups.size) return null
  return (
    <details className="group rounded-lg bg-muted/40 px-3 py-2 text-sm">
      <summary className="flex min-h-11 cursor-pointer items-center font-medium">
        Unosi koji su odlučili ({mine.length})
      </summary>
      <ul className="flex flex-col gap-2 pt-1 pb-1">
        {[...groups.entries()].map(([key, entries]) => {
          const [date, moment] = key.split("|") as [
            string,
            PainLogView["moment"],
          ]
          const exercise = entries.find((e) => e.exerciseCode)?.exerciseCode
          const note = entries.find((e) => e.note)?.note
          return (
            <li key={key} className="flex flex-col gap-0.5">
              <span
                className={cn(
                  date === worstDate && "font-semibold text-amber-200"
                )}
              >
                {formatIsoDate(date, "short")} ·{" "}
                {PAIN_MOMENT_LABEL[moment].toLowerCase()}
                {date === worstDate && " (najgori trening)"}
              </span>
              <span className="text-muted-foreground">
                {entries
                  .map(
                    (e) =>
                      `${ARM_LABEL[e.arm]} ${ELBOW_SIDE_LABEL[e.side].split(" ")[0]} ${e.score}`
                  )
                  .join(" · ")}
                {exercise && ` · ${exerciseName(exercise)}`}
              </span>
              {note && (
                <span className="text-muted-foreground italic">„{note}“</span>
              )}
            </li>
          )
        })}
      </ul>
    </details>
  )
}

const DECISION_CLASS = {
  napred: "border-primary/50 bg-primary/15 text-green-200",
  ponovi: "border-amber-400/40 bg-amber-400/10 text-amber-200",
  nazad: "border-red-400/40 bg-red-400/10 text-red-200",
} as const

/** Otvoren predlog faze sa obrazloženjem, dokazima i dugmadima (F7.8–F7.9). */
export function ProposalCard({
  decision,
  logs,
  recomputeFrom,
}: {
  decision: PhaseDecisionView
  logs: readonly PainLogView[]
  recomputeFrom: string | null
}) {
  const change = phaseChangeText(decision.from, decision.to)
  return (
    <article
      className="flex flex-col gap-3 rounded-xl border border-amber-400/40 bg-card px-4 py-4"
      aria-label={`Predlog: ${PHASE_KIND_LABEL[decision.kind]} ${change}`}
    >
      <div className="flex flex-wrap items-center gap-2">
        <Badge variant="outline" className={DECISION_CLASS[decision.decision]}>
          {PHASE_DECISION_LABEL[decision.decision]}
        </Badge>
        <span className="font-heading text-lg font-semibold">
          {PHASE_KIND_LABEL[decision.kind]}: {change}
        </span>
      </div>
      <p className="text-sm">{decision.reason}</p>
      <p className="text-xs text-muted-foreground">
        Prozor od {formatIsoDate(decision.evidence.windowStart, "dayMonth")} ·{" "}
        {decision.evidence.trainings} treninga sa unosom bola
      </p>
      <Evidence decision={decision} logs={logs} />
      <PhaseProposalActions
        decisionId={decision.id}
        change={`${decision.kind}: ${change}`}
        recomputeFrom={recomputeFrom}
      />
    </article>
  )
}

/** Istorija potvrđenih i odbačenih odluka, najnovije prve. */
export function DecisionHistory({
  decisions,
}: {
  decisions: readonly PhaseDecisionView[]
}) {
  if (!decisions.length)
    return (
      <p className="rounded-xl border border-dashed px-4 py-4 text-sm text-muted-foreground">
        Još nema odluka o fazama.
      </p>
    )
  return (
    <ol className="flex flex-col gap-2">
      {decisions.map((d) => {
        const confirmed = !!d.confirmedAt
        return (
          <li
            key={d.id}
            className="flex flex-col gap-1 rounded-lg border px-3 py-2 text-sm"
          >
            <span className="flex flex-wrap items-center gap-2">
              <Badge
                variant="outline"
                className={
                  confirmed
                    ? DECISION_CLASS[d.decision]
                    : "text-muted-foreground"
                }
              >
                {confirmed ? "Potvrđeno" : "Odbačeno"}
              </Badge>
              <span className="font-medium">
                {d.kind}: {phaseChangeText(d.from, d.to)} ·{" "}
                {PHASE_DECISION_LABEL[d.decision].toLowerCase()}
              </span>
            </span>
            <span className="text-xs text-muted-foreground">
              {confirmed && d.effectiveFrom
                ? `Važi od ${formatIsoDate(d.effectiveFrom, "medium")}`
                : `Odbačeno ${formatIsoDate(todayIso(new Date(d.dismissedAt ?? d.proposedAt)), "medium")}`}
            </span>
            {d.reason && (
              <span className="text-xs text-muted-foreground">{d.reason}</span>
            )}
          </li>
        )
      })}
    </ol>
  )
}

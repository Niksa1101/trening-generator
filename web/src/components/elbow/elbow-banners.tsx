import {
  ArrowRightIcon,
  BandaidsIcon,
  TrendUpIcon,
} from "@phosphor-icons/react/ssr"
import Link from "next/link"

import { formatIsoDate } from "@/lib/format/date"
import {
  PAIN_MOMENT_LABEL,
  PHASE_DECISION_LABEL,
  phaseChangeText,
} from "@/lib/format/elbow"
import { getElbowState, getPainReminders } from "@/server/services"

// Baneri na "Danas" (PRD F7.7–F7.8, TECH §4.6): podsetnik za bol i otvoren predlog faze.
// Samo u aktivnom lakat ciklusu; van njega ne renderuje ništa.

function Banner({
  href,
  icon,
  title,
  text,
  tone,
}: {
  href: string
  icon: React.ReactNode
  title: string
  text: string
  tone: "info" | "warn"
}) {
  return (
    <Link
      href={href}
      className={
        tone === "warn"
          ? "flex min-h-14 items-center gap-3 rounded-xl border border-amber-400/50 bg-amber-400/10 px-4 py-3 hover:bg-amber-400/15"
          : "flex min-h-14 items-center gap-3 rounded-xl border border-sky-400/40 bg-sky-400/10 px-4 py-3 hover:bg-sky-400/15"
      }
    >
      <span aria-hidden className="shrink-0">
        {icon}
      </span>
      <span className="flex min-w-0 flex-1 flex-col">
        <span className="font-medium">{title}</span>
        <span className="text-sm text-muted-foreground">{text}</span>
      </span>
      <ArrowRightIcon
        aria-hidden
        className="size-5 shrink-0 text-muted-foreground"
      />
    </Link>
  )
}

export async function ElbowBanners({
  userId,
  today,
}: {
  userId: string
  today: string
}) {
  const reminders = await getPainReminders(userId)
  // getElbowState osvežava predloge (zavise i od datuma) i vraća null van lakat ciklusa.
  const state = await getElbowState(userId)
  if (!state) return null
  if (!state.proposals.length && !reminders.length) return null

  return (
    <div
      className="flex flex-col gap-2"
      role="region"
      aria-label="Lakat podsetnici"
    >
      {state.proposals.map((p) => (
        <Banner
          key={p.id}
          href="/lakat#predlozi"
          tone="warn"
          icon={<TrendUpIcon className="size-6 text-amber-300" />}
          title={`Predlog faze: ${p.kind} ${phaseChangeText(p.from, p.to)}`}
          text={`${PHASE_DECISION_LABEL[p.decision]} · pogledaj obrazloženje i potvrdi ili odbaci.`}
        />
      ))}
      {reminders.map((r) => {
        const moment = r.missing.includes("sutradan") ? "sutradan" : "tokom"
        const when =
          r.date === today ? "danas" : formatIsoDate(r.date, "medium")
        return (
          <Banner
            key={r.planDayId}
            href={`/lakat?dan=${r.planDayId}&moment=${moment}#bol-log`}
            tone="info"
            icon={<BandaidsIcon className="size-6 text-sky-300" />}
            title={
              moment === "sutradan"
                ? "Kako su laktovi jutros?"
                : "Upiši bol posle treninga"
            }
            text={`${r.title} (${when}) · ${r.missing
              .map((m) => PAIN_MOMENT_LABEL[m].toLowerCase())
              .join(", ")}`}
          />
        )
      })}
    </div>
  )
}

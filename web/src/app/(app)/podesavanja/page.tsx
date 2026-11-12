import { CaretRightIcon, DownloadSimpleIcon } from "@phosphor-icons/react/ssr"
import type { Metadata } from "next"
import Link from "next/link"

import { toleratedExerciseOptions } from "@/components/settings/exercise-options"
import {
  FeedbackForm,
  FixedItemsForm,
} from "@/components/settings/preferences-form"
import { ScheduleForm } from "@/components/settings/schedule-form"
import { ToleratedForm } from "@/components/settings/tolerated-form"
import { buttonVariants } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import { requireUser } from "@/lib/auth/require-user"
import {
  getActiveCycleSummary,
  getSettings,
  listTolerated,
} from "@/server/services"

import { BackupCodesForm } from "./backup-codes-form"
import { ChangePasswordForm } from "./change-password-form"

export const metadata: Metadata = { title: "Podešavanja · Trening generator" }

function Section({
  id,
  title,
  description,
  children,
}: {
  id: string
  title: string
  description?: React.ReactNode
  children: React.ReactNode
}) {
  return (
    <section className="flex flex-col gap-3" aria-labelledby={id}>
      <div>
        <h2 id={id} className="font-heading text-lg font-semibold">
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

// Podešavanja (PRD F11): raspored, rehab/prehab (F9), zvuk i vibracija, tolerisani volumen (F7.4),
// izvoz (F10) i nalog i bezbednost (F1.5).
export default async function PodesavanjaPage() {
  const { user } = await requireUser()
  const [settings, tolerated, active] = await Promise.all([
    getSettings(user.id),
    listTolerated(user.id),
    getActiveCycleSummary(user.id),
  ])

  return (
    <div className="flex flex-col gap-8">
      <h1 className="font-heading text-2xl font-semibold">Podešavanja</h1>

      <Section
        id="raspored"
        title="Raspored"
        description={
          <>
            Važi za <strong className="text-foreground">sledeći</strong> ciklus.
            {active
              ? " Aktivni ciklus ima svoj raspored, sačuvan pri kreiranju."
              : ""}{" "}
            2–4 dana za gornji deo i 1–2 dana nogu.
          </>
        }
      >
        <ScheduleForm initial={settings.schedule} />
      </Section>

      <Section
        id="rehab"
        title="Rehab i prehab"
        description="Tekstualne stavke na kraju dana, bez vežbi i brojeva. Važe za sledeći ciklus."
      >
        <FixedItemsForm
          initial={{
            rehabEnabled: settings.rehabEnabled,
            rehabText: settings.rehabText,
            prehabEnabled: settings.prehabEnabled,
            prehabText: settings.prehabText,
          }}
        />
      </Section>

      <Section id="tajmer" title="Zvuk i vibracija">
        <FeedbackForm
          initial={{
            soundEnabled: settings.soundEnabled,
            vibrationEnabled: settings.vibrationEnabled,
          }}
        />
      </Section>

      <Section
        id="tolerisano"
        title="Tolerisani volumen"
        description={
          <>
            Bezbolna granica po vežbi (po seriji i/ili ukupno po treningu):
            lakat plan ne ide ispod nje. Koristi se u sledećem ciklusu, a u
            aktivnom lakat ciklusu pri sledećem preračunavanju (potvrda faze).
          </>
        }
      >
        <ToleratedForm
          items={tolerated.map((t) => ({
            exercise: t.exercise,
            repsPerSet: t.repsPerSet,
            totalPerSession: t.totalPerSession,
            note: t.note,
          }))}
          options={toleratedExerciseOptions()}
        />
      </Section>

      <Section
        id="izvoz"
        title="Izvoz podataka"
        description="Svi tvoji podaci (ciklusi, testovi, plan, serije, bol log, podešavanja) u JSON fajlu, bez lozinke i 2FA tajni. Najviše 5 izvoza na sat."
      >
        <a
          href="/api/export"
          download
          className={buttonVariants({
            variant: "outline",
            className: "h-11 w-full sm:w-fit",
          })}
        >
          <DownloadSimpleIcon aria-hidden /> Preuzmi JSON
        </a>
      </Section>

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

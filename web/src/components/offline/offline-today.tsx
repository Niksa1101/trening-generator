"use client"

import { BedIcon, CloudSlashIcon } from "@phosphor-icons/react"

import { DayView } from "@/components/plan/day-view"
import { TrackedDayView } from "@/components/plan/tracked-day-view"
import { formatIsoDate } from "@/lib/format/date"
import { pickDays, type TodaySnapshot } from "@/lib/offline/today-cache"

import { formatSyncTime } from "./sync-status"

/** Obaveštenje da je prikaz iz keša (PRD F12). */
export function OfflineNotice({ savedAt }: { savedAt: string | null }) {
  return (
    <div
      role="status"
      data-testid="offline-notice"
      className="flex items-start gap-3 rounded-xl border border-amber-500/40 bg-amber-500/10 px-4 py-3 text-sm"
    >
      <CloudSlashIcon aria-hidden className="mt-0.5 size-5 shrink-0" />
      <p>
        <span className="font-medium">Bez veze sa serverom.</span> Prikaz je iz
        poslednje sinhronizacije ({formatSyncTime(savedAt)}). Čekiranje radi i
        šalje se kad se veza vrati.
      </p>
    </div>
  )
}

/**
 * "Danas" iz poslednjeg keširanog `/api/today` (PRD F12, TECH §7): današnji dan sa čekiranjem
 * (outbox) i sutrašnji samo za čitanje. Ako je snimak od juče, njegov "sutra" je danas.
 */
export function OfflineToday({
  snapshot,
  localToday,
}: {
  snapshot: TodaySnapshot | null
  localToday: string
}) {
  const heading = (
    <div className="flex flex-col gap-0.5">
      <h1 className="font-heading text-2xl font-semibold">Danas</h1>
      <p className="text-sm text-muted-foreground">
        {formatIsoDate(localToday, "long")}
      </p>
    </div>
  )

  if (!snapshot) {
    return (
      <div className="flex flex-col gap-4" data-testid="offline-today">
        {heading}
        <OfflineNotice savedAt={null} />
        <p className="rounded-xl border border-dashed px-4 py-5 text-muted-foreground">
          Plan nije sačuvan na ovom uređaju. Otvori &quot;Danas&quot; dok imaš
          mrežu, pa će biti dostupan i bez nje.
        </p>
      </div>
    )
  }

  const { payload } = snapshot
  const { today, tomorrow, known } = pickDays(payload, localToday)
  const editable = payload.cycle !== null

  return (
    <div className="flex flex-col gap-5" data-testid="offline-today">
      {heading}
      <OfflineNotice savedAt={snapshot.savedAt} />

      {!payload.cycle ? (
        <p className="rounded-xl border border-dashed px-4 py-5 text-muted-foreground">
          Nema aktivnog ciklusa.
        </p>
      ) : !known ? (
        <p className="rounded-xl border border-dashed px-4 py-5 text-muted-foreground">
          Sačuvani plan je od {formatIsoDate(payload.today, "medium")} i nema
          današnji dan. Poveži se na internet da se plan osveži.
        </p>
      ) : today && today.dayType !== "odmor" ? (
        <TrackedDayView day={today} editable={editable} />
      ) : today ? (
        <div className="flex items-center gap-3 rounded-xl bg-card px-4 py-5 ring-1 ring-foreground/10">
          <BedIcon aria-hidden className="size-8 text-muted-foreground" />
          <div>
            <h2 className="font-heading text-xl font-semibold">Odmor</h2>
            <p className="text-sm text-muted-foreground">
              {today.blocks.find((b) => b.kind === "tekst")?.text ??
                "Danas nema treninga."}
            </p>
          </div>
        </div>
      ) : (
        <p className="rounded-xl border border-dashed px-4 py-5 text-muted-foreground">
          Za danas nema dana u planu.
        </p>
      )}

      {known && tomorrow && tomorrow.dayType !== "odmor" && (
        <details className="rounded-xl border px-4">
          <summary className="flex min-h-11 cursor-pointer items-center text-sm text-muted-foreground">
            Sutra:&nbsp;
            <span className="text-foreground">{tomorrow.title}</span>
          </summary>
          <div className="pb-4">
            <DayView day={tomorrow} headingLevel={2} />
          </div>
        </details>
      )}
    </div>
  )
}

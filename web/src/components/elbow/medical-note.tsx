import { FirstAidIcon } from "@phosphor-icons/react/ssr"

import { cn } from "@/lib/utils"

/**
 * Medicinska napomena (PRD §1.4, Sistem 13): prikazuje se pri uključivanju lakat režima i na
 * ekranu bol loga.
 */
export function MedicalNote({ className }: { className?: string }) {
  return (
    <aside
      aria-label="Medicinska napomena"
      className={cn(
        "flex gap-3 rounded-lg border border-amber-400/40 bg-amber-400/10 px-4 py-3 text-sm",
        className
      )}
    >
      <FirstAidIcon
        aria-hidden
        className="mt-0.5 size-5 shrink-0 text-amber-300"
      />
      <div className="flex flex-col gap-1">
        <p>
          Aplikacija nije medicinski savet. Uskladi plan sa fizioterapeutom sa
          kojim radiš rehab.
        </p>
        <p className="font-semibold text-amber-100">
          Odmah stani i javi se lekaru ako se pojavi oštar bol, utrnulost ili
          trnci u prstima, otok ili bol noću.
        </p>
      </div>
    </aside>
  )
}

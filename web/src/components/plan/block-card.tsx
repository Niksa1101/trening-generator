import {
  ClockIcon,
  MoonIcon,
  NoteIcon,
  TimerIcon,
} from "@phosphor-icons/react/ssr"
import type { ReactNode } from "react"

import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import type { GeneratedBlock } from "@/lib/engine/types"
import {
  blockHints,
  blockTitle,
  formatRest,
  type MaxInfoTable,
  plural,
  restDetails,
} from "@/lib/format/notation"

import { ItemRow, type PlanItemLike } from "./item-row"

export type PlanBlockLike<I extends PlanItemLike = PlanItemLike> = Omit<
  GeneratedBlock,
  "items"
> & { id?: string; items: I[] }

export interface BlockCardProps<I extends PlanItemLike = PlanItemLike> {
  block: PlanBlockLike<I>
  maxes?: MaxInfoTable
  /** Mesto za čekiranje serija (M4). */
  renderSetControls?: (item: I, block: PlanBlockLike<I>) => ReactNode
  /** Dugme tajmera (za sada neaktivno, M4). */
  showTimer?: boolean
}

function setsLabel(block: GeneratedBlock): string | null {
  if (block.sets === null || block.kind === "emom") return null
  switch (block.kind) {
    case "superset":
    case "kompleks":
    case "kruzni":
    case "abs":
      return `${block.sets} ${plural(block.sets, "krug", "kruga", "krugova")}`
    case "hiit":
      return `${block.sets} ${plural(block.sets, "runda", "runde", "rundi")}`
    default:
      return null
  }
}

/** Tekstualni blok: rehab/prehab, mobilnost, active rest opis, proba beep ritma. */
function TextBlock({ block }: { block: GeneratedBlock }) {
  const evening = block.meta.when === "uvece"
  const Icon = evening ? MoonIcon : NoteIcon
  return (
    <div className="flex items-start gap-3 rounded-xl border border-dashed px-4 py-3 text-sm">
      <Icon
        aria-hidden
        className="mt-0.5 size-5 shrink-0 text-muted-foreground"
      />
      <div className="flex flex-col gap-0.5">
        {block.label && (
          <span className="text-xs font-medium tracking-wide text-muted-foreground uppercase">
            {block.label}
          </span>
        )}
        <p>{block.text}</p>
      </div>
    </div>
  )
}

/** Test blok (test nedelja, retest): uputstvo i prethodni max. */
function TestBlock({ block }: { block: GeneratedBlock }) {
  const previous =
    typeof block.meta.previous === "number" ? block.meta.previous : null
  const rest = formatRest(block)
  return (
    <section className="flex flex-col gap-2 rounded-xl bg-card px-4 py-3 ring-1 ring-foreground/10">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="font-heading text-base font-semibold">
          {blockTitle(block)}
        </h3>
        {rest && <Badge variant="secondary">{rest}</Badge>}
      </div>
      {block.text && (
        <p className="text-sm text-muted-foreground">{block.text}</p>
      )}
      {previous !== null && (
        <p className="text-sm">
          Prethodni max:{" "}
          <span className="font-mono font-semibold">{previous}</span>
        </p>
      )}
    </section>
  )
}

/** Blok dana: natpis, pauza, oznake (lakat, raspored) i stavke. */
export function BlockCard<I extends PlanItemLike>({
  block,
  maxes,
  renderSetControls,
  showTimer = false,
}: BlockCardProps<I>) {
  if (
    block.kind === "tekst" ||
    (block.kind === "active_rest" && !block.items.length)
  ) {
    return <TextBlock block={block} />
  }
  if (block.kind === "test") return <TestBlock block={block} />

  const rest = formatRest(block)
  const details = restDetails(block)
  const hints = blockHints(block)
  const sets = setsLabel(block)
  const description =
    block.kind === "abs" ||
    block.kind === "hiit" ||
    block.kind === "active_rest"
      ? block.text
      : null

  return (
    <section className="flex flex-col gap-2 rounded-xl bg-card py-3 ring-1 ring-foreground/10">
      <header className="flex flex-col gap-1.5 px-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="font-heading text-base font-semibold">
            {blockTitle(block)}
          </h3>
          <div className="flex flex-wrap items-center gap-1.5">
            {sets && <Badge variant="outline">{sets}</Badge>}
            {rest && (
              <Badge variant="secondary" className="gap-1">
                <ClockIcon aria-hidden />
                <span className="sr-only">Pauza:</span>
                {rest}
              </Badge>
            )}
          </div>
        </div>
        {(details.length > 0 || hints.length > 0) && (
          <ul className="flex flex-wrap gap-x-3 gap-y-1 text-xs text-muted-foreground">
            {details.map((d) => (
              <li key={d}>{d}</li>
            ))}
            {hints.map((h) => (
              <li
                key={h}
                className={h.startsWith("Lakat") ? "text-amber-200" : undefined}
              >
                {h}
              </li>
            ))}
          </ul>
        )}
        {description && (
          <p className="text-sm text-muted-foreground">{description}</p>
        )}
      </header>
      {block.items.length > 0 && (
        <ul className="flex flex-col gap-0.5 px-2">
          {block.items.map((item) => (
            <ItemRow
              key={item.id ?? item.position}
              block={block}
              item={item}
              maxes={maxes}
              renderSetControls={
                renderSetControls
                  ? (i) => renderSetControls(i, block)
                  : undefined
              }
            />
          ))}
        </ul>
      )}
      {showTimer && rest && block.restKind !== "nema" && (
        <div className="px-4">
          <Button
            variant="outline"
            className="h-11 w-full"
            disabled
            aria-describedby={block.id ? `timer-note-${block.id}` : undefined}
          >
            <TimerIcon aria-hidden />
            Tajmer ({rest})
          </Button>
          {block.id && (
            <span id={`timer-note-${block.id}`} className="sr-only">
              Tajmer stiže uskoro
            </span>
          )}
        </div>
      )}
    </section>
  )
}

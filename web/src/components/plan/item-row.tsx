import type { ReactNode } from "react"

import { Badge } from "@/components/ui/badge"
import type { GeneratedItem } from "@/lib/engine/types"
import {
  baseLabel,
  type BlockLike,
  exerciseName,
  formatItemDose,
  formulaLines,
  isPenaltyItem,
  itemNote,
  type MaxInfoTable,
  maxSourceText,
  substitutionText,
} from "@/lib/format/notation"

import { cn } from "@/lib/utils"

import { FormulaPopover } from "./formula-popover"

/** Doziranje duže od ovoga se piše manjim fontom. */
const LONG_DOSE = 18

/** Stavka sa opcionim id-jem i serijama (`PlanItemView`) ili čist engine oblik. */
export type PlanItemLike = GeneratedItem & { id?: string }

export interface ItemRowProps<I extends PlanItemLike = PlanItemLike> {
  block: BlockLike
  item: I
  /** Sačuvani maxevi ciklusa (izvor baze u formuli, F2.5). */
  maxes?: MaxInfoTable
  /** Mesto za čekiranje serija (M4). */
  renderSetControls?: (item: I) => ReactNode
}

function baseInfoOf(item: GeneratedItem, maxes?: MaxInfoTable): string | null {
  if (!item.baseCode || item.baseValue === null) return null
  const info = maxes?.[item.baseCode]
  const label = `${baseLabel(item.baseCode)} = ${item.baseValue}`
  return info ? `${label} · ${maxSourceText(item.baseCode, info)}` : label
}

/** Jedan red bloka: vežba, doziranje, guma i zamena; dodir otvara formulu (F4.4). */
export function ItemRow<I extends PlanItemLike>({
  block,
  item,
  maxes,
  renderSetControls,
}: ItemRowProps<I>) {
  const exercise = exerciseName(item.exerciseCode)
  // Kaznena serija (Zimski MAXXING): "Penalty set: Sklek 23 (posle svakog sečenja)".
  const penalty = isPenaltyItem(block, item)
  const name = penalty ? `Penalty set: ${exercise}` : exercise
  const dose = formatItemDose(block, item)
  const substitution = substitutionText(item)
  const note = penalty ? "posle svakog sečenja" : itemNote(item, block)
  const derived = item.baseCode && maxes?.[item.baseCode]?.source === "izvedeno"

  return (
    <li className="flex flex-col gap-1">
      <FormulaPopover
        title={exercise}
        lines={formulaLines(block, item)}
        baseInfo={baseInfoOf(item, maxes)}
        band={item.band}
        substitution={substitution}
        note={note}
      >
        <span className="flex min-w-0 flex-1 flex-col gap-0.5">
          <span className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5">
            <span className="font-medium">{name}</span>
            <span
              className={cn(
                "font-mono font-semibold tabular-nums",
                // Duga doziranja (TH/BH delovi, EMOM po krugovima) u jednom redu i na 375px.
                dose.length > LONG_DOSE ? "text-sm" : "text-base"
              )}
            >
              {dose}
            </span>
          </span>
          {(item.band || substitution || note || derived) && (
            <span className="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
              {item.band && <Badge variant="outline">guma: {item.band}</Badge>}
              {derived && item.baseCode && (
                <Badge variant="outline">
                  {baseLabel(item.baseCode)} izveden
                </Badge>
              )}
              {substitution && <span>{substitution}</span>}
              {note && !substitution && <span>{note}</span>}
            </span>
          )}
        </span>
      </FormulaPopover>
      {renderSetControls?.(item)}
    </li>
  )
}

"use client"

import { InfoIcon } from "@phosphor-icons/react"
import type { ReactNode } from "react"

import {
  Popover,
  PopoverContent,
  PopoverDescription,
  PopoverHeader,
  PopoverTitle,
  PopoverTrigger,
} from "@/components/ui/popover"

export interface FormulaPopoverProps {
  /** Naziv vežbe. */
  title: string
  /** Sadržaj dugmeta (red stavke). */
  children: ReactNode
  /** Linije formule (F4.4), već formatirane na serveru. */
  lines: string[]
  /** Baza i njen izvor ("Zs = 50 · izveden: ⌈110% × Z⌉"). */
  baseInfo?: string | null
  /** Oznaka gume (F2.4). */
  band?: string | null
  /** Zamena ("Umesto propadanja: P1 …"). */
  substitution?: string | null
  note?: string | null
}

/** Formula stavke na dodir (F4.4): formula, guma, zamena, izvedeni max. */
export function FormulaPopover({
  title,
  children,
  lines,
  baseInfo,
  band,
  substitution,
  note,
}: FormulaPopoverProps) {
  return (
    <Popover>
      <PopoverTrigger
        className="group flex min-h-11 w-full items-center gap-3 rounded-md px-2 py-1.5 text-left transition-colors outline-none hover:bg-muted/60 focus-visible:ring-3 focus-visible:ring-ring/50 aria-expanded:bg-muted/60"
        aria-label={`${title}: prikaži formulu`}
      >
        {children}
        <InfoIcon
          aria-hidden
          className="size-5 shrink-0 text-muted-foreground group-hover:text-foreground"
        />
      </PopoverTrigger>
      <PopoverContent
        align="end"
        className="w-80 max-w-[calc(100vw-2rem)] gap-3"
      >
        <PopoverHeader>
          <PopoverTitle className="font-heading text-base">
            {title}
          </PopoverTitle>
          {baseInfo && <PopoverDescription>{baseInfo}</PopoverDescription>}
        </PopoverHeader>
        <ul className="flex flex-col gap-1 font-mono text-sm tabular-nums">
          {lines.map((line, i) => (
            <li key={i} className="whitespace-pre-wrap">
              {line}
            </li>
          ))}
        </ul>
        {(band || substitution || note) && (
          <dl className="flex flex-col gap-1.5 border-t pt-3 text-sm">
            {band && (
              <div className="flex gap-2">
                <dt className="text-muted-foreground">Guma:</dt>
                <dd className="font-medium">{band}</dd>
              </div>
            )}
            {substitution && (
              <div>
                <dt className="sr-only">Zamena</dt>
                <dd>{substitution}</dd>
              </div>
            )}
            {note && (
              <div>
                <dt className="sr-only">Napomena</dt>
                <dd className="text-muted-foreground">{note}</dd>
              </div>
            )}
          </dl>
        )}
      </PopoverContent>
    </Popover>
  )
}
